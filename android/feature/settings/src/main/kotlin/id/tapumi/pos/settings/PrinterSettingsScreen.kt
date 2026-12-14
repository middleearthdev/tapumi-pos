package id.tapumi.pos.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.printer.TestPageRenderer
import id.tapumi.pos.printing.KitchenTickets
import id.tapumi.pos.printing.Permissions
import id.tapumi.pos.printing.PrintKind
import id.tapumi.pos.printing.PrintOutcome
import id.tapumi.pos.printing.PrinterConfig
import id.tapumi.pos.printing.PrinterSettingsStore
import id.tapumi.pos.printing.Printers
import id.tapumi.pos.printing.UsbTransport
import kotlinx.coroutines.launch

private enum class Slot { Receipt, Kitchen }

/** Settings → Printer: printers live on this device only (docs/PRINTING.md → Printer per perangkat). */
@Composable
fun PrinterSettingsScreen(
    store: PrinterSettingsStore,
    printers: Printers,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings by store.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf<Slot?>(null) }
    var testResult by remember { mutableStateOf<Pair<Slot, Boolean>?>(null) }

    fun test(
        slot: Slot,
        config: PrinterConfig
    ) {
        scope.launch {
            val r = printers.print(PrintKind.Test, config, TestPageRenderer.render(config.paper, config.name))
            if (r is PrintOutcome.Failed) printers.dismiss()
            testResult = slot to (r == PrintOutcome.Printed)
        }
    }

    Column(modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            OutlinedButton(onClick = onBack) { Text(stringResource(R.string.settings_back)) }
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium)
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.receipt_printer), style = MaterialTheme.typography.titleLarge)
                PrinterRow(
                    config = settings.receipt,
                    result = testResult?.takeIf { it.first == Slot.Receipt }?.second,
                    onChoose = { picking = Slot.Receipt },
                    onTest = { settings.receipt?.let { test(Slot.Receipt, it) } },
                    onRemove = { store.update { it.copy(receipt = null) } }
                )
                HorizontalDivider()
                Toggle(stringResource(R.string.auto_print), settings.autoPrint) { v -> store.update { it.copy(autoPrint = v) } }
                Toggle(stringResource(R.string.open_drawer), settings.openDrawerOnCash) { v ->
                    store.update { it.copy(openDrawerOnCash = v) }
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.kitchen_tickets), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.kitchen_help), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        KitchenTickets.Off to R.string.kitchen_off,
                        KitchenTickets.ReceiptPrinter to R.string.kitchen_same,
                        KitchenTickets.OwnPrinter to R.string.kitchen_own
                    ).forEach { (k, label) ->
                        FilterChip(selected = settings.kitchen == k, onClick = {
                            store.update { it.copy(kitchen = k) }
                        }, label = { Text(stringResource(label)) })
                    }
                }
                if (settings.kitchen == KitchenTickets.OwnPrinter) {
                    PrinterRow(
                        config = settings.kitchenPrinter,
                        result = testResult?.takeIf { it.first == Slot.Kitchen }?.second,
                        onChoose = { picking = Slot.Kitchen },
                        onTest = { settings.kitchenPrinter?.let { test(Slot.Kitchen, it) } },
                        onRemove = { store.update { it.copy(kitchenPrinter = null) } }
                    )
                }
            }
        }
    }

    picking?.let { slot ->
        val current = if (slot == Slot.Receipt) settings.receipt else settings.kitchenPrinter
        PrinterPicker(current, onSave = { config ->
            store.update { if (slot == Slot.Receipt) it.copy(receipt = config) else it.copy(kitchenPrinter = config) }
            picking = null
            testResult = null
        }, onDismiss = { picking = null })
    }
}

@Composable
private fun Toggle(
    label: String,
    value: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
private fun PrinterRow(
    config: PrinterConfig?,
    result: Boolean?,
    onChoose: () -> Unit,
    onTest: () -> Unit,
    onRemove: () -> Unit
) {
    if (config == null) {
        Text(stringResource(R.string.no_printer), style = MaterialTheme.typography.bodyMedium)
        Button(onClick = onChoose) { Text(stringResource(R.string.choose_printer)) }
        return
    }
    val detail =
        when (config.connection) {
            PrinterConfig.Connection.Bluetooth -> "Bluetooth · ${config.address}"
            PrinterConfig.Connection.Lan -> "LAN · ${config.host}:${config.port}"
            PrinterConfig.Connection.Usb -> "USB"
        }
    val paper = stringResource(if (config.paper80) R.string.paper_80 else R.string.paper_58)
    Text(config.name, style = MaterialTheme.typography.titleMedium)
    Text("$detail · $paper", style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onTest) { Text(stringResource(R.string.test_print)) }
        OutlinedButton(onClick = onChoose) { Text(stringResource(R.string.change_printer)) }
        TextButton(onClick = onRemove) { Text(stringResource(R.string.remove_printer)) }
    }
    result?.let {
        Text(
            stringResource(if (it) R.string.test_ok else R.string.test_failed),
            color = if (it) PosColors.success else PosColors.unavailable
        )
    }
}

