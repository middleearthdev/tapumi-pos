package id.tapumi.pos.register

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import id.tapumi.pos.designsystem.ActionTile
import id.tapumi.pos.designsystem.AmountBox
import id.tapumi.pos.designsystem.AmountPad
import id.tapumi.pos.designsystem.ChoicePill
import id.tapumi.pos.designsystem.InfoRow
import id.tapumi.pos.designsystem.NoticeBar
import id.tapumi.pos.designsystem.PageHeader
import id.tapumi.pos.designsystem.PillTone
import id.tapumi.pos.designsystem.PosAlertDialog
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons
import id.tapumi.pos.designsystem.SectionCard
import id.tapumi.pos.designsystem.SoftButton
import id.tapumi.pos.designsystem.StatTile
import id.tapumi.pos.money.formatRupiah
import id.tapumi.pos.sales.ShiftSummary

private val OPENING_PRESETS = listOf(0L, 100_000L, 200_000L, 300_000L, 500_000L)

/** Selling needs an open shift on this device (CLAUDE.md rule 7). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OpenShiftScreen(
    staffName: String,
    error: String?,
    onOpen: (Long) -> Unit,
    onPastShifts: () -> Unit,
    modifier: Modifier = Modifier
) {
    var cash by remember { mutableLongStateOf(0L) }
    Box(modifier.fillMaxSize().background(PosColors.surface).padding(32.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.width(980.dp).background(Color.White, RoundedCornerShape(28.dp))
        ) {
            Column(
                Modifier.width(
                    380.dp
                ).fillMaxHeight().background(PosColors.primaryDeep, RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp))
                    .padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(Modifier.size(56.dp).background(PosColors.highlight, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                    Icon(PosIcons.Shift, contentDescription = null, tint = PosColors.onHighlight, modifier = Modifier.size(28.dp))
                }
                Text(stringResource(R.string.shift_open_title), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    stringResource(R.string.shift_open_message, staffName),
                    color = Color(0xFFD3E4FD),
                    fontSize = 16.sp,
                    lineHeight = 22.sp
                )
                listOf(R.string.shift_open_step1, R.string.shift_open_step2, R.string.shift_open_step3).forEachIndexed { i, step ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(28.dp).background(Color(0x33FFFFFF), CircleShape), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(stringResource(step), color = Color.White, fontSize = 15.sp, lineHeight = 20.sp)
                    }
                }
            }
            Column(Modifier.weight(1f).padding(32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.shift_opening), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = PosColors.muted)
                AmountBox(formatRupiah(cash))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OPENING_PRESETS.forEach { v ->
                        ChoicePill(selected = cash == v, onClick = { cash = v }, label = { Text(formatRupiah(v)) })
                    }
                }
                AmountPad(cash, { cash = it }, Modifier.fillMaxWidth(), keyHeight = 60.dp)
                error?.let { NoticeBar(it, PillTone.Danger) }
                Button(
                    onClick = { onOpen(cash) },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.primary),
                    modifier = Modifier.fillMaxWidth().height(64.dp)
                ) { Text(stringResource(R.string.shift_open_action), fontSize = 19.sp, fontWeight = FontWeight.Bold) }
                SoftButton(stringResource(R.string.past_shifts_title), onPastShifts, Modifier.fillMaxWidth())
            }
        }
    }
}

/** Shift tab: totals at a glance, the drawer breakdown, and the four cash actions (docs/PAYMENTS.md). */
@Composable
fun ShiftPanel(
    summary: ShiftSummary,
    blindClose: Boolean,
    error: String?,
    closeSubtitle: String,
    onCashMovement: (kind: String, amount: Long, reason: String) -> Unit,
    onNoSale: (reason: String) -> Unit,
    onClose: (counted: Long, note: String) -> Unit,
    onPastShifts: () -> Unit,
    modifier: Modifier = Modifier
) {
    var movement by remember { mutableStateOf<String?>(null) }
    var noSale by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val sales = summary.methods.sumOf { it.amount }
    Column(modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        PageHeader(stringResource(R.string.shift_title), subtitle = closeSubtitle)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    StatTile(
                        stringResource(R.string.shift_stat_sales),
                        formatRupiah(sales),
                        Modifier.weight(1f).fillMaxHeight(),
                        PillTone.Brand
                    )
                    StatTile(
                        stringResource(R.string.shift_stat_orders),
                        summary.paidOrders.toString(),
                        Modifier.weight(1f).fillMaxHeight(),
                        hint = stringResource(R.string.shift_stat_voids_refunds, summary.voidedOrders, summary.refunds)
                    )
                    StatTile(
                        stringResource(R.string.shift_stat_bills),
                        summary.openBills.toString(),
                        Modifier.weight(1f).fillMaxHeight(),
                        if (summary.openBills > 0) PillTone.Warn else PillTone.Neutral
                    )
                }
                if (summary.openBills > 0) NoticeBar(stringResource(R.string.shift_open_bills_warning, summary.openBills), PillTone.Warn)
                error?.let { NoticeBar(it, PillTone.Danger) }
                SectionCard(title = stringResource(R.string.shift_drawer_title), icon = PosIcons.Cash) {
                    InfoRow(stringResource(R.string.shift_opening), formatRupiah(summary.shift.openingCash))
                    InfoRow(stringResource(R.string.shift_cash_sales), formatRupiah(summary.cashSales))
                    if (summary.cashRefunds > 0) {
                        InfoRow(stringResource(R.string.shift_cash_refunds), formatRupiah(-summary.cashRefunds))
                    }
                    InfoRow(stringResource(R.string.shift_cash_in), formatRupiah(summary.cashIn))
                    InfoRow(stringResource(R.string.shift_cash_out), formatRupiah(-summary.cashOut))
                    HorizontalDivider(color = PosColors.divider)
                    if (blindClose) {
                        Text(stringResource(R.string.shift_expected_hidden), fontSize = 14.sp, color = PosColors.muted, lineHeight = 19.sp)
                    } else {
                        InfoRow(
                            stringResource(R.string.shift_expected),
                            formatRupiah(summary.expectedCash),
                            emphasis = true,
                            valueColor = PosColors.primary
                        )
                    }
                }
                SectionCard(title = stringResource(R.string.shift_methods_title), icon = PosIcons.Receipts) {
                    if (summary.methods.isEmpty()) {
                        Text(stringResource(R.string.shift_methods_empty), fontSize = 15.sp, color = PosColors.muted)
                    }
                    summary.methods.forEach {
                        InfoRow(stringResource(R.string.shift_method_line, methodLabel(it.method), it.count), formatRupiah(it.amount))
                    }
                }
            }
            Column(Modifier.width(340.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionTile(PosIcons.CashIn, stringResource(R.string.shift_cash_in_action), stringResource(R.string.shift_cash_in_help), {
                    movement =
                        "in"
                })
                ActionTile(PosIcons.CashOut, stringResource(R.string.shift_cash_out_action), stringResource(R.string.shift_cash_out_help), {
                    movement =
                        "out"
                })
                ActionTile(PosIcons.Drawer, stringResource(R.string.shift_no_sale_action), stringResource(R.string.shift_no_sale_short), {
                    noSale =
                        true
                })
                ActionTile(
                    PosIcons.Receipts,
                    stringResource(R.string.past_shifts_title),
                    stringResource(R.string.past_shifts_help),
                    onPastShifts
                )
                Box(Modifier.height(4.dp))
                ActionTile(
                    PosIcons.Lock,
                    stringResource(R.string.shift_close_action),
                    stringResource(R.string.shift_close_help),
                    { closing = true },
                    primary = true
                )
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
        CloseShiftScreen(summary, blindClose, closeSubtitle, onClose = { counted, note ->
            onClose(counted, note)
            closing = false
        }, onDismiss = { closing = false })
    }
}

