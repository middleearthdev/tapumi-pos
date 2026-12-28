package id.tapumi.pos.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Transactions are made here first and pushed later (docs/OFFLINE_SYNC.md); ids are device UUIDv7. */
object SyncStates {
    const val PENDING = "pending"
    const val SYNCED = "synced"
    const val FAILED = "failed"
}

/** One shift per device at a time (docs/PAYMENTS.md → Shift); immutable once closed. */
@Entity(tableName = "shifts", indices = [Index("closedAtMillis")])
data class ShiftEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val deviceId: String,
    val openedByStaffId: String,
    val openedAtMillis: Long,
    val openingCash: Long,
    val businessDate: String,
    val closedByStaffId: String? = null,
    val closedAtMillis: Long? = null,
    val countedCash: Long? = null,
    val expectedCash: Long? = null,
    val difference: Long? = null,
    val closeNote: String = "",
    val syncState: String = SyncStates.PENDING
)

/** draft = cart on screen, open = Open bill, paid and voided are final (docs/ORDERS.md → Siklus pesanan). */
@Entity(tableName = "orders", indices = [Index("shiftId"), Index("status"), Index(value = ["receiptNo"], unique = true)])
data class OrderEntity(
    @PrimaryKey val id: String,
    val shiftId: String,
    val outletId: String,
    val deviceId: String,
    val staffId: String,
    val status: String,
    val orderType: String,
    val customerName: String = "",
    val receiptNo: String? = null,
    val queueNo: Int? = null,
    val businessDate: String? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val closedAtMillis: Long? = null,
    val orderDiscountKind: String? = null,
    val orderDiscountValue: Long = 0,
    val orderDiscountApprovedBy: String? = null,
    val taxRateBp: Int = 0,
    val taxLabel: String = "",
    val taxInclusive: Boolean = false,
    val serviceRateBp: Int = 0,
    val serviceTaxable: Boolean = false,
    val gross: Long = 0,
    val discountTotal: Long = 0,
    val subtotal: Long = 0,
    val service: Long = 0,
    val tax: Long = 0,
    val total: Long = 0,
    val roundingAmount: Long = 0,
    val voidReason: String = "",
    val voidedByStaffId: String? = null,
    val voidApprovedBy: String? = null,
    /** none, preparing, ready, picked_up: the kitchen preset's order list; not money, may change after paid. */
    val prepStatus: String = "none",
    val syncState: String = SyncStates.PENDING,
    /** Name of the owner's preset; empty for a manual discount. */
    @ColumnInfo(defaultValue = "") val orderDiscountName: String = ""
) {
    companion object {
        const val DRAFT = "draft"
        const val OPEN = "open"
        const val PAID = "paid"
        const val VOIDED = "voided"
    }
}

/** Snapshot of what was sold: name, Varian, price and tax flags at the time (CLAUDE.md → Snapshot harga). */
@Entity(tableName = "order_lines", indices = [Index("orderId")])
data class OrderLineEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val position: Int,
    val itemId: String,
    val variantId: String,
    val itemName: String,
    val variantName: String,
    val categoryName: String,
    val unitPrice: Long,
    val qty: Long,
    val note: String = "",
    val taxable: Boolean,
    val serviceApplies: Boolean,
    val discountKind: String? = null,
    val discountValue: Long = 0,
    val discountApprovedBy: String? = null,
    val gross: Long = 0,
    val lineDiscount: Long = 0,
    val orderDiscount: Long = 0,
    val net: Long = 0,
    /** Quantity already printed to the kitchen; taking a line below it is a void item (docs/ORDERS.md). */
    @ColumnInfo(defaultValue = "0") val kitchenQty: Long = 0,
    /** Name of the owner's preset; empty for a manual discount. */
    @ColumnInfo(defaultValue = "") val discountName: String = ""
)

@Entity(tableName = "order_line_modifiers", primaryKeys = ["lineId", "position"])
data class OrderLineModifierEntity(
    val lineId: String,
    val position: Int,
    val orderId: String,
    val groupId: String,
    val modifierId: String,
    val groupName: String,
    val name: String,
    val price: Long
)

