package id.tapumi.pos.register

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import id.tapumi.pos.designsystem.PosColors

/** Sync status as the header shows it; the cashier keeps selling whatever it says. */
enum class SyncBadge { Synced, Syncing, Offline, Failed, Rejected, ClockWrong }

@Composable
fun RegisterHeader(
    outletName: String,
    deviceCode: String,
    staffName: String,
    sync: SyncBadge,
    unsent: Int,
    onSettings: () -> Unit,
    onLock: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier.fillMaxWidth().height(64.dp).background(PosColors.primary).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(outletName, color = Color.White, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.header_device, deviceCode),
                color = Color.White.copy(alpha = 0.75f),
                style = MaterialTheme.typography.bodySmall
            )
        }
        val (label, color) =
            when (sync) {
                SyncBadge.Synced -> stringResource(R.string.sync_synced) to Color.White.copy(alpha = 0.8f)
                SyncBadge.Syncing -> stringResource(R.string.sync_syncing) to Color.White.copy(alpha = 0.8f)
                SyncBadge.Offline -> stringResource(R.string.sync_offline) to PosColors.highlight
                SyncBadge.Failed -> stringResource(R.string.sync_failed) to PosColors.highlight
                SyncBadge.Rejected -> stringResource(R.string.sync_rejected) to PosColors.highlight
                SyncBadge.ClockWrong -> stringResource(R.string.sync_clock_wrong) to PosColors.highlight
            }
        Column(horizontalAlignment = Alignment.End) {
            Text(label, color = color, style = MaterialTheme.typography.bodyMedium)
            if (unsent > 0) {
                Text(
                    stringResource(R.string.sync_unsent, unsent),
                    color = Color.White.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Text(staffName, color = Color.White, style = MaterialTheme.typography.titleSmall)
        OutlinedButton(onClick = onSettings) { Text(stringResource(R.string.header_settings), color = Color.White) }
        OutlinedButton(onClick = onLock) { Text(stringResource(R.string.header_lock), color = Color.White) }
    }
}
