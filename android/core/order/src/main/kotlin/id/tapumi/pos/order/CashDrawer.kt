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
}
