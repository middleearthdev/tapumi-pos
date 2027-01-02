package id.tapumi.pos.register

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.db.OrderLineEntity
import id.tapumi.pos.db.OrderLineModifierEntity
import id.tapumi.pos.db.PaymentEntity
import id.tapumi.pos.designsystem.ChargeButton
import id.tapumi.pos.designsystem.EmptyState
import id.tapumi.pos.designsystem.PillTone
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.QtyStepper
import id.tapumi.pos.designsystem.SoftButton
import id.tapumi.pos.designsystem.StatusPill
import id.tapumi.pos.money.formatRupiah
import id.tapumi.pos.order.RegisterPolicy
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Cart on the right of the register; order type and name are only asked when the outlet uses them. */
@Composable
fun CartPanel(
    order: OrderEntity?,
    lines: List<OrderLineEntity>,
    modifiers: List<OrderLineModifierEntity>,
    payments: List<PaymentEntity>,
    policy: RegisterPolicy,
    zone: ZoneId,
    onInfo: (orderType: String, name: String) -> Unit,
    onLine: (OrderLineEntity) -> Unit,
    onQty: (OrderLineEntity, Long) -> Unit,
    onDiscount: () -> Unit,
    onSaveBill: () -> Unit,
    onVoid: () -> Unit,
    onCharge: () -> Unit,
    onMove: () -> Unit,
    onSplit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxSize().background(Color.White)) {
        if (order == null || lines.isEmpty()) {
            EmptyState(stringResource(R.string.cart_title), stringResource(R.string.cart_empty))
            return@Column
        }
        CartHeader(order, policy, zone, onInfo)
        HorizontalDivider(color = PosColors.divider)
        val showKitchen = policy.usesQueue && order.status == OrderEntity.OPEN
        LazyColumn(Modifier.weight(1f)) {
            items(lines, key = { it.id }) { line ->
                CartLine(
                    line,
                    modifiers.filter { it.lineId == line.id },
                    showKitchen,
                    onClick = { onLine(line) },
                    onQty = { onQty(line, it) }
                )
                HorizontalDivider(color = PosColors.divider)
            }
        }
        Column(
            Modifier.fillMaxWidth().background(Color(0xFFFAFCFF)).padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Totals(order, payments)
            val canSplit = payments.isEmpty() && lines.sumOf { it.qty } > 1
            val canMove = order.status == OrderEntity.OPEN
            if (canSplit || canMove) {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (canSplit) SoftButton(stringResource(R.string.split_action), onSplit, Modifier.weight(1f))
                    if (canMove) SoftButton(stringResource(R.string.move_action), onMove, Modifier.weight(1f))
                }
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton(stringResource(R.string.cart_discount), onDiscount, Modifier.weight(1f))
                SoftButton(stringResource(R.string.cart_save_bill), onSaveBill, Modifier.weight(1f))
                SoftButton(stringResource(R.string.cart_void), onVoid, Modifier.weight(1f), danger = true)
            }
            val due = order.total - payments.sumOf { it.amount }
            ChargeButton(
                stringResource(R.string.charge),
                formatRupiah(due),
                onCharge,
                Modifier.fillMaxWidth().padding(top = 8.dp)
            )
        }
    }
}

