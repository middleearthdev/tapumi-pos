package id.tapumi.pos.staff

import id.tapumi.pos.auth.Clock
import id.tapumi.pos.auth.PinHasher
import id.tapumi.pos.auth.PinLockout
import id.tapumi.pos.auth.SignedInStaff
import id.tapumi.pos.auth.isValidPin
import id.tapumi.pos.db.PinLockoutEntity
import id.tapumi.pos.db.StaffDao
import id.tapumi.pos.sync.ApiResult
import id.tapumi.pos.sync.MasterDataSync
import id.tapumi.pos.sync.PosApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Staff sign-in on the tablet: PIN checked offline against the pulled hash (docs/AUTH.md → Staf: PIN). */
class StaffLogin(
    private val staff: StaffDao,
    private val hasher: PinHasher,
    private val clock: Clock,
    private val api: PosApi,
    private val sync: MasterDataSync
) {
    sealed interface PinResult {
        data class SignedIn(
            val staff: SignedInStaff
        ) : PinResult

        data class Wrong(
            val attemptsLeft: Int
        ) : PinResult

        data class Locked(
            val untilMillis: Long
        ) : PinResult

        /** Removed or without a PIN since the screen loaded. */
        data object Unavailable : PinResult
    }

    suspend fun signIn(
        staffId: String,
        pin: String
    ): PinResult {
        val member = staff.get(staffId)
        val hash = member?.pinHash ?: return PinResult.Unavailable
        val now = clock.nowMillis()
        val lock = staff.lockout(staffId)?.let { PinLockout.State(it.failures, it.lockedUntilMillis) }
        if (PinLockout.isLocked(lock, now)) return PinResult.Locked(lock!!.lockedUntilMillis)
        val ok = withContext(Dispatchers.Default) { hasher.verify(pin, hash) }
        if (ok) {
            staff.clearLockout(staffId)
            return PinResult.SignedIn(SignedInStaff(member.id, member.name, member.role))
        }
        val next = PinLockout.onFailure(lock, now)
        staff.upsertLockout(PinLockoutEntity(staffId, next.failures, next.lockedUntilMillis))
        return if (PinLockout.isLocked(next, now)) PinResult.Locked(next.lockedUntilMillis) else PinResult.Wrong(PinLockout.remaining(next))
    }

    sealed interface ActivationResult {
        data object Done : ActivationResult

        data object Offline : ActivationResult

        data object InvalidCode : ActivationResult

        data object WeakPin : ActivationResult

        data object Failed : ActivationResult
    }

    /** Online-only: the 8-digit code from backoffice → Team plus a new PIN; then pull the hash so sign-in works offline. */
    suspend fun activate(
        staffId: String,
        code: String,
        pin: String
    ): ActivationResult {
        if (!isValidPin(pin)) return ActivationResult.WeakPin
        return when (val res = api.activatePin(staffId, code.trim(), pin)) {
            is ApiResult.Ok -> {
                sync.pull()
                ActivationResult.Done
            }

            ApiResult.Offline -> ActivationResult.Offline
            is ApiResult.Problem ->
                when (res.code) {
                    "activation_invalid", "rate_limited" -> ActivationResult.InvalidCode
                    "validation_failed" -> ActivationResult.WeakPin
                    else -> ActivationResult.Failed
                }
        }
    }
}
