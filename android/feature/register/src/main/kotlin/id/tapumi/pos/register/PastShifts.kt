package id.tapumi.pos.register

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.tapumi.pos.designsystem.AmountPad
import id.tapumi.pos.designsystem.InfoRow
import id.tapumi.pos.designsystem.NoticeBar
import id.tapumi.pos.designsystem.PillTone
import id.tapumi.pos.designsystem.PosAlertDialog
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.SoftButton
import id.tapumi.pos.money.formatRupiah
import id.tapumi.pos.sales.ClosedShift
import id.tapumi.pos.sales.Sales
import java.time.ZoneId
import kotlinx.coroutines.launch

/** Closed shifts of this tablet; a manager can correct the counted cash without touching the shift (docs/PAYMENTS.md). */
@Composable
fun PastShiftsDialog(
    sales: Sales,
    staffId: String,
    verifier: ManagerVerifier,
    zone: ZoneId,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val shifts by remember { sales.observeClosedShifts() }.collectAsStateWithLifecycle(initialValue = null)
    var correcting by remember { mutableStateOf<ClosedShift?>(null) }
    var pending by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var error by remember { mutableStateOf<Sales.Reason?>(null) }
    val target = correcting
    if (target == null) {
        PosAlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.past_shifts_title)) },
            text = {
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                    if (shifts?.isEmpty() == true) Text(stringResource(R.string.past_shifts_empty), color = PosColors.muted)
                    shifts?.forEach { s ->
                        ShiftRow(s, zone) {
                            error = null
                            correcting = s
                        }
                        HorizontalDivider(color = PosColors.divider)
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } }
        )
    } else {
        CorrectShiftDialog(
            target,
            error?.let { reasonText(it) },
            onSave = { counted, reason -> pending = counted to reason },
            onDismiss = { correcting = null }
        )
    }
    pending?.let { (counted, reason) ->
        ManagerApprovalDialog(stringResource(R.string.approval_adjust_shift), verifier, onApproved = { approver ->
            pending = null
            val id = target?.shift?.id ?: return@ManagerApprovalDialog
            scope.launch {
                when (val r = sales.adjustShift(id, counted, reason, staffId, approver.id)) {
                    is Sales.Result.Ok -> correcting = null
                    is Sales.Result.Refused -> error = r.reason
                }
            }
        }, onDismiss = { pending = null })
    }
}

@Composable
private fun ShiftRow(
    s: ClosedShift,
    zone: ZoneId,
    onCorrect: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            val closed = s.shift.closedAtMillis ?: s.shift.openedAtMillis
            Text(
                "${shortDate(closed, zone)} · ${clockTime(s.shift.openedAtMillis, zone)}–${clockTime(closed, zone)}",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                stringResource(R.string.past_shifts_line, formatRupiah(s.counted), formatRupiah(s.difference)),
                fontSize = 14.sp,
                color = PosColors.muted
            )
            if (s.adjustments.isNotEmpty()) {
                Text(
                    stringResource(
                        R.string.past_shifts_corrected,
                        formatRupiah(s.shift.difference ?: 0),
                        s.adjustments.joinToString("; ") { it.reason }
                    ),
                    fontSize = 13.sp,
                    color = PosColors.warnFg
                )
            }
        }
        SoftButton(stringResource(R.string.past_shifts_correct), onCorrect)
    }
}

@Composable
private fun CorrectShiftDialog(
    s: ClosedShift,
    error: String?,
    onSave: (counted: Long, reason: String) -> Unit,
    onDismiss: () -> Unit
) {
    var counted by remember { mutableLongStateOf(s.counted) }
    // the first key starts a new number instead of adding digits to the old count
    var typed by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf("") }
    PosAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.past_shifts_correct_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.past_shifts_correct_message), style = MaterialTheme.typography.bodyMedium)
                InfoRow(stringResource(R.string.shift_expected), formatRupiah(s.shift.expectedCash ?: 0))
                InfoRow(stringResource(R.string.past_shifts_counted), formatRupiah(counted), emphasis = true)
                InfoRow(stringResource(R.string.past_shifts_difference), formatRupiah(counted - (s.shift.expectedCash ?: 0)))
                AmountPad(
                    if (typed) counted else 0,
                    {
                        counted = it
                        typed = true
                    },
                    Modifier.width(320.dp),
                    keyHeight = 48.dp
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it.take(120) },
                    label = { Text(stringResource(R.string.void_reason)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { NoticeBar(it, PillTone.Danger) }
            }
        },
        confirmButton = {
            Button(enabled = reason.isNotBlank() && counted != s.counted, onClick = { onSave(counted, reason) }) {
                Text(stringResource(R.string.past_shifts_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}
