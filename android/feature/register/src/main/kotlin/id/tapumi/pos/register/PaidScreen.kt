package id.tapumi.pos.register

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons
import id.tapumi.pos.money.formatRupiah
import kotlinx.coroutines.delay

/** What happened after a settled payment, shown on the Lunas screen. */
data class PaidInfo(
    val orderId: String,
    val receiptNo: String,
    val method: String,
    val tendered: Long,
    val change: Long,
    val queueNo: Int?,
    val who: String,
    val receiptPrinted: Boolean,
    val drawerOpened: Boolean,
    val kitchenSent: Boolean?
)

/**
 * Lunas: the change and the order number are the two numbers the cashier reads out, so they are the largest.
 * Goes back to a new order after [autoSeconds] unless the cashier touches the screen.
 */
@Composable
fun PaidScreen(
    info: PaidInfo,
    printFailed: Boolean,
    onPrint: () -> Unit,
    onNew: () -> Unit,
    autoSeconds: Int = 5
) {
    var left by remember { mutableIntStateOf(autoSeconds) }
    var stay by remember { mutableStateOf(false) }
    LaunchedEffect(stay) {
        while (!stay && left > 0) {
            delay(1000)
            left--
        }
        if (!stay) onNew()
    }
    val soft = Color.White.copy(alpha = 0.8f)
    Dialog(onDismissRequest = onNew, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Row(
            Modifier.fillMaxSize().background(PosColors.primaryDeep).safeDrawingPadding().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        stay = true
                    }
                }
            }
        ) {
            Column(
                Modifier.weight(1f).fillMaxHeight().padding(horizontal = 72.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(64.dp).background(Color(0xFFA7F3D0), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(PosIcons.Check, contentDescription = null, tint = Color(0xFF0B5132), modifier = Modifier.size(36.dp))
                    }
                    Column {
                        Text(stringResource(R.string.paid_title), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                        Text(
                            stringResource(R.string.paid_sub, info.receiptNo, methodLabel(info.method), formatRupiah(info.tendered)),
                            color = soft,
                            fontSize = 16.sp
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (info.change > 0) {
                        Text(stringResource(R.string.paid_change), color = Color.White.copy(alpha = 0.85f), fontSize = 20.sp)
                        Text(
                            formatRupiah(info.change),
                            color = PosColors.highlight,
                            fontSize = 112.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 116.sp
                        )
                    } else {
                        Text(
                            stringResource(R.string.paid_no_change),
                            color = PosColors.highlight,
                            fontSize = 44.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = onNew,
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.highlight, contentColor = PosColors.onHighlight),
                        modifier = Modifier.height(72.dp).width(240.dp)
                    ) { Text(stringResource(R.string.paid_new), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold) }
                    OutlinedButton(
                        onClick = onPrint,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(2.dp, Color.White.copy(alpha = 0.4f)),
                        modifier = Modifier.height(72.dp)
                    ) {
                        Text(
                            stringResource(R.string.paid_print_again),
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Text(
                    if (stay) stringResource(R.string.paid_stay) else stringResource(R.string.paid_auto, left),
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 15.sp
                )
            }
            Column(
                Modifier.width(400.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.06f)).padding(horizontal = 36.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
            ) {
                info.queueNo?.let { q ->
                    Column(
                        Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(24.dp)).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            stringResource(R.string.paid_queue),
                            color = PosColors.muted,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text("#$q", color = PosColors.primary, fontSize = 96.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 100.sp)
                        if (info.who.isNotBlank()) Text(info.who, color = PosColors.muted, fontSize = 16.sp)
                    }
                }
                if (printFailed) {
                    Status(PosIcons.Close, false, stringResource(R.string.print_failed), null)
                } else if (info.receiptPrinted) {
                    Status(PosIcons.Check, true, stringResource(R.string.paid_receipt_sent), null)
                } else {
                    Status(
                        PosIcons.Dash,
                        false,
                        stringResource(R.string.paid_receipt_manual),
                        stringResource(R.string.paid_receipt_manual_sub)
                    )
                }
                if (info.drawerOpened) {
                    Status(
                        PosIcons.Check,
                        true,
                        stringResource(R.string.paid_drawer),
                        stringResource(R.string.paid_drawer_sub)
                    )
                }
                when (info.kitchenSent) {
                    true -> Status(PosIcons.Check, true, stringResource(R.string.paid_kitchen_sent), null)
                    false -> Status(
                        PosIcons.Dash,
                        false,
                        stringResource(R.string.paid_kitchen_none),
                        stringResource(R.string.paid_kitchen_none_sub)
                    )
                    null -> Unit
                }
            }
        }
    }
}

@Composable
private fun Status(
    icon: ImageVector,
    ok: Boolean,
    title: String,
    sub: String?
) {
    Row(
        Modifier.fillMaxWidth().background(
            Color.White.copy(alpha = 0.08f),
            RoundedCornerShape(16.dp)
        ).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            Modifier.size(36.dp).background(if (ok) Color(0xFFA7F3D0) else PosColors.line, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Color(0xFF0B5132), modifier = Modifier.size(20.dp))
        }
        Column {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            sub?.let { Text(it, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp) }
        }
    }
}
