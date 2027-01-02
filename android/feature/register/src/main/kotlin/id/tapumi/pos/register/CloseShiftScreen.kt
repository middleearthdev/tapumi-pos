package id.tapumi.pos.register

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons
import id.tapumi.pos.money.formatRupiah
import id.tapumi.pos.order.CashDrawer
import id.tapumi.pos.sales.ShiftSummary

private val DENOMINATIONS = CashDrawer.DENOMINATIONS

private val denominationTints = listOf(
    0xFFF9D5DA, 0xFFCFE3F7, 0xFFD5EEDB, 0xFFE6D9F2, 0xFFEDE0C8, 0xFFE2E2E2, 0xFFF1E6C9, 0xFFEEEEEE, 0xFFEEEEEE, 0xFFEEEEEE
).map { Color(it) }

/**
 * Close shift in three steps (docs/PAYMENTS.md): count the drawer per note, then see the difference, then close.
 * With a blind close the expected cash stays hidden until the count is done; any difference needs a note.
 */
@Composable
fun CloseShiftScreen(
    summary: ShiftSummary,
    blind: Boolean,
    subtitle: String,
    onClose: (counted: Long, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    val counts = remember { mutableStateListOf<Long>().apply { repeat(DENOMINATIONS.size) { add(0L) } } }
    var step by remember { mutableStateOf(1) }
    var note by remember { mutableStateOf("") }
    val counted = CashDrawer.counted(counts)
    val diff = CashDrawer.difference(counted, summary.expectedCash)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding().background(PosColors.surface)) {
            Row(
                Modifier.fillMaxWidth().height(88.dp).background(Color.White).padding(horizontal = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                OutlinedButton(
                    onClick = { if (step == 1) onDismiss() else step = 1 },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, PosColors.line),
                    contentPadding = PaddingValues(start = 10.dp, end = 16.dp),
                    modifier = Modifier.height(44.dp)
                ) {
                    Icon(PosIcons.Back, contentDescription = null, tint = PosColors.primary, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.close_back), color = PosColors.primary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.close_title), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                    Text(subtitle, fontSize = 14.sp, color = PosColors.muted)
                }
                Steps(step)
            }
            HorizontalDivider(color = PosColors.line)
            Row(Modifier.weight(1f).padding(horizontal = 32.dp, vertical = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().background(Color.White, RoundedCornerShape(20.dp))
                        .border(1.dp, PosColors.line, RoundedCornerShape(20.dp)).padding(horizontal = 24.dp, vertical = 20.dp)
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            stringResource(R.string.close_count_title),
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(stringResource(R.string.close_count_help), fontSize = 14.sp, color = PosColors.muted)
                    }
                    Spacer(Modifier.height(8.dp))
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        DENOMINATIONS.indices.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                                pair.forEach { i ->
                                    DenominationRow(i, counts[i], enabled = step == 1, Modifier.weight(1f)) { counts[i] = it }
                                }
                            }
                        }
                    }
                }
                Column(Modifier.width(380.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(
                        Modifier.fillMaxWidth().background(
                            PosColors.primaryDeep,
                            RoundedCornerShape(20.dp)
                        ).padding(horizontal = 24.dp, vertical = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(stringResource(R.string.close_counted), color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp)
                        Text(formatRupiah(counted), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            stringResource(R.string.close_pieces, counts.sum().toInt()),
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 14.sp
                        )
                    }
                    if (step == 1) {
                        Column(
                            Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(20.dp))
                                .border(1.dp, PosColors.line, RoundedCornerShape(20.dp)).padding(horizontal = 22.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(stringResource(R.string.close_this_shift), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            CountRow(stringResource(R.string.close_paid), summary.paidOrders.toString())
                            CountRow(stringResource(R.string.close_voided), summary.voidedOrders.toString())
                            CountRow(stringResource(R.string.close_refunds), summary.refunds.toString())
                            CountRow(stringResource(R.string.close_open_bills), summary.openBills.toString(), warn = summary.openBills > 0)
                            if (!blind) CountRow(stringResource(R.string.shift_expected), formatRupiah(summary.expectedCash))
                        }
                        if (blind) {
                            Text(
                                stringResource(R.string.close_blind_help),
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = Color(0xFF5C3F00),
                                modifier = Modifier.fillMaxWidth().background(
                                    PosColors.warnBg,
                                    RoundedCornerShape(16.dp)
                                ).padding(horizontal = 18.dp, vertical = 14.dp)
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        BigButton(stringResource(R.string.close_done_counting)) { step = 2 }
                    } else {
                        Column(
                            Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(20.dp))
                                .border(1.dp, PosColors.line, RoundedCornerShape(20.dp)).padding(horizontal = 22.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CountRow(stringResource(R.string.shift_expected), formatRupiah(summary.expectedCash))
                            CountRow(stringResource(R.string.close_counted), formatRupiah(counted))
                            HorizontalDivider(color = PosColors.divider)
                            val (text, bg, fg) =
                                when {
                                    diff == 0L -> Triple(stringResource(R.string.close_match), PosColors.okBg, PosColors.okFg)
                                    diff > 0 -> Triple(
                                        stringResource(R.string.close_over, formatRupiah(diff)),
                                        PosColors.warnBg,
                                        PosColors.warnFg
                                    )
                                    else -> Triple(
                                        stringResource(R.string.close_under, formatRupiah(-diff)),
                                        PosColors.dangerBg,
                                        PosColors.dangerFg
                                    )
                                }
                            Text(
                                text,
                                color = fg,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.fillMaxWidth().background(bg, RoundedCornerShape(12.dp)).padding(12.dp)
                            )
                            if (diff != 0L) {
                                OutlinedTextField(
                                    value = note,
                                    onValueChange = { note = it.take(200) },
                                    shape = RoundedCornerShape(12.dp),
                                    label = { Text(stringResource(R.string.shift_difference_note)) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        BigButton(stringResource(R.string.shift_close_action), enabled = diff == 0L || note.isNotBlank()) {
                            step = 3
                            onClose(counted, note.trim())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Steps(step: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(R.string.close_step_count, R.string.close_step_diff, R.string.close_step_done).forEachIndexed { i, label ->
            val on = i + 1 == step
            val done = i + 1 < step
            Row(
                Modifier.height(40.dp).background(if (on) PosColors.primaryTint else Color.Transparent, RoundedCornerShape(20.dp))
                    .padding(start = 6.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    Modifier.size(28.dp).background(if (on || done) PosColors.primary else PosColors.line, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${i + 1}",
                        color = if (on ||
                            done
                        ) {
                            Color.White
                        } else {
                            PosColors.muted
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Text(
                    stringResource(label),
                    color = if (on) PosColors.primary else PosColors.muted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun DenominationRow(
    index: Int,
    count: Long,
    enabled: Boolean,
    modifier: Modifier,
    onCount: (Long) -> Unit
) {
    val value = DENOMINATIONS[index]
    Column(modifier) {
        Row(Modifier.height(64.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.width(80.dp).height(40.dp).background(denominationTints[index], RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) { Text(if (value >= 1000) "${value / 1000}rb" else value.toString(), fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            if (enabled) {
                CountStepper(count, onCount)
            } else {
                Text("$count ×", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(140.dp))
            }
            Text(
                formatRupiah(value * count),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (count > 0) PosColors.ink else Color(0xFF76839B),
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }
        HorizontalDivider(color = PosColors.divider)
    }
}

/** Plus and minus for single pieces; the count itself can also be typed for a stack of coins. */
@Composable
private fun CountStepper(
    count: Long,
    onCount: (Long) -> Unit
) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    val minus = stringResource(R.string.qty_minus)
    val plus = stringResource(R.string.qty_plus)
    OutlinedButton(
        onClick = { if (count > 0) onCount(count - 1) },
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, PosColors.line),
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier.size(44.dp)
    ) { Text("−", fontSize = 22.sp, color = PosColors.primary, modifier = Modifier.semanticsLabel(minus)) }
    BasicTextField(
        value = if (count == 0L) "" else count.toString(),
        onValueChange = { t -> onCount(t.filter(Char::isDigit).take(4).toLongOrNull() ?: 0L) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = PosColors.ink),
        decorationBox = { inner ->
            Box(Modifier.width(48.dp).height(44.dp), contentAlignment = Alignment.Center) {
                if (count == 0L) Text("0", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color(0xFF76839B))
                inner()
            }
        }
    )
    Button(
        onClick = { onCount(count + 1) },
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = PosColors.primaryTint, contentColor = PosColors.primary),
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier.size(44.dp)
    ) { Text("+", fontSize = 22.sp, modifier = Modifier.semanticsLabel(plus)) }
}

private fun Modifier.semanticsLabel(label: String) =
    semantics { contentDescription = label }

@Composable
private fun CountRow(
    label: String,
    value: String,
    warn: Boolean = false
) {
    Row {
        Text(label, fontSize = 15.sp, color = PosColors.muted, modifier = Modifier.weight(1f))
        Text(
            value,
            fontSize = 15.sp,
            color = if (warn) Color(0xFFB45309) else PosColors.ink,
            fontWeight = if (warn) FontWeight.Bold else null
        )
    }
}

@Composable
private fun BigButton(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        colors = ButtonDefaults.buttonColors(containerColor = PosColors.primary),
        modifier = Modifier.fillMaxWidth().height(72.dp)
    ) { Text(label, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
}
