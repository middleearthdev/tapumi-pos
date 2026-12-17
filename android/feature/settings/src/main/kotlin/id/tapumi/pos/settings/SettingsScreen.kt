package id.tapumi.pos.settings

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.tapumi.pos.designsystem.IconBadge
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons

enum class SettingsTab { Printer, Sync }

/** Settings shell: a side menu of areas on the left, the chosen area on the right. */
@Composable
fun SettingsScreen(
    tab: SettingsTab,
    onTab: (SettingsTab) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (SettingsTab) -> Unit
) {
    Row(modifier.fillMaxSize().background(PosColors.surface)) {
        Column(
            Modifier.width(320.dp).fillMaxHeight().background(Color.White).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onBack,
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, PosColors.line),
                modifier = Modifier.height(44.dp)
            ) {
                Icon(PosIcons.Back, contentDescription = null, tint = PosColors.primary, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.settings_back),
                    color = PosColors.primary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
            Text(
                stringResource(R.string.settings_title),
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                color = PosColors.ink,
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
            )
            SettingsTab.entries.forEach { t ->
                val (icon, title, help) =
                    when (t) {
                        SettingsTab.Printer -> Triple(PosIcons.Printer, R.string.tab_printer, R.string.settings_printer_desc)
                        SettingsTab.Sync -> Triple(PosIcons.Sync, R.string.tab_sync, R.string.settings_sync_desc)
                    }
                val on = t == tab
                Card(
                    onClick = { onTab(t) },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = if (on) PosColors.primaryTint else Color.White),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconBadge(
                            icon,
                            if (on) PosColors.primary else PosColors.primaryTint,
                            if (on) Color.White else PosColors.primary,
                            40.dp
                        )
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(title), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = PosColors.ink)
                            Text(stringResource(help), fontSize = 13.sp, color = PosColors.muted, lineHeight = 17.sp)
                        }
                    }
                }
            }
        }
        VerticalDivider(color = PosColors.line)
        Box(Modifier.weight(1f).fillMaxHeight()) { content(tab) }
    }
}
