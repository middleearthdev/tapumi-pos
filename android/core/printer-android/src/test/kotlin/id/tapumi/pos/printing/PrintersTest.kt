package id.tapumi.pos.printing

import id.tapumi.pos.printer.Paper
import id.tapumi.pos.printer.PrintJob
import id.tapumi.pos.printer.TestPageRenderer
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrintersTest {
    private val lan = PrinterConfig(PrinterConfig.Connection.Lan, "Kasir", host = "192.168.1.50")
    private val job = TestPageRenderer.render(Paper.Mm58, "Kasir")

    @Test
    fun failedPrintIsKeptForTryAgainAndClearedWhenItWorks() =
        runTest {
            var online = false
            val sent = mutableListOf<ByteArray>()
            val printers = Printers({ Transport { if (!online) throw IOException("refused") else sent += it } })

            assertTrue(printers.print(PrintKind.Receipt, lan, job) is PrintOutcome.Failed)
            assertEquals(PrintKind.Receipt, printers.lastFailure.value?.what)

            online = true
            assertEquals(PrintOutcome.Printed, printers.retry())
            assertNull(printers.lastFailure.value)
            assertEquals(1, sent.size)
        }

    @Test
    fun noPrinterIsNotAFailure() =
        runTest {
            val printers = Printers({ error("never called") })
            assertEquals(PrintOutcome.NoPrinter, printers.print(PrintKind.Receipt, null, job))
            assertNull(printers.lastFailure.value)
        }

    @Test
    fun rasterPrintersGetImageBytes() =
        runTest {
            var got: ByteArray? = null
            val printers = Printers({ Transport { got = it } }, rasterize = { byteArrayOf(9) })
            printers.print(PrintKind.Test, lan.copy(raster = true), PrintJob.drawerOnly(Paper.Mm58))
            assertEquals(listOf<Byte>(9), got!!.toList())
        }
}
