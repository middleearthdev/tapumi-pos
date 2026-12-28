package id.tapumi.pos.sales

import androidx.room.withTransaction
import id.tapumi.pos.auth.Clock
import id.tapumi.pos.auth.PinLockout
import id.tapumi.pos.db.OutboxEntity
import id.tapumi.pos.db.PinLockoutEntity
import id.tapumi.pos.db.PosDatabase
import id.tapumi.pos.order.Uuid7

/** Wrong-PIN counters; the fifth failure is also queued for the owner (docs/AUTH.md → Staf: PIN). */
class PinLockouts(
    private val db: PosDatabase,
    clock: Clock
) {
    private val ids = Uuid7(clock::nowMillis)

    suspend fun state(staffId: String): PinLockout.State? =
        db.staff().lockout(staffId)?.let { PinLockout.State(it.failures, it.lockedUntilMillis) }

    suspend fun clear(staffId: String) = db.staff().clearLockout(staffId)

    /** Counts one wrong PIN; the lock and its report are one Room transaction. */
    suspend fun failed(
        staffId: String,
        nowMillis: Long
    ): PinLockout.State =
        db.withTransaction {
            val next = PinLockout.onFailure(state(staffId), nowMillis)
            db.staff().upsertLockout(PinLockoutEntity(staffId, next.failures, next.lockedUntilMillis))
            val device = db.device().get()
            if (PinLockout.isLocked(next, nowMillis) && device != null) {
                val id = ids.next()
                val payload =
                    Outbox.pinLockout(Outbox.PinLockout(id, device.outletId, device.deviceId, staffId, nowMillis, next.lockedUntilMillis))
                db.sales().insertOutbox(OutboxEntity(ids.next(), Outbox.PIN_LOCKOUT, id, payload, nowMillis))
            }
            next
        }
}