/** Quick reasons fill the field; the cashier can still type their own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReasonPicker(
    presets: List<String>,
    reason: String,
    onReason: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.shift_reason_title), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = PosColors.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.forEach { p -> ChoicePill(selected = reason == p, onClick = { onReason(p) }, label = { Text(p) }) }
        }
        OutlinedTextField(
            value = reason,
            onValueChange = { onReason(it.take(120)) },
            label = { Text(stringResource(R.string.shift_movement_reason)) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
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
    val cashIn = kind == "in"
    val presets =
        if (cashIn) {
            listOf(stringResource(R.string.reason_in_change), stringResource(R.string.reason_in_owner))
        } else {
            listOf(
                stringResource(R.string.reason_out_ice),
                stringResource(R.string.reason_out_supplies),
                stringResource(R.string.reason_out_gas),
                stringResource(R.string.reason_out_deposit)
            )
        }
    PosAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(if (cashIn) R.string.shift_cash_in_action else R.string.shift_cash_out_action),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    stringResource(if (cashIn) R.string.shift_cash_in_help else R.string.shift_cash_out_help),
                    fontSize = 15.sp,
                    color = PosColors.muted
                )
            }
        },
        text = {
            Row(Modifier.width(720.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AmountBox(formatRupiah(amount))
                    AmountPad(amount, { amount = it }, Modifier.fillMaxWidth(), keyHeight = 56.dp)
                }
                Column(Modifier.weight(1f)) { ReasonPicker(presets, reason) { reason = it } }
            }
        },
        confirmButton = {
            Button(
                enabled = amount > 0 && reason.isNotBlank(),
                onClick = { onSave(amount, reason) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(52.dp)
            ) { Text(stringResource(R.string.action_save), fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { SoftButton(stringResource(R.string.action_cancel), onDismiss, height = 52.dp) }
    )
}

/** No sale needs a reason here and a manager PIN after it (CLAUDE.md rule 6). */
@Composable
private fun NoSaleDialog(
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by remember { mutableStateOf("") }
    val presets =
        listOf(
            stringResource(R.string.reason_drawer_change),
            stringResource(R.string.reason_drawer_check),
            stringResource(R.string.reason_drawer_fix)
        )
    PosAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shift_no_sale_action), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(Modifier.width(520.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                NoticeBar(stringResource(R.string.shift_no_sale_help), PillTone.Warn, icon = PosIcons.Lock)
                ReasonPicker(presets, reason) { reason = it }
            }
        },
        confirmButton = {
            Button(
                enabled = reason.isNotBlank(),
                onClick = { onOpen(reason) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(52.dp)
            ) { Text(stringResource(R.string.shift_no_sale_action), fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { SoftButton(stringResource(R.string.action_cancel), onDismiss, height = 52.dp) }
    )
}
