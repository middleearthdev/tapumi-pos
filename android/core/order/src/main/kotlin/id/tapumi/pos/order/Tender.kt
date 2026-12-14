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

/** Paying the remaining amount of an order, possibly in several tenders (split). */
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
            val payment: Applied,
            val settled: Boolean
        ) : Result

        /** Non-cash cannot exceed what is still due; cash may, the rest is change. */
        data object MoreThanDue : Result

        data object NothingDue : Result

        data object InvalidAmount : Result
    }

    /** Due for a cash payment of the whole rest, after outlet cash rounding (docs/ORDERS.md step 7). */
    fun cashDue(
        remaining: Long,
        roundingUnit: Long,
        roundingMode: String
    ): Long = Pricing.cashRound(remaining, roundingUnit, roundingMode)

    /**
     * Applies one tender to what is still due. Cash covering the rest is rounded; a partial cash
     * payment is not rounded because rounding only happens once on the final cash amount.
     */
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
            if (tendered > remaining) return Result.MoreThanDue
            return Result.Ok(Applied(method, tendered, tendered, 0, 0), tendered == remaining)
        }
        val due = cashDue(remaining, roundingUnit, roundingMode)
        if (tendered >= due) {
            return Result.Ok(Applied(method, due, tendered, tendered - due, due - remaining), true)
        }
        return Result.Ok(Applied(method, tendered, tendered, 0, 0), false)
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
