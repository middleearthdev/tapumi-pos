package id.tapumi.pos.printing

import android.content.Context
import id.tapumi.pos.printer.EscPos
import id.tapumi.pos.printer.EscPosRaster
import id.tapumi.pos.printer.PrintJob
import id.tapumi.pos.printer.PrintLine
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A print that did not come out, kept so the cashier can press Try again. */
data class FailedPrint(
    val what: PrintKind,
    val config: PrinterConfig,
    val job: PrintJob
)

enum class PrintKind { Receipt, Kitchen, Shift, Drawer, Test }

sealed interface PrintOutcome {
    data object Printed : PrintOutcome

    data object NoPrinter : PrintOutcome

    data class Failed(
        val reason: String
    ) : PrintOutcome
}

/** One queue per printer; a failed print never touches the sale it belongs to (docs/PRINTING.md → Arsitektur). */
class Printers(
    private val transportFor: (PrinterConfig) -> Transport,
    private val rasterize: (PrintJob) -> ByteArray = ::rasterBytes
) {
    private val queues = ConcurrentHashMap<String, Mutex>()
    private val failed = MutableStateFlow<FailedPrint?>(null)

    /** The last print that failed, until it is retried or dismissed. */
    val lastFailure: StateFlow<FailedPrint?> = failed.asStateFlow()

    suspend fun print(
        what: PrintKind,
        config: PrinterConfig?,
        job: PrintJob
    ): PrintOutcome {
        if (config == null) return PrintOutcome.NoPrinter
        val bytes = if (config.raster) rasterize(job) else EscPos.encode(job)
        return try {
            queues.getOrPut(key(config)) { Mutex() }.withLock { transportFor(config).send(bytes) }
            if (failed.value?.job == job) failed.value = null
            PrintOutcome.Printed
        } catch (e: IOException) {
            failed.value = FailedPrint(what, config, job)
            PrintOutcome.Failed(e.message ?: "io")
        } catch (e: SecurityException) {
            failed.value = FailedPrint(what, config, job)
            PrintOutcome.Failed(e.message ?: "permission")
        }
    }

    suspend fun retry(): PrintOutcome {
        val f = failed.value ?: return PrintOutcome.Printed
        return print(f.what, f.config, f.job)
    }

    fun dismiss() {
        failed.value = null
    }

    companion object {
        fun key(c: PrinterConfig) =
            when (c.connection) {
                PrinterConfig.Connection.Bluetooth -> "bt:${c.address}"
                PrinterConfig.Connection.Lan -> "lan:${c.host}:${c.port}"
                PrinterConfig.Connection.Usb -> "usb:${c.usbVendorId}:${c.usbProductId}"
            }

        fun transports(context: Context): (PrinterConfig) -> Transport =
            { c ->
                when (c.connection) {
                    PrinterConfig.Connection.Bluetooth -> BluetoothTransport(context, c.address)
                    PrinterConfig.Connection.Lan -> LanTransport(c.host, c.port)
                    PrinterConfig.Connection.Usb -> UsbTransport(context, c.usbVendorId, c.usbProductId)
                }
            }

        private fun rasterBytes(job: PrintJob): ByteArray =
            EscPosRaster.encode(
                Rasterizer.render(
                    job.copy(
                        lines = job.lines.filter {
                            it is PrintLine.Text || it is PrintLine.Feed || it is PrintLine.Image
                        }
                    )
                ),
                cut = PrintLine.Cut in job.lines,
                openDrawer = PrintLine.OpenDrawer in job.lines
            )
    }
}
