package id.tapumi.pos.register

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.db.OrderLineEntity
import id.tapumi.pos.db.OrderLineModifierEntity
import id.tapumi.pos.db.PaymentEntity
import id.tapumi.pos.designsystem.EmptyState
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.money.formatRupiah
import id.tapumi.pos.order.RegisterPolicy

/** Cart on the right of the register; order type and name are only asked when the outlet uses them. */
@Composable
fun CartPanel(
    order: OrderEntity?,
    lines: List<OrderLineEntity>,
    modifiers: List<OrderLineModifierEntity>,
    payments: List<PaymentEntity>,
    policy: RegisterPolicy,
    onInfo: (orderType: String, name: String) -> Unit,
    onLine: (OrderLineEntity) -> Unit,
    onQty: (OrderLineEntity, Long) -> Unit,
    onDiscount: () -> Unit,
    onSaveBill: () -> Unit,
    onVoid: () -> Unit,
    onCharge: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        if (order == null || lines.isEmpty()) {
            EmptyState(stringResource(R.string.cart_title), stringResource(R.string.cart_empty))
            return@Column
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    order.receiptNo?.let { stringResource(R.string.cart_bill, it) } ?: stringResource(R.string.cart_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                order.queueNo?.takeIf { policy.usesQueue }?.let { Text("#$it", style = MaterialTheme.typography.titleLarge) }
            }
            if (policy.asksOrderType) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    policy.orderTypes.forEach { t ->
                        FilterChip(selected = order.orderType == t, onClick = {
                            onInfo(t, order.customerName)
                        }, label = { Text(orderTypeLabel(t)) })
                    }
                }
            }
            if (policy.asksName) {
                var name by remember(order.id) { mutableStateOf(order.customerName) }
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it.take(40)
                        onInfo(order.orderType, name)
                    },
                    singleLine = true,
                    label = {
                        Text(
                            stringResource(if (policy.requiresName) R.string.cart_name_required else R.string.cart_name_optional)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        HorizontalDivider()
        LazyColumn(Modifier.weight(1f)) {
            items(lines, key = { it.id }) { line ->
                CartLine(line, modifiers.filter { it.lineId == line.id }, onClick = { onLine(line) }, onQty = { onQty(line, it) })
                HorizontalDivider()
            }
        }
        Totals(order, payments)
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onDiscount) { Text(stringResource(R.string.cart_discount)) }
            TextButton(onClick = onSaveBill) { Text(stringResource(R.string.cart_save_bill)) }
            TextButton(onClick = onVoid) { Text(stringResource(R.string.cart_void), color = PosColors.unavailable) }
        }
        val due = order.total - payments.sumOf { it.amount }
        Button(onClick = onCharge, modifier = Modifier.fillMaxWidth().padding(16.dp).height(64.dp)) {
            Text(stringResource(R.string.cart_charge, formatRupiah(due)), style = MaterialTheme.typography.titleLarge)
        }
    }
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
    onClick: () -> Unit,
    onQty: (Long) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f)) {
            val title = if (line.variantName.isBlank()) line.itemName else "${line.itemName} · ${line.variantName}"
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (mods.isNotEmpty()) Text(mods.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodySmall)
            if (line.note.isNotBlank()) Text(line.note, style = MaterialTheme.typography.bodySmall, color = PosColors.primary)
            if (line.lineDiscount > 0) {
                Text(
                    stringResource(R.string.cart_line_discount, formatRupiah(line.lineDiscount)),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        OutlinedButton(onClick = { onQty(line.qty - 1) }) { Text("−") }
        Text(line.qty.toString(), style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = { onQty(line.qty + 1) }) { Text("+") }
        Text(formatRupiah(line.gross - line.lineDiscount), style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun Totals(
    order: OrderEntity,
    payments: List<PaymentEntity>
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        AmountRow(stringResource(R.string.cart_subtotal), order.gross)
        if (order.discountTotal > 0) AmountRow(stringResource(R.string.cart_discount_total), -order.discountTotal)
        if (order.service > 0) AmountRow(stringResource(R.string.cart_service, percent(order.serviceRateBp)), order.service)
        if (order.tax > 0) {
            val label = "${order.taxLabel} ${percent(order.taxRateBp)}"
            AmountRow(if (order.taxInclusive) stringResource(R.string.cart_tax_included, label) else label, order.tax)
        }
        AmountRow(stringResource(R.string.cart_total), order.total, bold = true)
        payments.forEach { AmountRow(stringResource(R.string.cart_paid, methodLabel(it.method)), -it.amount) }
    }
}

@Composable
fun AmountRow(
    label: String,
    amount: Long,
    bold: Boolean = false
) {
    Row(Modifier.fillMaxWidth()) {
        val style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium
        Text(label, style = style, modifier = Modifier.weight(1f))
        Text(formatRupiah(amount), style = style, fontWeight = if (bold) FontWeight.Bold else null)
    }
}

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
