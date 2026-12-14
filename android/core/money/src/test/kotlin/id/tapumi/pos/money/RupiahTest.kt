package id.tapumi.pos.money

import org.junit.Assert.assertEquals
import org.junit.Test

class RupiahTest {
    @Test
    fun formatsWithDotThousands() {
        assertEquals("Rp0", formatRupiah(0))
        assertEquals("Rp500", formatRupiah(500))
        assertEquals("Rp25.000", formatRupiah(25_000))
        assertEquals("Rp1.234.567", formatRupiah(1_234_567))
        assertEquals("-Rp1.500", formatRupiah(-1_500))
        assertEquals("-Rp9.223.372.036.854.775.808", formatRupiah(Long.MIN_VALUE))
    }
}