@Composable
private fun CartHeader(
    order: OrderEntity,
    policy: RegisterPolicy,
    zone: ZoneId,
    onInfo: (String, String) -> Unit
) {
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            order.queueNo?.takeIf { policy.usesQueue }?.let {
                Box(Modifier.size(56.dp).background(PosColors.highlight, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                    Text("#$it", color = PosColors.onHighlight, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    order.customerName.ifBlank { stringResource(R.string.cart_title) },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                order.receiptNo?.let {
                    Text(
                        stringResource(R.string.cart_open_bill, it, clockTime(order.createdAtMillis, zone)),
                        fontSize = 13.sp,
                        color = PosColors.muted
                    )
                }
            }
        }
        if (policy.asksOrderType && policy.orderTypes.size > 1) {
            Row(Modifier.fillMaxWidth().background(Color(0xFFEDF3FB), RoundedCornerShape(12.dp)).padding(4.dp)) {
                policy.orderTypes.forEach { t ->
                    val on = order.orderType == t
                    Button(
                        onClick = { onInfo(t, order.customerName) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (on) Color.White else Color.Transparent,
                            contentColor = if (on) PosColors.primary else PosColors.muted
                        ),
                        elevation = if (on) ButtonDefaults.buttonElevation(defaultElevation = 1.dp) else null,
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) { Text(orderTypeLabel(t), fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold) }
                }
            }
        }
        // a saved bill changes its name through Move table, so the kitchen hears about it
        if (policy.asksName && order.status != OrderEntity.OPEN) NameField(order, policy, onInfo)
    }
}

/** Keeps what the cashier types while the saved name catches up, and picks up the name of a reopened bill. */
@Composable
private fun NameField(
    order: OrderEntity,
    policy: RegisterPolicy,
    onInfo: (String, String) -> Unit
) {
    var name by remember(order.id) { mutableStateOf(order.customerName) }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    // saved values arrive a beat behind typing, so they are only taken while the field is not being edited
    LaunchedEffect(order.id, order.customerName, focused) {
        if (!focused) name = order.customerName
    }
    OutlinedTextField(
        value = name,
        onValueChange = {
            name = it.take(40)
            onInfo(order.orderType, name)
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        shape = RoundedCornerShape(12.dp),
        label = { Text(stringResource(if (policy.requiresName) R.string.cart_name_required else R.string.cart_name_optional)) },
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
    )
}

@Composable
fun orderTypeLabel(code: String): String =
    stringResource(
        when (code) {
            "dine_in" -> R.string.order_type_dine_in
            else -> R.string.order_type_take_away
        }
    )

@Composable
private fun CartLine(
    line: OrderLineEntity,
    mods: List<OrderLineModifierEntity>,
    showKitchen: Boolean,
    onClick: () -> Unit,
    onQty: (Long) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(line.itemName, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val detail = listOfNotNull(
                line.variantName.takeIf { it.isNotBlank() },
                mods.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.name },
                line.note.takeIf { it.isNotBlank() }?.let { "\"$it\"" }
            ).joinToString(" · ")
            if (detail.isNotEmpty()) Text(detail, fontSize = 13.sp, color = PosColors.muted)
            if (line.lineDiscount > 0) {
                val off = stringResource(R.string.cart_line_discount, formatRupiah(line.lineDiscount))
                Text(
                    listOf(line.discountName, off).filter { it.isNotBlank() }.joinToString(" · "),
                    fontSize = 13.sp,
                    color = PosColors.okFg
                )
            }
            if (showKitchen) {
                when {
                    line.kitchenQty in 1 until line.qty ->
                        StatusPill(
                            stringResource(R.string.cart_kitchen_partial, line.kitchenQty.toInt(), (line.qty - line.kitchenQty).toInt()),
                            PillTone.Warn
                        )
                    line.kitchenQty > 0 -> StatusPill(stringResource(R.string.cart_kitchen_sent, line.kitchenQty.toInt()), PillTone.Warn)
                    else -> StatusPill(stringResource(R.string.cart_kitchen_new), PillTone.Brand)
                }
            }
        }
        QtyStepper(
            line.qty,
            onMinus = { onQty(line.qty - 1) },
            onPlus = { onQty(line.qty + 1) },
            minusLabel = stringResource(R.string.qty_minus),
            plusLabel = stringResource(R.string.qty_plus)
        )
        Text(
            formatRupiah(line.gross - line.lineDiscount),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.width(88.dp).padding(top = 10.dp)
        )
    }
}

@Composable
private fun Totals(
    order: OrderEntity,
    payments: List<PaymentEntity>
) {
    AmountRow(stringResource(R.string.cart_subtotal), order.gross)
    if (order.discountTotal > 0) {
        val name = order.orderDiscountName
        val label = stringResource(R.string.cart_discount_total)
        AmountRow(if (name.isBlank()) label else "$label ($name)", -order.discountTotal)
    }
    if (order.service > 0) AmountRow(stringResource(R.string.cart_service, percent(order.serviceRateBp)), order.service)
    if (order.tax > 0) {
        val label = "${order.taxLabel} ${percent(order.taxRateBp)}"
        AmountRow(if (order.taxInclusive) stringResource(R.string.cart_tax_included, label) else label, order.tax)
    }
    payments.forEach { AmountRow(stringResource(R.string.cart_paid, methodLabel(it.method)), -it.amount) }
}

@Composable
fun AmountRow(
    label: String,
    amount: Long,
    bold: Boolean = false
) {
    Row(Modifier.fillMaxWidth()) {
        val style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
        val color = if (bold) PosColors.ink else PosColors.muted
        Text(label, style = style, color = color, modifier = Modifier.weight(1f))
        Text(formatRupiah(amount), style = style, color = color, fontWeight = if (bold) FontWeight.Bold else null)
    }
}

/** Local wall-clock time of the outlet, e.g. 22.03. */
fun clockTime(
    millis: Long,
    zone: ZoneId
): String = DateTimeFormatter.ofPattern("HH.mm").format(Instant.ofEpochMilli(millis).atZone(zone))

/** Day and month for lists that span several days, e.g. "13/12". */
fun shortDate(
    millis: Long,
    zone: ZoneId
): String = DateTimeFormatter.ofPattern("dd/MM").format(Instant.ofEpochMilli(millis).atZone(zone))

/** 1000 basis points → "10%", 1050 → "10,5%". */
fun percent(bp: Int): String {
    val whole = bp / 100
    val frac = bp % 100
    return if (frac == 0) "$whole%" else "$whole,${frac.toString().padStart(2, '0').trimEnd('0')}%"
}

@Composable
fun methodLabel(code: String): String =
    stringResource(
        when (code) {
            "cash" -> R.string.method_cash
            "qris_static" -> R.string.method_qris
            "card_debit" -> R.string.method_debit
            "card_credit" -> R.string.method_credit
            else -> R.string.method_transfer
        }
    )