/** Recorded tender; non-cash is only recorded, never processed (CLAUDE.md rule 5). */
@Entity(tableName = "payments", indices = [Index("orderId"), Index("shiftId")])
data class PaymentEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val shiftId: String,
    val method: String,
    val amount: Long,
    val tendered: Long,
    val changeAmount: Long,
    val reference: String = "",
    val staffId: String,
    val occurredAtMillis: Long
)

/** Money given back on a paid order, from the drawer of the shift open at that time; the order never changes (CLAUDE.md rule 2). */
@Entity(tableName = "refunds", indices = [Index("orderId"), Index("shiftId")])
data class RefundEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val shiftId: String,
    val outletId: String,
    val deviceId: String,
    val businessDate: String,
    val method: String,
    val amount: Long,
    val reference: String = "",
    val reason: String,
    val staffId: String,
    val approvedByStaffId: String,
    val occurredAtMillis: Long,
    val syncState: String = SyncStates.PENDING
)

/** Items that came back; none for a refund by amount. */
@Entity(tableName = "refund_lines", primaryKeys = ["refundId", "orderLineId"], indices = [Index("orderLineId")])
data class RefundLineEntity(
    val refundId: String,
    val orderLineId: String,
    val qty: Long,
    val amount: Long
)

/** Total already given back per order, for the receipts list. */
data class OrderRefunded(
    val orderId: String,
    val amount: Long
)

/** Cash in/out of the drawer during a shift. */
@Entity(tableName = "cash_movements", indices = [Index("shiftId")])
data class CashMovementEntity(
    @PrimaryKey val id: String,
    val shiftId: String,
    val kind: String,
    val amount: Long,
    val reason: String,
    val staffId: String,
    val approvedByStaffId: String? = null,
    val occurredAtMillis: Long,
    val syncState: String = SyncStates.PENDING
)

/** Correction of a closed shift's counted cash; the shift itself never changes (docs/PAYMENTS.md → Tutup shift). */
@Entity(tableName = "shift_adjustments", indices = [Index("shiftId")])
data class ShiftAdjustmentEntity(
    @PrimaryKey val id: String,
    val shiftId: String,
    val outletId: String,
    val deviceId: String,
    val amount: Long,
    val reason: String,
    val staffId: String,
    val approvedByStaffId: String,
    val occurredAtMillis: Long,
    val syncState: String = SyncStates.PENDING
)

/** A manager or owner PIN approval (CLAUDE.md rule 6). */
@Entity(tableName = "overrides")
data class OverrideEntity(
    @PrimaryKey val id: String,
    val action: String,
    val entityId: String,
    val requestedByStaffId: String,
    val approvedByStaffId: String,
    val reason: String,
    val occurredAtMillis: Long,
    val syncState: String = SyncStates.PENDING
)

/** Last receipt sequence per business date on this device. */
@Entity(tableName = "receipt_counters")
data class ReceiptCounterEntity(
    @PrimaryKey val businessDate: String,
    val lastSeq: Int
)

/** Written in the same Room transaction as the change it describes (docs/OFFLINE_SYNC.md → Database lokal). */
@Entity(tableName = "sync_outbox", indices = [Index("createdAtMillis")])
data class OutboxEntity(
    @PrimaryKey val id: String,
    val entity: String,
    val entityId: String,
    val payloadJson: String,
    val createdAtMillis: Long,
    val attempts: Int = 0,
    val lastError: String = ""
)

/** An outbox row the server refused, with the receipt it belongs to when it is an order. */
data class RejectedOutboxRow(
    val id: String,
    val entity: String,
    val entityId: String,
    val createdAtMillis: Long,
    val lastError: String,
    val receiptNo: String?,
    val total: Long?
)

/** Cash figures of one shift for the close screen and its summary. */
data class ShiftTotals(
    val cashSales: Long,
    val cashIn: Long,
    val cashOut: Long,
    val paidOrders: Int,
    val voidedOrders: Int,
    val cashRefunds: Long,
    val refunds: Int,
    val refundTotal: Long
)

data class MethodTotal(
    val method: String,
    val amount: Long,
    val count: Int
)

@Dao
interface SalesDao {
    @Query("SELECT * FROM shifts WHERE closedAtMillis IS NULL LIMIT 1")
    fun observeOpenShift(): Flow<ShiftEntity?>

    @Query("SELECT * FROM shifts WHERE closedAtMillis IS NULL LIMIT 1")
    suspend fun openShift(): ShiftEntity?

