package id.tapumi.pos.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.tapumi.pos.db.RejectedOutboxRow
import id.tapumi.pos.designsystem.InfoRow
import id.tapumi.pos.designsystem.NoticeBar
import id.tapumi.pos.designsystem.PageHeader
import id.tapumi.pos.designsystem.PillTone
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons
import id.tapumi.pos.designsystem.SectionCard
import id.tapumi.pos.designsystem.SoftButton
import id.tapumi.pos.designsystem.StatTile
import id.tapumi.pos.money.formatRupiah
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/** What Settings → Sync shows; the app fills it from the outbox and the pull state. */
data class SyncOverview(
    val pending: Int,
    val rejected: List<RejectedOutboxRow>,
    val lastPushMillis: Long?,
    val lastPullMillis: Long?,
    val clockSkewMillis: Long?,
    val clockWrong: Boolean,
    val online: Boolean,
    val running: Boolean,
    val revoked: Boolean
)

enum class ExportState { Idle, Working, Saved, Failed }

/** Settings → Sync: unsent count, last contact, clock check and refused transactions (docs/OFFLINE_SYNC.md → Push). */
@Composable
fun SyncSettingsScreen(
    overview: SyncOverview,
    zone: ZoneId,
    onSyncNow: () -> Unit,
    onSendAgain: () -> Unit,
    onExport: () -> Unit,
    exportState: ExportState,
    modifier: Modifier = Modifier
) {
    val never = stringResource(R.string.settings_sync_never)
    val time = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(zone)
    fun at(ms: Long?) = ms?.let { time.format(Instant.ofEpochMilli(it)) } ?: never

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        PageHeader(stringResource(R.string.tab_sync), subtitle = stringResource(R.string.settings_sync_desc)) {
            Button(
                onClick = onSyncNow,
                enabled = overview.online && !overview.running,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(52.dp)
            ) {
                Icon(PosIcons.Sync, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    stringResource(R.string.settings_sync_now),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
        when {
            overview.revoked -> NoticeBar(stringResource(R.string.settings_sync_revoked), PillTone.Danger)
            !overview.online -> NoticeBar(stringResource(R.string.settings_sync_offline), PillTone.Neutral)
            overview.running -> NoticeBar(stringResource(R.string.settings_sync_running), PillTone.Brand, icon = PosIcons.Sync)
        }
        if (overview.clockWrong) {
            NoticeBar(stringResource(R.string.settings_sync_clock_wrong, seconds(overview.clockSkewMillis ?: 0)), PillTone.Warn)
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            StatTile(
                stringResource(R.string.settings_sync_unsent),
                overview.pending.toString(),
                Modifier.weight(1f).fillMaxHeight(),
                if (overview.pending > 0) PillTone.Warn else PillTone.Ok
            )
            StatTile(
                stringResource(R.string.settings_sync_rejected_count),
                overview.rejected.size.toString(),
                Modifier.weight(1f).fillMaxHeight(),
                if (overview.rejected.isNotEmpty()) PillTone.Danger else PillTone.Ok
            )
            StatTile(
                stringResource(R.string.settings_sync_clock),
                overview.clockSkewMillis?.let { seconds(it) } ?: "—",
                Modifier.weight(1f).fillMaxHeight(),
                if (overview.clockWrong) PillTone.Warn else PillTone.Neutral
            )
        }
        SectionCard(title = stringResource(R.string.settings_sync_status), icon = PosIcons.Sync) {
            InfoRow(stringResource(R.string.settings_sync_last_push), at(overview.lastPushMillis))
            InfoRow(stringResource(R.string.settings_sync_last_pull), at(overview.lastPullMillis))
        }
        SectionCard(
            title = stringResource(R.string.settings_sync_rejected_title),
            subtitle = stringResource(
                if (overview.rejected.isEmpty()) R.string.settings_sync_rejected_empty else R.string.settings_sync_rejected_help
            ),
            icon = PosIcons.Alert
        ) {
            overview.rejected.forEach { r ->
                HorizontalDivider(color = PosColors.divider)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(entityLabel(r), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = PosColors.ink)
                        Text("${at(r.createdAtMillis)} · ${reasonLabel(r.lastError)}", fontSize = 13.sp, color = PosColors.muted)
                    }
                    r.total?.let { Text(formatRupiah(it), fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                }
            }
            if (overview.rejected.isNotEmpty()) {
                SoftButton(stringResource(R.string.settings_sync_send_again), onSendAgain, enabled = !overview.revoked)
            }
        }
        SectionCard(
            title = stringResource(R.string.settings_export_title),
            subtitle = stringResource(R.string.settings_export_help),
            icon = PosIcons.Lock
        ) {
            when (exportState) {
                ExportState.Saved -> NoticeBar(stringResource(R.string.settings_export_saved), PillTone.Ok)
                ExportState.Failed -> NoticeBar(stringResource(R.string.settings_export_failed), PillTone.Danger)
                else -> Unit
            }
            SoftButton(stringResource(R.string.settings_export_action), onExport, enabled = exportState != ExportState.Working)
        }
    }
}

private fun seconds(ms: Long): String {
    val s = abs(ms) / 1000
    return if (s >= 60) "${s / 60} menit ${s % 60} detik" else "$s detik"
}

@Composable
private fun entityLabel(r: RejectedOutboxRow): String =
    when (r.entity) {
        "order" -> stringResource(R.string.entity_order, r.receiptNo.orEmpty())
        "shift" -> stringResource(R.string.entity_shift)
        "cash_movement" -> stringResource(R.string.entity_cash)
        "refund" -> stringResource(R.string.entity_refund)
        "shift_adjustment" -> stringResource(R.string.entity_shift_adjustment)
        "pin_lockout" -> stringResource(R.string.entity_pin_lockout)
        else -> stringResource(R.string.entity_override)
    }

@Composable
private fun reasonLabel(code: String): String =
    when (code) {
        "validation_failed" -> stringResource(R.string.reason_validation)
        "receipt_conflict" -> stringResource(R.string.reason_receipt)
        "device_revoked" -> stringResource(R.string.reason_revoked)
        "payload_invalid" -> stringResource(R.string.reason_payload)
        else -> stringResource(R.string.reason_other, code)
    }
