package id.tapumi.pos.printing

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.tapumi.pos.printer.Layout
import id.tapumi.pos.printer.Paper
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LogoLoaderTest {
    private val dir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir

    @Test
    fun transparentLogoPrintsBlackOnWhiteInBothModes() {
        // black left half, transparent right half
        val bmp = Bitmap.createBitmap(1000, 500, Bitmap.Config.ARGB_8888)
        for (x in 0 until 500) for (y in 0 until 500) bmp.setPixel(x, y, Color.BLACK)
        val file = File(dir, "logo-test.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val dots = LogoLoader().load(file, Paper.Mm58)!!
        assertEquals(230, dots.width)
        assertEquals(115, dots.height)
        assertTrue(dots[10, 50])
        assertFalse(dots[220, 50])

        val job = Layout(Paper.Mm58).apply { image(dots) }.build()
        val raster = Rasterizer.render(job)
        assertEquals(115, raster.height)
        assertTrue(raster[(384 - 230) / 2 + 10, 50])
        assertFalse(raster[10, 50])
        file.delete()
    }

    @Test
    fun unreadableFileMeansNoLogo() {
        assertNull(LogoLoader().load(File(dir, "missing.png"), Paper.Mm80))
    }
}
