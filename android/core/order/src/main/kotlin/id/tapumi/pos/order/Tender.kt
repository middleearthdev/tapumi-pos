package id.tapumi.pos.order

import id.tapumi.pos.money.Pricing

/** Payment methods of docs/PAYMENTS.md; non-cash methods are only recorded, never processed. */
enum class PaymentMethod(
    val code: String
) {
    Cash("cash"),
    QrisStatic("qris_static"),
    CardDebit("card_debit"),
    CardCredit("card_credit"),
    Transfer("transfer")
    ;

    companion object {
        fun of(code: String): PaymentMethod? = entries.firstOrNull { it.code == code }
    }
}

/** Paying an order in full with one method; a bill is never divided over methods (docs/PAYMENTS.md → Metode). */
object Tender {
    /** One recorded payment: amount applied to the order, cash handed over, change given. */
    data class Applied(
        val method: PaymentMethod,
        val amount: Long,
        val tendered: Long,
        val change: Long,
        val rounding: Long
    )

    sealed interface Result {
        data class Ok(
            val payment: Applied
        ) : Result

        /** Less money than the bill; there are no partial payments. */
        data object NotEnough : Result

        data object NothingDue : Result

        data object InvalidAmount : Result
    }

    /** Due for a cash payment of the whole rest, after outlet cash rounding (docs/ORDERS.md step 7). */
    fun cashDue(
        remaining: Long,
        roundingUnit: Long,
        roundingMode: String
    ): Long = Pricing.cashRound(remaining, roundingUnit, roundingMode)

    /** Settles what is due. Only cash may be more than the bill, the rest is change; non-cash is exactly the bill. */
    fun apply(
        remaining: Long,
        method: PaymentMethod,
        tendered: Long,
        roundingUnit: Long = 0,
        roundingMode: String = "none"
    ): Result {
        if (remaining <= 0) return Result.NothingDue
        if (tendered <= 0) return Result.InvalidAmount
        if (method != PaymentMethod.Cash) {
            return when {
                tendered < remaining -> Result.NotEnough
                tendered > remaining -> Result.InvalidAmount
                else -> Result.Ok(Applied(method, tendered, tendered, 0, 0))
            }
        }
        val due = cashDue(remaining, roundingUnit, roundingMode)
        if (tendered < due) return Result.NotEnough
        return Result.Ok(Applied(method, due, tendered, tendered - due, due - remaining))
    }

    /** Quick cash buttons: exact amount, then the next common banknote totals above it. */
    fun quickCash(due: Long): List<Long> {
        if (due <= 0) return emptyList()
        val notes = listOf(2_000L, 5_000L, 10_000L, 20_000L, 50_000L, 100_000L)
        val out = sortedSetOf(due)
        for (n in notes) {
            val up = (due + n - 1) / n * n
            if (up > due) out += up
        }
        return out.take(4)
    }
}
