package id.tapumi.pos.db

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

/** SQLite triggers that keep paid orders, their lines, payments and closed shifts immutable (CLAUDE.md rule 2). */
object SalesGuards {
    private const val FINAL = "('paid', 'voided')"

    /** Installed by schema v3; later tables bring their own list so an old migration never names a missing table. */
    val SQL =
        listOf(
            """
            CREATE TRIGGER IF NOT EXISTS orders_final_immutable BEFORE UPDATE ON orders
            WHEN OLD.status IN $FINAL AND (
              NEW.status IS NOT OLD.status OR NEW.total IS NOT OLD.total OR NEW.subtotal IS NOT OLD.subtotal
              OR NEW.tax IS NOT OLD.tax OR NEW.service IS NOT OLD.service OR NEW.gross IS NOT OLD.gross
              OR NEW.discountTotal IS NOT OLD.discountTotal OR NEW.roundingAmount IS NOT OLD.roundingAmount
              OR NEW.receiptNo IS NOT OLD.receiptNo OR NEW.businessDate IS NOT OLD.businessDate
              OR NEW.closedAtMillis IS NOT OLD.closedAtMillis OR NEW.shiftId IS NOT OLD.shiftId
              OR NEW.staffId IS NOT OLD.staffId OR NEW.customerName IS NOT OLD.customerName
              OR NEW.orderType IS NOT OLD.orderType OR NEW.voidReason IS NOT OLD.voidReason)
            BEGIN SELECT RAISE(ABORT, 'order is final'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS orders_final_no_delete BEFORE DELETE ON orders
            WHEN OLD.status IN $FINAL
            BEGIN SELECT RAISE(ABORT, 'order is final'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS order_lines_final_insert BEFORE INSERT ON order_lines
            WHEN (SELECT status FROM orders WHERE id = NEW.orderId) IN $FINAL
            BEGIN SELECT RAISE(ABORT, 'order is final'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS order_lines_final_update BEFORE UPDATE ON order_lines
            WHEN (SELECT status FROM orders WHERE id = OLD.orderId) IN $FINAL
            BEGIN SELECT RAISE(ABORT, 'order is final'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS order_lines_final_delete BEFORE DELETE ON order_lines
            WHEN (SELECT status FROM orders WHERE id = OLD.orderId) IN $FINAL
            BEGIN SELECT RAISE(ABORT, 'order is final'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS order_line_modifiers_final_delete BEFORE DELETE ON order_line_modifiers
            WHEN (SELECT status FROM orders WHERE id = OLD.orderId) IN $FINAL
            BEGIN SELECT RAISE(ABORT, 'order is final'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS payments_no_update BEFORE UPDATE ON payments
            BEGIN SELECT RAISE(ABORT, 'payments are append-only'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS payments_no_delete BEFORE DELETE ON payments
            BEGIN SELECT RAISE(ABORT, 'payments are append-only'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS cash_movements_no_change BEFORE UPDATE ON cash_movements
            WHEN NEW.amount IS NOT OLD.amount OR NEW.kind IS NOT OLD.kind OR NEW.shiftId IS NOT OLD.shiftId
            BEGIN SELECT RAISE(ABORT, 'cash movements are append-only'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS cash_movements_no_delete BEFORE DELETE ON cash_movements
            BEGIN SELECT RAISE(ABORT, 'cash movements are append-only'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS shifts_closed_immutable BEFORE UPDATE ON shifts
            WHEN OLD.closedAtMillis IS NOT NULL AND (
              NEW.closedAtMillis IS NOT OLD.closedAtMillis OR NEW.countedCash IS NOT OLD.countedCash
              OR NEW.expectedCash IS NOT OLD.expectedCash OR NEW.difference IS NOT OLD.difference
              OR NEW.openingCash IS NOT OLD.openingCash OR NEW.closeNote IS NOT OLD.closeNote)
            BEGIN SELECT RAISE(ABORT, 'shift is closed'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS shifts_no_delete BEFORE DELETE ON shifts
            BEGIN SELECT RAISE(ABORT, 'shifts are kept'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS one_open_shift BEFORE INSERT ON shifts
            WHEN NEW.closedAtMillis IS NULL AND EXISTS (SELECT 1 FROM shifts WHERE closedAtMillis IS NULL)
            BEGIN SELECT RAISE(ABORT, 'a shift is already open'); END
            """
        ).map { it.trimIndent() }

