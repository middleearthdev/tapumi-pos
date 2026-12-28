package id.tapumi.pos.sync

import androidx.room.withTransaction
import id.tapumi.pos.api.generated.infrastructure.Serializer
import id.tapumi.pos.api.generated.models.PushCashMovement
import id.tapumi.pos.api.generated.models.PushEntity
import id.tapumi.pos.api.generated.models.PushOrder
import id.tapumi.pos.api.generated.models.PushOverride
import id.tapumi.pos.api.generated.models.PushPinLockout
import id.tapumi.pos.api.generated.models.PushRefund
import id.tapumi.pos.api.generated.models.PushShift
import id.tapumi.pos.api.generated.models.PushShiftAdjustment
import id.tapumi.pos.api.generated.models.PushStatus
import id.tapumi.pos.api.generated.models.SyncPushItem
import id.tapumi.pos.api.generated.models.SyncPushRequest
import id.tapumi.pos.auth.Clock
import id.tapumi.pos.db.OutboxEntity
import id.tapumi.pos.db.PosDatabase
import id.tapumi.pos.db.RejectedOutboxRow
import id.tapumi.pos.db.SyncStateEntity
import id.tapumi.pos.db.SyncStates
import java.time.Instant
import kotlin.math.abs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Sends the outbox oldest first in batches; a row leaves the outbox only once the server has it (docs/OFFLINE_SYNC.md → Push). */
class OutboxPusher(
    private val db: PosDatabase,
    private val api: PosApi,
    private val clock: Clock
) {
    private val mutex = Mutex()
    private val state = MutableStateFlow(SyncState.Idle)
    val status: StateFlow<SyncState> = state.asStateFlow()

    val pending: Flow<Int> = db.outbox().observePendingCount()
    val failed: Flow<Int> = db.outbox().observeFailedCount()

    /** Rows the server refused; they stay on the device until sent again by hand (Settings → Sync). */
    val rejected: Flow<List<RejectedOutboxRow>> = db.outbox().observeRejected()

    /** When the server last answered a push, device clock. */
    val lastPushMillis: Flow<Long?> = db.device().observeSyncValue(KEY_LAST_PUSH).map { it?.toLongOrNull() }

    /** Device clock minus server clock at the last push, null before the first one. */
    val clockSkewMillis: Flow<Long?> = db.device().observeSyncValue(KEY_CLOCK_SKEW).map { it?.toLongOrNull() }

    suspend fun push(): SyncState =
        mutex.withLock {
            val device = db.device().get() ?: return SyncState.Idle
            // a removed device still sends: the server keeps what happened before the revoke (docs/OFFLINE_SYNC.md)
            val idle = if (device.revoked) SyncState.Revoked else SyncState.Idle
            state.value = SyncState.Running
            repeat(MAX_BATCHES) {
                val rows = db.outbox().pending(BATCH)
                if (rows.isEmpty()) return idle.also { state.value = it }
                val (items, broken) = rows.partitionDecoded()
                if (broken.isNotEmpty()) reject(broken.map { it.id to "payload_invalid" }, rows)
                if (items.isEmpty()) return@repeat
                val sentAt = clock.nowMillis()
                when (val res = api.push(SyncPushRequest(items))) {
                    is ApiResult.Offline -> return SyncState.Offline.also { state.value = it }
                    is ApiResult.Problem -> {
                        if (res.code == "device_revoked") {
                            db.device().markRevoked()
                            return SyncState.Revoked.also { state.value = it }
                        }
                        db.outbox().countAttempt(items.map { it.id })
                        return SyncState.Failed.also { state.value = it }
                    }
                    is ApiResult.Ok -> {
                        val done = res.value.results.filter { it.status == PushStatus.accepted || it.status == PushStatus.duplicate }
                        val rejected = res.value.results.filter { it.status == PushStatus.rejected }
                        db.withTransaction {
                            db.outbox().delete(done.map { it.id })
                            reject(rejected.map { it.id to (it.code ?: "rejected") }, rows)
                            updateEntityStates(rows)
                            recordSkew(sentAt, res.value.serverTime)
                            db.device().putSync(SyncStateEntity(KEY_LAST_PUSH, clock.nowMillis().toString()))
                        }
                        // a reply that acknowledged nothing would loop forever
                        if (done.isEmpty() && rejected.isEmpty()) return SyncState.Failed.also { state.value = it }
                    }
                }
            }
            idle.also { state.value = it }
        }

    /** Puts every refused row back in line, e.g. after the owner fixed the cause; the next push sends them. */
    suspend fun retryRejected() =
        mutex.withLock {
            val rows = db.outbox().rejected()
            if (rows.isEmpty()) return@withLock
            db.withTransaction {
                db.outbox().clearRejections()
                updateEntityStates(rows)
            }
        }

    private fun List<OutboxEntity>.partitionDecoded(): Pair<List<SyncPushItem>, List<OutboxEntity>> {
        val items = mutableListOf<SyncPushItem>()
        val broken = mutableListOf<OutboxEntity>()
        for (row in this) {
            // SerializationException is an IllegalArgumentException
            val item =
                try {
                    decode(row)
                } catch (_: IllegalArgumentException) {
                    null
                }
            if (item == null) broken += row else items += item
        }
        return items to broken
    }

    private suspend fun reject(
        codes: List<Pair<String, String>>,
        rows: List<OutboxEntity>
    ) {
        if (codes.isEmpty()) return
        db.withTransaction {
            codes.forEach { (id, code) -> db.outbox().markRejected(id, code) }
            updateEntityStates(rows.filter { r -> codes.any { it.first == r.id } })
        }
    }

    private suspend fun updateEntityStates(rows: List<OutboxEntity>) {
        val dao = db.outbox()
        rows.distinctBy { it.entity to it.entityId }.forEach { row ->
            val s =
                when {
                    dao.failedFor(row.entityId) > 0 -> SyncStates.FAILED
                    dao.pendingFor(row.entityId) > 0 -> SyncStates.PENDING
                    else -> SyncStates.SYNCED
                }
            when (row.entity) {
                ORDER -> dao.setOrderState(row.entityId, s)
                SHIFT -> dao.setShiftState(row.entityId, s)
                CASH_MOVEMENT -> dao.setCashMovementState(row.entityId, s)
                OVERRIDE -> dao.setOverrideState(row.entityId, s)
                REFUND -> dao.setRefundState(row.entityId, s)
                SHIFT_ADJUSTMENT -> dao.setShiftAdjustmentState(row.entityId, s)
            }
        }
    }

    private suspend fun recordSkew(
        sentAt: Long,
        serverTime: String
    ) {
        val server = runCatching { Instant.parse(serverTime).toEpochMilli() }.getOrNull() ?: return
        db.device().putSync(SyncStateEntity(KEY_CLOCK_SKEW, (sentAt - server).toString()))
    }

    companion object {
        const val ORDER = "order"
        const val SHIFT = "shift"
        const val CASH_MOVEMENT = "cash_movement"
        const val OVERRIDE = "override"
        const val REFUND = "refund"
        const val SHIFT_ADJUSTMENT = "shift_adjustment"
        const val PIN_LOCKOUT = "pin_lockout"
        const val KEY_CLOCK_SKEW = "clock_skew_millis"
        const val KEY_LAST_PUSH = "last_push_millis"

        /** Server batch limit (api/openapi.yaml → SyncPushRequest). */
        const val BATCH = 100

        /** Five minutes, the warning threshold of docs/OFFLINE_SYNC.md → Jam perangkat. */
        const val MAX_SKEW_MILLIS = 5 * 60_000L

        // a full day of a busy outlet is a few hundred rows; this bounds one run
        private const val MAX_BATCHES = 50

        private val json = Serializer.kotlinxSerializationJson

        fun skewed(skewMillis: Long?) = skewMillis != null && abs(skewMillis) > MAX_SKEW_MILLIS

        /** Turns an outbox row into its contract item; the payload was written in the contract's shape. */
        internal fun decode(row: OutboxEntity): SyncPushItem? =
            when (row.entity) {
                ORDER -> SyncPushItem(row.id, PushEntity.order, order = json.decodeFromString(PushOrder.serializer(), row.payloadJson))
                SHIFT -> SyncPushItem(row.id, PushEntity.shift, shift = json.decodeFromString(PushShift.serializer(), row.payloadJson))
                CASH_MOVEMENT ->
                    SyncPushItem(
                        row.id,
                        PushEntity.cash_movement,
                        cashMovement = json.decodeFromString(PushCashMovement.serializer(), row.payloadJson)
                    )
                OVERRIDE ->
                    SyncPushItem(
                        row.id,
                        PushEntity.`override`,
                        `override` = json.decodeFromString(PushOverride.serializer(), row.payloadJson)
                    )
                REFUND -> SyncPushItem(row.id, PushEntity.refund, refund = json.decodeFromString(PushRefund.serializer(), row.payloadJson))
                SHIFT_ADJUSTMENT ->
                    SyncPushItem(
                        row.id,
                        PushEntity.shift_adjustment,
                        shiftAdjustment = json.decodeFromString(PushShiftAdjustment.serializer(), row.payloadJson)
                    )
                PIN_LOCKOUT ->
                    SyncPushItem(
                        row.id,
                        PushEntity.pin_lockout,
                        pinLockout = json.decodeFromString(PushPinLockout.serializer(), row.payloadJson)
                    )
                else -> null
            }
    }
}
