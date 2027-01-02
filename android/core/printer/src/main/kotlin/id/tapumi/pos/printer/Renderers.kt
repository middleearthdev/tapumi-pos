package id.tapumi.pos.printer

import id.tapumi.pos.money.formatRupiah

/** Customer receipt (docs/ORDERS.md → Struk); amounts are always Rp with dot thousands, right-aligned. */
object ReceiptRenderer {
    const val POWERED_BY = "Powered by Tapumi"

    fun render(
        d: ReceiptDoc,
        paper: Paper,
        openDrawer: Boolean = false,
        logo: Bitmap1? = null
    ): PrintJob {
        val l = Layout(paper)
        if (openDrawer) l.drawer()
        logo?.let(l::image)
        l.text(d.header.outletName, Align.Center, bold = true)
        if (d.header.address.isNotBlank()) l.paragraph(d.header.address)
        if (d.header.taxNumber.isNotBlank()) l.text("NPWPD ${d.header.taxNumber}", Align.Center)
        if (d.header.headerText.isNotBlank()) l.paragraph(d.header.headerText)
        when (d.kind) {
            ReceiptKind.Copy -> l.text("SALINAN", Align.Center, bold = true, large = true)
            ReceiptKind.Void -> l.text("VOID", Align.Center, bold = true, large = true)
            ReceiptKind.Sale -> Unit
        }
        l.divider()
        l.row("No", d.receiptNo)
        l.row("Waktu", Labels.time(d.atMillis, d.zone))
        l.row("Kasir", d.cashier)
        l.row("Pesanan", Labels.orderType(d.orderType))
        if (d.customerName.isNotBlank()) l.row("Nama", d.customerName)
        d.queueNo?.let { l.text("#$it", Align.Center, bold = true, large = true) }
        l.divider()
        d.items.forEach { l.item(it, d.itemLayout) }
        l.divider()
        l.row("Subtotal", formatRupiah(d.gross))
        val orderDiscount = d.discountTotal - d.items.sumOf { it.lineDiscount }
        if (orderDiscount > 0) l.row(d.discountName.ifBlank { "Diskon" }, "-" + formatRupiah(orderDiscount))
        if (d.service > 0) l.row("Service ${Labels.rate(d.serviceRateBp)}", formatRupiah(d.service))
        if (d.tax > 0 && !d.taxInclusive) l.row("${d.taxLabel} ${Labels.rate(d.taxRateBp)}", formatRupiah(d.tax))
        if (d.rounding != 0L) l.row("Pembulatan", formatRupiah(d.rounding))
        l.row("TOTAL", formatRupiah(d.total + d.rounding), bold = true)
        if (d.tax > 0 && d.taxInclusive) l.row("Termasuk ${d.taxLabel} ${Labels.rate(d.taxRateBp)}", formatRupiah(d.tax))
        if (d.payments.isNotEmpty()) {
            l.divider()
            d.payments.forEach { p ->
                val cash = p.method == "cash"
                l.row(Labels.method(p.method), formatRupiah(if (cash) p.tendered else p.amount))
                if (p.reference.isNotBlank()) l.text("Ref: ${p.reference}", indent = 3)
            }
            val change = d.payments.sumOf { it.change }
            if (change > 0) l.row("Kembali", formatRupiah(change), bold = true)
        }
        if (d.kind == ReceiptKind.Void && d.voidReason.isNotBlank()) {
            l.divider()
            l.text("Alasan void: ${d.voidReason}")
        }
        l.divider()
        if (d.header.footerText.isNotBlank()) l.paragraph(d.header.footerText)
        l.text(POWERED_BY, Align.Center)
        l.cut()
        return l.build()
    }

    private fun Layout.item(
        item: ReceiptItem,
        layout: ItemLayout
    ) {
        val title = item.name + if (item.variant.isNotBlank()) ", ${item.variant}" else ""
        val lead = if (layout == ItemLayout.Detailed) "" else "${item.qty}x "
        val indent = if (layout == ItemLayout.Detailed) 2 else lead.length
        when (layout) {
            ItemLayout.Compact -> row(title, formatRupiah(item.gross), lead = lead)
            ItemLayout.Detailed -> text(title)
            ItemLayout.Itemized -> row(title, formatRupiah(item.gross - item.modifiers.sumOf { it.second } * item.qty), lead = lead)
        }
        item.modifiers.forEach { (name, price) ->
            when {
                price <= 0 -> text(name, indent = indent)
                layout == ItemLayout.Itemized -> row(name, formatRupiah(price * item.qty), indent = indent)
                else -> text("$name (+${formatRupiah(price)})", indent = indent)
            }
        }
        if (item.note.isNotBlank()) text("Catatan: ${item.note}", indent = indent)
        if (layout == ItemLayout.Detailed) {
            row("${item.qty} x ${formatRupiah(item.gross / item.qty)}", formatRupiah(item.gross), indent = indent)
        }
        if (item.lineDiscount > 0) row(item.discountName.ifBlank { "Diskon" }, "-" + formatRupiah(item.lineDiscount), indent = indent)
    }
}

