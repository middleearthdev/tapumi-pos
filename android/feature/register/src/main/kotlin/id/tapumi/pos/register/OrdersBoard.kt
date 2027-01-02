package id.tapumi.pos.register

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.db.OrderLineEntity
import id.tapumi.pos.db.OrderLineModifierEntity
import id.tapumi.pos.designsystem.EmptyState
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons
import kotlinx.coroutines.delay

/** Minutes since payment before a Diproses card turns yellow, then red. */
const val PREP_WAIT_WARN_MINUTES = 10
const val PREP_WAIT_LATE_MINUTES = 20

private const val UNDO_SECONDS = 8

/** Kitchen preset board: Diproses → Siap → Diambil, compact so many orders fit, with a way back from a mistaken tap. */
@Composable
fun OrdersBoard(
    queue: List<OrderEntity>,
    lines: List<OrderLineEntity>,
    modifiers: List<OrderLineModifierEntity>,
    nowMillis: () -> Long,
    onAdvance: (String) -> Unit,
    onRevert: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var now by remember { mutableLongStateOf(nowMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = nowMillis()
        }
    }
    var pickedUp by remember { mutableStateOf<OrderEntity?>(null) }
    LaunchedEffect(pickedUp) {
        if (pickedUp != null) {
            delay(UNDO_SECONDS * 1000L)
            pickedUp = null
        }
    }
    val byOrder = remember(lines) { lines.groupBy { it.orderId } }
    val byLine = remember(modifiers) { modifiers.groupBy { it.lineId } }
    val preparing = queue.filter { it.prepStatus == "preparing" }
    val ready = queue.filter { it.prepStatus == "ready" }
    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.board_title), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Text(stringResource(R.string.board_summary, preparing.size, ready.size), fontSize = 12.sp, color = PosColors.muted)
            }
            if (queue.isEmpty()) {
                EmptyState(
                    stringResource(R.string.board_empty_title),
                    stringResource(R.string.board_empty),
                    Modifier.weight(1f),
                    PosIcons.Orders
                )
            } else {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val prepTitle = stringResource(R.string.board_preparing)
                    BoardColumn(prepTitle, preparing.size, PosColors.warnFg, PosColors.warnBg, Modifier.weight(3f)) {
                        items(preparing, key = { it.id }) { o ->
                            val mins = ((now - (o.closedAtMillis ?: now)) / 60_000).toInt()
                            OrderCard(o, byOrder[o.id].orEmpty(), byLine, mins, ready = false) { onAdvance(o.id) }
                        }
                    }
                    val readyTitle = stringResource(R.string.board_ready)
                    BoardColumn(readyTitle, ready.size, PosColors.okFg, PosColors.okBg, Modifier.weight(2f)) {
                        items(ready, key = { it.id }) { o ->
                            val mins = ((now - o.updatedAtMillis) / 60_000).toInt()
                            OrderCard(o, byOrder[o.id].orEmpty(), byLine, mins, ready = true, onBack = { onRevert(o.id) }) {
                                onAdvance(o.id)
                                pickedUp = o
                            }
                        }
                    }
                }
            }
        }
        pickedUp?.let { o ->
            UndoBar(o, Modifier.align(Alignment.BottomCenter)) {
                onRevert(o.id)
                pickedUp = null
            }
        }
    }
}

@Composable
private fun UndoBar(
    order: OrderEntity,
    modifier: Modifier,
    onUndo: () -> Unit
) {
    Row(
        modifier
            .padding(bottom = 14.dp)
            .background(PosColors.ink, RoundedCornerShape(10.dp))
            .padding(start = 14.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(stringResource(R.string.board_picked_up, order.queueNo ?: 0), color = Color.White, fontSize = 13.sp)
        Button(
            onClick = onUndo,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PosColors.highlight, contentColor = PosColors.onHighlight),
            contentPadding = PaddingValues(horizontal = 14.dp),
            modifier = Modifier.height(34.dp)
        ) { Text(stringResource(R.string.board_undo), fontSize = 13.sp, fontWeight = FontWeight.Bold) }
    }
}

/** Elapsed time a cashier can read at a glance: minutes, then hours, then days. */
@Composable
fun waitLabel(minutes: Int): String {
    val m = minutes.coerceAtLeast(0)
    return when {
        m < 60 -> stringResource(R.string.wait_minutes, m)
        m < 24 * 60 -> stringResource(R.string.wait_hours, m / 60)
        else -> stringResource(R.string.wait_days, m / (24 * 60))
    }
}

@Composable
private fun BoardColumn(
    title: String,
    count: Int,
    fg: Color,
    bg: Color,
    modifier: Modifier,
    content: LazyStaggeredGridScope.() -> Unit
) {
    Column(
        modifier.fillMaxHeight().background(Color.White, RoundedCornerShape(10.dp)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(8.dp).background(fg, CircleShape))
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Box(Modifier.background(bg, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 1.dp)) {
                Text(count.toString(), color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Adaptive(200.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalItemSpacing = 6.dp,
            contentPadding = PaddingValues(bottom = 56.dp),
            content = content
        )
    }
}

@Composable
private fun OrderCard(
    order: OrderEntity,
    lines: List<OrderLineEntity>,
    mods: Map<String, List<OrderLineModifierEntity>>,
    minutes: Int,
    ready: Boolean,
    onBack: (() -> Unit)? = null,
    onNext: () -> Unit
) {
    val mins = minutes.coerceAtLeast(0)
    val (ageBg, ageFg) =
        when {
            ready -> PosColors.okBg to PosColors.okFg
            mins >= PREP_WAIT_LATE_MINUTES -> PosColors.dangerBg to PosColors.dangerFg
            mins >= PREP_WAIT_WARN_MINUTES -> PosColors.warnBg to PosColors.warnFg
            else -> PosColors.surface to PosColors.muted
        }
    Card(
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(if (ready) 1.5.dp else 1.dp, if (ready) PosColors.success else PosColors.line),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier
                        .background(if (ready) PosColors.okBg else PosColors.primaryTint, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        "#${order.queueNo ?: 0}",
                        color = if (ready) PosColors.okFg else PosColors.primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        order.customerName.ifBlank { order.receiptNo.orEmpty() },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(orderTypeLabel(order.orderType), fontSize = 10.sp, lineHeight = 12.sp, color = PosColors.muted)
                }
                Text(
                    if (ready) stringResource(R.string.board_ready_for, waitLabel(mins)) else waitLabel(mins),
                    color = ageFg,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(ageBg, RoundedCornerShape(50)).padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
            HorizontalDivider(color = PosColors.divider)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                lines.forEach { l ->
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("${l.qty}×", fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, color = PosColors.primary)
                        Column(Modifier.weight(1f)) {
                            Text(
                                listOf(l.itemName, l.variantName).filter { it.isNotBlank() }.joinToString(" · "),
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            val extras = mods[l.id].orEmpty().joinToString(", ") { it.name }
                            if (extras.isNotBlank()) Text(extras, fontSize = 11.sp, lineHeight = 13.sp, color = Color(0xFF334059))
                            if (l.note.isNotBlank()) {
                                Text(
                                    stringResource(R.string.board_note, l.note),
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    color = PosColors.warnFg,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (onBack != null) {
                    OutlinedButton(
                        onClick = onBack,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, PosColors.line),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(
                            stringResource(R.string.board_back),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PosColors.primary
                        )
                    }
                }
                Button(
                    onClick = onNext,
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (ready) PosColors.success else PosColors.primary),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.weight(1f).height(32.dp)
                ) {
                    Text(
                        stringResource(if (ready) R.string.board_picked_up_action else R.string.board_mark_ready),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
