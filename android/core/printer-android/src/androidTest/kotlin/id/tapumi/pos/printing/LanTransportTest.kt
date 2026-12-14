package id.tapumi.pos.printing

import androidx.test.ext.junit.runners.AndroidJUnit4
import id.tapumi.pos.printer.EscPos
import id.tapumi.pos.printer.Paper
import id.tapumi.pos.printer.TestPageRenderer
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A fake port-9100 printer on localhost receives exactly the encoded job. */
@RunWith(AndroidJUnit4::class)
class LanTransportTest {
    @Test
    fun sendsTheWholeJobAndReportsAClosedPort() =
        runBlocking {
            val bytes = EscPos.encode(TestPageRenderer.render(Paper.Mm80, "LAN"))
            val server = ServerSocket(0)
            var got = ByteArray(0)
            val reader = thread { server.accept().use { got = it.getInputStream().readBytes() } }
            val printers = Printers({ LanTransport("127.0.0.1", server.localPort) })
            val config = PrinterConfig(PrinterConfig.Connection.Lan, "LAN", host = "127.0.0.1", port = server.localPort, paper80 = true)

            val ok = printers.print(PrintKind.Test, config, TestPageRenderer.render(Paper.Mm80, "LAN"))
            reader.join(5_000)
            server.close()
            assertTrue(ok == PrintOutcome.Printed)
            assertArrayEquals(bytes, got)

            // nothing listens any more: the print fails and is kept for Try again
            assertTrue(printers.print(PrintKind.Receipt, config, TestPageRenderer.render(Paper.Mm80, "LAN")) is PrintOutcome.Failed)
            assertTrue(printers.lastFailure.value != null)
        }
}
