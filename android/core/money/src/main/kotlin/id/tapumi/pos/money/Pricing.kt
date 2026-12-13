package id.tapumi.pos.money

import java.math.BigInteger

/** Percent values are basis points (1000 = 10%); amounts are whole rupiah. */
enum class DiscountKind { Percent, Amount }

data class Discount(
    val kind: DiscountKind,
    val value: Long
)

/** The outlet's tax and service rules (docs/ORDERS.md → Urutan perhitungan). */
data class PriceSettings(
    val taxRateBp: Long,
    val taxInclusive: Boolean,
    val serviceRateBp: Long,
    val serviceTaxable: Boolean
)

/** One line; unitPrice is the Varian price plus its Tambahan. */
data class PriceLine(
    val unitPrice: Long,
    val qty: Long,
    val taxable: Boolean,
    val serviceApplies: Boolean,
    val discount: Discount? = null
)

data class LineAmounts(
    val gross: Long,
    val discount: Long,
    val orderDiscount: Long,
    val net: Long
)

/** Total is what the customer owes before cash rounding. */
data class PriceResult(
    val lines: List<LineAmounts>,
    val gross: Long,
    val discountTotal: Long,
    val subtotal: Long,
    val service: Long,
    val tax: Long,
    val total: Long
)

/** Same algorithm as Go internal/core/money, checked against testdata/pricing_vectors.json. */
object Pricing {
    private val TWO = BigInteger.TWO

    /** round_half_up(a*b/c) for a, b ≥ 0 and c > 0, without overflow. */
    fun mulDivRound(
        a: Long,
        b: Long,
        c: Long
    ): Long {
        val n = BigInteger.valueOf(a).multiply(BigInteger.valueOf(b)).multiply(TWO).add(BigInteger.valueOf(c))
        return n.divide(BigInteger.valueOf(c).multiply(TWO)).toLong()
    }

    private fun mulDivFloor(
        a: Long,
        b: Long,
        c: Long
    ): Long =
        BigInteger
            .valueOf(a)
            .multiply(BigInteger.valueOf(b))
            .divide(BigInteger.valueOf(c))
            .toLong()

    private fun discountOf(
        base: Long,
        d: Discount?
    ): Long {
        if (d == null || base <= 0 || d.value <= 0) return 0
        val v = if (d.kind == DiscountKind.Percent) mulDivRound(base, d.value, 10000) else d.value
        return minOf(v, base)
    }

    fun price(
        settings: PriceSettings,
        lines: List<PriceLine>,
        orderDiscount: Discount? = null
    ): PriceResult {
        val gross = lines.map { it.unitPrice * it.qty }
        val lineDisc = lines.mapIndexed { i, l -> discountOf(gross[i], l.discount) }
        val net = LongArray(lines.size) { gross[it] - lineDisc[it] }
        val sumNet = net.sum()
        val shares = LongArray(lines.size)
        val od = discountOf(sumNet, orderDiscount)
        if (od > 0) {
            var largest = 0
            for (i in lines.indices) {
                shares[i] = mulDivFloor(od, net[i], sumNet)
                if (net[i] > net[largest]) largest = i
            }
            shares[largest] += od - shares.sum()
            for (i in lines.indices) net[i] -= shares[i]
        }
        var serviceBase = 0L
        var taxBase = 0L
        lines.forEachIndexed { i, l ->
            if (l.serviceApplies) serviceBase += net[i]
            if (l.taxable) taxBase += net[i]
        }
        val subtotal = net.sum()
        val service = mulDivRound(serviceBase, settings.serviceRateBp, 10000)
        if (settings.serviceTaxable) taxBase += service
        val tax: Long
        val total: Long
        if (settings.taxInclusive) {
            tax = if (settings.taxRateBp > 0) taxBase - mulDivRound(taxBase, 10000, 10000 + settings.taxRateBp) else 0
            total = subtotal + service
        } else {
            tax = mulDivRound(taxBase, settings.taxRateBp, 10000)
            total = subtotal + service + tax
        }
        val grossSum = gross.sum()
        return PriceResult(
            lines = lines.indices.map { LineAmounts(gross[it], lineDisc[it], shares[it], net[it]) },
            gross = grossSum,
            discountTotal = grossSum - subtotal,
            subtotal = subtotal,
            service = service,
            tax = tax,
            total = total
        )
    }

    /** Cash rounding at payment (step 7); never rounds a positive amount down to zero. */
    fun cashRound(
        due: Long,
        unit: Long,
        mode: String
    ): Long {
        if (unit <= 0 || mode == "none" || due <= 0) return due
        val r = if (mode == "down") due / unit * unit else mulDivRound(due, 1, unit) * unit
        return if (r == 0L) due else r
    }
}
