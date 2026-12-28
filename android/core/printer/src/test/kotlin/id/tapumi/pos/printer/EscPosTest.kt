package id.tapumi.pos.printer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class EscPosTest {
    @Test
    fun encodesTextStylesCutAndDrawer() {
        val job =
            PrintJob(
                Paper.Mm58,
                listOf(
                    PrintLine.OpenDrawer,
                    PrintLine.Text("Hi", Align.Center, bold = true, large = true),
                    PrintLine.Feed(3),
                    PrintLine.Cut
                )
            )
        val expected =
            byteArrayOf(0x1B, 0x40) +
                byteArrayOf(0x1B, 0x70, 0, 25, 250.toByte()) +
                byteArrayOf(0x1B, 0x61, 1, 0x1B, 0x45, 1, 0x1D, 0x21, 0x11, 'H'.code.toByte(), 'i'.code.toByte(), 0x0A) +
                byteArrayOf(0x1B, 0x64, 3) +
                byteArrayOf(0x1D, 0x56, 66, 0)
        assertArrayEquals(expected, EscPos.encode(job))
    }

    @Test
    fun logoIsCenteredOnThePaperBetweenTextLines() {
        val layout = Layout(Paper.Mm58)
        layout.image(Bitmap1(8, 1).also { for (x in 0 until 8) it[x, 0] = true })
        layout.text("Hi")
        val bytes = EscPos.encode(layout.build())
        // init, GS v 0 with 48 bytes per row and 1 row, then the text
        assertArrayEquals(byteArrayOf(0x1B, 0x40, 0x1D, 0x76, 0x30, 0, 48, 0, 1, 0), bytes.copyOf(10))
        val row = bytes.copyOfRange(10, 58)
        assertEquals(0x0F.toByte(), row[23])
        assertEquals(0xF0.toByte(), row[24])
        assertEquals(2, row.count { it != 0.toByte() })
        assertEquals('i'.code.toByte(), bytes[bytes.size - 2])
    }

    @Test
    fun ditherKeepsBlackAndWhiteAndMixesGray() {
        val pure = Dither.toDots(2, 1, intArrayOf(0, 255))
        assertEquals(listOf(true, false), listOf(pure[0, 0], pure[1, 0]))
        val gray = Dither.toDots(16, 16, IntArray(256) { 128 })
        val black = (0 until 256).count { gray[it % 16, it / 16] }
        assertEquals(128.0, black.toDouble(), 16.0)
    }

    @Test
    fun rasterPacksEightPixelsPerByteInBands() {
        val img = Bitmap1(10, 130)
        img[0, 0] = true
        img[9, 129] = true
        val bytes = EscPosRaster.encode(img, cut = false, openDrawer = false)
        // init, then band 1 (128 rows) and band 2 (2 rows), 2 bytes per row
        assertEquals(2 + (8 + 128 * 2) + (8 + 2 * 2), bytes.size)
        assertEquals(0x80.toByte(), bytes[2 + 8])
        assertArrayEquals(byteArrayOf(0x1D, 0x76, 0x30, 0, 2, 0, 2, 0), bytes.copyOfRange(2 + 8 + 256, 2 + 8 + 256 + 8))
        assertEquals(0x40.toByte(), bytes.last())
    }
}