    @Query("SELECT * FROM shifts WHERE id = :id")
    suspend fun shift(id: String): ShiftEntity?

    @Query("SELECT * FROM shifts WHERE closedAtMillis IS NOT NULL ORDER BY closedAtMillis DESC LIMIT :limit")
    fun observeClosedShifts(limit: Int): Flow<List<ShiftEntity>>

    @Insert
    suspend fun insertShiftAdjustment(row: ShiftAdjustmentEntity)

    @Query("SELECT * FROM shift_adjustments ORDER BY occurredAtMillis, id")
    fun observeShiftAdjustments(): Flow<List<ShiftAdjustmentEntity>>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM shift_adjustments WHERE shiftId = :shiftId")
    suspend fun adjusted(shiftId: String): Long

    @Insert
    suspend fun insertShift(shift: ShiftEntity)

    @Update
    suspend fun updateShift(shift: ShiftEntity)

    @Query("SELECT * FROM orders WHERE id = :id")
    suspend fun order(id: String): OrderEntity?

    @Query("SELECT * FROM orders WHERE id = :id")
    fun observeOrder(id: String): Flow<OrderEntity?>

    @Query("SELECT * FROM orders WHERE status = 'draft' AND shiftId = :shiftId ORDER BY createdAtMillis DESC LIMIT 1")
    suspend fun draft(shiftId: String): OrderEntity?

    @Query("SELECT * FROM orders WHERE status = 'open' ORDER BY createdAtMillis")
    fun observeOpenBills(): Flow<List<OrderEntity>>

    @Query("SELECT * FROM orders WHERE status = 'open'")
    suspend fun openBills(): List<OrderEntity>

    @Query(
        """
        SELECT l.* FROM order_lines l JOIN orders o ON o.id = l.orderId
        WHERE o.status = 'open' ORDER BY l.orderId, l.position
        """
    )
    fun observeOpenBillLines(): Flow<List<OrderLineEntity>>

    @Query(
        """
        SELECT * FROM orders WHERE status = 'paid' AND prepStatus IN ('preparing', 'ready')
        ORDER BY closedAtMillis
        """
    )
    fun observeKitchenQueue(): Flow<List<OrderEntity>>

    @Query(
        """
        SELECT l.* FROM order_lines l JOIN orders o ON o.id = l.orderId
        WHERE o.status = 'paid' AND o.prepStatus IN ('preparing', 'ready') ORDER BY l.orderId, l.position
        """
    )
    fun observeKitchenQueueLines(): Flow<List<OrderLineEntity>>

    @Query(
        """
        SELECT m.* FROM order_line_modifiers m JOIN orders o ON o.id = m.orderId
        WHERE o.status = 'paid' AND o.prepStatus IN ('preparing', 'ready') ORDER BY m.lineId, m.position
        """
    )
    fun observeKitchenQueueModifiers(): Flow<List<OrderLineModifierEntity>>

    @Query("SELECT * FROM orders WHERE shiftId = :shiftId AND status IN ('paid', 'voided') ORDER BY closedAtMillis DESC")
    fun observeClosedOrders(shiftId: String): Flow<List<OrderEntity>>

    /** Every closed order still on the device, found by receipt number or name; instr has no wildcards to escape. */
    @Query(
        """
        SELECT * FROM orders WHERE status IN ('paid', 'voided')
          AND (:query = '' OR instr(lower(COALESCE(receiptNo, '')), lower(:query)) > 0 OR instr(lower(customerName), lower(:query)) > 0)
        ORDER BY closedAtMillis DESC LIMIT :limit
        """
    )
    fun observeHistory(
        query: String,
        limit: Int
    ): Flow<List<OrderEntity>>

    @Insert
    suspend fun insertRefund(refund: RefundEntity)

    @Insert
    suspend fun insertRefundLines(lines: List<RefundLineEntity>)

    @Query("SELECT * FROM refunds WHERE id = :id")
    suspend fun refund(id: String): RefundEntity?

    @Query("SELECT * FROM refunds WHERE orderId = :orderId ORDER BY occurredAtMillis")
    suspend fun refundsOf(orderId: String): List<RefundEntity>

    @Query("SELECT * FROM refund_lines WHERE refundId = :refundId")
    suspend fun refundLines(refundId: String): List<RefundLineEntity>

