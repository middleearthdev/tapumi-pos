package id.tapumi.pos.register

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.tapumi.pos.designsystem.AmountPad
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.money.formatRupiah
import id.tapumi.pos.order.PaymentMethod
import id.tapumi.pos.order.Tender

/**
 * Records one tender (docs/PAYMENTS.md). Non-cash is confirmed after the customer paid outside the app;
 * there is no card field anywhere (CLAUDE.md rule 5).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaymentDialog(
    remaining: Long,
    methods: List<PaymentMethod>,
    roundingUnit: Long,
    roundingMode: String,
    error: String?,
    onPay: (PaymentMethod, Long, String) -> Unit,
    onDismiss: () -> Unit
) {
    var method by remember { mutableStateOf(methods.firstOrNull() ?: PaymentMethod.Cash) }
    val cashDue = Tender.cashDue(remaining, roundingUnit, roundingMode)
    var amount by remember { mutableLongStateOf(0L) }
    var reference by remember { mutableStateOf("") }
    LaunchedEffect(method, remaining) {
        amount = if (method == PaymentMethod.Cash) 0 else remaining
        reference = ""
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.width(720.dp), shape = MaterialTheme.shapes.large) {
            Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.pay_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.pay_due), style = MaterialTheme.typography.bodyMedium)
                    val shown = if (method == PaymentMethod.Cash) cashDue else remaining
                    Text(formatRupiah(shown), style = MaterialTheme.typography.displaySmall)
                    if (method == PaymentMethod.Cash && cashDue != remaining) {
                        Text(stringResource(R.string.pay_rounded, formatRupiah(remaining)), style = MaterialTheme.typography.bodySmall)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        methods.forEach { m -> FilterChip(m == method, { method = m }, { Text(methodLabel(m.code)) }) }
                    }
                    if (method == PaymentMethod.Cash) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Tender.quickCash(cashDue).forEachIndexed { i, v ->
                                OutlinedButton(onClick = { amount = v }) {
                                    Text(if (i == 0) stringResource(R.string.pay_exact) else formatRupiah(v))
                                }
                            }
                        }
                        val change = amount - cashDue
                        when {
                            amount == 0L -> Unit
                            change >= 0 -> Text(
                                stringResource(R.string.pay_change, formatRupiah(change)),
                                style = MaterialTheme.typography.titleLarge
                            )
                            else -> Text(
                                stringResource(R.string.pay_partial, formatRupiah(-change)),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    } else {
                        Text(stringResource(R.string.pay_non_cash_help), style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(
                            value = reference,
                            onValueChange = { reference = it.filter { c -> c.isLetterOrDigit() }.take(12) },
                            singleLine = true,
                            label = { Text(stringResource(R.string.pay_reference)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    error?.let { Text(it, color = PosColors.unavailable) }
                }
                Column(Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(if (method == PaymentMethod.Cash) R.string.pay_received else R.string.pay_amount),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(formatRupiah(amount), style = MaterialTheme.typography.headlineMedium)
                    AmountPad(amount, { amount = it }, Modifier.fillMaxWidth())
                    Button(
                        enabled = amount > 0,
                        onClick = { onPay(method, amount, reference) },
                        modifier = Modifier.fillMaxWidth().height(64.dp)
                    ) { Text(stringResource(R.string.pay_confirm), style = MaterialTheme.typography.titleLarge) }
                    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_cancel)) }
                }
            }
        }
    }
}