/** Bluetooth (paired devices, incl. built-in terminal printers), LAN or USB, plus paper width and raster mode. */
@Composable
private fun PrinterPicker(
    current: PrinterConfig?,
    onSave: (PrinterConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(current?.connection?.ordinal ?: 0) }
    var chosen by remember { mutableStateOf(current) }
    var host by remember { mutableStateOf(current?.host.orEmpty()) }
    var port by remember { mutableStateOf((current?.port ?: 9100).toString()) }
    var paper80 by remember { mutableStateOf(current?.paper80 ?: false) }
    var raster by remember { mutableStateOf(current?.raster ?: false) }
    var permitted by remember { mutableStateOf(Permissions.bluetooth(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitted = it }

    val config: PrinterConfig? =
        when (tab) {
            0 -> chosen?.takeIf { it.connection == PrinterConfig.Connection.Bluetooth }
            1 ->
                port.toIntOrNull()?.takeIf { host.isNotBlank() && it in 1..65535 }?.let {
                    PrinterConfig(PrinterConfig.Connection.Lan, "LAN ${host.trim()}", host = host.trim(), port = it)
                }
            else -> chosen?.takeIf { it.connection == PrinterConfig.Connection.Usb }
        }?.copy(paper80 = paper80, raster = raster)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.choose_printer)) },
        text = {
            Column(Modifier.width(520.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TabRow(selectedTabIndex = tab) {
                    listOf(R.string.tab_bluetooth, R.string.tab_lan, R.string.tab_usb).forEachIndexed { i, label ->
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(label)) })
                    }
                }
                when (tab) {
                    0 -> {
                        Text(stringResource(R.string.bluetooth_help), style = MaterialTheme.typography.bodySmall)
                        if (!permitted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Text(stringResource(R.string.bluetooth_permission))
                            Button(onClick = {
                                launcher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                            }) { Text(stringResource(R.string.bluetooth_allow)) }
                        } else {
                            val devices = remember(permitted) { Permissions.pairedDevices(context) }
                            if (devices.isEmpty()) Text(stringResource(R.string.bluetooth_empty))
                            devices.forEach { (name, address) ->
                                FilterChip(
                                    selected = chosen?.address == address,
                                    onClick = { chosen = PrinterConfig(PrinterConfig.Connection.Bluetooth, name, address = address) },
                                    label = { Text("$name · $address") }
                                )
                            }
                        }
                    }
                    1 -> {
                        Text(stringResource(R.string.lan_help), style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(
                            value = host,
                            onValueChange = { host = it.take(64) },
                            label = { Text(stringResource(R.string.lan_host)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                        )
                        OutlinedTextField(
                            value = port,
                            onValueChange = { port = it.filter(Char::isDigit).take(5) },
                            label = { Text(stringResource(R.string.lan_port)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }
                    else -> {
                        val devices = remember { UsbTransport.printers(context) }
                        if (devices.isEmpty()) Text(stringResource(R.string.usb_empty))
                        devices.forEach { d ->
                            val name = d.productName ?: "USB ${d.vendorId}:${d.productId}"
                            FilterChip(
                                selected = chosen?.usbVendorId == d.vendorId && chosen?.usbProductId == d.productId,
                                onClick = {
                                    chosen =
                                        PrinterConfig(
                                            PrinterConfig.Connection.Usb,
                                            name,
                                            usbVendorId = d.vendorId,
                                            usbProductId = d.productId
                                        )
                                },
                                label = { Text(name) }
                            )
                        }
                    }
                }
                HorizontalDivider()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !paper80, onClick = { paper80 = false }, label = { Text(stringResource(R.string.paper_58)) })
                    FilterChip(selected = paper80, onClick = { paper80 = true }, label = { Text(stringResource(R.string.paper_80)) })
                }
                Toggle(stringResource(R.string.raster), raster) { raster = it }
            }
        },
        confirmButton = {
            Button(enabled = config != null, onClick = { config?.let(onSave) }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}