    @Query("SELECT l.* FROM refund_lines l JOIN refunds r ON r.id = l.refundId WHERE r.orderId = :orderId")
    suspend fun refundLinesOfOrder(orderId: String): List<RefundLineEntity>

    @Query("SELECT orderId, SUM(amount) AS amount FROM refunds GROUP BY orderId")
    fun observeRefunded(): Flow<List<OrderRefunded>>

    @Insert
    suspend fun insertOrder(order: OrderEntity)

    @Update
    suspend fun updateOrder(order: OrderEntity)

    @Query("DELETE FROM orders WHERE id = :id AND status = 'draft'")
    suspend fun deleteDraft(id: String)

    @Query("UPDATE orders SET prepStatus = :status, updatedAtMillis = :now WHERE id = :id")
    suspend fun setPrepStatus(
        id: String,
        status: String,
        now: Long
    )

    @Query("SELECT * FROM order_lines WHERE orderId = :orderId ORDER BY position")
    suspend fun lines(orderId: String): List<OrderLineEntity>

    @Query("SELECT * FROM order_lines WHERE orderId = :orderId ORDER BY position")
    fun observeLines(orderId: String): Flow<List<OrderLineEntity>>

    @Upsert
    suspend fun upsertLines(lines: List<OrderLineEntity>)

    @Query("DELETE FROM order_lines WHERE id = :id")
    suspend fun deleteLine(id: String)

    @Query("DELETE FROM order_lines WHERE orderId = :orderId")
    suspend fun deleteLinesOf(orderId: String)

    @Query("SELECT * FROM order_line_modifiers WHERE orderId = :orderId ORDER BY lineId, position")
    suspend fun modifiers(orderId: String): List<OrderLineModifierEntity>

    @Query("SELECT * FROM order_line_modifiers WHERE orderId = :orderId ORDER BY lineId, position")
    fun observeModifiers(orderId: String): Flow<List<OrderLineModifierEntity>>

    @Insert
    suspend fun insertModifiers(rows: List<OrderLineModifierEntity>)

    @Query("DELETE FROM order_line_modifiers WHERE lineId = :lineId")
    suspend fun deleteModifiersOf(lineId: String)

    @Query("DELETE FROM order_line_modifiers WHERE orderId = :orderId")
    suspend fun deleteModifiersOfOrder(orderId: String)

    @Query("SELECT * FROM payments WHERE orderId = :orderId ORDER BY occurredAtMillis")
    suspend fun payments(orderId: String): List<PaymentEntity>

    @Query("SELECT * FROM payments WHERE orderId = :orderId ORDER BY occurredAtMillis")
    fun observePayments(orderId: String): Flow<List<PaymentEntity>>

    @Insert
    suspend fun insertPayment(payment: PaymentEntity)

    @Query("SELECT * FROM orders WHERE receiptNo = :receiptNo")
    suspend fun orderByReceipt(receiptNo: String): OrderEntity?

    @Insert
    suspend fun insertCashMovement(row: CashMovementEntity)

    @Query("SELECT * FROM cash_movements WHERE shiftId = :shiftId ORDER BY occurredAtMillis")
    fun observeCashMovements(shiftId: String): Flow<List<CashMovementEntity>>

    @Insert
    suspend fun insertOverride(row: OverrideEntity)

    @Query("SELECT * FROM overrides ORDER BY occurredAtMillis")
    suspend fun overrides(): List<OverrideEntity>

    @Query(
        """
        SELECT
          COALESCE((SELECT SUM(p.amount) FROM payments p JOIN orders o ON o.id = p.orderId
                    WHERE p.shiftId = :shiftId AND p.method = 'cash' AND o.status = 'paid'), 0) AS cashSales,
          COALESCE((SELECT SUM(amount) FROM cash_movements WHERE shiftId = :shiftId AND kind = 'in'), 0) AS cashIn,
          COALESCE((SELECT SUM(amount) FROM cash_movements WHERE shiftId = :shiftId AND kind = 'out'), 0) AS cashOut,
          (SELECT COUNT(*) FROM orders WHERE shiftId = :shiftId AND status = 'paid') AS paidOrders,
          (SELECT COUNT(*) FROM orders WHERE shiftId = :shiftId AND status = 'voided') AS voidedOrders,
          COALESCE((SELECT SUM(amount) FROM refunds WHERE shiftId = :shiftId AND method = 'cash'), 0) AS cashRefunds,
          (SELECT COUNT(*) FROM refunds WHERE shiftId = :shiftId) AS refunds,
          COALESCE((SELECT SUM(amount) FROM refunds WHERE shiftId = :shiftId), 0) AS refundTotal
        """
    )
    suspend fun shiftTotals(shiftId: String): ShiftTotals