    /** Refunds are append-only since schema v5; only the sync state may move. */
    val REFUND_SQL =
        listOf(
            """
            CREATE TRIGGER IF NOT EXISTS refunds_no_change BEFORE UPDATE ON refunds
            WHEN NEW.amount IS NOT OLD.amount OR NEW.orderId IS NOT OLD.orderId OR NEW.shiftId IS NOT OLD.shiftId
              OR NEW.method IS NOT OLD.method OR NEW.reason IS NOT OLD.reason OR NEW.businessDate IS NOT OLD.businessDate
              OR NEW.staffId IS NOT OLD.staffId OR NEW.approvedByStaffId IS NOT OLD.approvedByStaffId
              OR NEW.occurredAtMillis IS NOT OLD.occurredAtMillis
            BEGIN SELECT RAISE(ABORT, 'refunds are append-only'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS refunds_no_delete BEFORE DELETE ON refunds
            BEGIN SELECT RAISE(ABORT, 'refunds are append-only'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS refunds_paid_only BEFORE INSERT ON refunds
            WHEN (SELECT status FROM orders WHERE id = NEW.orderId) IS NOT 'paid'
            BEGIN SELECT RAISE(ABORT, 'only a paid order can be refunded'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS refund_lines_no_change BEFORE UPDATE ON refund_lines
            BEGIN SELECT RAISE(ABORT, 'refunds are append-only'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS refund_lines_no_delete BEFORE DELETE ON refund_lines
            BEGIN SELECT RAISE(ABORT, 'refunds are append-only'); END
            """
        ).map { it.trimIndent() }

    /** Shift corrections are append-only since schema v6 and only for a closed shift. */
    val ADJUSTMENT_SQL =
        listOf(
            """
            CREATE TRIGGER IF NOT EXISTS shift_adjustments_no_change BEFORE UPDATE ON shift_adjustments
            WHEN NEW.amount IS NOT OLD.amount OR NEW.shiftId IS NOT OLD.shiftId OR NEW.reason IS NOT OLD.reason
              OR NEW.staffId IS NOT OLD.staffId OR NEW.approvedByStaffId IS NOT OLD.approvedByStaffId
              OR NEW.occurredAtMillis IS NOT OLD.occurredAtMillis
            BEGIN SELECT RAISE(ABORT, 'shift adjustments are append-only'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS shift_adjustments_no_delete BEFORE DELETE ON shift_adjustments
            BEGIN SELECT RAISE(ABORT, 'shift adjustments are append-only'); END
            """,
            """
            CREATE TRIGGER IF NOT EXISTS shift_adjustments_closed_only BEFORE INSERT ON shift_adjustments
            WHEN (SELECT closedAtMillis FROM shifts WHERE id = NEW.shiftId) IS NULL
            BEGIN SELECT RAISE(ABORT, 'only a closed shift can be corrected'); END
            """
        ).map { it.trimIndent() }

    fun install(db: SupportSQLiteDatabase) = SQL.forEach(db::execSQL)

    fun installRefunds(db: SupportSQLiteDatabase) = REFUND_SQL.forEach(db::execSQL)

    fun installAdjustments(db: SupportSQLiteDatabase) = ADJUSTMENT_SQL.forEach(db::execSQL)

    val callback =
        object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                install(db)
                installRefunds(db)
                installAdjustments(db)
            }
        }
}
