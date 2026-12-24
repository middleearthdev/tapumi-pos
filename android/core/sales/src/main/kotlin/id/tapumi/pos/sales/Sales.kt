package id.tapumi.pos.sales

import androidx.room.withTransaction
import id.tapumi.pos.auth.Clock
import id.tapumi.pos.db.CashMovementEntity
import id.tapumi.pos.db.DiscountPresetEntity
import id.tapumi.pos.db.MethodTotal
import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.db.OrderLineEntity
import id.tapumi.pos.db.OrderLineModifierEntity
import id.tapumi.pos.db.OutboxEntity
import id.tapumi.pos.db.OutletSettingsEntity
import id.tapumi.pos.db.OverrideEntity
import id.tapumi.pos.db.PaymentEntity
import id.tapumi.pos.db.PosDatabase
import id.tapumi.pos.db.ReceiptCounterEntity
import id.tapumi.pos.db.RefundEntity
import id.tapumi.pos.db.RefundLineEntity
import id.tapumi.pos.db.ShiftAdjustmentEntity
import id.tapumi.pos.db.ShiftEntity
import id.tapumi.pos.money.BusinessDay
import id.tapumi.pos.money.Discount
import id.tapumi.pos.money.DiscountKind
import id.tapumi.pos.money.PriceLine
import id.tapumi.pos.money.PriceSettings
import id.tapumi.pos.money.Pricing
import id.tapumi.pos.money.RefundBase
import id.tapumi.pos.money.Refunds
import id.tapumi.pos.order.CashDrawer
import id.tapumi.pos.order.ModifierGroup
import id.tapumi.pos.order.Modifiers
import id.tapumi.pos.order.PaymentMethod
import id.tapumi.pos.order.RegisterPolicy
import id.tapumi.pos.order.Tender
import id.tapumi.pos.order.Uuid7
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** A chosen Tambahan with its group, copied into the order line. */
data class ChosenModifier(
    val groupId: String,
    val groupName: String,
    val modifierId: String,
    val name: String,
    val price: Long
)

/** What the register adds to the cart; names and prices are snapshots (CLAUDE.md → Snapshot harga). */
data class CartItem(
    val itemId: String,
    val variantId: String,
    val itemName: String,
    val variantName: String,
    val categoryName: String,
    val variantPrice: Long,
    val taxable: Boolean,
    val serviceApplies: Boolean,
    val modifiers: List<ChosenModifier> = emptyList(),
    val qty: Long = 1,
    val note: String = ""
)

/** Everything the register needs to show one item's Varian and Tambahan. */
data class ItemDetail(
    val itemId: String,
    val name: String,
    val categoryName: String,
    val taxable: Boolean,
    val serviceApplies: Boolean,
    val available: Boolean,
    val variants: List<VariantOption>,
    val groups: List<ModifierGroup>
)

data class VariantOption(
    val id: String,
    val name: String,
    val price: Long
)

data class ShiftSummary(
    val shift: ShiftEntity,
    val cashSales: Long,
    val cashIn: Long,
    val cashOut: Long,
    val expectedCash: Long,
    val methods: List<MethodTotal>,
    val paidOrders: Int,
    val voidedOrders: Int,
    val openBills: Int,
    val cashRefunds: Long = 0,
    val refunds: Int = 0,
    val refundTotal: Long = 0
)

/** A closed shift with the corrections made after it; the shift keeps the figures of the moment it closed. */
data class ClosedShift(
    val shift: ShiftEntity,
    val adjustments: List<ShiftAdjustmentEntity>
) {
    val counted: Long get() = (shift.countedCash ?: 0) + adjustments.sumOf { it.amount }
    val difference: Long get() = (shift.difference ?: 0) + adjustments.sumOf { it.amount }
}

/** One sold line and how much of it can still come back. */
data class RefundableLine(
    val line: OrderLineEntity,
    val refundedQty: Long,
    /** The line's part of what the customer paid, service and tax included. */
    val share: Long
) {
    val leftQty: Long get() = line.qty - refundedQty

    fun amountFor(qty: Long): Long = Refunds.amount(share, line.qty, refundedQty, qty)
}

/** What a paid order can still give back (docs/ORDERS.md → Refund). */
data class Refundable(
    val order: OrderEntity,
    val paid: Long,
    val refunded: Long,
    val lines: List<RefundableLine>
) {
    val left: Long get() = paid - refunded

    /** Amount for the chosen quantities per line id; an earlier refund by amount can leave less than the items' worth. */
    fun amountFor(qtys: Map<String, Long>): Long = lines.sumOf { it.amountFor(qtys[it.line.id] ?: 0) }.coerceAtMost(left)
}

/** Items with their quantities, or a plain amount. */
sealed interface RefundWhat {
    data class Items(
        val qtys: Map<String, Long>
    ) : RefundWhat

    data class Amount(
        val amount: Long
    ) : RefundWhat
}

