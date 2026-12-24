package id.tapumi.pos

import id.tapumi.pos.printer.KitchenItem
import id.tapumi.pos.printer.KitchenTicketRenderer
import id.tapumi.pos.printer.PrintJob
import id.tapumi.pos.printer.ReceiptKind
import id.tapumi.pos.printer.ReceiptRenderer
import id.tapumi.pos.printer.RefundRenderer
import id.tapumi.pos.printer.ShiftSummaryRenderer
import id.tapumi.pos.printer.TicketKind
import id.tapumi.pos.printing.PrintDocs
import id.tapumi.pos.printing.PrintKind
import id.tapumi.pos.printing.PrinterSettingsStore
import id.tapumi.pos.printing.Printers
import id.tapumi.pos.register.RegisterPrinter
import id.tapumi.pos.sales.Sales
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The register's printing over the device printer settings; every call returns normally whatever the printer does. */
class AppRegisterPrinter(
    private val store: PrinterSettingsStore,
    private val printers: Printers,
    private val docs: PrintDocs
) : RegisterPrinter {
    override val autoPrint: Boolean get() = store.current().autoPrint

    override val failure: Flow<String?> = printers.lastFailure.map { it?.what?.name }

    override suspend fun afterPay(
        orderId: String,
        kitchen: Sales.KitchenSend?,
        paidCash: Boolean
    ) {
        val s = store.current()
        val drawer = paidCash && s.openDrawerOnCash
        val receipt = s.receipt
        if (s.autoPrint) {
            printReceipt(orderId, ReceiptKind.Sale, drawer)
        } else if (drawer && receipt != null) {
            printers.print(PrintKind.Drawer, receipt, PrintJob.drawerOnly(receipt.paper))
        }
        kitchen?.let { kitchen(it) }
    }

    override suspend fun receipt(
        orderId: String,
        copy: Boolean
    ) {
        printReceipt(orderId, if (copy) ReceiptKind.Copy else ReceiptKind.Sale, openDrawer = false)
    }

    private suspend fun printReceipt(
        orderId: String,
        kind: ReceiptKind,
        openDrawer: Boolean
    ) {
        val config = store.current().receipt ?: return
        val doc = docs.receipt(orderId, kind) ?: return
        printers.print(PrintKind.Receipt, config, ReceiptRenderer.render(doc, config.paper, openDrawer))
    }

    override suspend fun kitchen(send: Sales.KitchenSend) {
        val config = store.current().kitchenTarget ?: return
        val kind =
            when (send.kind) {
                Sales.KitchenSend.Kind.New -> TicketKind.New
                Sales.KitchenSend.Kind.Add -> TicketKind.Add
                Sales.KitchenSend.Kind.Void -> TicketKind.Void
                Sales.KitchenSend.Kind.Moved -> TicketKind.Moved
            }
        val items = send.lines.map { KitchenItem(it.qty, it.name, it.variant, it.modifiers, it.note) }
        val doc = docs.kitchenTicket(send.orderId, kind, items, send.from) ?: return
        printers.print(PrintKind.Kitchen, config, KitchenTicketRenderer.render(doc, config.paper))
    }

    override suspend fun shiftClosed(shiftId: String) {
        val config = store.current().receipt ?: return
        val doc = docs.shift(shiftId) ?: return
        printers.print(PrintKind.Shift, config, ShiftSummaryRenderer.render(doc, config.paper))
    }

    override suspend fun refund(
        refundId: String,
        cash: Boolean
    ) {
        val s = store.current()
        val config = s.receipt ?: return
        val doc = docs.refund(refundId) ?: return
        printers.print(PrintKind.Receipt, config, RefundRenderer.render(doc, config.paper, cash && s.openDrawerOnCash))
    }

    override suspend fun openDrawer(noSale: Boolean) {
        val s = store.current()
        val config = s.receipt ?: return
        if (noSale || s.openDrawerOnCash) printers.print(PrintKind.Drawer, config, PrintJob.drawerOnly(config.paper))
    }

    override suspend fun retry() {
        printers.retry()
    }

    override fun dismiss() = printers.dismiss()
}
