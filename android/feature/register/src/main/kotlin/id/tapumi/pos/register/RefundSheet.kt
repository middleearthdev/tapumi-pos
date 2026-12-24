package id.tapumi.pos.register

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.tapumi.pos.designsystem.AmountBox
import id.tapumi.pos.designsystem.AmountPad
import id.tapumi.pos.designsystem.ChoicePill
import id.tapumi.pos.designsystem.NoticeBar
import id.tapumi.pos.designsystem.PillTone
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.QtyStepper
import id.tapumi.pos.designsystem.SoftButton
import id.tapumi.pos.money.formatRupiah
import id.tapumi.pos.order.PaymentMethod
import id.tapumi.pos.sales.RefundWhat
import id.tapumi.pos.sales.Refundable
import id.tapumi.pos.sales.RefundableLine

/** Money back on a paid order: items or an amount, how it is returned and why; the manager PIN follows (docs/ORDERS.md). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RefundSheet(
    refundable: Refundable,
    methods: List<PaymentMethod>,
    error: String?,
    onRefund: (what: RefundWhat, method: PaymentMethod, reference: String, reason: String) -> Unit,
    onDismiss: () -> Unit
) {
    var byAmount by remember { mutableStateOf(false) }
    val qtys = remember { mutableStateMapOf<String, Long>() }
    var typed by remember { mutableLongStateOf(0L) }
    var method by remember { mutableStateOf(methods.firstOrNull { it == PaymentMethod.Cash } ?: methods.first()) }
    var reference by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    val amount = if (byAmount) typed else refundable.amountFor(qtys)
    val ready = amount in 1..refundable.left && reason.isNotBlank()

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(
            Modifier.fillMaxSize().background(Color(0x8C0F0A2D)).clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
        ) {
            Column(
                Modifier.align(Alignment.CenterEnd).width(640.dp).fillMaxHeight().background(Color.White).safeDrawingPadding()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            ) {
                Column(
                    Modifier.padding(start = 28.dp, end = 28.dp, top = 24.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        stringResource(R.string.refund_label, refundable.order.receiptNo.orEmpty()),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        stringResource(R.string.refund_left, formatRupiah(refundable.left), formatRupiah(refundable.paid)),
                        fontSize = 15.sp,
                        color = PosColors.muted
                    )
                }
                HorizontalDivider(color = PosColors.divider)
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoicePill(selected = !byAmount, onClick = { byAmount = false }, label = {
                            Text(stringResource(R.string.refund_by_item))
                        })
                        ChoicePill(selected = byAmount, onClick = { byAmount = true }, label = {
                            Text(stringResource(R.string.refund_by_amount))
                        })
                    }
                    if (byAmount) {
                        AmountBox(formatRupiah(typed))
                        AmountPad(typed, { typed = it }, Modifier.fillMaxWidth(), keyHeight = 52.dp)
                    } else {
                        Items(refundable.lines, qtys)
                    }
                    Section(stringResource(R.string.refund_method)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            methods.forEach { m ->
                                ChoicePill(selected = method == m, onClick = { method = m }, label = { Text(methodLabel(m.code)) })
                            }
                        }
                        val cash = method == PaymentMethod.Cash
                        Text(
                            stringResource(if (cash) R.string.refund_cash_help else R.string.refund_non_cash_help),
                            fontSize = 14.sp,
                            color = PosColors.muted
                        )
                        if (!cash) {
                            OutlinedTextField(
                                value = reference,
                                // short on purpose: enough for an approval code, never a card number (CLAUDE.md rule 5)
                                onValueChange = { v -> reference = v.filter { it.isLetterOrDigit() }.take(12) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                label = { Text(stringResource(R.string.pay_reference)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    Section(stringResource(R.string.void_reason)) {
                        val presets =
                            listOf(R.string.refund_reason_wrong, R.string.refund_reason_quality, R.string.void_reason_out)
                                .map { stringResource(it) }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            presets.forEach { p -> ChoicePill(selected = reason == p, onClick = { reason = p }, label = { Text(p) }) }
                        }
                        OutlinedTextField(
                            value = reason,
                            onValueChange = { reason = it.take(120) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            label = { Text(stringResource(R.string.void_reason)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (byAmount && typed > refundable.left) {
                        NoticeBar(stringResource(R.string.reason_more_than_refundable), PillTone.Danger)
                    }
                    error?.let { NoticeBar(it, PillTone.Danger) }
                }
                HorizontalDivider(color = PosColors.divider)
                Row(
                    Modifier.padding(start = 28.dp, end = 28.dp, top = 16.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SoftButton(stringResource(R.string.action_cancel), onDismiss, height = 64.dp)
                    Button(
                        onClick = {
                            onRefund(if (byAmount) RefundWhat.Amount(typed) else RefundWhat.Items(qtys.toMap()), method, reference, reason)
                        },
                        enabled = ready,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.unavailable, contentColor = Color.White),
                        modifier = Modifier.weight(1f).height(64.dp)
                    ) {
                        Text(
                            if (ready) {
                                stringResource(R.string.refund_confirm, formatRupiah(amount))
                            } else {
                                stringResource(R.string.refund_need)
                            },
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun Items(
    lines: List<RefundableLine>,
    qtys: MutableMap<String, Long>
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.refund_items_help),
                fontSize = 14.sp,
                color = PosColors.muted,
                modifier = Modifier.weight(1f)
            )
            SoftButton(stringResource(R.string.refund_all), { lines.forEach { qtys[it.line.id] = it.leftQty } })
        }
        lines.forEach { l ->
            val qty = qtys[l.line.id] ?: 0
            HorizontalDivider(color = PosColors.divider)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(
                        listOf(l.line.itemName, l.line.variantName).filter { it.isNotBlank() }.joinToString(" · "),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        if (l.leftQty > 0) {
                            stringResource(
                                R.string.refund_line_left,
                                formatRupiah(l.amountFor(l.leftQty)),
                                l.leftQty.toInt(),
                                l.line.qty.toInt()
                            )
                        } else {
                            stringResource(R.string.refund_line_done)
                        },
                        fontSize = 14.sp,
                        color = PosColors.muted
                    )
                }
                if (l.leftQty > 0) {
                    QtyStepper(
                        qty,
                        onMinus = { if (qty > 0) qtys[l.line.id] = qty - 1 },
                        onPlus = { if (qty < l.leftQty) qtys[l.line.id] = qty + 1 },
                        minusLabel = stringResource(R.string.qty_minus),
                        plusLabel = stringResource(R.string.qty_plus),
                        size = 48.dp
                    )
                }
            }
        }
    }
}
