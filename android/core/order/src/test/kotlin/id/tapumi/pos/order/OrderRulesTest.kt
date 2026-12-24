package id.tapumi.pos.order

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@Serializable
private data class CashCase(
    val name: String,
    val openingCash: Long,
    val cashSales: Long,
    val cashRefunds: Long,
    val cashIn: Long,
    val cashOut: Long,
    val counted: Long,
    val expected: Long,
    val difference: Long
)

class OrderRulesTest {
    @Test
    fun expectedCashMatchesGo() {
        val raw = File(System.getProperty("pos.testdata"), "cash_vectors.json").readText()
        val cases = Json.decodeFromString<List<CashCase>>(raw)
        assertTrue(cases.isNotEmpty())
        for (c in cases) {
            val e = CashDrawer.expected(CashDrawer.Movements(c.openingCash, c.cashSales, c.cashRefunds, c.cashIn, c.cashOut))
            assertEquals(c.name, c.expected, e)
            assertEquals(c.name, c.difference, CashDrawer.difference(c.counted, e))
        }
    }

    @Test
    fun countedCashAddsEveryDenomination() {
        val pieces = listOf(6L, 8, 12, 9, 7, 3, 4, 5, 0, 0)
        assertEquals(1_377_500L, CashDrawer.counted(pieces))
        assertEquals(0L, CashDrawer.counted(List(CashDrawer.DENOMINATIONS.size) { 0L }))
        assertEquals(100L, CashDrawer.counted(List(9) { 0L } + 1L))
    }

    @Test(expected = IllegalArgumentException::class)
    fun countedCashRejectsNegativePieces() {
        CashDrawer.counted(listOf(-1L) + List(9) { 0L })
    }

    @Test
    fun uuid7IsVersion7AndSortedWithinOneMillisecond() {
        val gen = Uuid7({ 1_765_600_000_000L })
        val ids = List(5000) { gen.next() }
        assertEquals(ids.sorted(), ids)
        assertEquals(ids.size, ids.toSet().size)
        for (id in ids.take(3)) {
            assertTrue(id, Regex("^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$").matches(id))
        }
    }

    @Test
    fun uuid7SortsAcrossTime() {
        var now = 1_000L
        val gen = Uuid7({ now })
        val a = gen.next()
        now = 2_000L
        val b = gen.next()
        assertTrue(a < b)
    }

    private val sugar =
        ModifierGroup(
            "g1",
            "Level gula",
            1,
            1,
            listOf(ModifierOption("m1", "Normal", 0, true), ModifierOption("m2", "Less", 0, true))
        )
    private val topping =
        ModifierGroup(
            "g2",
            "Topping",
            0,
            2,
            listOf(
                ModifierOption("t1", "Boba", 5000, true),
                ModifierOption("t2", "Jelly", 4000, true),
                ModifierOption("t3", "Cheese", 7000, false)
            )
        )

    @Test
    fun requiredGroupMustBeChosen() {
        val problems = Modifiers.validate(listOf(sugar, topping), emptyMap())
        assertEquals(listOf(Modifiers.Problem.TooFew("g1", 1)), problems)
        assertTrue(Modifiers.validate(listOf(sugar, topping), mapOf("g1" to setOf("m2"))).isEmpty())
    }

    @Test
    fun tooManyAndUnavailableAreRejected() {
        val chosen = mapOf("g1" to setOf("m1"), "g2" to setOf("t1", "t2", "t3"))
        val problems = Modifiers.validate(listOf(sugar, topping), chosen)
        assertTrue(Modifiers.Problem.TooMany("g2", 2) in problems)
        assertTrue(Modifiers.Problem.Unavailable("t3") in problems)
    }