    @Query(
        """
        SELECT p.method AS method, SUM(p.amount) AS amount, COUNT(*) AS count
        FROM payments p JOIN orders o ON o.id = p.orderId
        WHERE p.shiftId = :shiftId AND o.status = 'paid'
        GROUP BY p.method ORDER BY p.method
        """
    )
    suspend fun methodTotals(shiftId: String): List<MethodTotal>

    @Query("SELECT lastSeq FROM receipt_counters WHERE businessDate = :businessDate")
    suspend fun lastSeq(businessDate: String): Int?

    @Upsert
    suspend fun upsertCounter(row: ReceiptCounterEntity)

    @Insert
    suspend fun insertOutbox(row: OutboxEntity)

    @Query("SELECT COUNT(*) FROM sync_outbox")
    fun observeOutboxCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_outbox")
    suspend fun outboxCount(): Int
}

/** Outbox reads and acks for the push; rows with lastError were rejected by the server and wait for support. */
@Dao
interface OutboxDao {
    @Query("SELECT * FROM sync_outbox WHERE lastError = '' ORDER BY createdAtMillis, id LIMIT :limit")
    suspend fun pending(limit: Int): List<OutboxEntity>

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE lastError = ''")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE lastError != ''")
    fun observeFailedCount(): Flow<Int>

    @Query(
        """
        SELECT s.id, s.entity, s.entityId, s.createdAtMillis, s.lastError, o.receiptNo, o.total + o.roundingAmount AS total
        FROM sync_outbox s LEFT JOIN orders o ON s.entity = 'order' AND o.id = s.entityId
        WHERE s.lastError != '' ORDER BY s.createdAtMillis, s.id
        """
    )
    fun observeRejected(): Flow<List<RejectedOutboxRow>>

    /** Everything the server does not have yet, for the support export. */
    @Query("SELECT * FROM sync_outbox ORDER BY createdAtMillis, id")
    suspend fun all(): List<OutboxEntity>

    @Query("SELECT * FROM sync_outbox WHERE lastError != ''")
    suspend fun rejected(): List<OutboxEntity>

    @Query("UPDATE sync_outbox SET lastError = '' WHERE lastError != ''")
    suspend fun clearRejections()

    @Query("DELETE FROM sync_outbox WHERE id IN (:ids)")
    suspend fun delete(ids: List<String>)

    @Query("UPDATE sync_outbox SET lastError = :code, attempts = attempts + 1 WHERE id = :id")
    suspend fun markRejected(
        id: String,
        code: String
    )

    @Query("UPDATE sync_outbox SET attempts = attempts + 1 WHERE id IN (:ids)")
    suspend fun countAttempt(ids: List<String>)

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE entityId = :entityId AND lastError = ''")
    suspend fun pendingFor(entityId: String): Int

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE entityId = :entityId AND lastError != ''")
    suspend fun failedFor(entityId: String): Int

    @Query("UPDATE orders SET syncState = :state WHERE id = :id")
    suspend fun setOrderState(
        id: String,
        state: String
    )

    @Query("UPDATE shifts SET syncState = :state WHERE id = :id")
    suspend fun setShiftState(
        id: String,
        state: String
    )

    @Query("UPDATE cash_movements SET syncState = :state WHERE id = :id")
    suspend fun setCashMovementState(
        id: String,
        state: String
    )

    @Query("UPDATE overrides SET syncState = :state WHERE id = :id")
    suspend fun setOverrideState(
        id: String,
        state: String
    )

    @Query("UPDATE shift_adjustments SET syncState = :state WHERE id = :id")
    suspend fun setShiftAdjustmentState(
        id: String,
        state: String
    )

    @Query("UPDATE refunds SET syncState = :state WHERE id = :id")
    suspend fun setRefundState(
        id: String,
        state: String
    )
}