/** Register transactions on the device: every write and its outbox row share one Room transaction. */
class Sales(
    private val db: PosDatabase,
    private val clock: Clock,
    private val ids: Uuid7 = Uuid7(clock::nowMillis)
) {
    private val dao = db.sales()

    sealed interface Result<out T> {
        data class Ok<T>(
            val value: T
        ) : Result<T>

        data class Refused(
            val reason: Reason
        ) : Result<Nothing>
    }

    enum class Reason {
        NotPaired,
        NoOpenShift,
        ShiftAlreadyOpen,
        OrderFinal,
        OrderNotFound,
        EmptyOrder,
        NameRequired,
        ReasonRequired,
        NoteRequired,
        NotManager,
        InvalidAmount,
        NotEnough,
        NothingDue,
        MethodDisabled,
        ModifiersInvalid,
        PartlyPaid,
        SentToKitchen,
        NotPaid,
        MoreThanRefundable,
        PresetGone,
        SplitNothing,
        SplitEverything,
        ShiftNotClosed,
        NothingToCorrect
    }

    /** One kitchen ticket's content; a snapshot, so a removed line still prints on its BATAL ticket. */
    data class KitchenSend(
        val orderId: String,
        val kind: Kind,
        val lines: List<KitchenLine>,
        /** Where the items were, on a Moved ticket: old queue number and name. */
        val from: String = ""
    ) {
        enum class Kind { New, Add, Void, Moved }
    }

    data class KitchenLine(
        val qty: Long,
        val name: String,
        val variant: String,
        val modifiers: List<String>,
        val note: String
    )

    private fun <T> ok(v: T) = Result.Ok(v)

    private fun refused(r: Reason) = Result.Refused(r)

    fun observeOpenShift(): Flow<ShiftEntity?> = dao.observeOpenShift()

    fun observeOpenBills(): Flow<List<OrderEntity>> = dao.observeOpenBills()

    fun observeOpenBillLines(): Flow<List<OrderLineEntity>> = dao.observeOpenBillLines()

    fun observeKitchenQueue(): Flow<List<OrderEntity>> = dao.observeKitchenQueue()

    fun observeKitchenQueueLines(): Flow<List<OrderLineEntity>> = dao.observeKitchenQueueLines()

    fun observeKitchenQueueModifiers(): Flow<List<OrderLineModifierEntity>> = dao.observeKitchenQueueModifiers()

    /** Wall clock for screens that show elapsed time, e.g. how long an Open bill has waited. */
    fun nowMillis(): Long = clock.nowMillis()

    fun observeClosedOrders(shiftId: String): Flow<List<OrderEntity>> = dao.observeClosedOrders(shiftId)

    /** Closed orders of every shift on this device, newest first, by receipt number or name. */
    fun observeHistory(query: String): Flow<List<OrderEntity>> = dao.observeHistory(query.trim(), HISTORY_LIMIT)

    fun observeDiscountPresets(): Flow<List<DiscountPresetEntity>> = db.catalog().observeDiscountPresets()

    /** Closed shifts of this device, newest first, for corrections. */
    fun observeClosedShifts(): Flow<List<ClosedShift>> =
        combine(dao.observeClosedShifts(CLOSED_SHIFT_LIMIT), dao.observeShiftAdjustments()) { shifts, rows ->
            val byShift = rows.groupBy { it.shiftId }
            shifts.map { ClosedShift(it, byShift[it.id].orEmpty()) }
        }

    fun observeRefunded(): Flow<Map<String, Long>> = dao.observeRefunded().map { rows -> rows.associate { it.orderId to it.amount } }

    fun observeOrder(id: String): Flow<OrderEntity?> = dao.observeOrder(id)

    fun observeLines(orderId: String): Flow<List<OrderLineEntity>> = dao.observeLines(orderId)

    fun observeModifiers(orderId: String): Flow<List<OrderLineModifierEntity>> = dao.observeModifiers(orderId)

    fun observePayments(orderId: String): Flow<List<PaymentEntity>> = dao.observePayments(orderId)

    fun observeUnsynced(): Flow<Int> = dao.observeOutboxCount()

    suspend fun settings(): OutletSettingsEntity? = db.outletSettings().get()

    suspend fun itemDetail(itemId: String): ItemDetail? {
        val c = db.catalog()
        val item = c.item(itemId) ?: return null
        val groups = c.groupsOf(itemId)
        val mods = if (groups.isEmpty()) emptyList() else c.modifiersIn(groups.map { it.id })
        return ItemDetail(
            itemId = item.id,
            name = item.name,
            categoryName = item.categoryId?.let { c.category(it)?.name }.orEmpty(),
            taxable = item.taxable,
            serviceApplies = item.serviceApplies,
            available = item.available,
            variants = c.variantsOf(itemId).map { VariantOption(it.id, it.name, it.price) },
            groups =
            groups.map { g ->
                ModifierGroup(
                    g.id,
                    g.name,
                    g.minSelect,
                    g.maxSelect,
                    mods.filter {
                        it.groupId == g.id
                    }.map { id.tapumi.pos.order.ModifierOption(it.id, it.name, it.price, it.available) }
                )
            }
        )
    }

    private fun outbox(
        entity: String,
        entityId: String,
        payload: String
    ) = OutboxEntity(ids.next(), entity, entityId, payload, clock.nowMillis())

    private suspend fun businessDate(
        s: OutletSettingsEntity,
        now: Long
    ) = BusinessDay.date(now, s.timezone, s.businessDayStartsAt)

    // ---- Shift ----

    /** Opens the device's shift; open bills and the cart from the last shift move into it (docs/PAYMENTS.md). */
    suspend fun openShift(
        staffId: String,
        openingCash: Long
    ): Result<ShiftEntity> {
        if (openingCash < 0) return refused(Reason.InvalidAmount)
        val device = db.device().get() ?: return refused(Reason.NotPaired)
        val settings = settings() ?: return refused(Reason.NotPaired)
        return db.withTransaction {
            if (dao.openShift() != null) return@withTransaction refused(Reason.ShiftAlreadyOpen)
            val now = clock.nowMillis()
            val shift =
                ShiftEntity(
                    id = ids.next(),
                    outletId = settings.outletId,
                    deviceId = device.deviceId,
                    openedByStaffId = staffId,
                    openedAtMillis = now,
                    openingCash = openingCash,
                    businessDate = businessDate(settings, now).toString()
                )
            dao.insertShift(shift)
            db.openHelper.writableDatabase.execSQL(
                "UPDATE orders SET shiftId = ?, updatedAtMillis = ? WHERE status IN ('draft', 'open')",
                arrayOf<Any>(shift.id, now)
            )
            dao.insertOutbox(outbox(Outbox.SHIFT, shift.id, Outbox.shift(shift)))
            ok(shift)
        }
    }

    /** Cash in or out with a reason; cash out above the outlet limit needs a manager (docs/PAYMENTS.md). */
    suspend fun cashMovement(
        kind: String,
        amount: Long,
        reason: String,
        staffId: String,
        approvedBy: String? = null
    ): Result<CashMovementEntity> {
        if (kind != "in" && kind != "out") return refused(Reason.InvalidAmount)
        if (amount <= 0) return refused(Reason.InvalidAmount)
        if (reason.isBlank()) return refused(Reason.ReasonRequired)
        val settings = settings() ?: return refused(Reason.NotPaired)
        if (kind == "out" && policy(settings).cashOutNeedsManager(amount) && approvedBy == null) return refused(Reason.NotManager)
        return db.withTransaction {
            val shift = dao.openShift() ?: return@withTransaction refused(Reason.NoOpenShift)
            val now = clock.nowMillis()
            val row = CashMovementEntity(ids.next(), shift.id, kind, amount, reason.trim(), staffId, approvedBy, now)
            dao.insertCashMovement(row)
            dao.insertOutbox(outbox(Outbox.CASH_MOVEMENT, row.id, Outbox.cash(row)))
            if (approvedBy != null) recordOverride("cash_out", row.id, staffId, approvedBy, reason)
            ok(row)
        }
    }

    /** No sale: opens the drawer without a transaction, always with a manager or owner PIN (CLAUDE.md rule 6). */
    suspend fun noSale(
        reason: String,
        staffId: String,
        approvedBy: String?
    ): Result<CashMovementEntity> {
        if (approvedBy == null) return refused(Reason.NotManager)
        if (reason.isBlank()) return refused(Reason.ReasonRequired)
        return db.withTransaction {
            val shift = dao.openShift() ?: return@withTransaction refused(Reason.NoOpenShift)
            val row = CashMovementEntity(ids.next(), shift.id, "no_sale", 0, reason.trim(), staffId, approvedBy, clock.nowMillis())
            dao.insertCashMovement(row)
            dao.insertOutbox(outbox(Outbox.CASH_MOVEMENT, row.id, Outbox.cash(row)))
            recordOverride("no_sale", row.id, staffId, approvedBy, reason)
            ok(row)
        }
    }

    suspend fun shiftSummary(shiftId: String): ShiftSummary? {
        val shift = dao.shift(shiftId) ?: return null
        val t = dao.shiftTotals(shiftId)
        val expected = CashDrawer.expected(CashDrawer.Movements(shift.openingCash, t.cashSales, t.cashRefunds, t.cashIn, t.cashOut))
        return ShiftSummary(
            shift,
            t.cashSales,
            t.cashIn,
            t.cashOut,
            expected,
            dao.methodTotals(shiftId),
            t.paidOrders,
            t.voidedOrders,
            dao.openBills().size,
            t.cashRefunds,
            t.refunds,
            t.refundTotal
        )
    }

    /** Closes with the counted cash; any difference needs a note; a closed shift never changes. */
    suspend fun closeShift(
        staffId: String,
        countedCash: Long,
        note: String
    ): Result<ShiftSummary> {
        if (countedCash < 0) return refused(Reason.InvalidAmount)
        return db.withTransaction {
            val shift = dao.openShift() ?: return@withTransaction refused(Reason.NoOpenShift)
            val before = shiftSummary(shift.id)!!
            val diff = CashDrawer.difference(countedCash, before.expectedCash)
            if (diff != 0L && note.isBlank()) return@withTransaction refused(Reason.NoteRequired)
            val closed =
                shift.copy(
                    closedByStaffId = staffId,
                    closedAtMillis = clock.nowMillis(),
                    countedCash = countedCash,
                    expectedCash = before.expectedCash,
                    difference = diff,
                    closeNote = note.trim()
                )
            dao.updateShift(closed)
            dao.insertOutbox(outbox(Outbox.SHIFT, closed.id, Outbox.shift(closed)))
            ok(before.copy(shift = closed))
        }
    }

    /**
     * Corrects the counted cash of a closed shift as a new event: reason and manager approval always
     * (docs/PAYMENTS.md → Tutup shift). The shift row and its difference stay as they were.
     */
    suspend fun adjustShift(
        shiftId: String,
        countedCash: Long,
        reason: String,
        staffId: String,
        approvedBy: String?
    ): Result<ShiftAdjustmentEntity> {
        if (countedCash < 0) return refused(Reason.InvalidAmount)
        if (reason.isBlank()) return refused(Reason.ReasonRequired)
        return db.withTransaction {
            val shift = dao.shift(shiftId)
            val counted = shift?.countedCash
            if (shift?.closedAtMillis == null || counted == null) return@withTransaction refused(Reason.ShiftNotClosed)
            val amount = countedCash - counted - dao.adjusted(shiftId)
            if (amount == 0L) return@withTransaction refused(Reason.NothingToCorrect)
            if (approvedBy == null) return@withTransaction refused(Reason.NotManager)
            val row =
                ShiftAdjustmentEntity(
                    id = ids.next(),
                    shiftId = shiftId,
                    outletId = shift.outletId,
                    deviceId = shift.deviceId,
                    amount = amount,
                    reason = reason.trim(),
                    staffId = staffId,
                    approvedByStaffId = approvedBy,
                    occurredAtMillis = clock.nowMillis()
                )
            dao.insertShiftAdjustment(row)
            dao.insertOutbox(outbox(Outbox.SHIFT_ADJUSTMENT, row.id, Outbox.adjustment(row)))
            recordOverride("shift_adjustment", row.id, staffId, approvedBy, reason)
            ok(row)
        }
    }

    // ---- Cart and Open bill ----

    fun policy(s: OutletSettingsEntity) =
        RegisterPolicy(
            counterPreset = s.counterPreset,
            orderTypes = s.orderTypes.split(',').filter { it.isNotBlank() },
            orderName = s.orderName,
            paymentMethods = s.paymentMethods.split(',').mapNotNull { PaymentMethod.of(it) },
            manualDiscountLimitBp = s.manualDiscountLimitBp.toLong(),
            cashOutLimit = s.cashOutLimit,
            blindClose = s.blindClose
        )

    /** The cart of the open shift, made when the first item is added. */
    suspend fun currentDraft(): OrderEntity? = dao.openShift()?.let { dao.draft(it.id) }

    suspend fun addItem(
        orderId: String?,
        staffId: String,
        item: CartItem,
        groups: List<ModifierGroup>
    ): Result<OrderEntity> {
        if (item.qty < 1) return refused(Reason.InvalidAmount)
        val chosen = item.modifiers.groupBy { it.groupId }.mapValues { (_, v) -> v.map { it.modifierId }.toSet() }
        if (Modifiers.validate(groups, chosen).isNotEmpty()) return refused(Reason.ModifiersInvalid)
        val settings = settings() ?: return refused(Reason.NotPaired)
        val device = db.device().get() ?: return refused(Reason.NotPaired)
        return db.withTransaction {
            val shift = dao.openShift() ?: return@withTransaction refused(Reason.NoOpenShift)
            val now = clock.nowMillis()
            val order =
                orderId?.let { dao.order(it) }
                    ?: OrderEntity(
                        id = ids.next(),
                        shiftId = shift.id,
                        outletId = settings.outletId,
                        deviceId = device.deviceId,
                        staffId = staffId,
                        status = OrderEntity.DRAFT,
                        orderType = policy(settings).defaultOrderType,
                        createdAtMillis = now,
                        updatedAtMillis = now
                    ).also { dao.insertOrder(it) }
            if (order.status != OrderEntity.DRAFT && order.status != OrderEntity.OPEN) return@withTransaction refused(Reason.OrderFinal)
            val lines = dao.lines(order.id)
            val unit = item.variantPrice + item.modifiers.sumOf { it.price }
            val mods = dao.modifiers(order.id)
            val same =
                lines.firstOrNull { l ->
                    l.variantId == item.variantId &&
                        l.note == item.note.trim() &&
                        l.unitPrice == unit &&
                        l.discountKind == null &&
                        mods.filter { it.lineId == l.id }.map { it.modifierId }.toSet() == item.modifiers.map { it.modifierId }.toSet()
                }
            if (same != null) {
                dao.upsertLines(listOf(same.copy(qty = same.qty + item.qty)))
            } else {
                val line =
                    OrderLineEntity(
                        id = ids.next(),
                        orderId = order.id,
                        position = (lines.maxOfOrNull { it.position } ?: -1) + 1,
                        itemId = item.itemId,
                        variantId = item.variantId,
                        itemName = item.itemName,
                        variantName = item.variantName,
                        categoryName = item.categoryName,
                        unitPrice = unit,
                        qty = item.qty,
                        note = item.note.trim(),
                        taxable = item.taxable,
                        serviceApplies = item.serviceApplies
                    )
                dao.upsertLines(listOf(line))
                if (item.modifiers.isNotEmpty()) {
                    dao.insertModifiers(
                        item.modifiers.mapIndexed { i, m ->
                            OrderLineModifierEntity(line.id, i, order.id, m.groupId, m.modifierId, m.groupName, m.name, m.price)
                        }
                    )
                }
            }
            ok(reprice(order.id, settings))
        }
    }

    /** Sets a line's quantity; 0 removes the line, and an emptied cart is deleted. */
    suspend fun setQty(
        lineId: String,
        orderId: String,
        qty: Long
    ): Result<OrderEntity?> {
        if (qty < 0) return refused(Reason.InvalidAmount)
        val settings = settings() ?: return refused(Reason.NotPaired)
        return db.withTransaction {
            val order = dao.order(orderId) ?: return@withTransaction refused(Reason.OrderNotFound)
            if (order.status != OrderEntity.DRAFT && order.status != OrderEntity.OPEN) return@withTransaction refused(Reason.OrderFinal)
            val line = dao.lines(orderId).firstOrNull { it.id == lineId } ?: return@withTransaction refused(Reason.OrderNotFound)
            // what the kitchen already has can only go through voidSentItem
            if (qty < line.kitchenQty) return@withTransaction refused(Reason.SentToKitchen)
            if (qty == 0L) {
                dao.deleteModifiersOf(lineId)
                dao.deleteLine(lineId)
            } else {
                dao.upsertLines(listOf(line.copy(qty = qty)))
            }
            if (order.status == OrderEntity.DRAFT && dao.lines(orderId).isEmpty()) {
                dao.deleteDraft(orderId)
                return@withTransaction ok(null)
            }
            ok(reprice(orderId, settings))
        }
    }

    suspend fun setLineNote(
        lineId: String,
        orderId: String,
        note: String
    ): Result<OrderEntity> =
        editOrder(orderId) { _, lines ->
            lines.firstOrNull { it.id == lineId }?.let { dao.upsertLines(listOf(it.copy(note = note.trim()))) }
        }

    /** Line discount; above the outlet limit it needs a manager approval (docs/ORDERS.md → Diskon). */
    suspend fun setLineDiscount(
        lineId: String,
        orderId: String,
        discount: Discount?,
        staffId: String,
        approvedBy: String?
    ): Result<OrderEntity> {
        val settings = settings() ?: return refused(Reason.NotPaired)
        val line = dao.lines(orderId).firstOrNull { it.id == lineId } ?: return refused(Reason.OrderNotFound)
        if (discount != null && !validDiscount(discount)) return refused(Reason.InvalidAmount)
        if (discount != null &&
            needsManager(settings, discount, line.unitPrice * line.qty) &&
            approvedBy == null
        ) {
            return refused(Reason.NotManager)
        }
        return editOrder(orderId) { _, _ ->
            dao.upsertLines(
                listOf(
                    line.copy(
                        discountKind = discount?.kind?.code(),
                        discountValue = discount?.value ?: 0,
                        discountApprovedBy = approvedBy,
                        discountName = ""
                    )
                )
            )
            if (discount != null && approvedBy != null) recordOverride("discount", lineId, staffId, approvedBy, "")
        }
    }

    suspend fun setOrderDiscount(
        orderId: String,
        discount: Discount?,
        staffId: String,
        approvedBy: String?
    ): Result<OrderEntity> {
        val settings = settings() ?: return refused(Reason.NotPaired)
        val base = dao.lines(orderId).sumOf { it.unitPrice * it.qty }
        if (discount != null && !validDiscount(discount)) return refused(Reason.InvalidAmount)
        if (discount != null && needsManager(settings, discount, base) && approvedBy == null) return refused(Reason.NotManager)
        return editOrder(orderId) { o, _ ->
            dao.updateOrder(
                o.copy(
                    orderDiscountKind = discount?.kind?.code(),
                    orderDiscountValue = discount?.value ?: 0,
                    orderDiscountApprovedBy = approvedBy,
                    orderDiscountName = ""
                )
            )
            if (discount != null && approvedBy != null) recordOverride("discount", orderId, staffId, approvedBy, "")
        }
    }

    /** An owner's preset on the order, or on one line; needs no PIN because the owner already allowed it (docs/ORDERS.md → Diskon). */
    suspend fun applyPreset(
        orderId: String,
        lineId: String?,
        presetId: String
    ): Result<OrderEntity> {
        val preset = db.catalog().discountPreset(presetId) ?: return refused(Reason.PresetGone)
        if (preset.scope != if (lineId == null) "order" else "line") return refused(Reason.PresetGone)
        if (lineId != null && dao.lines(orderId).none { it.id == lineId }) return refused(Reason.OrderNotFound)
        return editOrder(orderId) { o, lines ->
            if (lineId == null) {
                dao.updateOrder(
                    o.copy(
                        orderDiscountKind = preset.kind,
                        orderDiscountValue = preset.value,
                        orderDiscountApprovedBy = null,
                        orderDiscountName = preset.name
                    )
                )
            } else {
                val line = lines.first { it.id == lineId }
                dao.upsertLines(
                    listOf(
                        line.copy(
                            discountKind = preset.kind,
                            discountValue = preset.value,
                            discountApprovedBy = null,
                            discountName = preset.name
                        )
                    )
                )
            }
        }
    }

    suspend fun setOrderInfo(
        orderId: String,
        orderType: String,
        customerName: String
    ): Result<OrderEntity> =
        editOrder(orderId) { o, _ ->
            dao.updateOrder(o.copy(orderType = orderType, customerName = customerName.trim().take(NAME_LIMIT)))
        }

    data class SavedBill(
        val order: OrderEntity,
        val kitchen: KitchenSend?
    )

    /** Saves the cart as an Open bill: it gets its number now and stays editable; new items go to the kitchen. */
    suspend fun saveOpenBill(orderId: String): Result<SavedBill> {
        val settings = settings() ?: return refused(Reason.NotPaired)
        return db.withTransaction {
            val order = dao.order(orderId) ?: return@withTransaction refused(Reason.OrderNotFound)
            if (order.status != OrderEntity.DRAFT && order.status != OrderEntity.OPEN) return@withTransaction refused(Reason.OrderFinal)
            if (dao.lines(orderId).isEmpty()) return@withTransaction refused(Reason.EmptyOrder)
            if (policy(settings).requiresName && order.customerName.isBlank()) return@withTransaction refused(Reason.NameRequired)
            val numbered = numbered(order, settings)
            dao.updateOrder(numbered.copy(status = OrderEntity.OPEN, updatedAtMillis = clock.nowMillis()))
            val saved = reprice(orderId, settings)
            val kitchen = sendToKitchen(orderId, settings)
            writeOrderOutbox(saved)
            ok(SavedBill(saved, kitchen))
        }
    }

    /** Gives an Open bill another table or name; the kitchen gets a PINDAH ticket when it already has items. */
    suspend fun moveBill(
        orderId: String,
        name: String
    ): Result<SavedBill> {
        val to = name.trim().take(NAME_LIMIT)
        if (to.isEmpty()) return refused(Reason.NameRequired)
        val settings = settings() ?: return refused(Reason.NotPaired)
        return db.withTransaction {
            val order = dao.order(orderId) ?: return@withTransaction refused(Reason.OrderNotFound)
            if (order.status != OrderEntity.OPEN) return@withTransaction refused(Reason.OrderFinal)
            if (to == order.customerName) return@withTransaction ok(SavedBill(order, null))
            val moved = order.copy(customerName = to, updatedAtMillis = clock.nowMillis())
            dao.updateOrder(moved)
            writeOrderOutbox(moved)
            ok(SavedBill(moved, movedTicket(orderId, order, settings)))
        }
    }

    data class SplitBill(
        val source: OrderEntity,
        val bill: OrderEntity,
        /** Tells the kitchen which sent items now belong to the new bill's number. */
        val kitchen: KitchenSend?
    )

    /**
     * Moves quantities per line id to a new Open bill with its own receipt number (docs/ORDERS.md → Split bill).
     * Rupiah discounts are shared by value, so both bills together give exactly the discount of the one before.
     */
    suspend fun splitBill(
        orderId: String,
        qtys: Map<String, Long>,
        name: String,
        staffId: String
    ): Result<SplitBill> {
        val settings = settings() ?: return refused(Reason.NotPaired)
        val picked = qtys.filterValues { it != 0L }
        if (picked.values.any { it < 0 }) return refused(Reason.InvalidAmount)
        if (picked.isEmpty()) return refused(Reason.SplitNothing)
        val to = name.trim().take(NAME_LIMIT)
        if (policy(settings).requiresName && to.isEmpty()) return refused(Reason.NameRequired)
        return db.withTransaction {
            val before = dao.order(orderId) ?: return@withTransaction refused(Reason.OrderNotFound)
            if (before.status != OrderEntity.DRAFT && before.status != OrderEntity.OPEN) return@withTransaction refused(Reason.OrderFinal)
            // only a bill from an older app version can hold a part payment; it is finished as it is
            if (dao.payments(orderId).isNotEmpty()) return@withTransaction refused(Reason.PartlyPaid)
            val source = reprice(orderId, settings)
            val lines = dao.lines(orderId)
            val byId = lines.associateBy { it.id }
            if (picked.any { (id, qty) -> qty > (byId[id]?.qty ?: 0) }) return@withTransaction refused(Reason.InvalidAmount)
            if (lines.all { (picked[it.id] ?: 0) == it.qty }) return@withTransaction refused(Reason.SplitEverything)
            val mods = dao.modifiers(orderId).groupBy { it.lineId }
            val now = clock.nowMillis()

            val base = lines.sumOf { it.gross - it.lineDiscount }
            val movedBase = lines.sumOf { (it.gross - it.lineDiscount) * (picked[it.id] ?: 0) / it.qty }
            val amountOff = source.orderDiscountKind == "amount"
            val given = if (amountOff) minOf(source.orderDiscountValue, base) else source.orderDiscountValue
            val movedOff =
                when {
                    !amountOff -> given
                    base > 0 -> given * movedBase / base
                    else -> 0
                }

            val fresh =
                source.copy(
                    id = ids.next(),
                    staffId = staffId,
                    status = OrderEntity.DRAFT,
                    customerName = to,
                    receiptNo = null,
                    queueNo = null,
                    businessDate = null,
                    updatedAtMillis = now
                )
            // numbered as the last step of the insert, so the new bill never exists without its receipt number
            val bill = numbered(fresh, settings).copy(status = OrderEntity.OPEN).withOrderDiscount(movedOff)
            dao.insertOrder(bill)
            dao.updateOrder(source.withOrderDiscount(if (amountOff) given - movedOff else given))

            val sent = mutableListOf<KitchenLine>()
            lines.filter { it.id in picked }.forEachIndexed { i, line ->
                val qty = picked.getValue(line.id)
                val lineAmount = line.discountKind == "amount"
                val off = if (lineAmount) line.lineDiscount * qty / line.qty else line.discountValue
                // what the kitchen has moves first; the two bills together still count every item once
                val kitchenQty = minOf(qty, line.kitchenQty)
                // a new id: the server still has the old line on the old bill until its snapshot arrives
                val moved =
                    line.copy(id = ids.next(), orderId = bill.id, position = i, qty = qty, kitchenQty = kitchenQty).withDiscount(off)
                dao.upsertLines(listOf(moved))
                mods[line.id]?.let { list -> dao.insertModifiers(list.map { it.copy(lineId = moved.id, orderId = bill.id) }) }
                if (kitchenQty > 0) sent += kitchenLine(line, kitchenQty, mods)
                if (qty == line.qty) {
                    dao.deleteModifiersOf(line.id)
                    dao.deleteLine(line.id)
                } else {
                    dao.upsertLines(
                        listOf(
                            line.copy(qty = line.qty - qty, kitchenQty = line.kitchenQty - kitchenQty)
                                .withDiscount(if (lineAmount) line.lineDiscount - off else off)
                        )
                    )
                }
            }
            val left = reprice(orderId, settings)
            val made = reprice(bill.id, settings)
            // an unsaved cart has no number yet and is sent when it is saved or paid
            if (left.status == OrderEntity.OPEN) writeOrderOutbox(left)
            writeOrderOutbox(made)
            val ticket =
                if (sent.isEmpty() || !policy(settings).usesQueue) {
                    null
                } else {
                    KitchenSend(made.id, KitchenSend.Kind.Moved, sent, label(source))
                }
            ok(SplitBill(left, made, ticket))
        }
    }

    private fun OrderEntity.withOrderDiscount(value: Long) =
        if (orderDiscountKind == null || value <= 0) {
            copy(orderDiscountKind = null, orderDiscountValue = 0, orderDiscountApprovedBy = null, orderDiscountName = "")
        } else {
            copy(orderDiscountValue = value)
        }

    private fun OrderLineEntity.withDiscount(value: Long) =
        if (discountKind == null || value <= 0) {
            copy(discountKind = null, discountValue = 0, discountApprovedBy = null, discountName = "")
        } else {
            copy(discountValue = value)
        }

    private fun label(o: OrderEntity) = listOfNotNull(o.queueNo?.let { "#$it" }, o.customerName.ifBlank { null }).joinToString(" ")

    private suspend fun movedTicket(
        orderId: String,
        before: OrderEntity,
        settings: OutletSettingsEntity
    ): KitchenSend? {
        val sent = dao.lines(orderId).filter { it.kitchenQty > 0 }
        if (sent.isEmpty() || !policy(settings).usesQueue) return null
        val mods = dao.modifiers(orderId).groupBy { it.lineId }
        return KitchenSend(orderId, KitchenSend.Kind.Moved, sent.map { kitchenLine(it, it.kitchenQty, mods) }, label(before))
    }

    // ---- Payment ----

    data class PayOutcome(
        val order: OrderEntity,
        val payment: PaymentEntity,
        /** Items the kitchen does not have yet. */
        val kitchen: KitchenSend? = null
    )

    /** True when any tender of the order was cash, which is when the drawer opens. */
    suspend fun paidInCash(orderId: String): Boolean = dao.payments(orderId).any { it.method == PaymentMethod.Cash.code }

    /** Remaining amount due before cash rounding. */
    suspend fun remaining(orderId: String): Long {
        val o = dao.order(orderId) ?: return 0
        return (o.total - dao.payments(orderId).sumOf { it.amount }).coerceAtLeast(0)
    }

    /** Pays the whole bill with one method; the order becomes paid and immutable (docs/PAYMENTS.md → Metode). */
    suspend fun pay(
        orderId: String,
        method: PaymentMethod,
        tendered: Long,
        reference: String,
        staffId: String
    ): Result<PayOutcome> {
        val settings = settings() ?: return refused(Reason.NotPaired)
        if (method !in policy(settings).paymentMethods) return refused(Reason.MethodDisabled)
        return db.withTransaction {
            val shift = dao.openShift() ?: return@withTransaction refused(Reason.NoOpenShift)
            var order = dao.order(orderId) ?: return@withTransaction refused(Reason.OrderNotFound)
            if (order.status != OrderEntity.DRAFT && order.status != OrderEntity.OPEN) return@withTransaction refused(Reason.OrderFinal)
            if (dao.lines(orderId).isEmpty()) return@withTransaction refused(Reason.EmptyOrder)
            if (policy(settings).requiresName && order.customerName.isBlank()) return@withTransaction refused(Reason.NameRequired)
            order = reprice(orderId, settings)
            val paid = dao.payments(orderId).sumOf { it.amount }
            val remaining = order.total - paid
            val applied =
                when (val r = Tender.apply(remaining, method, tendered, settings.cashRoundingUnit.toLong(), settings.cashRoundingMode)) {
                    is Tender.Result.Ok -> r
                    Tender.Result.NotEnough -> return@withTransaction refused(Reason.NotEnough)
                    Tender.Result.NothingDue -> return@withTransaction refused(Reason.NothingDue)
                    Tender.Result.InvalidAmount -> return@withTransaction refused(Reason.InvalidAmount)
                }
            val now = clock.nowMillis()
            if (order.receiptNo == null) order = numbered(order, settings).also { dao.updateOrder(it) }
            val payment =
                PaymentEntity(
                    id = ids.next(),
                    orderId = orderId,
                    shiftId = shift.id,
                    method = method.code,
                    amount = applied.payment.amount,
                    tendered = applied.payment.tendered,
                    changeAmount = applied.payment.change,
                    reference = reference.trim().take(40),
                    staffId = staffId,
                    occurredAtMillis = now
                )
            dao.insertPayment(payment)
            // lines are frozen once the order is paid, so the kitchen mark goes first
            val kitchen = sendToKitchen(orderId, settings)
            order =
                order.copy(
                    status = OrderEntity.PAID,
                    shiftId = shift.id,
                    closedAtMillis = now,
                    updatedAtMillis = now,
                    roundingAmount = applied.payment.rounding,
                    prepStatus = if (policy(settings).usesQueue) "preparing" else "none"
                )
            dao.updateOrder(order)
            writeOrderOutbox(order)
            ok(PayOutcome(order, payment, kitchen))
        }
    }

    // ---- Void ----

    /**
     * Voids an unpaid order with a reason (docs/ORDERS.md). A cart without a number is simply discarded;
     * a numbered order (Open bill or partly paid) is kept as voided for the void report.
     */
    suspend fun void(
        orderId: String,
        reason: String,
        staffId: String,
        approvedBy: String?
    ): Result<OrderEntity?> =
        db.withTransaction {
            val order = dao.order(orderId) ?: return@withTransaction refused(Reason.OrderNotFound)
            if (order.status == OrderEntity.PAID || order.status == OrderEntity.VOIDED) return@withTransaction refused(Reason.OrderFinal)
            // only an order from an older app version can hold a part payment; that money stays in the drawer report
            if (dao.payments(orderId).isNotEmpty()) return@withTransaction refused(Reason.PartlyPaid)
            if (order.receiptNo == null && order.status == OrderEntity.DRAFT) {
                dao.deleteModifiersOfOrder(orderId)
                dao.deleteLinesOf(orderId)
                dao.deleteDraft(orderId)
                return@withTransaction ok(null)
            }
            if (reason.isBlank()) return@withTransaction refused(Reason.ReasonRequired)
            if (approvedBy == null && dao.lines(orderId).any { it.kitchenQty > 0 }) return@withTransaction refused(Reason.NotManager)
            val now = clock.nowMillis()
            val voided =
                order.copy(
                    status = OrderEntity.VOIDED,
                    closedAtMillis = now,
                    updatedAtMillis = now,
                    voidReason = reason.trim(),
                    voidedByStaffId = staffId,
                    voidApprovedBy = approvedBy,
                    prepStatus = "none"
                )
            dao.updateOrder(voided)
            if (approvedBy != null) recordOverride("void_order", orderId, staffId, approvedBy, reason)
            writeOrderOutbox(voided)
            ok(voided)
        }

    /**
     * Takes back items the kitchen already has: reason and manager approval, recorded as a void_item override,
     * answered with the BATAL ticket (docs/ORDERS.md → Status order).
     */
    suspend fun voidSentItem(
        lineId: String,
        orderId: String,
        qty: Long,
        reason: String,
        staffId: String,
        approvedBy: String?
    ): Result<KitchenSend> {
        if (qty < 0) return refused(Reason.InvalidAmount)
        if (reason.isBlank()) return refused(Reason.ReasonRequired)
        if (approvedBy == null) return refused(Reason.NotManager)
        val settings = settings() ?: return refused(Reason.NotPaired)
        return db.withTransaction {
            val order = dao.order(orderId) ?: return@withTransaction refused(Reason.OrderNotFound)
            if (order.status != OrderEntity.OPEN) return@withTransaction refused(Reason.OrderFinal)
            val line = dao.lines(orderId).firstOrNull { it.id == lineId } ?: return@withTransaction refused(Reason.OrderNotFound)
            if (qty >= line.kitchenQty) return@withTransaction refused(Reason.InvalidAmount)
            val mods = dao.modifiers(orderId).groupBy { it.lineId }
            val cancelled = kitchenLine(line, line.kitchenQty - qty, mods)
            if (qty == 0L) {
                dao.deleteModifiersOf(lineId)
                dao.deleteLine(lineId)
            } else {
                dao.upsertLines(listOf(line.copy(qty = qty, kitchenQty = qty)))
            }
            recordOverride("void_item", lineId, staffId, approvedBy, reason)
            writeOrderOutbox(reprice(orderId, settings))
            ok(KitchenSend(orderId, KitchenSend.Kind.Void, listOf(cancelled)))
        }
    }

    /** Everything the kitchen has of an order, as a BATAL ticket after the whole order is voided. */
    suspend fun kitchenCancel(orderId: String): KitchenSend? {
        val sent = dao.lines(orderId).filter { it.kitchenQty > 0 }
        if (sent.isEmpty()) return null
        val mods = dao.modifiers(orderId).groupBy { it.lineId }
        return KitchenSend(orderId, KitchenSend.Kind.Void, sent.map { kitchenLine(it, it.kitchenQty, mods) })
    }

    // ---- Refund ----

    /** What can still be given back on a paid order; null when the order is not on this device or not paid. */
    suspend fun refundable(orderId: String): Refundable? {
        val order = dao.order(orderId)?.takeIf { it.status == OrderEntity.PAID } ?: return null
        val paid = order.total + order.roundingAmount
        val lines = dao.lines(orderId)
        val shares =
            Refunds.shares(
                PriceSettings(order.taxRateBp.toLong(), order.taxInclusive, order.serviceRateBp.toLong(), order.serviceTaxable),
                paid,
                lines.map { RefundBase(it.net, it.qty, it.taxable, it.serviceApplies) }
            )
        val back = dao.refundLinesOfOrder(orderId).groupBy { it.orderLineId }.mapValues { (_, l) -> l.sumOf { it.qty } }
        return Refundable(
            order,
            paid,
            dao.refundsOf(orderId).sumOf { it.amount },
            lines.mapIndexed { i, l -> RefundableLine(l, back[l.id] ?: 0, shares[i]) }
        )
    }

    /**
     * Gives money back on a paid order as a new event: reason and manager approval always, taken from the shift open now
     * (docs/ORDERS.md → Refund). The order, its lines and its payments stay as they are.
     */
    suspend fun refund(
        orderId: String,
        what: RefundWhat,
        method: PaymentMethod,
        reference: String,
        reason: String,
        staffId: String,
        approvedBy: String?
    ): Result<RefundEntity> {
        if (reason.isBlank()) return refused(Reason.ReasonRequired)
        val settings = settings() ?: return refused(Reason.NotPaired)
        val device = db.device().get() ?: return refused(Reason.NotPaired)
        if (method !in policy(settings).paymentMethods) return refused(Reason.MethodDisabled)
        return db.withTransaction {
            val shift = dao.openShift() ?: return@withTransaction refused(Reason.NoOpenShift)
            val r =
                refundable(orderId)
                    ?: return@withTransaction refused(if (dao.order(orderId) == null) Reason.OrderNotFound else Reason.NotPaid)
            val picked = (what as? RefundWhat.Items)?.qtys.orEmpty().filterValues { it != 0L }
            val amount =
                when (what) {
                    is RefundWhat.Amount -> what.amount
                    is RefundWhat.Items -> {
                        if (picked.values.any { it < 0 }) return@withTransaction refused(Reason.InvalidAmount)
                        val left = r.lines.associate { it.line.id to it.leftQty }
                        if (picked.any { (id, qty) -> qty > (left[id] ?: 0) }) {
                            return@withTransaction refused(Reason.MoreThanRefundable)
                        }
                        r.amountFor(picked)
                    }
                }
            if (amount <= 0) return@withTransaction refused(Reason.InvalidAmount)
            if (amount > r.left) return@withTransaction refused(Reason.MoreThanRefundable)
            if (approvedBy == null) return@withTransaction refused(Reason.NotManager)
            val now = clock.nowMillis()
            val refund =
                RefundEntity(
                    id = ids.next(),
                    orderId = orderId,
                    shiftId = shift.id,
                    outletId = settings.outletId,
                    deviceId = device.deviceId,
                    businessDate = businessDate(settings, now).toString(),
                    method = method.code,
                    amount = amount,
                    reference = reference.trim().take(40),
                    reason = reason.trim(),
                    staffId = staffId,
                    approvedByStaffId = approvedBy,
                    occurredAtMillis = now
                )
            var rest = amount
            val lines =
                r.lines.mapNotNull { l ->
                    val qty = picked[l.line.id] ?: return@mapNotNull null
                    // an earlier refund by amount may leave less than the items' worth; the lines still add up to the refund
                    val part = l.amountFor(qty).coerceAtMost(rest)
                    rest -= part
                    RefundLineEntity(refund.id, l.line.id, qty, part)
                }
            dao.insertRefund(refund)
            dao.insertRefundLines(lines)
            recordOverride("refund", refund.id, staffId, approvedBy, reason)
            dao.insertOutbox(outbox(Outbox.REFUND, refund.id, Outbox.refund(refund, lines)))
            ok(refund)
        }
    }

    /** Kitchen preset order list: Diproses → Siap → Diambil. */
    suspend fun advancePrep(orderId: String) {
        val o = dao.order(orderId) ?: return
        val next =
            when (o.prepStatus) {
                "preparing" -> "ready"
                "ready" -> "picked_up"
                else -> return
            }
        dao.setPrepStatus(orderId, next, clock.nowMillis())
    }

    /** Undoes a mistaken tap on the Orders list: Siap → Diproses, Diambil → Siap. */
    suspend fun revertPrep(orderId: String) {
        val o = dao.order(orderId) ?: return
        val previous =
            when (o.prepStatus) {
                "ready" -> "preparing"
                "picked_up" -> "ready"
                else -> return
            }
        dao.setPrepStatus(orderId, previous, clock.nowMillis())
    }

    // ---- internals ----

    private suspend fun editOrder(
        orderId: String,
        change: suspend (OrderEntity, List<OrderLineEntity>) -> Unit
    ): Result<OrderEntity> {
        val settings = settings() ?: return refused(Reason.NotPaired)
        return db.withTransaction {
            val order = dao.order(orderId) ?: return@withTransaction refused(Reason.OrderNotFound)
            if (order.status != OrderEntity.DRAFT && order.status != OrderEntity.OPEN) return@withTransaction refused(Reason.OrderFinal)
            change(order, dao.lines(orderId))
            ok(reprice(orderId, settings))
        }
    }

    private fun validDiscount(d: Discount) = d.value > 0 && (d.kind != DiscountKind.Percent || d.value <= 10_000)

    private fun needsManager(
        s: OutletSettingsEntity,
        d: Discount,
        base: Long
    ) = policy(s).discountNeedsManager(
        if (d.kind == DiscountKind.Percent) d.value else null,
        if (d.kind == DiscountKind.Amount) d.value else null,
        base
    )

    /** Marks unsent quantities as sent and returns them as one ticket; only the kitchen preset has a kitchen. */
    private suspend fun sendToKitchen(
        orderId: String,
        settings: OutletSettingsEntity
    ): KitchenSend? {
        if (!policy(settings).usesQueue) return null
        val lines = dao.lines(orderId)
        val fresh = lines.filter { it.qty > it.kitchenQty }
        if (fresh.isEmpty()) return null
        val kind = if (lines.any { it.kitchenQty > 0 }) KitchenSend.Kind.Add else KitchenSend.Kind.New
        val mods = dao.modifiers(orderId).groupBy { it.lineId }
        dao.upsertLines(fresh.map { it.copy(kitchenQty = it.qty) })
        return KitchenSend(orderId, kind, fresh.map { kitchenLine(it, it.qty - it.kitchenQty, mods) })
    }

    private fun kitchenLine(
        line: OrderLineEntity,
        qty: Long,
        mods: Map<String, List<OrderLineModifierEntity>>
    ) = KitchenLine(qty, line.itemName, line.variantName, mods[line.id].orEmpty().map { it.name }, line.note)

    private suspend fun recordOverride(
        action: String,
        entityId: String,
        staffId: String,
        approvedBy: String,
        reason: String
    ) {
        val row = OverrideEntity(ids.next(), action, entityId, staffId, approvedBy, reason.trim(), clock.nowMillis())
        dao.insertOverride(row)
        dao.insertOutbox(outbox(Outbox.OVERRIDE, row.id, Outbox.override(row)))
    }

    /** Gives an order its receipt number and queue number from this device's daily sequence. */
    private suspend fun numbered(
        order: OrderEntity,
        settings: OutletSettingsEntity
    ): OrderEntity {
        if (order.receiptNo != null) return order
        val device = db.device().get()!!
        val date = businessDate(settings, clock.nowMillis())
        val seq = (dao.lastSeq(date.toString()) ?: 0) + 1
        dao.upsertCounter(ReceiptCounterEntity(date.toString(), seq))
        return order.copy(
            receiptNo = BusinessDay.receiptNumber(device.deviceCode, date, seq),
            queueNo = seq,
            businessDate = date.toString()
        )
    }

    /** Recomputes amounts with the outlet's current tax and service and stores them as the order's snapshot. */
    private suspend fun reprice(
        orderId: String,
        s: OutletSettingsEntity
    ): OrderEntity {
        val order = dao.order(orderId)!!
        val lines = dao.lines(orderId)
        val result =
            Pricing.price(
                PriceSettings(s.taxRateBp.toLong(), s.taxInclusive, s.serviceRateBp.toLong(), s.serviceTaxable),
                lines.map { PriceLine(it.unitPrice, it.qty, it.taxable, it.serviceApplies, discountOf(it.discountKind, it.discountValue)) },
                discountOf(order.orderDiscountKind, order.orderDiscountValue)
            )
        dao.upsertLines(
            lines.mapIndexed { i, l ->
                val a = result.lines[i]
                l.copy(gross = a.gross, lineDiscount = a.discount, orderDiscount = a.orderDiscount, net = a.net)
            }
        )
        val updated =
            order.copy(
                taxRateBp = s.taxRateBp,
                taxLabel = s.taxLabel,
                taxInclusive = s.taxInclusive,
                serviceRateBp = s.serviceRateBp,
                serviceTaxable = s.serviceTaxable,
                gross = result.gross,
                discountTotal = result.discountTotal,
                subtotal = result.subtotal,
                service = result.service,
                tax = result.tax,
                total = result.total,
                updatedAtMillis = clock.nowMillis()
            )
        dao.updateOrder(updated)
        return updated
    }

    private suspend fun writeOrderOutbox(o: OrderEntity) {
        dao.insertOutbox(outbox(Outbox.ORDER, o.id, Outbox.order(o, dao.lines(o.id), dao.modifiers(o.id), dao.payments(o.id))))
    }

    private fun discountOf(
        kind: String?,
        value: Long
    ): Discount? =
        when (kind) {
            "percent" -> Discount(DiscountKind.Percent, value)
            "amount" -> Discount(DiscountKind.Amount, value)
            else -> null
        }

    private fun DiscountKind.code() = if (this == DiscountKind.Percent) "percent" else "amount"

    private companion object {
        /** Rows shown in the receipts history; the search narrows it down. */
        const val HISTORY_LIMIT = 200

        /** Closed shifts offered for a correction. */
        const val CLOSED_SHIFT_LIMIT = 30
        const val NAME_LIMIT = 40
    }
}
