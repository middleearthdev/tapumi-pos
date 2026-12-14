package id.tapumi.pos.money

/** Formats whole rupiah as on receipts and screens: Rp25.000, -Rp1.500 (docs/PRINTING.md). */
fun formatRupiah(amount: Long): String {
    val digits = if (amount == Long.MIN_VALUE) "9223372036854775808" else kotlin.math.abs(amount).toString()
    val grouped = digits.reversed().chunked(3).joinToString(".").reversed()
    return if (amount < 0) "-Rp$grouped" else "Rp$grouped"
}
