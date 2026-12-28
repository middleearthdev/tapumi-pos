package id.tapumi.pos.register

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.db.OrderLineEntity
import id.tapumi.pos.designsystem.NoticeBar
import id.tapumi.pos.designsystem.PillTone
import id.tapumi.pos.designsystem.PosAlertDialog
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.QtyStepper

/** Picks the items, or part of their quantity, that go to a new bill (docs/ORDERS.md → Split bill). */
@Composable
fun SplitBillDialog(
    order: OrderEntity,
    lines: List<OrderLineEntity>,
    nameRequired: Boolean,
    error: String?,
    onSplit: (qtys: Map<String, Long>, name: String) -> Unit,
    onDismiss: () -> Unit
) {
    val qtys = remember { mutableStateMapOf<String, Long>() }
    var name by remember { mutableStateOf(order.customerName) }
    val moved = lines.sumOf { qtys[it.id] ?: 0 }
    val ready = moved > 0 && moved < lines.sumOf { it.qty } && (!nameRequired || name.isNotBlank())
    PosAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.split_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.split_message), style = MaterialTheme.typography.bodyMedium)
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    lines.forEach { l ->
                        val qty = qtys[l.id] ?: 0
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    listOf(l.itemName, l.variantName).filter { it.isNotBlank() }.joinToString(" · "),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    stringResource(R.string.split_line, qty.toInt(), l.qty.toInt()),
                                    fontSize = 14.sp,
                                    color = PosColors.muted
                                )
                            }
                            QtyStepper(
                                qty,
                                onMinus = { if (qty > 0) qtys[l.id] = qty - 1 },
                                onPlus = { if (qty < l.qty) qtys[l.id] = qty + 1 },
                                minusLabel = stringResource(R.string.qty_minus),
                                plusLabel = stringResource(R.string.qty_plus),
                                size = 48.dp
                            )
                        }
                        HorizontalDivider(color = PosColors.divider)
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text(stringResource(R.string.bill_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { NoticeBar(it, PillTone.Danger) }
            }
        },
        confirmButton = {
            Button(enabled = ready, onClick = { onSplit(qtys.toMap(), name) }) { Text(stringResource(R.string.split_action)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}
