package id.tapumi.pos.register

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import id.tapumi.pos.db.DiscountPresetEntity
import id.tapumi.pos.designsystem.AmountPad
import id.tapumi.pos.designsystem.ChoicePill
import id.tapumi.pos.designsystem.PosAlertDialog
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.SoftButton
import id.tapumi.pos.money.Discount
import id.tapumi.pos.money.DiscountKind
import id.tapumi.pos.money.formatRupiah

/** Owner's presets first, then a manual percent or rupiah discount; percent is entered in whole percent. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscountDialog(
    title: String,
    current: Discount?,
    onApply: (Discount?) -> Unit,
    onDismiss: () -> Unit,
    presets: List<DiscountPresetEntity> = emptyList(),
    onPreset: (String) -> Unit = {}
) {
    var kind by remember { mutableStateOf(current?.kind ?: DiscountKind.Percent) }
    var value by remember {
        mutableLongStateOf(
            when {
                current == null -> 0
                current.kind == DiscountKind.Percent -> current.value / 100
                else -> current.value
            }
        )
    }
    PosAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (presets.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        presets.forEach { p ->
                            val off = if (p.kind == "percent") percent(p.value.toInt()) else formatRupiah(p.value)
                            SoftButton("${p.name} · $off", { onPreset(p.id) })
                        }
                    }
                    Text(stringResource(R.string.discount_manual), style = MaterialTheme.typography.titleSmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoicePill(kind == DiscountKind.Percent, {
                        kind = DiscountKind.Percent
                        value = 0
                    }, { Text(stringResource(R.string.discount_percent)) })
                    ChoicePill(kind == DiscountKind.Amount, {
                        kind = DiscountKind.Amount
                        value = 0
                    }, { Text(stringResource(R.string.discount_amount)) })
                }
                Text(
                    if (kind == DiscountKind.Percent) "$value%" else formatRupiah(value),
                    style = MaterialTheme.typography.headlineMedium
                )
                AmountPad(value, { value = it }, Modifier.width(320.dp), max = if (kind == DiscountKind.Percent) 100 else 999_999_999)
                Text(stringResource(R.string.discount_help), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(enabled = value > 0, onClick = {
                onApply(Discount(kind, if (kind == DiscountKind.Percent) value * 100 else value))
            }) { Text(stringResource(R.string.action_apply)) }
        },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = { onApply(null) }) { Text(stringResource(R.string.discount_remove)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        }
    )
}

/** Void before payment needs a reason (CLAUDE.md rule 6). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoidDialog(
    numbered: Boolean,
    onVoid: (String) -> Unit,
    onDismiss: () -> Unit,
    title: String? = null,
    message: String? = null,
    confirm: String? = null
) {
    var reason by remember { mutableStateOf("") }
    val presets = listOf(R.string.void_reason_cancel, R.string.void_reason_mistake, R.string.void_reason_test).map { stringResource(it) }
    PosAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title ?: stringResource(R.string.void_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    message ?: stringResource(if (numbered) R.string.void_message_numbered else R.string.void_message_cart),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (numbered) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        presets.forEach { p -> ChoicePill(reason == p, { reason = p }, { Text(p) }) }
                    }
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it.take(120) },
                        label = { Text(stringResource(R.string.void_reason)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(enabled = !numbered || reason.isNotBlank(), onClick = { onVoid(reason) }) {
                Text(confirm ?: stringResource(R.string.void_confirm), color = MaterialTheme.colorScheme.onPrimary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

/** Another table or name for an Open bill; free text (docs/ORDERS.md → Pindah meja). */
@Composable
fun MoveBillDialog(
    current: String,
    onMove: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(current) }
    PosAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.move_message), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text(stringResource(R.string.bill_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(enabled = name.isNotBlank() && name.trim() != current, onClick = { onMove(name) }) {
                Text(stringResource(R.string.move_action))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

/** Note, discount or removal of one cart line. */
@Composable
fun LineDialog(
    title: String,
    note: String,
    onNote: (String) -> Unit,
    onDiscount: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(note) }
    PosAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(60) },
                    label = { Text(stringResource(R.string.item_note)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDiscount) { Text(stringResource(R.string.cart_discount)) }
                    TextButton(onClick = onRemove) { Text(stringResource(R.string.line_remove), color = PosColors.unavailable) }
                }
            }
        },
        confirmButton = { Button(onClick = { onNote(text) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}
