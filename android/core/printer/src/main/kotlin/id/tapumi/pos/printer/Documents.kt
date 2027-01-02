package id.tapumi.pos.printer

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Outlet text at the top of every receipt (docs/ORDERS.md → Struk). */
data class ReceiptHeader(
    val outletName: String,
    val address: String = "",
    val taxNumber: String = "",
    val headerText: String = "",
    val footerText: String = ""
)

data class ReceiptItem(
    val qty: Long,
    val name: String,
    val variant: String,
    /** Tambahan as "name" to its price per unit. */
    val modifiers: List<Pair<String, Long>>,
    val note: String,
    val gross: Long,
    val lineDiscount: Long,
    /** Preset name; empty for a manual discount. */
    val discountName: String = ""
)

data class ReceiptPayment(
    val method: String,
    val amount: Long,
    val tendered: Long,
    val change: Long,
    val reference: String
)

enum class ReceiptKind { Sale, Copy, Void }

/** How items print on the receipt (docs/PRINTING.md); the outlet picks one in the backoffice. */
enum class ItemLayout {
    Compact,
    Detailed,
    Itemized
    ;

    companion object {
        fun of(code: String) = entries.find { it.name.equals(code, ignoreCase = true) } ?: Compact
    }
}

data class ReceiptDoc(
    val header: ReceiptHeader,
    val kind: ReceiptKind,
    val receiptNo: String,
    val atMillis: Long,
    val zone: ZoneId,
    val cashier: String,
    val orderType: String,
    val customerName: String,
    val queueNo: Int?,
    val items: List<ReceiptItem>,
    val gross: Long,
    val discountTotal: Long,
    val service: Long,
    val serviceRateBp: Int,
    val tax: Long,
    val taxLabel: String,
    val taxRateBp: Int,
    val taxInclusive: Boolean,
    val total: Long,
    val rounding: Long,
    val payments: List<ReceiptPayment>,
    val voidReason: String = "",
    /** Preset name; empty for a manual discount. */
    val discountName: String = "",
    val itemLayout: ItemLayout = ItemLayout.Compact
)

enum class TicketKind { New, Add, Void, Moved }

data class KitchenItem(
    val qty: Long,
    val name: String,
    val variant: String,
    val modifiers: List<String>,
    val note: String
)

data class KitchenTicketDoc(
    val kind: TicketKind,
    val receiptNo: String,
    val queueNo: Int?,
    val orderType: String,
    val customerName: String,
    val atMillis: Long,
    val zone: ZoneId,
    val items: List<KitchenItem>,
    /** Old queue number and name on a PINDAH ticket. */
    val movedFrom: String = ""
)

data class ShiftDoc(
    val outletName: String,
    val deviceCode: String,
    val businessDate: String,
    val openedBy: String,
    val openedAtMillis: Long,
    val closedBy: String,
    val closedAtMillis: Long,
    val zone: ZoneId,
    val openingCash: Long,
    val cashSales: Long,
    val cashIn: Long,
    val cashOut: Long,
    val expectedCash: Long,
    val countedCash: Long,
    val difference: Long,
    /** Method code to total and count, as recorded. */
    val methods: List<Triple<String, Long, Int>>,
    val paidOrders: Int,
    val voidedOrders: Int,
    val note: String,
    val cashRefunds: Long = 0,
    val refunds: Int = 0,
    val refundTotal: Long = 0
)

data class RefundItem(
    val qty: Long,
    val name: String,
    val variant: String,
    val amount: Long
)

/** Proof of money given back; names the receipt of the sale it belongs to. */
data class RefundDoc(
    val header: ReceiptHeader,
    val receiptNo: String,
    val soldAtMillis: Long,
    val atMillis: Long,
    val zone: ZoneId,
    val cashier: String,
    val approvedBy: String,
    val customerName: String,
    /** Empty for a refund by amount. */
    val items: List<RefundItem>,
    val method: String,
    val reference: String,
    val amount: Long,
    val reason: String
)

/** Indonesian labels printed on paper; codes come from the contract. */
object Labels {
    fun orderType(code: String) =
        when (code) {
            "dine_in" -> "Makan di tempat"
            "take_away" -> "Dibawa pulang"
            else -> code
        }

    fun method(code: String) =
        when (code) {
            "cash" -> "Tunai"
            "qris_static" -> "QRIS"
            "card_debit" -> "Debit"
            "card_credit" -> "Kredit"
            "transfer" -> "Transfer"
            else -> code
        }

    /** 1000 basis points → "10%", 1050 → "10,5%". */
    fun rate(bp: Int): String {
        val whole = bp / 100
        val frac = bp % 100
        return if (frac == 0) "$whole%" else "$whole," + frac.toString().padStart(2, '0').trimEnd('0') + "%"
    }

    private val stamp = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

    fun time(
        millis: Long,
        zone: ZoneId
    ): String = stamp.format(Instant.ofEpochMilli(millis).atZone(zone))
}
