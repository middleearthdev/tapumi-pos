package id.tapumi.pos.register

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.designsystem.ChoicePill
import id.tapumi.pos.designsystem.EmptyState
import id.tapumi.pos.designsystem.NoticeBar
import id.tapumi.pos.designsystem.PageHeader
import id.tapumi.pos.designsystem.PillTone
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons
import id.tapumi.pos.designsystem.SoftButton
import id.tapumi.pos.designsystem.StatusPill
import id.tapumi.pos.money.formatRupiah
import java.time.ZoneId

private enum class ReceiptFilter { All, Paid, Voided, Refunded }

/** Paid and voided orders, newest first, of this shift or of every shift on the tablet; reprints say SALINAN (docs/ORDERS.md). */
@Composable
fun ReceiptsPanel(
    orders: List<OrderEntity>,
    refunded: Map<String, Long>,
    zone: ZoneId,
    allShifts: Boolean,
    onAllShifts: (Boolean) -> Unit,
    searching: Boolean,
    onPrint: (String) -> Unit,
    onRefund: (String) -> Unit,
    onFindElsewhere: () -> Unit,
    finding: Boolean,
    notice: String?,
    modifier: Modifier = Modifier
) {
    if (orders.isEmpty() && allShifts && !searching) {
        EmptyState(stringResource(R.string.receipts_title), stringResource(R.string.receipts_empty), modifier, PosIcons.Receipts)
        return
    }
    var filter by rememberSaveable { mutableStateOf(ReceiptFilter.All) }
    val paid = orders.filter { it.status == OrderEntity.PAID }
    val shown =
        when (filter) {
            ReceiptFilter.All -> orders
            ReceiptFilter.Paid -> paid
            ReceiptFilter.Voided -> orders.filter { it.status == OrderEntity.VOIDED }
            ReceiptFilter.Refunded -> orders.filter { it.id in refunded }
        }
    Column(modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        PageHeader(
            stringResource(R.string.receipts_title),
            subtitle =
            if (allShifts) {
                stringResource(R.string.receipts_history)
            } else {
                stringResource(R.string.receipts_summary, paid.size, formatRupiah(paid.sumOf { it.total + it.roundingAmount }))
            }
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    ReceiptFilter.All to R.string.bills_all,
                    ReceiptFilter.Paid to R.string.receipts_paid,
                    ReceiptFilter.Voided to R.string.receipts_voided,
                    ReceiptFilter.Refunded to R.string.receipts_refunded
                ).forEach { (f, label) ->
                    ChoicePill(selected = filter == f, onClick = { filter = f }, label = { Text(stringResource(label)) })
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoicePill(
                selected = !allShifts,
                onClick = { onAllShifts(false) },
                label = { Text(stringResource(R.string.receipts_this_shift)) }
            )
            ChoicePill(selected = allShifts, onClick = {
                onAllShifts(true)
            }, label = { Text(stringResource(R.string.receipts_all_shifts)) })
        }
        notice?.let { NoticeBar(it, PillTone.Warn) }
        Column(
            Modifier.weight(
                1f
            ).fillMaxWidth().background(Color.White, RoundedCornerShape(20.dp)).border(1.dp, PosColors.line, RoundedCornerShape(20.dp))
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                HeaderCell(stringResource(R.string.receipts_col_time), Modifier.width(80.dp))
                HeaderCell(stringResource(R.string.receipts_col_no), Modifier.weight(1.4f))
                HeaderCell(stringResource(R.string.receipts_col_customer), Modifier.weight(1.4f))
                HeaderCell(stringResource(R.string.receipts_col_status), Modifier.width(150.dp))
                HeaderCell(stringResource(R.string.receipts_col_total), Modifier.width(140.dp), end = true)
                Box(Modifier.width(260.dp))
            }
            HorizontalDivider(color = PosColors.line)
            if (shown.isEmpty()) {
                Text(
                    stringResource(R.string.receipts_no_match),
                    fontSize = 16.sp,
                    color = PosColors.muted,
                    modifier = Modifier.padding(24.dp)
                )
                if (searching && orders.isEmpty()) {
                    Row(
                        Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        SoftButton(stringResource(R.string.receipts_elsewhere), onFindElsewhere, enabled = !finding)
                        Text(stringResource(R.string.receipts_elsewhere_help), fontSize = 14.sp, color = PosColors.muted)
                    }
                }
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 8.dp)) {
                items(shown, key = { it.id }) { o ->
                    ReceiptRow(o, refunded[o.id] ?: 0, zone, allShifts, onPrint, onRefund)
                    HorizontalDivider(color = PosColors.divider)
                }
            }
        }
    }
}

@Composable
private fun HeaderCell(
    text: String,
    modifier: Modifier,
    end: Boolean = false
) {
    Text(
        text.uppercase(),
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = PosColors.muted,
        letterSpacing = 0.6.sp,
        textAlign = if (end) androidx.compose.ui.text.style.TextAlign.End else null,
        modifier = modifier
    )
}

@Composable
private fun ReceiptRow(
    o: OrderEntity,
    refunded: Long,
    zone: ZoneId,
    showDate: Boolean,
    onPrint: (String) -> Unit,
    onRefund: (String) -> Unit
) {
    val voided = o.status == OrderEntity.VOIDED
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.width(80.dp)) {
            Text(o.closedAtMillis?.let { clockTime(it, zone) }.orEmpty(), fontSize = 16.sp, color = PosColors.muted)
            if (showDate) {
                Text(o.closedAtMillis?.let { shortDate(it, zone) }.orEmpty(), fontSize = 13.sp, color = PosColors.muted)
            }
        }
        Column(Modifier.weight(1.4f)) {
            Text(o.receiptNo.orEmpty(), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = PosColors.ink)
            Text(
                listOfNotNull(o.queueNo?.let { "#$it" }, orderTypeLabel(o.orderType)).joinToString(" · "),
                fontSize = 13.sp,
                color = PosColors.muted
            )
        }
        Text(
            o.customerName.ifBlank { "—" },
            fontSize = 16.sp,
            color = PosColors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.4f)
        )
        Box(Modifier.width(150.dp)) {
            when {
                voided -> StatusPill(stringResource(R.string.receipts_voided), PillTone.Danger)
                refunded > 0 -> StatusPill(stringResource(R.string.receipts_refunded_amount, formatRupiah(refunded)), PillTone.Warn)
                else -> StatusPill(stringResource(R.string.receipts_paid), PillTone.Ok)
            }
        }
        Text(
            formatRupiah(o.total + o.roundingAmount),
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = if (voided) PosColors.muted else PosColors.ink,
            textDecoration = if (voided) TextDecoration.LineThrough else null,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.width(140.dp)
        )
        Row(Modifier.width(260.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            if (!voided && refunded < o.total + o.roundingAmount) {
                SoftButton(stringResource(R.string.refund_action), { onRefund(o.id) }, height = 48.dp, danger = true)
            }
            SoftButton(stringResource(R.string.print_receipt), { onPrint(o.id) }, height = 48.dp)
        }
    }
}
