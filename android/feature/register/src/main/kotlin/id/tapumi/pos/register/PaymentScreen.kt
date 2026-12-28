package id.tapumi.pos.register

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.db.OrderLineEntity
import id.tapumi.pos.db.PaymentEntity
import id.tapumi.pos.designsystem.AmountPad
import id.tapumi.pos.designsystem.ChargeButton
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons
import id.tapumi.pos.money.formatRupiah
import id.tapumi.pos.order.PaymentMethod
import id.tapumi.pos.order.Tender
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Full-screen payment (docs/PAYMENTS.md): the total and change stay on the left, method, quick cash and keypad on the right.
 * Non-cash is confirmed after the customer paid outside the app; there is no card field anywhere (CLAUDE.md rule 5).
 */
@Composable
fun PaymentScreen(
    order: OrderEntity,
    lines: List<OrderLineEntity>,
    payments: List<PaymentEntity>,
    methods: List<PaymentMethod>,
    roundingUnit: Long,
    roundingMode: String,
    error: String?,
    onPay: (PaymentMethod, Long, String) -> Unit,
    onDismiss: () -> Unit,
    qrisImage: File? = null
) {
    val qris by produceState<ImageBitmap?>(null, qrisImage) {
        value = qrisImage?.let { f -> withContext(Dispatchers.IO) { BitmapFactory.decodeFile(f.path)?.asImageBitmap() } }
    }
    val remaining = order.total - payments.sumOf { it.amount }
    var method by remember { mutableStateOf(methods.firstOrNull() ?: PaymentMethod.Cash) }
    val cash = method == PaymentMethod.Cash
    val cashDue = Tender.cashDue(remaining, roundingUnit, roundingMode)
    val due = if (cash) cashDue else remaining
    var amount by remember { mutableLongStateOf(0L) }
    var reference by remember { mutableStateOf("") }
    LaunchedEffect(method, remaining) {
        amount = if (cash) 0 else remaining
        reference = ""
    }
    val change = if (cash) (amount - cashDue).coerceAtLeast(0) else 0
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Row(Modifier.fillMaxSize().background(PosColors.surface).safeDrawingPadding()) {
            Summary(order, lines, payments, due, if (cash && cashDue != remaining) remaining else null, amount, change, cash, onDismiss)
            Column(
                Modifier.weight(1f).fillMaxHeight().padding(horizontal = 32.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Text(stringResource(R.string.pay_title), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    methods.forEach { m ->
                        MethodButton(methodLabel(m.code), methodIcon(m), m == method, Modifier.weight(1f)) { method = m }
                    }
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            stringResource(if (cash) R.string.pay_received else R.string.pay_amount),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PosColors.muted
                        )
                        Box(
                            Modifier.fillMaxWidth().height(72.dp).background(Color.White, RoundedCornerShape(16.dp))
                                .border(2.dp, PosColors.primary, RoundedCornerShape(16.dp)).padding(horizontal = 20.dp),
                            contentAlignment = Alignment.CenterStart
                        ) { Text(formatRupiah(amount), fontSize = 34.sp, fontWeight = FontWeight.ExtraBold) }
                        if (cash) {
                            Text(
                                stringResource(R.string.pay_quick),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PosColors.muted
                            )
                            Tender.quickCash(cashDue).take(6).chunked(2).forEachIndexed { r, row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    row.forEachIndexed { c, v ->
                                        val on = amount == v
                                        OutlinedButton(
                                            onClick = { amount = v },
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(2.dp, if (on) PosColors.highlight else PosColors.line),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = if (on) PosColors.warnBg else Color.White,
                                                contentColor = PosColors.primary
                                            ),
                                            modifier = Modifier.weight(1f).height(60.dp)
                                        ) {
                                            Text(
                                                if (r == 0 && c == 0) stringResource(R.string.pay_exact) else formatRupiah(v),
                                                fontSize = 19.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    if (row.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        } else {
                            Text(stringResource(R.string.pay_non_cash_help), fontSize = 14.sp, color = PosColors.muted)
                            OutlinedTextField(
                                value = reference,
                                onValueChange = { reference = it.filter { c -> c.isLetterOrDigit() }.take(12) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                label = { Text(stringResource(R.string.pay_reference)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        error?.let { Text(it, color = PosColors.unavailable, fontSize = 15.sp) }
                    }
                    // non-cash is always the whole bill, so there is nothing to type
                    if (cash) AmountPad(amount, { amount = it }, Modifier.width(340.dp), keyHeight = 68.dp)
                    val code = qris
                    if (method == PaymentMethod.QrisStatic && code != null) QrisPanel(code, Modifier.weight(1f).fillMaxHeight())
                }
                val label = methodLabel(method.code)
                ChargeButton(
                    label = stringResource(R.string.pay_confirm),
                    amount =
                    if (cash && amount >= cashDue) {
                        stringResource(R.string.pay_confirm_cash, label, formatRupiah(amount), formatRupiah(change))
                    } else {
                        stringResource(R.string.pay_confirm_other, label, formatRupiah(amount))
                    },
                    onClick = { onPay(method, amount, reference) },
                    enabled = amount > 0 && amount >= due,
                    amountColor = PosColors.highlight,
                    height = 76.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** The static QRIS as large as the screen allows, on white so every phone reads it. */
@Composable
private fun QrisPanel(
    image: ImageBitmap,
    modifier: Modifier
) {
    Column(
        modifier.background(Color.White, RoundedCornerShape(18.dp)).border(1.dp, PosColors.line, RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            image,
            contentDescription = stringResource(R.string.pay_qris_image),
            contentScale = ContentScale.Fit,
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
        Text(stringResource(R.string.pay_qris_scan), fontSize = 14.sp, color = PosColors.muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Summary(
    order: OrderEntity,
    lines: List<OrderLineEntity>,
    payments: List<PaymentEntity>,
    due: Long,
    roundedFrom: Long?,
    received: Long,
    change: Long,
    cash: Boolean,
    onBack: () -> Unit
) {
    val soft = Color.White.copy(alpha = 0.8f)
    Column(
        Modifier.width(440.dp).fillMaxHeight().background(PosColors.primary).padding(horizontal = 32.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        OutlinedButton(
            onClick = onBack,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
            contentPadding = PaddingValues(start = 10.dp, end = 16.dp),
            modifier = Modifier.height(44.dp)
        ) {
            Icon(PosIcons.Back, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.pay_back), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val who =
                listOfNotNull(order.customerName.takeIf { it.isNotBlank() }, order.queueNo?.let { "#$it" }, orderTypeLabel(order.orderType))
            Text(who.joinToString(" · "), color = soft, fontSize = 15.sp)
            Text(stringResource(R.string.pay_total), color = soft, fontSize = 15.sp)
            Text(formatRupiah(due), color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 56.sp)
            roundedFrom?.let { Text(stringResource(R.string.pay_rounded, formatRupiah(it)), color = soft, fontSize = 14.sp) }
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.2f))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            lines.forEach { l ->
                SummaryRow("${l.qty}× ${l.itemName}", formatRupiah(l.gross - l.lineDiscount), Color.White)
            }
            if (order.discountTotal > 0) SummaryRow(stringResource(R.string.cart_discount_total), formatRupiah(-order.discountTotal), soft)
            if (order.service >
                0
            ) {
                SummaryRow(stringResource(R.string.cart_service, percent(order.serviceRateBp)), formatRupiah(order.service), soft)
            }
            if (order.tax > 0) SummaryRow("${order.taxLabel} ${percent(order.taxRateBp)}", formatRupiah(order.tax), soft)
            payments.forEach { SummaryRow(stringResource(R.string.cart_paid, methodLabel(it.method)), formatRupiah(-it.amount), soft) }
        }
        if (cash) {
            Column(
                Modifier.fillMaxWidth().background(
                    Color.White.copy(alpha = 0.08f),
                    RoundedCornerShape(18.dp)
                ).padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryRow(stringResource(R.string.pay_received_short), formatRupiah(received), Color.White, bold = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val short = received in 1 until due
                    Text(
                        stringResource(if (short) R.string.pay_short else R.string.pay_change_short),
                        color = Color.White,
                        fontSize = 16.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        formatRupiah(if (short) due - received else change),
                        color = PosColors.highlight,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryRow(
    label: String,
    value: String,
    color: Color,
    bold: Boolean = false
) {
    Row {
        Text(label, color = color, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(value, color = color, fontSize = if (bold) 16.sp else 15.sp, fontWeight = if (bold) FontWeight.Bold else null)
    }
}

@Composable
private fun MethodButton(
    label: String,
    icon: ImageVector,
    on: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(2.dp, if (on) PosColors.primary else PosColors.line),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (on) PosColors.primary else Color.White,
            contentColor = if (on) Color.White else PosColors.primary
        ),
        contentPadding = PaddingValues(4.dp),
        modifier = modifier.height(84.dp).semantics {
            role = Role.RadioButton
            selected = on
        }
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(26.dp))
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun methodIcon(m: PaymentMethod): ImageVector =
    when (m) {
        PaymentMethod.Cash -> PosIcons.Cash
        PaymentMethod.QrisStatic -> PosIcons.Qris
        PaymentMethod.CardDebit -> PosIcons.Debit
        PaymentMethod.CardCredit -> PosIcons.Credit
        PaymentMethod.Transfer -> PosIcons.Transfer
    }
