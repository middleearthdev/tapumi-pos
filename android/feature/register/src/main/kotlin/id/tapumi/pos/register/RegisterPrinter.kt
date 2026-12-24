package id.tapumi.pos.register

import id.tapumi.pos.sales.Sales
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** What the register asks of the printers; implemented in the app over core/printer-android. Never blocks a sale. */
interface RegisterPrinter {
    /** Receipt printing right after payment; when false the cashier presses Print receipt. */
    val autoPrint: Boolean

    /** Text of the last failed print, null when everything came out. */
    val failure: Flow<String?>

    /** After full payment: receipt when automatic, kitchen ticket for what the kitchen lacks, drawer for cash. */
    suspend fun afterPay(
        orderId: String,
        kitchen: Sales.KitchenSend?,
        paidCash: Boolean
    )

    suspend fun receipt(
        orderId: String,
        copy: Boolean
    )

    /** New, add-on (TAMBAHAN) or BATAL ticket. */
    suspend fun kitchen(send: Sales.KitchenSend)

    suspend fun shiftClosed(shiftId: String)

    /** Refund slip, always printed; a cash refund also opens the drawer. */
    suspend fun refund(
        refundId: String,
        cash: Boolean
    )

    /** Cash in/out opens the drawer when the outlet setting allows; No sale always does. */
    suspend fun openDrawer(noSale: Boolean)

    suspend fun retry()

    fun dismiss()

    /** No printer at all: register previews and tests. */
    object None : RegisterPrinter {
        override val autoPrint = false
        override val failure: Flow<String?> = flowOf(null)

        override suspend fun afterPay(
            orderId: String,
            kitchen: Sales.KitchenSend?,
            paidCash: Boolean
        ) = Unit

        override suspend fun receipt(
            orderId: String,
            copy: Boolean
        ) = Unit

        override suspend fun kitchen(send: Sales.KitchenSend) = Unit

        override suspend fun shiftClosed(shiftId: String) = Unit

        override suspend fun refund(
            refundId: String,
            cash: Boolean
        ) = Unit

        override suspend fun openDrawer(noSale: Boolean) = Unit

        override suspend fun retry() = Unit

        override fun dismiss() = Unit
    }
}
