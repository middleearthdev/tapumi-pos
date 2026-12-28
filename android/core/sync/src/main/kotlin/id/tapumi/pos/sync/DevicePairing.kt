package id.tapumi.pos.sync

import androidx.room.withTransaction
import id.tapumi.pos.auth.Clock
import id.tapumi.pos.auth.DeviceTokenStore
import id.tapumi.pos.db.DeviceIdentityEntity
import id.tapumi.pos.db.PosDatabase

/** Pairing is online-only (docs/OFFLINE_SYNC.md → Online-only); afterwards everything runs offline. */
class DevicePairing(
    private val db: PosDatabase,
    private val api: PosApi,
    private val tokens: DeviceTokenStore,
    private val clock: Clock
) {
    sealed interface Outcome {
        data object Paired : Outcome

        data object Offline : Outcome

        /** Wrong, used or expired code. */
        data object CodeNotFound : Outcome

        data object TooManyAttempts : Outcome

        data class Failed(
            val detail: String?
        ) : Outcome
    }

    suspend fun pair(rawCode: String): Outcome {
        val res = api.claimPairing(rawCode.trim())
        return when (res) {
            is ApiResult.Offline -> Outcome.Offline
            is ApiResult.Problem ->
                when (res.code) {
                    "pairing_not_found" -> Outcome.CodeNotFound
                    "rate_limited" -> Outcome.TooManyAttempts
                    else -> Outcome.Failed(res.detail)
                }

            is ApiResult.Ok -> {
                val r = res.value
                tokens.write(r.deviceToken)
                val now = clock.nowMillis()
                db.withTransaction {
                    // a re-paired tablet starts clean; P2 must refuse this while unsynced sales exist
                    clearMasterData(db)
                    db.device().upsert(
                        DeviceIdentityEntity(r.device.id, r.device.name, r.device.deviceCode, r.outlet.id, now, revoked = false)
                    )
                    db.outletSettings().upsert(r.outlet.toEntity(now))
                }
                Outcome.Paired
            }
        }
    }

    /** Forgets the pairing after a revoke so the tablet can be set up again. */
    suspend fun reset() {
        tokens.clear()
        db.withTransaction { clearMasterData(db) }
    }

    private suspend fun clearMasterData(db: PosDatabase) {
        db.device().clear()
        db.device().clearSync()
        db.outletSettings().clear()
        db.staff().clear()
        with(db.catalog()) {
            clearItemGroups()
            clearDiscountPresets()
            clearModifiers()
            clearGroups()
            clearVariants()
            clearItems()
            clearCategories()
        }
    }
}
