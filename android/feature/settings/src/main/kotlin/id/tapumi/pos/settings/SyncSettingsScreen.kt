package id.tapumi.pos.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.tapumi.pos.db.RejectedOutboxRow
import id.tapumi.pos.designsystem.PosColors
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

/** Settings → Sync: unsent count, last contact, clock check and refused transactions (docs/OFFLINE_SYNC.md → Push). */
@Composable
fun SyncSettingsScreen(
    overview: SyncOverview,
    zone: ZoneId,
    onSyncNow: () -> Unit,
    onSendAgain: () -> Unit,
    modifier: Modifier = Modifier
) {
    val never = stringResource(R.string.settings_sync_never)
    val time = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(zone)
    fun at(ms: Long?) = ms?.let { time.format(Instant.ofEpochMilli(it)) } ?: never

    Column(modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_sync_status), style = MaterialTheme.typography.titleLarge)
                Line(stringResource(R.string.settings_sync_unsent), overview.pending.toString())
                Line(stringResource(R.string.settings_sync_rejected_count), overview.rejected.size.toString())
                Line(stringResource(R.string.settings_sync_last_push), at(overview.lastPushMillis))
                Line(stringResource(R.string.settings_sync_last_pull), at(overview.lastPullMillis))
                overview.clockSkewMillis?.let { Line(stringResource(R.string.settings_sync_clock), seconds(it)) }
                when {
                    overview.revoked -> Note(stringResource(R.string.settings_sync_revoked), warn = true)
                    !overview.online -> Note(stringResource(R.string.settings_sync_offline), warn = false)
                    overview.running -> Note(stringResource(R.string.settings_sync_running), warn = false)
                }
                if (overview.clockWrong) {
                    Note(stringResource(R.string.settings_sync_clock_wrong, seconds(overview.clockSkewMillis ?: 0)), warn = true)
                }
                Button(onClick = onSyncNow, enabled = overview.online && !overview.running) {
                    Text(stringResource(R.string.settings_sync_now))
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_sync_rejected_title), style = MaterialTheme.typography.titleLarge)
                if (overview.rejected.isEmpty()) {
                    Text(stringResource(R.string.settings_sync_rejected_empty), style = MaterialTheme.typography.bodyMedium)
                    return@Column
                }
                Text(stringResource(R.string.settings_sync_rejected_help), style = MaterialTheme.typography.bodyMedium)
                overview.rejected.forEach { r ->
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(entityLabel(r), style = MaterialTheme.typography.titleMedium)
                            Text("${at(r.createdAtMillis)} · ${reasonLabel(r.lastError)}", style = MaterialTheme.typography.bodySmall)
                        }
                        r.total?.let { Text(formatRupiah(it), style = MaterialTheme.typography.titleMedium) }
                    }
                }
                OutlinedButton(onClick = onSendAgain, enabled = !overview.revoked) {
                    Text(stringResource(R.string.settings_sync_send_again))
                }
            }
        }
    }
}

@Composable
private fun Line(
    label: String,
    value: String
) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Note(
    text: String,
    warn: Boolean
) {
    Text(text, color = if (warn) PosColors.unavailable else MaterialTheme.colorScheme.onSurfaceVariant)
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
