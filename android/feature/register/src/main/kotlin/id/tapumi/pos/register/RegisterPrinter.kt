package id.tapumi.pos.register

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** What the register asks of the printers; implemented in the app over core/printer-android. Never blocks a sale. */
interface RegisterPrinter {
    /** Receipt printing right after payment; when false the cashier presses Print receipt. */
    val autoPrint: Boolean

    /** Text of the last failed print, null when everything came out. */
    val failure: Flow<String?>

    /** After full payment: receipt when automatic, kitchen ticket for a new kitchen order, drawer for cash. */
    suspend fun afterPay(
        orderId: String,
        kitchenTicket: Boolean,
        paidCash: Boolean
    )

    suspend fun receipt(
        orderId: String,
        copy: Boolean
    )

    suspend fun kitchenTicket(orderId: String)

    suspend fun shiftClosed(shiftId: String)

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
            kitchenTicket: Boolean,
            paidCash: Boolean
        ) = Unit

        override suspend fun receipt(
            orderId: String,
            copy: Boolean
        ) = Unit

        override suspend fun kitchenTicket(orderId: String) = Unit

        override suspend fun shiftClosed(shiftId: String) = Unit

        override suspend fun openDrawer(noSale: Boolean) = Unit

        override suspend fun retry() = Unit

        override fun dismiss() = Unit
    }
}
