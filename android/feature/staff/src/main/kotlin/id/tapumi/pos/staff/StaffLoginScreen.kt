package id.tapumi.pos.staff

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.tapumi.pos.auth.SignedInStaff
import id.tapumi.pos.db.StaffDao
import id.tapumi.pos.db.StaffEntity
import id.tapumi.pos.designsystem.EmptyState
import id.tapumi.pos.designsystem.PIN_LENGTH
import id.tapumi.pos.designsystem.PinPad
import id.tapumi.pos.designsystem.PosColors
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

/** Who is on the register: pick a name, enter the PIN; works without internet once staff are pulled. */
@Composable
fun StaffLoginScreen(
    outletName: String,
    staffDao: StaffDao,
    login: StaffLogin,
    onSignedIn: (SignedInStaff) -> Unit,
    modifier: Modifier = Modifier
) {
    val staff by staffDao.observe().collectAsStateWithLifecycle(initialValue = null)
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val list = staff ?: return
    if (list.isEmpty()) {
        EmptyState(stringResource(R.string.staff_empty_title), stringResource(R.string.staff_empty_message), modifier)
        return
    }
    val selected = list.firstOrNull { it.id == selectedId }
    Row(modifier.fillMaxSize().padding(32.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(outletName, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.staff_title), style = MaterialTheme.typography.headlineMedium)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.id }) { member -> StaffRow(member, member.id == selectedId) { selectedId = member.id } }
            }
        }
        Column(
            Modifier.weight(1f).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            when {
                selected == null -> Text(stringResource(R.string.staff_pick), style = MaterialTheme.typography.bodyLarge)
                selected.pinHash != null -> PinEntry(selected, login, onSignedIn)
                selected.activationPending -> ActivationForm(selected, login)
                else -> Text(
                    stringResource(R.string.staff_no_pin, selected.name),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.widthIn(max = 420.dp)
                )
            }
        }
    }
}

@Composable
private fun StaffRow(
    member: StaffEntity,
    selected: Boolean,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (selected) PosColors.highlight else MaterialTheme.colorScheme.surface)
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(member.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(roleLabel(member.role), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun roleLabel(role: String) =
    when (role) {
        "owner" -> stringResource(R.string.role_owner)
        "manager" -> stringResource(R.string.role_manager)
        else -> stringResource(R.string.role_cashier)
    }

@Composable
private fun PinEntry(
    member: StaffEntity,
    login: StaffLogin,
    onSignedIn: (SignedInStaff) -> Unit
) {
    var pin by remember(member.id) { mutableStateOf("") }
    var busy by remember(member.id) { mutableStateOf(false) }
    var message by remember(member.id) { mutableStateOf<String?>(null) }
    val wrong = stringResource(R.string.pin_wrong)
    val lockedFmt = stringResource(R.string.pin_locked)
    val unavailable = stringResource(R.string.pin_unavailable)

    LaunchedEffect(pin) {
        if (pin.length < PIN_LENGTH) return@LaunchedEffect
        busy = true
        val result = login.signIn(member.id, pin)
        busy = false
        pin = ""
        message =
            when (result) {
                is StaffLogin.PinResult.SignedIn -> {
                    onSignedIn(result.staff)
                    null
                }

                is StaffLogin.PinResult.Wrong -> wrong.format(result.attemptsLeft)
                is StaffLogin.PinResult.Locked -> lockedFmt.format(
                    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(result.untilMillis))
                )
                StaffLogin.PinResult.Unavailable -> unavailable
            }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.pin_title, member.name), style = MaterialTheme.typography.titleLarge)
        PinPad(
            length = pin.length,
            enabled = !busy,
            onDigit = { if (pin.length < PIN_LENGTH) pin += it },
            onBackspace = { pin = pin.dropLast(1) },
            onClear = { pin = "" }
        )
        Text(
            message ?: if (busy) stringResource(R.string.pin_checking) else "",
            color = PosColors.unavailable,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun ActivationForm(
    member: StaffEntity,
    login: StaffLogin
) {
    val scope = rememberCoroutineScope()
    var code by remember(member.id) { mutableStateOf("") }
    var pin by remember(member.id) { mutableStateOf("") }
    var confirm by remember(member.id) { mutableStateOf("") }
    var busy by remember(member.id) { mutableStateOf(false) }
    var error by remember(member.id) { mutableStateOf<Int?>(null) }
    val digits = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
    Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.activation_title, member.name), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.activation_help), style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            code,
            { code = it.filter(Char::isDigit).take(8) },
            label = { Text(stringResource(R.string.activation_code)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            pin,
            { pin = it.filter(Char::isDigit).take(PIN_LENGTH) },
            label = { Text(stringResource(R.string.activation_new_pin)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = digits,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            confirm,
            { confirm = it.filter(Char::isDigit).take(PIN_LENGTH) },
            label = { Text(stringResource(R.string.activation_confirm_pin)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = digits,
            modifier = Modifier.fillMaxWidth()
        )
        error?.let { Text(stringResource(it), color = PosColors.unavailable, style = MaterialTheme.typography.bodyMedium) }
        Button(
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                error =
                    when {
                        code.length != 8 -> R.string.activation_error_code_format
                        pin != confirm -> R.string.activation_error_mismatch
                        else -> null
                    }
                if (error != null) return@Button
                busy = true
                scope.launch {
                    val res = login.activate(member.id, code, pin)
                    busy = false
                    error =
                        when (res) {
                            StaffLogin.ActivationResult.Done -> null
                            StaffLogin.ActivationResult.Offline -> R.string.activation_error_offline
                            StaffLogin.ActivationResult.InvalidCode -> R.string.activation_error_code
                            StaffLogin.ActivationResult.WeakPin -> R.string.activation_error_weak
                            StaffLogin.ActivationResult.Failed -> R.string.activation_error_failed
                        }
                }
            }
        ) { Text(stringResource(R.string.activation_submit)) }
    }
}
