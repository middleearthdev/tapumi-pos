package id.tapumi.pos.register

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import id.tapumi.pos.designsystem.ChoicePill
import id.tapumi.pos.designsystem.PIN_LENGTH
import id.tapumi.pos.designsystem.PinPad
import id.tapumi.pos.designsystem.PosAlertDialog
import id.tapumi.pos.designsystem.PosColors

/** A manager or owner who can approve an override on this device. */
data class Approver(
    val id: String,
    val name: String
)

/** Checks a manager PIN offline; implemented by the app with the staff PIN hashes (docs/AUTH.md). */
interface ManagerVerifier {
    suspend fun approvers(): List<Approver>

    suspend fun verify(
        staffId: String,
        pin: String
    ): Verdict

    sealed interface Verdict {
        data object Approved : Verdict

        data class Wrong(
            val attemptsLeft: Int
        ) : Verdict

        data object Locked : Verdict

        data object NotManager : Verdict
    }
}

/** Manager PIN override (CLAUDE.md rule 6): pick the manager, enter the PIN, the approval is recorded. */
@Composable
fun ManagerApprovalDialog(
    action: String,
    verifier: ManagerVerifier,
    onApproved: (Approver) -> Unit,
    onDismiss: () -> Unit
) {
    val approvers by produceState<List<Approver>?>(null) { value = verifier.approvers() }
    var chosen by remember { mutableStateOf<Approver?>(null) }
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val wrong = stringResource(R.string.approval_wrong)
    val locked = stringResource(R.string.approval_locked)
    val notManager = stringResource(R.string.approval_not_manager)
    LaunchedEffect(pin) {
        val who = chosen ?: return@LaunchedEffect
        if (pin.length < PIN_LENGTH) return@LaunchedEffect
        busy = true
        when (val v = verifier.verify(who.id, pin)) {
            ManagerVerifier.Verdict.Approved -> onApproved(who)
            is ManagerVerifier.Verdict.Wrong -> message = wrong.format(v.attemptsLeft)
            ManagerVerifier.Verdict.Locked -> message = locked
            ManagerVerifier.Verdict.NotManager -> message = notManager
        }
        pin = ""
        busy = false
    }
    PosAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.approval_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.approval_message, action), style = MaterialTheme.typography.bodyMedium)
                val list = approvers
                when {
                    list == null -> Unit
                    list.isEmpty() -> Text(stringResource(R.string.approval_none), color = PosColors.unavailable)
                    else ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            list.forEach { a ->
                                ChoicePill(selected = chosen == a, onClick = {
                                    chosen = a
                                    pin = ""
                                    message = null
                                }, label = { Text(a.name) })
                            }
                        }
                }
                message?.let { Text(it, color = PosColors.unavailable) }
                if (chosen != null) {
                    PinPad(
                        length = pin.length,
                        enabled = !busy,
                        onDigit = { if (pin.length < PIN_LENGTH) pin += it },
                        onBackspace = { pin = pin.dropLast(1) },
                        onClear = { pin = "" },
                        modifier = Modifier.padding(top = 8.dp).width(330.dp)
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}
