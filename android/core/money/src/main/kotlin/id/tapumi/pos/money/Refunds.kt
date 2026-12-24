package id.tapumi.pos.money

import java.math.BigInteger

/** One sold line as the refund sees it: what is left of its price after discounts, and its tax and service flags. */
data class RefundBase(
    val net: Long,
    val qty: Long,
    val taxable: Boolean,
    val serviceApplies: Boolean
)

/** How much of a paid order each item is worth when it comes back (docs/ORDERS.md → Refund). */
object Refunds {
    private val BP = BigInteger.valueOf(10_000)

    /**
     * Splits what the customer paid over the lines, each with its own service and tax; the shares add up to paid exactly.
     */
    fun shares(
        settings: PriceSettings,
        paid: Long,
        lines: List<RefundBase>
    ): List<Long> {
        val weights = lines.map { weight(settings, it) }
        val sum = weights.fold(BigInteger.ZERO, BigInteger::add)
        if (sum.signum() == 0) return lines.map { 0L }
        // running totals are floored, so rounding never adds or loses a rupiah
        var running = BigInteger.ZERO
        var given = 0L
        return weights.map { w ->
            running += w
            val upTo = (BigInteger.valueOf(paid) * running / sum).toLong()
            (upTo - given).also { given = upTo }
        }
    }

    /** Net price plus its service and tax, scaled by 10^8 to stay exact. */
    private fun weight(
        s: PriceSettings,
        l: RefundBase
    ): BigInteger {
        val net = BigInteger.valueOf(l.net)
        val service = if (l.serviceApplies) net * BigInteger.valueOf(s.serviceRateBp) else BigInteger.ZERO
        var w = net * BP * BP + service * BP
        if (!s.taxInclusive) {
            val rate = BigInteger.valueOf(s.taxRateBp)
            if (l.taxable) w += net * BP * rate
            if (s.serviceTaxable) w += service * rate
        }
        return w
    }

    /** Worth of qty pieces after already pieces went back earlier; returning every piece gives the whole share. */
    fun amount(
        share: Long,
        lineQty: Long,
        already: Long,
        qty: Long
    ): Long {
        require(lineQty > 0 && already >= 0 && qty >= 0 && already + qty <= lineQty)
        return part(share, already + qty, lineQty) - part(share, already, lineQty)
    }

    private fun part(
        share: Long,
        n: Long,
        of: Long
    ): Long = (BigInteger.valueOf(share) * BigInteger.valueOf(n) / BigInteger.valueOf(of)).toLong()
}
