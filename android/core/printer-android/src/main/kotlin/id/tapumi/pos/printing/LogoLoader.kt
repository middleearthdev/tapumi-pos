package id.tapumi.pos.printing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import id.tapumi.pos.printer.Bitmap1
import id.tapumi.pos.printer.Dither
import id.tapumi.pos.printer.Paper
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** The receipt logo as printer dots, made once per file and paper width; file names carry the image hash. */
class LogoLoader {
    private val cache = ConcurrentHashMap<Pair<String, Paper>, Bitmap1>()

    /** Null when the file cannot be read; the receipt then prints without a logo. */
    fun load(
        file: File,
        paper: Paper
    ): Bitmap1? {
        val key = file.path to paper
        cache[key]?.let { return it }
        val source = BitmapFactory.decodeFile(file.path) ?: return null
        cache.keys.removeAll { it.first != file.path }
        return dots(source, paper.dots * MAX_WIDTH_PERCENT / 100).also {
            source.recycle()
            cache[key] = it
        }
    }

    private fun dots(
        source: Bitmap,
        maxWidth: Int
    ): Bitmap1 {
        val scale = minOf(maxWidth.toFloat() / source.width, MAX_HEIGHT.toFloat() / source.height)
        val w = (source.width * scale).toInt().coerceAtLeast(1)
        val h = (source.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        // transparent logos print on white paper
        Canvas(scaled).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        val px = IntArray(w * h)
        scaled.getPixels(px, 0, w, 0, 0, w, h)
        scaled.recycle()
        return Dither.toDots(w, h, IntArray(px.size) { i -> luminance(px[i]) })
    }

    private fun luminance(c: Int) = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000

    private companion object {
        const val MAX_WIDTH_PERCENT = 60

        /** About 2 cm of paper. */
        const val MAX_HEIGHT = 160
    }
}
