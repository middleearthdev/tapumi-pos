package id.tapumi.pos.printing

import android.content.Context
import id.tapumi.pos.printer.Paper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** How to reach one printer; stored on the device only (docs/PRINTING.md → Printer per perangkat). */
@Serializable
data class PrinterConfig(
    val connection: Connection,
    val name: String,
    val address: String = "",
    val host: String = "",
    val port: Int = 9100,
    val usbVendorId: Int = 0,
    val usbProductId: Int = 0,
    val paper80: Boolean = false,
    /** Print lines as images for printers whose font or code page is unusable. */
    val raster: Boolean = false
) {
    val paper: Paper get() = if (paper80) Paper.Mm80 else Paper.Mm58

    @Serializable
    enum class Connection { Bluetooth, Lan, Usb }
}

@Serializable
enum class KitchenTickets { Off, ReceiptPrinter, OwnPrinter }

@Serializable
data class PrinterSettings(
    val receipt: PrinterConfig? = null,
    val autoPrint: Boolean = true,
    val openDrawerOnCash: Boolean = true,
    val kitchen: KitchenTickets = KitchenTickets.ReceiptPrinter,
    val kitchenPrinter: PrinterConfig? = null
) {
    /** Where kitchen tickets go, or null when they are off or have no printer. */
    val kitchenTarget: PrinterConfig?
        get() =
            when (kitchen) {
                KitchenTickets.Off -> null
                KitchenTickets.ReceiptPrinter -> receipt
                KitchenTickets.OwnPrinter -> kitchenPrinter
            }
}

/** Device-local printer settings in SharedPreferences; excluded from backup with the rest of app data. */
class PrinterSettingsStore(
    context: Context
) {
    private val prefs = context.getSharedPreferences("printers", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val settings: StateFlow<PrinterSettings> = state.asStateFlow()

    fun current(): PrinterSettings = state.value

    fun update(change: (PrinterSettings) -> PrinterSettings) {
        val next = change(state.value)
        prefs.edit().putString(KEY, json.encodeToString(PrinterSettings.serializer(), next)).apply()
        state.value = next
    }

    private fun load(): PrinterSettings =
        prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString(PrinterSettings.serializer(), it) }.getOrNull() }
            ?: PrinterSettings()

    private companion object {
        const val KEY = "settings"
        val json = Json { ignoreUnknownKeys = true }
    }
}
