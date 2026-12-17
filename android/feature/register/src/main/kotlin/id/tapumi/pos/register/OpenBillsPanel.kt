package id.tapumi.pos.register

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.db.OrderLineEntity
import id.tapumi.pos.designsystem.EmptyState
import id.tapumi.pos.designsystem.PillTone
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons
import id.tapumi.pos.designsystem.SoftButton
import id.tapumi.pos.designsystem.StatusPill
import id.tapumi.pos.money.formatRupiah
import kotlinx.coroutines.delay

private const val ALL = ""

/** Minutes an Open bill may wait before its card turns yellow, then red. */
const val BILL_WAIT_WARN_MINUTES = 20
const val BILL_WAIT_LATE_MINUTES = 45

/** Open bills as cards, oldest first; the cashier can charge straight from a card. */
@Composable
fun OpenBillsPanel(
    bills: List<OrderEntity>,
    lines: List<OrderLineEntity>,
    nowMillis: () -> Long,
    showKitchen: Boolean,
    onOpen: (String) -> Unit,
    onCharge: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (bills.isEmpty()) {
        EmptyState(stringResource(R.string.bills_title), stringResource(R.string.bills_empty), modifier, PosIcons.Bills)
        return
    }
    var now by remember { mutableLongStateOf(nowMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = nowMillis()
        }
    }
    var type by rememberSaveable { mutableStateOf(ALL) }
    val byOrder = remember(lines) { lines.groupBy { it.orderId } }
    val types = bills.map { it.orderType }.distinct()
    val shown = if (type == ALL) bills else bills.filter { it.orderType == type }
    Column(modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.bills_title), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    stringResource(R.string.bills_summary, bills.size, formatRupiah(bills.sumOf { it.total })),
                    fontSize = 15.sp,
                    color = PosColors.muted
                )
            }
            if (types.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf(ALL) + types).forEach { t ->
                        val on = t == type
                        Button(
                            onClick = { type = t },
                            shape = RoundedCornerShape(22.dp),
                            border = BorderStroke(1.dp, if (on) PosColors.primary else PosColors.line),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (on) PosColors.primary else Color.White,
                                contentColor = if (on) Color.White else PosColors.primary
                            ),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Text(
                                if (t ==
                                    ALL
                                ) {
                                    stringResource(R.string.bills_all)
                                } else {
                                    orderTypeLabel(t)
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(300.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(shown, key = { it.id }) { b ->
                BillCard(
                    b,
                    byOrder[b.id].orEmpty(),
                    ((now - b.createdAtMillis) / 60_000).toInt().coerceAtLeast(0),
                    showKitchen,
                    onOpen,
                    onCharge
                )
            }
        }
    }
}

@Composable
private fun BillCard(
    bill: OrderEntity,
    lines: List<OrderLineEntity>,
    minutes: Int,
    showKitchen: Boolean,
    onOpen: (String) -> Unit,
    onCharge: (String) -> Unit
) {
    Card(
        onClick = { onOpen(bill.id) },
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, PosColors.line),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                bill.queueNo?.let { q ->
                    Box(
                        Modifier.size(48.dp).background(PosColors.primaryTint, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("#$q", color = PosColors.primary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        bill.customerName.ifBlank { bill.receiptNo.orEmpty() },
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(orderTypeLabel(bill.orderType), fontSize = 13.sp, color = PosColors.muted)
                }
                StatusPill(
                    waitLabel(minutes),
                    when {
                        minutes >= BILL_WAIT_LATE_MINUTES -> PillTone.Danger
                        minutes >= BILL_WAIT_WARN_MINUTES -> PillTone.Warn
                        else -> PillTone.Ok
                    }
                )
            }
            Text(
                lines.joinToString(", ") { "${it.qty} ${it.itemName}" },
                fontSize = 14.sp,
                color = Color(0xFF3B3852),
                lineHeight = 20.sp,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (showKitchen) {
                val pending = lines.sumOf { (it.qty - it.kitchenQty).coerceAtLeast(0) }.toInt()
                val color = if (pending > 0) Color(0xFFB45309) else PosColors.okFg
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(8.dp).background(color, CircleShape))
                    Text(
                        if (pending >
                            0
                        ) {
                            stringResource(R.string.bills_kitchen_pending, pending)
                        } else {
                            stringResource(R.string.bills_kitchen_done)
                        },
                        color = color,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            HorizontalDivider(color = PosColors.divider)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(formatRupiah(bill.total), fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                SoftButton(stringResource(R.string.bills_open), { onOpen(bill.id) })
                Button(
                    onClick = { onCharge(bill.id) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.primary),
                    modifier = Modifier.height(48.dp)
                ) { Text(stringResource(R.string.charge), fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}
