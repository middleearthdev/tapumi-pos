package id.tapumi.pos.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Minus, count and plus with 44dp+ targets; plus is tinted because it is the common tap. */
@Composable
fun QtyStepper(
    qty: Long,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    minusLabel: String,
    plusLabel: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(
            onClick = onMinus,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, PosColors.line),
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(size).semantics { contentDescription = minusLabel }
        ) { Text("−", fontSize = 22.sp, color = PosColors.primary) }
        Text(
            qty.toString(),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(34.dp)
        )
        Button(
            onClick = onPlus,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PosColors.primaryTint, contentColor = PosColors.primary),
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(size).semantics { contentDescription = plusLabel }
        ) { Text("+", fontSize = 22.sp) }
    }
}

enum class PillTone { Ok, Warn, Danger, Brand, Neutral }

/** Small status label; colour carries the state, the text says it in words too. */
@Composable
fun StatusPill(
    text: String,
    tone: PillTone,
    modifier: Modifier = Modifier,
    dot: Boolean = false
) {
    val (bg, fg) =
        when (tone) {
            PillTone.Ok -> PosColors.okBg to PosColors.okFg
            PillTone.Warn -> PosColors.warnBg to PosColors.warnFg
            PillTone.Danger -> PosColors.dangerBg to PosColors.dangerFg
            PillTone.Brand -> PosColors.primaryTint to PosColors.primary
            PillTone.Neutral -> PosColors.divider to PosColors.muted
        }
    Row(
        modifier.background(bg, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (dot) Box(Modifier.size(8.dp).background(fg, CircleShape))
        Text(text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/** Large tap key used by the amount pad and the cash count. */
@Composable
fun PadKey(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 72.dp
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, PosColors.line),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = PosColors.ink),
        contentPadding = PaddingValues(0.dp),
        modifier = modifier.height(height)
    ) { Text(label, fontSize = if (label.length > 3) 18.sp else 26.sp, fontWeight = FontWeight.SemiBold) }
}

/** Two-line primary action: label on the left, amount on the right, sized for a thumb. */
@Composable
fun ChargeButton(
    label: String,
    amount: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    container: Color = PosColors.primary,
    amountColor: Color = Color.White,
    height: Dp = 68.dp
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 24.dp),
        modifier = modifier.height(height)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(amount, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = amountColor)
        }
    }
}

/** Secondary outlined action used under the cart and in sheets. */
@Composable
fun SoftButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    height: Dp = 48.dp
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (danger) Color(0xFFF3C9C4) else PosColors.line),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.White,
            contentColor = if (danger) PosColors.unavailable else PosColors.primary
        ),
        contentPadding = PaddingValues(horizontal = 14.dp),
        modifier = modifier.height(height)
    ) { Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

/** Selectable pill for Varian, Tambahan and reasons: the chosen one is solid brand colour so it reads at a glance. */
@Composable
fun ChoicePill(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) PosColors.primary else PosColors.line),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) PosColors.primary else Color.White,
            contentColor = if (selected) Color.White else PosColors.primary,
            disabledContainerColor = Color(0xFFF4F3F8),
            disabledContentColor = Color(0xFF8B889C)
        ),
        contentPadding = PaddingValues(horizontal = 18.dp),
        modifier = modifier.height(48.dp)
    ) {
        androidx.compose.material3.ProvideTextStyle(
            androidx.compose.ui.text.TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        ) {
            label()
        }
    }
}
