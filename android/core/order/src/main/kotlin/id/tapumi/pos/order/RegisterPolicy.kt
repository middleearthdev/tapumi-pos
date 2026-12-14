package id.tapumi.pos.order

/** What the register asks and when a manager PIN is needed, from outlet settings (docs/PRODUCT.md). */
data class RegisterPolicy(
    val counterPreset: String,
    val orderTypes: List<String>,
    val orderName: String,
    val paymentMethods: List<PaymentMethod>,
    val manualDiscountLimitBp: Long,
    val cashOutLimit: Long,
    val blindClose: Boolean
) {
    /** Ask only when the answer is not always the same. */
    val asksOrderType: Boolean get() = orderTypes.size > 1

    val defaultOrderType: String get() = orderTypes.firstOrNull() ?: "take_away"

    val asksName: Boolean get() = orderName != "off"

    val requiresName: Boolean get() = orderName == "required"

    /** Kitchen preset: queue number, kitchen ticket and the Diproses/Siap list. */
    val usesQueue: Boolean get() = counterPreset == "kitchen"

    /** Quick preset goes straight back to a new order after payment. */
    val returnsAfterPay: Boolean get() = counterPreset == "quick"

    fun discountNeedsManager(
        percentBp: Long?,
        amount: Long?,
        base: Long
    ): Boolean {
        val bp =
            percentBp ?: when {
                amount == null || amount <= 0 -> 0
                base <= 0 -> 10_000
                else -> (amount * 10_000 + base - 1) / base
            }
        return bp > manualDiscountLimitBp
    }

    fun cashOutNeedsManager(amount: Long): Boolean = amount > cashOutLimit

    companion object {
        fun isManager(role: String): Boolean = role == "owner" || role == "manager"
    }
}
