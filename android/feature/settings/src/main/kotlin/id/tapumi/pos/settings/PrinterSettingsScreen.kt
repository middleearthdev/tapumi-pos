package id.tapumi.pos.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.tapumi.pos.designsystem.ChoicePill
import id.tapumi.pos.designsystem.IconBadge
import id.tapumi.pos.designsystem.NoticeBar
import id.tapumi.pos.designsystem.PageHeader
import id.tapumi.pos.designsystem.PillTone
import id.tapumi.pos.designsystem.PosAlertDialog
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons
import id.tapumi.pos.designsystem.SectionCard
import id.tapumi.pos.designsystem.SoftButton
import id.tapumi.pos.designsystem.StatusPill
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

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        PageHeader(stringResource(R.string.tab_printer), subtitle = stringResource(R.string.settings_printer_sub))
        SectionCard(title = stringResource(R.string.receipt_printer), icon = PosIcons.Printer) {
            PrinterRow(
                config = settings.receipt,
                result = testResult?.takeIf { it.first == Slot.Receipt }?.second,
                onChoose = { picking = Slot.Receipt },
                onTest = { settings.receipt?.let { test(Slot.Receipt, it) } },
                onRemove = { store.update { it.copy(receipt = null) } }
            )
            HorizontalDivider(color = PosColors.divider)
            Toggle(stringResource(R.string.auto_print), settings.autoPrint) { v -> store.update { it.copy(autoPrint = v) } }
            HorizontalDivider(color = PosColors.divider)
            Toggle(stringResource(R.string.open_drawer), settings.openDrawerOnCash) { v ->
                store.update { it.copy(openDrawerOnCash = v) }
            }
        }
        SectionCard(
            title = stringResource(R.string.kitchen_tickets),
            subtitle = stringResource(R.string.kitchen_help),
            icon = PosIcons.Orders
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    KitchenTickets.Off to R.string.kitchen_off,
                    KitchenTickets.ReceiptPrinter to R.string.kitchen_same,
                    KitchenTickets.OwnPrinter to R.string.kitchen_own
                ).forEach { (k, label) ->
                    ChoicePill(selected = settings.kitchen == k, onClick = {
                        store.update { it.copy(kitchen = k) }
                    }, label = { Text(stringResource(label)) })
                }
            }
            if (settings.kitchen == KitchenTickets.OwnPrinter) {
                HorizontalDivider(color = PosColors.divider)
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
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, Modifier.weight(1f), fontSize = 16.sp, color = PosColors.ink, lineHeight = 21.sp)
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
    Row(
        Modifier.fillMaxWidth().background(PosColors.surface, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        IconBadge(PosIcons.Printer, Color.White, if (config == null) PosColors.muted else PosColors.primary, 52.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (config == null) {
                Text(stringResource(R.string.printer_none), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = PosColors.ink)
                Text(stringResource(R.string.no_printer), fontSize = 14.sp, color = PosColors.muted)
            } else {
                val detail =
                    when (config.connection) {
                        PrinterConfig.Connection.Bluetooth -> "Bluetooth · ${config.address}"
                        PrinterConfig.Connection.Lan -> "LAN · ${config.host}:${config.port}"
                        PrinterConfig.Connection.Usb -> "USB"
                    }
                val paper = stringResource(if (config.paper80) R.string.paper_80 else R.string.paper_58)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(config.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = PosColors.ink)
                    StatusPill(stringResource(R.string.printer_ready), PillTone.Ok, dot = true)
                }
                Text("$detail · $paper", fontSize = 14.sp, color = PosColors.muted)
            }
        }
        if (config == null) {
            Button(onClick = onChoose, shape = RoundedCornerShape(12.dp), modifier = Modifier.height(48.dp)) {
                Text(stringResource(R.string.choose_printer), fontWeight = FontWeight.Bold)
            }
        } else {
            SoftButton(stringResource(R.string.remove_printer), onRemove, danger = true)
            SoftButton(stringResource(R.string.change_printer), onChoose)
            Button(onClick = onTest, shape = RoundedCornerShape(12.dp), modifier = Modifier.height(48.dp)) {
                Text(stringResource(R.string.test_print), fontWeight = FontWeight.Bold)
            }
        }
    }
    result?.let { NoticeBar(stringResource(if (it) R.string.test_ok else R.string.test_failed), if (it) PillTone.Ok else PillTone.Danger) }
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

    PosAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.choose_printer)) },
        text = {
            Column(Modifier.width(520.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(R.string.tab_bluetooth, R.string.tab_lan, R.string.tab_usb).forEachIndexed { i, label ->
                        ChoicePill(selected = tab == i, onClick = { tab = i }, label = { Text(stringResource(label)) })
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
                                ChoicePill(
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
                            ChoicePill(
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
                    ChoicePill(selected = !paper80, onClick = { paper80 = false }, label = { Text(stringResource(R.string.paper_58)) })
                    ChoicePill(selected = paper80, onClick = { paper80 = true }, label = { Text(stringResource(R.string.paper_80)) })
                }
                Toggle(stringResource(R.string.raster), raster) { raster = it }
            }
        },
        confirmButton = {
            Button(enabled = config != null, onClick = { config?.let(onSave) }) { Text(stringResource(R.string.settings_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } }
    )
}