    @Test
    fun singleChoiceReplacesAndMultiChoiceStopsAtMax() {
        assertEquals(setOf("m2"), Modifiers.toggle(sugar, setOf("m1"), "m2"))
        assertEquals(setOf("t1", "t2"), Modifiers.toggle(topping, setOf("t1", "t2"), "t3"))
        assertEquals(setOf("t2"), Modifiers.toggle(topping, setOf("t1", "t2"), "t1"))
    }

    @Test
    fun unitPriceIsVariantPlusTambahan() {
        val chosen = mapOf("g1" to setOf("m1"), "g2" to setOf("t1", "t2"))
        assertEquals(27_000L, Modifiers.unitPrice(18_000, listOf(sugar, topping), chosen))
    }

    @Test
    fun cashGivesChangeAndRoundsOnlyTheFinalCashAmount() {
        val r = Tender.apply(45_550, PaymentMethod.Cash, 50_000, 500, "down") as Tender.Result.Ok
        assertEquals(Tender.Applied(PaymentMethod.Cash, 45_500, 50_000, 4_500, -50), r.payment)
        assertTrue(r.settled)
        val partial = Tender.apply(45_550, PaymentMethod.Cash, 20_000, 500, "down") as Tender.Result.Ok
        assertEquals(Tender.Applied(PaymentMethod.Cash, 20_000, 20_000, 0, 0), partial.payment)
        assertFalse(partial.settled)
    }

    @Test
    fun splitTenderNonCashCannotExceedDue() {
        assertEquals(Tender.Result.MoreThanDue, Tender.apply(30_000, PaymentMethod.QrisStatic, 30_001))
        val qris = Tender.apply(30_000, PaymentMethod.QrisStatic, 20_000) as Tender.Result.Ok
        assertFalse(qris.settled)
        val rest = Tender.apply(10_000, PaymentMethod.Cash, 10_000) as Tender.Result.Ok
        assertTrue(rest.settled)
        assertEquals(Tender.Result.NothingDue, Tender.apply(0, PaymentMethod.Cash, 1_000))
        assertEquals(Tender.Result.InvalidAmount, Tender.apply(1_000, PaymentMethod.Cash, 0))
    }

    @Test
    fun quickCashStartsWithExactAmount() {
        assertEquals(listOf(43_000L, 44_000L, 45_000L, 50_000L), Tender.quickCash(43_000))
        assertEquals(listOf(50_000L, 60_000L, 100_000L), Tender.quickCash(50_000))
    }

    private fun policy(
        types: List<String> = listOf("dine_in", "take_away"),
        name: String = "optional",
        preset: String = "kitchen"
    ) = RegisterPolicy(preset, types, name, PaymentMethod.entries, 1000, 100_000, true)

    @Test
    fun registerAsksOnlyWhenNeeded() {
        assertTrue(policy().asksOrderType)
        assertFalse(policy(types = listOf("take_away")).asksOrderType)
        assertEquals("take_away", policy(types = listOf("take_away")).defaultOrderType)
        assertFalse(policy(name = "off").asksName)
        assertTrue(policy(name = "required").requiresName)
        assertTrue(policy().usesQueue)
        assertTrue(policy(preset = "quick").returnsAfterPay)
        assertFalse(policy(preset = "quick").usesQueue)
    }

    @Test
    fun managerPinAboveLimits() {
        val p = policy()
        assertFalse(p.discountNeedsManager(1000, null, 50_000))
        assertTrue(p.discountNeedsManager(1001, null, 50_000))
        assertFalse(p.discountNeedsManager(null, 5_000, 50_000))
        assertTrue(p.discountNeedsManager(null, 5_001, 50_000))
        assertFalse(p.cashOutNeedsManager(100_000))
        assertTrue(p.cashOutNeedsManager(100_001))
        assertTrue(policy().copy(manualDiscountLimitBp = 0).discountNeedsManager(null, 1, 50_000))
        assertTrue(RegisterPolicy.isManager("owner") && RegisterPolicy.isManager("manager"))
        assertFalse(RegisterPolicy.isManager("cashier"))
    }
}
