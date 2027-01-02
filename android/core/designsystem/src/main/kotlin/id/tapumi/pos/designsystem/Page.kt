package id.tapumi.pos.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Page title used by every tab: big title, one muted line under it, actions on the right. */
@Composable
fun PageHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.ink)
            subtitle?.let { Text(it, fontSize = 15.sp, color = PosColors.muted) }
        }
        trailing()
    }
}

/** White card with an optional heading; the building block of Shift, Receipts and Settings. */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    icon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(20.dp))
            .border(1.dp, PosColors.line, RoundedCornerShape(20.dp))
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (title != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                icon?.let { IconBadge(it, PosColors.primaryTint, PosColors.primary) }
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = PosColors.ink)
                    subtitle?.let { Text(it, fontSize = 14.sp, color = PosColors.muted, lineHeight = 19.sp) }
                }
            }
        }
        content()
    }
}

/** Rounded square holding a line icon. */
@Composable
fun IconBadge(
    icon: ImageVector,
    bg: Color,
    fg: Color,
    size: androidx.compose.ui.unit.Dp = 44.dp
) {
    Box(Modifier.size(size).background(bg, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(size * 0.5f))
    }
}

/** Label on the left, value on the right; emphasis for totals. */
@Composable
fun InfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    emphasis: Boolean = false,
    valueColor: Color = PosColors.ink
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            fontSize = if (emphasis) 17.sp else 16.sp,
            fontWeight = if (emphasis) FontWeight.Bold else FontWeight.Normal,
            color = if (emphasis) PosColors.ink else PosColors.muted,
            modifier = Modifier.weight(1f)
        )
        Text(
            value,
            fontSize = if (emphasis) 22.sp else 16.sp,
            fontWeight = if (emphasis) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = valueColor
        )
    }
}

/** One number with its label, for the top of a page. */
@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    tone: PillTone = PillTone.Neutral,
    hint: String? = null
) {
    val accent =
        when (tone) {
            PillTone.Ok -> PosColors.okFg
            PillTone.Warn -> PosColors.warnFg
            PillTone.Danger -> PosColors.dangerFg
            PillTone.Brand -> PosColors.primary
            PillTone.Neutral -> PosColors.ink
        }
    Column(
        modifier
            .background(Color.White, RoundedCornerShape(18.dp))
            .border(1.dp, PosColors.line, RoundedCornerShape(18.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(label, fontSize = 14.sp, color = PosColors.muted, fontWeight = FontWeight.SemiBold)
        Text(value, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = accent, maxLines = 1)
        hint?.let { Text(it, fontSize = 13.sp, color = PosColors.muted) }
    }
}

/** Big tappable action with an icon and one line of help; primary is solid brand colour. */
@Composable
fun ActionTile(
    icon: ImageVector,
    title: String,
    help: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true
) {
    Card(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        border = if (primary) null else BorderStroke(1.dp, PosColors.line),
        colors = CardDefaults.cardColors(
            containerColor = if (primary) PosColors.primary else Color.White,
            disabledContainerColor = Color(0xFFF1F5FB)
        ),
        modifier = modifier.fillMaxWidth().heightIn(min = 84.dp)
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            IconBadge(
                icon,
                if (primary) PosColors.highlight else PosColors.primaryTint,
                if (primary) PosColors.onHighlight else PosColors.primary
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (primary) Color.White else PosColors.ink)
                Text(help, fontSize = 13.sp, lineHeight = 17.sp, color = if (primary) Color.White else PosColors.muted)
            }
        }
    }
}

/** Coloured strip for a problem or a hint, with optional actions on the right. */
@Composable
fun NoticeBar(
    text: String,
    tone: PillTone,
    modifier: Modifier = Modifier,
    icon: ImageVector = PosIcons.Alert,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val (bg, fg) =
        when (tone) {
            PillTone.Ok -> PosColors.okBg to PosColors.okFg
            PillTone.Warn -> PosColors.warnBg to PosColors.warnFg
            PillTone.Danger -> PosColors.dangerBg to PosColors.dangerFg
            PillTone.Brand -> PosColors.primaryTint to PosColors.primary
            PillTone.Neutral -> PosColors.divider to PosColors.ink
        }
    Row(
        modifier.fillMaxWidth().background(
            bg,
            RoundedCornerShape(14.dp)
        ).padding(horizontal = 16.dp, vertical = 10.dp).heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
        Text(text, color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp, modifier = Modifier.weight(1f))
        actions()
    }
}

/** The amount being typed on a pad, big and outlined so it is the first thing read. */
@Composable
fun AmountBox(
    text: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(72.dp)
            .background(Color.White, RoundedCornerShape(16.dp))
            .border(2.dp, PosColors.primary, RoundedCornerShape(16.dp))
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.CenterStart
    ) { Text(text, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.ink) }
}

/** Small round dot plus text, for a status line. */
@Composable
fun DotLabel(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(9.dp).background(color, CircleShape))
        Text(text, color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}
