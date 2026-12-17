package id.tapumi.pos.order

/** Expected cash in the drawer at close (docs/PAYMENTS.md → Close shift step 2). */
object CashDrawer {
    data class Movements(
        val openingCash: Long,
        val cashSales: Long,
        val cashRefunds: Long,
        val cashIn: Long,
        val cashOut: Long
    )

    /** cashSales is cash applied to orders, i.e. tendered minus change. */
    fun expected(m: Movements): Long = m.openingCash + m.cashSales - m.cashRefunds + m.cashIn - m.cashOut

    fun difference(
        counted: Long,
        expected: Long
    ): Long = counted - expected

    /** Rupiah notes and coins the close-shift count offers, largest first. */
    val DENOMINATIONS = listOf(100_000L, 50_000L, 20_000L, 10_000L, 5_000L, 2_000L, 1_000L, 500L, 200L, 100L)

    /** Total of a per-denomination count; only this total is stored, the pieces are a counting aid. */
    fun counted(pieces: List<Long>): Long {
        require(pieces.size == DENOMINATIONS.size && pieces.all { it >= 0 })
        return DENOMINATIONS.zip(pieces).sumOf { (value, n) -> value * n }
    }
}