/** Refund slip for the customer and the drawer (docs/ORDERS.md → Struk). */
object RefundRenderer {
    fun render(
        d: RefundDoc,
        paper: Paper,
        openDrawer: Boolean = false,
        logo: Bitmap1? = null
    ): PrintJob {
        val l = Layout(paper)
        if (openDrawer) l.drawer()
        logo?.let(l::image)
        l.text(d.header.outletName, Align.Center, bold = true)
        if (d.header.address.isNotBlank()) l.paragraph(d.header.address)
        l.text("REFUND", Align.Center, bold = true, large = true)
        l.divider()
        l.row("Struk asal", d.receiptNo)
        l.row("Dibayar", Labels.time(d.soldAtMillis, d.zone))
        l.row("Refund", Labels.time(d.atMillis, d.zone))
        l.row("Kasir", d.cashier)
        l.row("Disetujui", d.approvedBy)
        if (d.customerName.isNotBlank()) l.row("Nama", d.customerName)
        l.divider()
        d.items.forEach { item ->
            l.row("${item.qty}x ${item.name}", formatRupiah(item.amount))
            if (item.variant.isNotBlank()) l.text(item.variant, indent = 3)
        }
        if (d.items.isNotEmpty()) l.divider()
        l.row("TOTAL REFUND", formatRupiah(d.amount), bold = true)
        l.row("Dikembalikan", Labels.method(d.method))
        if (d.reference.isNotBlank()) l.text("Ref: ${d.reference}", indent = 3)
        l.text("Alasan: ${d.reason}")
        l.divider()
        l.text(ReceiptRenderer.POWERED_BY, Align.Center)
        l.cut()
        return l.build()
    }
}

/** Kitchen or bar ticket: what to make, never prices (docs/PRINTING.md → Printer per perangkat). */
object KitchenTicketRenderer {
    fun render(
        d: KitchenTicketDoc,
        paper: Paper
    ): PrintJob {
        val l = Layout(paper)
        when (d.kind) {
            TicketKind.Void -> l.text("BATAL", Align.Center, bold = true, large = true)
            TicketKind.Add -> l.text("TAMBAHAN", Align.Center, bold = true, large = true)
            TicketKind.Moved -> l.text("PINDAH", Align.Center, bold = true, large = true)
            TicketKind.New -> Unit
        }
        if (d.kind == TicketKind.Moved && d.movedFrom.isNotBlank()) l.text("Dari ${d.movedFrom} ke", Align.Center)
        l.text(d.queueNo?.let { "#$it" } ?: d.receiptNo, Align.Center, bold = true, large = true)
        l.text(Labels.orderType(d.orderType), Align.Center, bold = true)
        if (d.customerName.isNotBlank()) l.text(d.customerName, Align.Center)
        l.text("${d.receiptNo} - ${Labels.time(d.atMillis, d.zone)}", Align.Center)
        l.divider()
        d.items.forEach { item ->
            l.text("${item.qty}x ${item.name}", bold = true, large = true)
            if (item.variant.isNotBlank()) l.text(item.variant, indent = 3)
            item.modifiers.forEach { l.text("+ $it", indent = 3) }
            if (item.note.isNotBlank()) l.text("! ${item.note}", bold = true, indent = 3)
        }
        l.divider()
        l.cut()
        return l.build()
    }
}

/** Close-shift summary for the drawer count and the owner (docs/PAYMENTS.md → Tutup shift). */
object ShiftSummaryRenderer {
    fun render(
        d: ShiftDoc,
        paper: Paper
    ): PrintJob {
        val l = Layout(paper)
        l.text("TUTUP SHIFT", Align.Center, bold = true, large = true)
        l.text(d.outletName, Align.Center)
        l.divider()
        l.row("Perangkat", d.deviceCode)
        l.row("Tanggal bisnis", d.businessDate)
        l.row("Buka", Labels.time(d.openedAtMillis, d.zone))
        l.row("Oleh", d.openedBy)
        l.row("Tutup", Labels.time(d.closedAtMillis, d.zone))
        l.row("Oleh", d.closedBy)
        l.divider()
        l.row("Pesanan lunas", d.paidOrders.toString())
        l.row("Pesanan void", d.voidedOrders.toString())
        d.methods.forEach { (code, amount, count) -> l.row("${Labels.method(code)} ($count)", formatRupiah(amount)) }
        if (d.refunds > 0) l.row("Refund (${d.refunds})", "-" + formatRupiah(d.refundTotal))
        l.divider()
        l.row("Modal awal", formatRupiah(d.openingCash))
        l.row("Penjualan tunai", formatRupiah(d.cashSales))
        if (d.cashRefunds > 0) l.row("Refund tunai", "-" + formatRupiah(d.cashRefunds))
        l.row("Kas masuk", formatRupiah(d.cashIn))
        l.row("Kas keluar", "-" + formatRupiah(d.cashOut))
        l.row("Seharusnya", formatRupiah(d.expectedCash), bold = true)
        l.row("Dihitung", formatRupiah(d.countedCash), bold = true)
        l.row("Selisih", formatRupiah(d.difference), bold = true)
        if (d.note.isNotBlank()) l.text("Catatan: ${d.note}")
        l.cut()
        return l.build()
    }
}

/** Shown by Test print in Settings: width ruler, accents, amounts and a cut. */
object TestPageRenderer {
    fun render(
        paper: Paper,
        printerName: String
    ): PrintJob {
        val l = Layout(paper)
        l.text("TEST PRINT", Align.Center, bold = true, large = true)
        l.text(printerName, Align.Center)
        l.text("1234567890".repeat(paper.columns / 10 + 1).take(paper.columns))
        l.row("Kopi Susu Gula Aren", formatRupiah(25_000))
        l.row("Total", formatRupiah(1_234_500), bold = true)
        l.text("Café crème - Rp12.000", Align.Center)
        l.text(ReceiptRenderer.POWERED_BY, Align.Center)
        l.cut()
        return l.build()
    }
}
