package id.tapumi.pos.printer

/** Turns grayscale into printer dots (Floyd-Steinberg); pure black and white stay as they are. */
object Dither {
    private const val MIDDLE = 128

    /** [luminance] is 0 (black) to 255 (white), row by row. */
    fun toDots(
        width: Int,
        height: Int,
        luminance: IntArray
    ): Bitmap1 {
        val v = luminance.copyOf()
        val out = Bitmap1(width, height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val i = y * width + x
                val black = v[i] < MIDDLE
                out[x, y] = black
                val error = v[i] - if (black) 0 else 255
                if (x + 1 < width) v[i + 1] += error * 7 / 16
                if (y + 1 < height) {
                    if (x > 0) v[i + width - 1] += error * 3 / 16
                    v[i + width] += error * 5 / 16
                    if (x + 1 < width) v[i + width + 1] += error / 16
                }
            }
        }
        return out
    }
}
