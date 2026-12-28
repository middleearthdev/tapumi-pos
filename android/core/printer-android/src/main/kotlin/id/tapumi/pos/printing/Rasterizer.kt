package id.tapumi.pos.printing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import id.tapumi.pos.printer.Align
import id.tapumi.pos.printer.Bitmap1
import id.tapumi.pos.printer.PrintJob
import id.tapumi.pos.printer.PrintLine

/** Draws a laid-out job as a monochrome image at the printer's dot width, for raster mode. */
object Rasterizer {
    private const val LINE_GAP = 4

    fun render(job: PrintJob): Bitmap1 {
        val width = job.paper.dots
        val cell = width.toFloat() / job.paper.columns
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.MONOSPACE
                color = Color.BLACK
            }
        // a monospace cell is about 0.6 of the text size
        val normalSize = cell / 0.6f
        val heights =
            job.lines.map { l ->
                when (l) {
                    is PrintLine.Text -> ((if (l.large) normalSize * 2 else normalSize) + LINE_GAP).toInt()
                    is PrintLine.Feed -> (normalSize.toInt() + LINE_GAP) * l.lines
                    is PrintLine.Image -> l.image.height
                    else -> 0
                }
            }
        val height = heights.sum().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        var y = 0f
        job.lines.forEachIndexed { i, l ->
            if (l is PrintLine.Text) {
                paint.textSize = if (l.large) normalSize * 2 else normalSize
                paint.isFakeBoldText = l.bold
                val textWidth = paint.measureText(l.text)
                val x =
                    when (l.align) {
                        Align.Left -> 0f
                        Align.Center -> (width - textWidth) / 2
                        Align.Right -> width - textWidth
                    }
                canvas.drawText(l.text, x.coerceAtLeast(0f), y - paint.ascent(), paint)
            }
            y += heights[i]
        }
        val out = Bitmap1(width, height)
        val row = IntArray(width)
        for (yy in 0 until height) {
            bmp.getPixels(row, 0, width, 0, yy, width, 1)
            for (x in 0 until width) {
                val c = row[x]
                val lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
                out[x, yy] = lum < THRESHOLD
            }
        }
        bmp.recycle()
        var top = 0
        job.lines.forEachIndexed { i, l ->
            if (l is PrintLine.Image) {
                for (yy in 0 until l.image.height) for (x in 0 until minOf(width, l.image.width)) out[x, top + yy] = l.image[x, yy]
            }
            top += heights[i]
        }
        return out
    }

    private const val THRESHOLD = 160
}
