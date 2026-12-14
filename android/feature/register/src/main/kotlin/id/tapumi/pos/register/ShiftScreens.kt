package id.tapumi.pos.register

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import id.tapumi.pos.designsystem.AmountPad
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.money.formatRupiah
import id.tapumi.pos.order.CashDrawer
import id.tapumi.pos.sales.ShiftSummary

/** Selling needs an open shift on this device (CLAUDE.md rule 7). */
@Composable
fun OpenShiftScreen(
    staffName: String,
    error: String?,
    onOpen: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var cash by remember { mutableLongStateOf(0L) }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Card(Modifier.width(440.dp)) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.shift_open_title), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.shift_open_message, staffName), style = MaterialTheme.typography.bodyMedium)
                Text(formatRupiah(cash), style = MaterialTheme.typography.headlineMedium)
                AmountPad(cash, { cash = it }, Modifier.fillMaxWidth())
                error?.let { Text(it, color = PosColors.unavailable) }
                Button(onClick = { onOpen(cash) }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Text(stringResource(R.string.shift_open_action))
                }
            }
        }
    }
}

/** Shift tab: cash in/out and Close shift with a blind count when the outlet uses it (docs/PAYMENTS.md). */
@Composable
fun ShiftPanel(
    summary: ShiftSummary,
    blindClose: Boolean,
    error: String?,
    onCashMovement: (kind: String, amount: Long, reason: String) -> Unit,
    onNoSale: (reason: String) -> Unit,
    onClose: (counted: Long, note: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var movement by remember { mutableStateOf<String?>(null) }
    var noSale by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    Row(modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.shift_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.shift_business_date, summary.shift.businessDate), style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider()
            AmountRow(stringResource(R.string.shift_opening), summary.shift.openingCash)
            summary.methods.forEach { AmountRow("${methodLabel(it.method)} (${it.count})", it.amount) }
            AmountRow(stringResource(R.string.shift_cash_in), summary.cashIn)
            AmountRow(stringResource(R.string.shift_cash_out), -summary.cashOut)
            if (!blindClose) AmountRow(stringResource(R.string.shift_expected), summary.expectedCash, bold = true)
            HorizontalDivider()
            Text(
                stringResource(R.string.shift_counts, summary.paidOrders, summary.voidedOrders),
                style = MaterialTheme.typography.bodyMedium
            )
            if (summary.openBills > 0) {
                Text(stringResource(R.string.shift_open_bills_warning, summary.openBills), color = PosColors.unavailable)
            }
            error?.let { Text(it, color = PosColors.unavailable) }
        }
        Column(Modifier.width(280.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { movement = "in" }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text(stringResource(R.string.shift_cash_in_action))
            }
            OutlinedButton(onClick = { movement = "out" }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text(stringResource(R.string.shift_cash_out_action))
            }
            OutlinedButton(onClick = { noSale = true }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text(stringResource(R.string.shift_no_sale_action))
            }
            Button(onClick = { closing = true }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text(stringResource(R.string.shift_close_action))
            }
        }
    }
    movement?.let { kind ->
        CashMovementDialog(kind, onSave = { amount, reason ->
            onCashMovement(kind, amount, reason)
            movement = null
        }, onDismiss = { movement = null })
    }
    if (noSale) {
        NoSaleDialog(onOpen = { reason ->
            onNoSale(reason)
            noSale = false
        }, onDismiss = { noSale = false })
    }
    if (closing) {
        CloseShiftDialog(summary.expectedCash, blindClose, onClose = { counted, note ->
            onClose(counted, note)
            closing = false
        }, onDismiss = { closing = false })
    }
}

@Composable
private fun CashMovementDialog(
    kind: String,
    onSave: (Long, String) -> Unit,
    onDismiss: () -> Unit
) {
    var amount by remember { mutableLongStateOf(0L) }
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (kind == "in") R.string.shift_cash_in_action else R.string.shift_cash_out_action)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(formatRupiah(amount), style = MaterialTheme.typography.headlineMedium)
                AmountPad(amount, { amount = it }, Modifier.width(320.dp))
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it.take(120) },
                    label = { Text(stringResource(R.string.shift_movement_reason)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(enabled = amount > 0 && reason.isNotBlank(), onClick = { onSave(amount, reason) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

/** No sale needs a reason here and a manager PIN after it (CLAUDE.md rule 6). */
@Composable
private fun NoSaleDialog(
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shift_no_sale_action)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.shift_no_sale_help), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it.take(120) },
                    label = { Text(stringResource(R.string.shift_movement_reason)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(enabled = reason.isNotBlank(), onClick = { onOpen(reason) }) { Text(stringResource(R.string.shift_no_sale_action)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

/** Blind close: the cashier enters the count first, then sees the difference; any difference needs a note. */
@Composable
private fun CloseShiftDialog(
    expected: Long,
    blind: Boolean,
    onClose: (Long, String) -> Unit,
    onDismiss: () -> Unit
) {
    var counted by remember { mutableLongStateOf(0L) }
    var entered by remember { mutableStateOf(!blind) }
    var note by remember { mutableStateOf("") }
    val diff = CashDrawer.difference(counted, expected)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shift_close_action)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.shift_count_help), style = MaterialTheme.typography.bodyMedium)
                Text(formatRupiah(counted), style = MaterialTheme.typography.headlineMedium)
                if (!entered || !blind) AmountPad(counted, { counted = it }, Modifier.width(320.dp))
                if (entered) {
                    AmountRow(stringResource(R.string.shift_expected), expected)
                    AmountRow(stringResource(R.string.shift_difference), diff, bold = true)
                    if (diff != 0L) {
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it.take(200) },
                            label = { Text(stringResource(R.string.shift_difference_note)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (!entered) {
                Button(onClick = { entered = true }) { Text(stringResource(R.string.shift_count_done)) }
            } else {
                Button(enabled = diff == 0L || note.isNotBlank(), onClick = { onClose(counted, note) }) {
                    Text(stringResource(R.string.shift_close_action))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

/** Open bills on this device; tap one to continue it on the register. */
@Composable
fun OpenBillsPanel(
    bills: List<id.tapumi.pos.db.OrderEntity>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (bills.isEmpty()) {
        id.tapumi.pos.designsystem.EmptyState(stringResource(R.string.bills_title), stringResource(R.string.bills_empty), modifier)
        return
    }
    Column(modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.bills_title), style = MaterialTheme.typography.headlineSmall)
        bills.forEach { b ->
            Card(onClick = { onOpen(b.id) }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(b.customerName.ifBlank { b.receiptNo.orEmpty() }, style = MaterialTheme.typography.titleMedium)
                        val detail = listOfNotNull(b.receiptNo.takeIf { b.customerName.isNotBlank() }, orderTypeLabel(b.orderType))
                        Text(detail.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(formatRupiah(b.total), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
