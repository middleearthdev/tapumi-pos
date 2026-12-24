package id.tapumi.pos.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RefundsTest {
    private val exclusive = PriceSettings(taxRateBp = 1000, taxInclusive = false, serviceRateBp = 500, serviceTaxable = true)

    @Test
    fun eachLineCarriesItsOwnServiceAndTax() {
        // 50.000 with service and tax = 57.750; 15.000 with tax only = 16.500
        val lines = listOf(RefundBase(50_000, 2, true, true), RefundBase(15_000, 1, true, false))
        assertEquals(listOf(57_750L, 16_500L), Refunds.shares(exclusive, 74_250, lines))
    }

    @Test
    fun untaxedLineGetsNoTaxBack() {
        val s = exclusive.copy(serviceRateBp = 0)
        val lines = listOf(RefundBase(10_000, 1, true, false), RefundBase(10_000, 1, false, false))
        assertEquals(listOf(11_000L, 10_000L), Refunds.shares(s, 21_000, lines))
    }

    @Test
    fun inclusivePricesComeBackAsPaid() {
        val s = exclusive.copy(taxInclusive = true, serviceRateBp = 0)
        val lines = listOf(RefundBase(25_000, 1, true, false), RefundBase(18_000, 1, false, false))
        assertEquals(listOf(25_000L, 18_000L), Refunds.shares(s, 43_000, lines))
    }

    @Test
    fun sharesAddUpToWhatWasPaidAfterCashRounding() {
        val lines = listOf(RefundBase(33_333, 3, true, true), RefundBase(7_777, 1, false, true), RefundBase(1, 1, true, false))
        for (paid in listOf(1L, 47_000L, 47_123L, 98_765_432_100L)) {
            assertEquals(paid, Refunds.shares(exclusive, paid, lines).sum())
        }
    }

    @Test
    fun freeOrderHasNothingToGiveBack() {
        assertEquals(listOf(0L), Refunds.shares(exclusive, 0, listOf(RefundBase(0, 1, true, true))))
    }

    @Test
    fun piecesReturnedOneByOneGiveTheWholeShare() {
        val parts = (0L until 3L).map { Refunds.amount(share = 10_000, lineQty = 3, already = it, qty = 1) }
        assertEquals(10_000L, parts.sum())
        assertEquals(10_000L, Refunds.amount(10_000, 3, 0, 3))
        assertThrows(IllegalArgumentException::class.java) { Refunds.amount(10_000, 3, 2, 2) }
    }
}
