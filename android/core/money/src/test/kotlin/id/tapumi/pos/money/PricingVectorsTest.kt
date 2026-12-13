package id.tapumi.pos.money

import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@Serializable
private data class VDiscount(
    val kind: String,
    val value: Long
)

@Serializable
private data class VSettings(
    val taxRateBp: Long,
    val taxInclusive: Boolean,
    val serviceRateBp: Long,
    val serviceTaxable: Boolean
)

@Serializable
private data class VLine(
    val unitPrice: Long,
    val qty: Long,
    val taxable: Boolean,
    val serviceApplies: Boolean,
    val discount: VDiscount? = null
)

@Serializable
private data class VLineResult(
    val gross: Long,
    val discount: Long,
    val orderDiscount: Long,
    val net: Long
)

@Serializable
private data class VResult(
    val lines: List<VLineResult>,
    val gross: Long,
    val discountTotal: Long,
    val subtotal: Long,
    val service: Long,
    val tax: Long,
    val total: Long
)

@Serializable
private data class VPricing(
    val name: String,
    val settings: VSettings,
    val lines: List<VLine>,
    val orderDiscount: VDiscount? = null,
    val expect: VResult
)

@Serializable
private data class VRounding(
    val due: Long,
    val unit: Long,
    val mode: String,
    val expect: Long
)

@Serializable
private data class Vectors(
    val pricing: List<VPricing>,
    val cashRounding: List<VRounding>
)

@Serializable
private data class VBizDay(
    val note: String,
    val utc: String,
    val zone: String,
    val startsAt: String,
    val want: String
)

private fun testdata(name: String) = File(System.getProperty("pos.testdata"), name).readText()

private fun VDiscount.toDiscount() = Discount(if (kind == "percent") DiscountKind.Percent else DiscountKind.Amount, value)

class PricingVectorsTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val vectors = json.decodeFromString<Vectors>(testdata("pricing_vectors.json"))

    @Test
    fun pricingMatchesGoAndReference() {
        assertTrue(vectors.pricing.isNotEmpty())
        for (v in vectors.pricing) {
            val s = v.settings
            val got =
                Pricing.price(
                    PriceSettings(s.taxRateBp, s.taxInclusive, s.serviceRateBp, s.serviceTaxable),
                    v.lines.map { PriceLine(it.unitPrice, it.qty, it.taxable, it.serviceApplies, it.discount?.toDiscount()) },
                    v.orderDiscount?.toDiscount()
                )
            val e = v.expect
            val want =
                PriceResult(
                    e.lines.map { LineAmounts(it.gross, it.discount, it.orderDiscount, it.net) },
                    e.gross,
                    e.discountTotal,
                    e.subtotal,
                    e.service,
                    e.tax,
                    e.total
                )
            assertEquals(v.name, want, got)
        }
    }

    @Test
    fun cashRoundingMatches() {
        for (r in vectors.cashRounding) assertEquals("$r", r.expect, Pricing.cashRound(r.due, r.unit, r.mode))
    }

    @Test
    fun businessDayMatchesGo() {
        val cases = json.decodeFromString<List<VBizDay>>(testdata("bizday_vectors.json"))
        assertTrue(cases.isNotEmpty())
        for (c in cases) {
            assertEquals(c.note, c.want, BusinessDay.date(Instant.parse(c.utc).toEpochMilli(), c.zone, c.startsAt).toString())
        }
    }

    @Test
    fun receiptNumberFormat() {
        assertEquals("A1-261213-0042", BusinessDay.receiptNumber("A1", LocalDate.of(2026, 12, 13), 42))
        assertEquals("B3-270101-1234", BusinessDay.receiptNumber("B3", LocalDate.of(2027, 1, 1), 1234))
    }
}
