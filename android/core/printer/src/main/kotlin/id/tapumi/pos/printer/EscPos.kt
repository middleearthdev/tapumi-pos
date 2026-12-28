package id.tapumi.pos.printer

import java.io.ByteArrayOutputStream

/** ESC/POS text mode: ASCII only, so every code page prints it the same. */
object EscPos {
    private const val ESC = 0x1B
    private const val GS = 0x1D
    private const val LF = 0x0A

    val INIT = byteArrayOf(ESC.toByte(), '@'.code.toByte())

    /** Pin 2, 50 ms on, 500 ms off: the usual RJ11 drawer kick. */
    val DRAWER = byteArrayOf(ESC.toByte(), 'p'.code.toByte(), 0, 25, 250.toByte())

    /** Feed then partial cut. */
    val CUT = byteArrayOf(GS.toByte(), 'V'.code.toByte(), 66, 0)

    fun encode(job: PrintJob): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(INIT)
        job.lines.forEach { line ->
            when (line) {
                is PrintLine.Text -> {
                    out.write(byteArrayOf(ESC.toByte(), 'a'.code.toByte(), line.align.ordinal.toByte()))
                    out.write(byteArrayOf(ESC.toByte(), 'E'.code.toByte(), if (line.bold) 1 else 0))
                    out.write(byteArrayOf(GS.toByte(), '!'.code.toByte(), if (line.large) 0x11 else 0))
                    out.write(ascii(line.text))
                    out.write(LF)
                }
                is PrintLine.Feed -> out.write(byteArrayOf(ESC.toByte(), 'd'.code.toByte(), line.lines.coerceIn(0, 255).toByte()))
                is PrintLine.Image -> EscPosRaster.writeBands(out, line.image)
                PrintLine.Cut -> out.write(CUT)
                PrintLine.OpenDrawer -> out.write(DRAWER)
            }
        }
        return out.toByteArray()
    }

    private fun ascii(s: String) = ByteArray(s.length) { i -> s[i].code.let { if (it in 0x20..0x7E) it else '?'.code }.toByte() }
}

/** A 1-bit image, row by row; true is black. */
class Bitmap1(
    val width: Int,
    val height: Int,
    private val pixels: BooleanArray = BooleanArray(width * height)
) {
    operator fun get(
        x: Int,
        y: Int
    ) = pixels[y * width + x]

    operator fun set(
        x: Int,
        y: Int,
        black: Boolean
    ) {
        pixels[y * width + x] = black
    }
}

/** ESC/POS raster (GS v 0) for printers without a usable font or code page; bands keep each command small. */
object EscPosRaster {
    private const val BAND = 128

    fun encode(
        image: Bitmap1,
        cut: Boolean,
        openDrawer: Boolean
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(EscPos.INIT)
        if (openDrawer) out.write(EscPos.DRAWER)
        writeBands(out, image)
        if (cut) {
            out.write(byteArrayOf(0x1B, 'd'.code.toByte(), 3))
            out.write(EscPos.CUT)
        }
        return out.toByteArray()
    }

    internal fun writeBands(
        out: ByteArrayOutputStream,
        image: Bitmap1
    ) {
        val bytesPerRow = (image.width + 7) / 8
        var y0 = 0
        while (y0 < image.height) {
            val rows = minOf(BAND, image.height - y0)
            out.write(byteArrayOf(0x1D, 'v'.code.toByte(), '0'.code.toByte(), 0))
            out.write(byteArrayOf((bytesPerRow and 0xFF).toByte(), (bytesPerRow shr 8).toByte()))
            out.write(byteArrayOf((rows and 0xFF).toByte(), (rows shr 8).toByte()))
            for (y in y0 until y0 + rows) {
                for (b in 0 until bytesPerRow) {
                    var v = 0
                    for (bit in 0 until 8) {
                        val x = b * 8 + bit
                        if (x < image.width && image[x, y]) v = v or (0x80 shr bit)
                    }
                    out.write(v)
                }
            }
            y0 += rows
        }
    }
}
