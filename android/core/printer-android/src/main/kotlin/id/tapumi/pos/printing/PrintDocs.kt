package id.tapumi.pos.printing

import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.db.PosDatabase
import id.tapumi.pos.printer.ItemLayout
import id.tapumi.pos.printer.KitchenItem
import id.tapumi.pos.printer.KitchenTicketDoc
import id.tapumi.pos.printer.ReceiptDoc
import id.tapumi.pos.printer.ReceiptHeader
import id.tapumi.pos.printer.ReceiptItem
import id.tapumi.pos.printer.ReceiptKind
import id.tapumi.pos.printer.ReceiptPayment
import id.tapumi.pos.printer.RefundDoc
import id.tapumi.pos.printer.RefundItem
import id.tapumi.pos.printer.ShiftDoc
import id.tapumi.pos.printer.TicketKind
import java.time.ZoneId

/** Reads what the receipt, kitchen ticket and shift summary need from Room; snapshots only, never the live menu. */
class PrintDocs(
    private val db: PosDatabase
) {
    private suspend fun staffName(id: String?) = id?.let { db.staff().get(it)?.name }.orEmpty()

    suspend fun receipt(
        orderId: String,
        kind: ReceiptKind
    ): ReceiptDoc? {
        val o = db.sales().order(orderId) ?: return null
        val outlet = db.outletSettings().get() ?: return null
        val mods = db.sales().modifiers(orderId).groupBy { it.lineId }
        return ReceiptDoc(
            header = ReceiptHeader(outlet.name, outlet.address, outlet.taxNumber, outlet.receiptHeader, outlet.receiptFooter),
            kind = if (o.status == OrderEntity.VOIDED) ReceiptKind.Void else kind,
            receiptNo = o.receiptNo.orEmpty(),
            atMillis = o.closedAtMillis ?: o.updatedAtMillis,
            zone = ZoneId.of(outlet.timezone),
            cashier = staffName(o.staffId),
            orderType = o.orderType,
            customerName = o.customerName,
            queueNo = o.queueNo.takeIf { outlet.counterPreset == "kitchen" },
            items =
            db.sales().lines(orderId).map { l ->
                ReceiptItem(
                    l.qty,
                    l.itemName,
                    l.variantName,
                    mods[l.id].orEmpty().map { it.name to it.price },
                    l.note,
                    l.gross,
                    l.lineDiscount,
                    l.discountName
                )
            },
            gross = o.gross,
            discountTotal = o.discountTotal,
            service = o.service,
            serviceRateBp = o.serviceRateBp,
            tax = o.tax,
            taxLabel = o.taxLabel,
            taxRateBp = o.taxRateBp,
            taxInclusive = o.taxInclusive,
            total = o.total,
            rounding = o.roundingAmount,
            payments = db.sales().payments(orderId).map {
                ReceiptPayment(it.method, it.amount, it.tendered, it.changeAmount, it.reference)
            },
            voidReason = o.voidReason,
            discountName = o.orderDiscountName,
            itemLayout = ItemLayout.of(outlet.receiptItemLayout)
        )
    }

    suspend fun refund(refundId: String): RefundDoc? {
        val r = db.sales().refund(refundId) ?: return null
        val o = db.sales().order(r.orderId) ?: return null
        val outlet = db.outletSettings().get() ?: return null
        val lines = db.sales().lines(o.id).associateBy { it.id }
        return RefundDoc(
            header = ReceiptHeader(outlet.name, outlet.address, outlet.taxNumber, outlet.receiptHeader, outlet.receiptFooter),
            receiptNo = o.receiptNo.orEmpty(),
            soldAtMillis = o.closedAtMillis ?: o.updatedAtMillis,
            atMillis = r.occurredAtMillis,
            zone = ZoneId.of(outlet.timezone),
            cashier = staffName(r.staffId),
            approvedBy = staffName(r.approvedByStaffId),
            customerName = o.customerName,
            items = db.sales().refundLines(refundId).mapNotNull { rl ->
                lines[rl.orderLineId]?.let { RefundItem(rl.qty, it.itemName, it.variantName, rl.amount) }
            },
            method = r.method,
            reference = r.reference,
            amount = r.amount,
            reason = r.reason
        )
    }

    /** Whole order by default; an add-on or BATAL ticket passes just its items. */
    suspend fun kitchenTicket(
        orderId: String,
        kind: TicketKind = TicketKind.New,
        items: List<KitchenItem>? = null,
        movedFrom: String = ""
    ): KitchenTicketDoc? {
        val o = db.sales().order(orderId) ?: return null
        val outlet = db.outletSettings().get() ?: return null
        val mods = db.sales().modifiers(orderId).groupBy { it.lineId }
        return KitchenTicketDoc(
            kind = kind,
            movedFrom = movedFrom,
            receiptNo = o.receiptNo.orEmpty(),
            queueNo = o.queueNo,
            orderType = o.orderType,
            customerName = o.customerName,
            atMillis = o.updatedAtMillis,
            zone = ZoneId.of(outlet.timezone),
            items = items ?: db.sales().lines(orderId).map { l ->
                KitchenItem(l.qty, l.itemName, l.variantName, mods[l.id].orEmpty().map { it.name }, l.note)
            }
        )
    }

    suspend fun shift(shiftId: String): ShiftDoc? {
        val s = db.sales().shift(shiftId) ?: return null
        val outlet = db.outletSettings().get() ?: return null
        val device = db.device().get()
        val t = db.sales().shiftTotals(shiftId)
        return ShiftDoc(
            outletName = outlet.name,
            deviceCode = device?.deviceCode.orEmpty(),
            businessDate = s.businessDate,
            openedBy = staffName(s.openedByStaffId),
            openedAtMillis = s.openedAtMillis,
            closedBy = staffName(s.closedByStaffId),
            closedAtMillis = s.closedAtMillis ?: s.openedAtMillis,
            zone = ZoneId.of(outlet.timezone),
            openingCash = s.openingCash,
            cashSales = t.cashSales,
            cashIn = t.cashIn,
            cashOut = t.cashOut,
            expectedCash = s.expectedCash ?: 0,
            countedCash = s.countedCash ?: 0,
            difference = s.difference ?: 0,
            methods = db.sales().methodTotals(shiftId).map { Triple(it.method, it.amount, it.count) },
            paidOrders = t.paidOrders,
            voidedOrders = t.voidedOrders,
            note = s.closeNote,
            cashRefunds = t.cashRefunds,
            refunds = t.refunds,
            refundTotal = t.refundTotal
        )
    }
}
