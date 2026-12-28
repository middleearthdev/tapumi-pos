package id.tapumi.pos.sales

import id.tapumi.pos.db.CashMovementEntity
import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.db.OrderLineEntity
import id.tapumi.pos.db.OrderLineModifierEntity
import id.tapumi.pos.db.OverrideEntity
import id.tapumi.pos.db.PaymentEntity
import id.tapumi.pos.db.RefundEntity
import id.tapumi.pos.db.RefundLineEntity
import id.tapumi.pos.db.ShiftAdjustmentEntity
import id.tapumi.pos.db.ShiftEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Outbox payloads: whole aggregates, pushed to the server in P3 (docs/OFFLINE_SYNC.md → Push). */
internal object Outbox {
    const val ORDER = "order"
    const val SHIFT = "shift"
    const val CASH_MOVEMENT = "cash_movement"
    const val OVERRIDE = "override"
    const val REFUND = "refund"
    const val SHIFT_ADJUSTMENT = "shift_adjustment"
    const val PIN_LOCKOUT = "pin_lockout"

    val json = Json { encodeDefaults = true }

    @Serializable
    data class Modifier(
        val groupId: String,
        val modifierId: String,
        val groupName: String,
        val name: String,
        val price: Long
    )

    @Serializable
    data class Line(
        val id: String,
        val position: Int,
        val itemId: String,
        val variantId: String,
        val itemName: String,
        val variantName: String,
        val categoryName: String,
        val unitPrice: Long,
        val qty: Long,
        val note: String,
        val taxable: Boolean,
        val serviceApplies: Boolean,
        val discountKind: String?,
        val discountValue: Long,
        val discountApprovedBy: String?,
        val gross: Long,
        val lineDiscount: Long,
        val orderDiscount: Long,
        val net: Long,
        val modifiers: List<Modifier>,
        val discountName: String
    )

    @Serializable
    data class Payment(
        val id: String,
        val shiftId: String,
        val method: String,
        val amount: Long,
        val tendered: Long,
        val change: Long,
        val reference: String,
        val staffId: String,
        val occurredAtMillis: Long
    )

    @Serializable
    data class Order(
        val id: String,
        val shiftId: String,
        val outletId: String,
        val deviceId: String,
        val staffId: String,
        val status: String,
        val orderType: String,
        val customerName: String,
        val receiptNo: String?,
        val queueNo: Int?,
        val businessDate: String?,
        val createdAtMillis: Long,
        val closedAtMillis: Long?,
        val orderDiscountKind: String?,
        val orderDiscountValue: Long,
        val orderDiscountApprovedBy: String?,
        val taxRateBp: Int,
        val taxLabel: String,
        val taxInclusive: Boolean,
        val serviceRateBp: Int,
        val serviceTaxable: Boolean,
        val gross: Long,
        val discountTotal: Long,
        val subtotal: Long,
        val service: Long,
        val tax: Long,
        val total: Long,
        val roundingAmount: Long,
        val voidReason: String,
        val voidedByStaffId: String?,
        val voidApprovedBy: String?,
        val lines: List<Line>,
        val payments: List<Payment>,
        val orderDiscountName: String
    )

    @Serializable
    data class Shift(
        val id: String,
        val outletId: String,
        val deviceId: String,
        val openedByStaffId: String,
        val openedAtMillis: Long,
        val openingCash: Long,
        val businessDate: String,
        val closedByStaffId: String?,
        val closedAtMillis: Long?,
        val countedCash: Long?,
        val expectedCash: Long?,
        val difference: Long?,
        val closeNote: String
    )

    @Serializable
    data class CashMovement(
        val id: String,
        val shiftId: String,
        val kind: String,
        val amount: Long,
        val reason: String,
        val staffId: String,
        val approvedByStaffId: String?,
        val occurredAtMillis: Long
    )

    @Serializable
    data class Override(
        val id: String,
        val action: String,
        val entityId: String,
        val requestedByStaffId: String,
        val approvedByStaffId: String,
        val reason: String,
        val occurredAtMillis: Long
    )

    @Serializable
    data class ShiftAdjustment(
        val id: String,
        val shiftId: String,
        val outletId: String,
        val deviceId: String,
        val amount: Long,
        val reason: String,
        val staffId: String,
        val approvedByStaffId: String,
        val occurredAtMillis: Long
    )

    @Serializable
    data class PinLockout(
        val id: String,
        val outletId: String,
        val deviceId: String,
        val staffId: String,
        val occurredAtMillis: Long,
        val lockedUntilMillis: Long
    )

    @Serializable
    data class RefundLine(
        val orderLineId: String,
        val qty: Long,
        val amount: Long
    )

    @Serializable
    data class Refund(
        val id: String,
        val orderId: String,
        val shiftId: String,
        val outletId: String,
        val deviceId: String,
        val businessDate: String,
        val method: String,
        val amount: Long,
        val reference: String,
        val reason: String,
        val staffId: String,
        val approvedByStaffId: String,
        val occurredAtMillis: Long,
        val lines: List<RefundLine>
    )

    fun order(
        o: OrderEntity,
        lines: List<OrderLineEntity>,
        mods: List<OrderLineModifierEntity>,
        pays: List<PaymentEntity>
    ): String {
        val byLine = mods.groupBy { it.lineId }
        val dto =
            Order(
                o.id, o.shiftId, o.outletId, o.deviceId, o.staffId, o.status, o.orderType, o.customerName,
                o.receiptNo, o.queueNo, o.businessDate, o.createdAtMillis, o.closedAtMillis,
                o.orderDiscountKind, o.orderDiscountValue, o.orderDiscountApprovedBy,
                o.taxRateBp, o.taxLabel, o.taxInclusive, o.serviceRateBp, o.serviceTaxable,
                o.gross, o.discountTotal, o.subtotal, o.service, o.tax, o.total, o.roundingAmount,
                o.voidReason, o.voidedByStaffId, o.voidApprovedBy,
                lines.map { l ->
                    Line(
                        l.id, l.position, l.itemId, l.variantId, l.itemName, l.variantName, l.categoryName,
                        l.unitPrice, l.qty, l.note, l.taxable, l.serviceApplies, l.discountKind, l.discountValue,
                        l.discountApprovedBy, l.gross, l.lineDiscount, l.orderDiscount, l.net,
                        byLine[l.id].orEmpty().map { Modifier(it.groupId, it.modifierId, it.groupName, it.name, it.price) },
                        l.discountName
                    )
                },
                pays.map {
                    Payment(
                        it.id, it.shiftId, it.method, it.amount, it.tendered, it.changeAmount,
                        it.reference, it.staffId, it.occurredAtMillis
                    )
                },
                o.orderDiscountName
            )
        return json.encodeToString(Order.serializer(), dto)
    }

    fun shift(s: ShiftEntity): String =
        json.encodeToString(
            Shift.serializer(),
            Shift(
                s.id, s.outletId, s.deviceId, s.openedByStaffId, s.openedAtMillis, s.openingCash, s.businessDate,
                s.closedByStaffId, s.closedAtMillis, s.countedCash, s.expectedCash, s.difference, s.closeNote
            )
        )

    fun cash(m: CashMovementEntity): String =
        json.encodeToString(
            CashMovement.serializer(),
            CashMovement(m.id, m.shiftId, m.kind, m.amount, m.reason, m.staffId, m.approvedByStaffId, m.occurredAtMillis)
        )

    fun override(o: OverrideEntity): String =
        json.encodeToString(
            Override.serializer(),
            Override(o.id, o.action, o.entityId, o.requestedByStaffId, o.approvedByStaffId, o.reason, o.occurredAtMillis)
        )

    fun adjustment(a: ShiftAdjustmentEntity): String =
        json.encodeToString(
            ShiftAdjustment.serializer(),
            ShiftAdjustment(
                a.id, a.shiftId, a.outletId, a.deviceId, a.amount, a.reason, a.staffId, a.approvedByStaffId, a.occurredAtMillis
            )
        )

    fun pinLockout(l: PinLockout): String = json.encodeToString(PinLockout.serializer(), l)

    fun refund(
        r: RefundEntity,
        lines: List<RefundLineEntity>
    ): String =
        json.encodeToString(
            Refund.serializer(),
            Refund(
                r.id, r.orderId, r.shiftId, r.outletId, r.deviceId, r.businessDate, r.method, r.amount, r.reference,
                r.reason, r.staffId, r.approvedByStaffId, r.occurredAtMillis,
                lines.map { RefundLine(it.orderLineId, it.qty, it.amount) }
            )
        )
}
