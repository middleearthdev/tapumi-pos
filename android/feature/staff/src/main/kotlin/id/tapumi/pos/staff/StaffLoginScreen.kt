package id.tapumi.pos.staff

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.tapumi.pos.auth.SignedInStaff
import id.tapumi.pos.db.StaffDao
import id.tapumi.pos.db.StaffEntity
import id.tapumi.pos.designsystem.EmptyState
import id.tapumi.pos.designsystem.PIN_LENGTH
import id.tapumi.pos.designsystem.PinPad
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Who is on the register: pick a name, enter the PIN; works without internet once staff are pulled. */
@Composable
fun StaffLoginScreen(
    outletName: String,
    deviceCode: String,
    zone: ZoneId,
    nowMillis: () -> Long,
    staffDao: StaffDao,
    login: StaffLogin,
    onSignedIn: (SignedInStaff) -> Unit,
    modifier: Modifier = Modifier
) {
    val staff by staffDao.observe().collectAsStateWithLifecycle(initialValue = null)
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    // a reset PIN still looks valid here until the next pull, so the cashier can open the code form right away
    var hasNewCode by rememberSaveable { mutableStateOf(false) }
    val list = staff ?: return
    if (list.isEmpty()) {
        EmptyState(stringResource(R.string.staff_empty_title), stringResource(R.string.staff_empty_message), modifier)
        return
    }
    val selected = list.firstOrNull { it.id == selectedId }
    Row(modifier.fillMaxSize().background(PosColors.surface)) {
        Column(
            Modifier.weight(1f).fillMaxHeight().padding(horizontal = 40.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(56.dp).background(PosColors.highlight, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                    Text("T", color = PosColors.onHighlight, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
                }
                Column(Modifier.weight(1f)) {
                    Text(outletName, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.staff_device, deviceCode), fontSize = 14.sp, color = PosColors.muted)
                }
                OutletClock(zone, nowMillis)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.staff_title), fontSize = 36.sp, fontWeight = FontWeight.ExtraBold)
                Text(stringResource(R.string.staff_pick), fontSize = 16.sp, color = PosColors.muted)
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(240.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(list, key = { it.id }) { member ->
                    StaffCard(member, member.id == selectedId) {
                        selectedId = member.id
                        hasNewCode = false
                    }
                }
            }
        }
        Column(
            Modifier.width(520.dp).fillMaxHeight().background(Color.White).padding(horizontal = 40.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            when {
                selected == null -> PickPrompt()
                selected.pinHash != null && !hasNewCode -> PinEntry(selected, login, onSignedIn, onNewCode = { hasNewCode = true })
                // the server checks the code, so the form never waits for a pull
                else ->
                    ActivationForm(
                        selected,
                        login,
                        onDone = { hasNewCode = false },
                        onBack = if (selected.pinHash != null) ({ hasNewCode = false }) else null
                    )
            }
        }
    }
}

/** Outlet wall clock, so the cashier sees the time the receipts will carry. */
@Composable
private fun OutletClock(
    zone: ZoneId,
    nowMillis: () -> Long
) {
    var now by remember { mutableLongStateOf(nowMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            now = nowMillis()
        }
    }
    val t = Instant.ofEpochMilli(now).atZone(zone)
    Column(horizontalAlignment = Alignment.End) {
        Text(DateTimeFormatter.ofPattern("HH.mm").format(t), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.primary)
        Text(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("id")).format(t), fontSize = 14.sp, color = PosColors.muted)
    }
}

private data class RoleStyle(val bg: Color, val fg: Color)

private fun roleStyle(role: String) =
    when (role) {
        "owner" -> RoleStyle(PosColors.highlight, PosColors.onHighlight)
        "manager" -> RoleStyle(PosColors.primaryTint, PosColors.primary)
        else -> RoleStyle(PosColors.okBg, PosColors.okFg)
    }

@Composable
private fun Avatar(
    member: StaffEntity,
    size: androidx.compose.ui.unit.Dp
) {
    val style = roleStyle(member.role)
    Box(Modifier.size(size).background(style.bg, CircleShape), contentAlignment = Alignment.Center) {
        Text(member.name.take(1).uppercase(), color = style.fg, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.42f).sp)
    }
}

@Composable
private fun StaffCard(
    member: StaffEntity,
    selected: Boolean,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(if (selected) 3.dp else 1.dp, if (selected) PosColors.primary else PosColors.line),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = if (selected) 6.dp else 0.dp),
        modifier = Modifier.fillMaxWidth().height(104.dp)
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Avatar(member, 56.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(member.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val style = roleStyle(member.role)
                Text(
                    roleLabel(member.role),
                    color = style.fg,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(style.bg, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
            if (member.pinHash == null) {
                Text(stringResource(R.string.staff_needs_pin), fontSize = 12.sp, color = PosColors.warnFg, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun PickPrompt() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(96.dp).background(PosColors.primaryTint, CircleShape), contentAlignment = Alignment.Center) {
            Icon(PosIcons.Register, contentDescription = null, tint = PosColors.primary, modifier = Modifier.size(44.dp))
        }
        Text(stringResource(R.string.staff_pick_title), fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(
            stringResource(R.string.staff_pick_help),
            fontSize = 16.sp,
            color = PosColors.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 360.dp)
        )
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
    onSignedIn: (SignedInStaff) -> Unit,
    onNewCode: () -> Unit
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
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Avatar(member, 72.dp)
        Text(stringResource(R.string.pin_title, member.name), fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(
            message ?: if (busy) stringResource(R.string.pin_checking) else stringResource(R.string.pin_help),
            color = if (message != null) PosColors.unavailable else PosColors.muted,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 380.dp)
        )
        PinPad(
            length = pin.length,
            enabled = !busy,
            onDigit = { if (pin.length < PIN_LENGTH) pin += it },
            onBackspace = { pin = pin.dropLast(1) },
            onClear = { pin = "" },
            keyWidth = 112.dp,
            keyHeight = 76.dp,
            modifier = Modifier.padding(top = 8.dp)
        )
        TextButton(onNewCode, enabled = !busy) { Text(stringResource(R.string.pin_new_code), fontSize = 16.sp) }
    }
}

@Composable
private fun ActivationForm(
    member: StaffEntity,
    login: StaffLogin,
    onDone: () -> Unit,
    onBack: (() -> Unit)?
) {
    val scope = rememberCoroutineScope()
    var code by remember(member.id) { mutableStateOf("") }
    var pin by remember(member.id) { mutableStateOf("") }
    var confirm by remember(member.id) { mutableStateOf("") }
    var busy by remember(member.id) { mutableStateOf(false) }
    var error by remember(member.id) { mutableStateOf<Int?>(null) }
    val digits = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
    // scrolls so the keyboard never squeezes the button
    Column(Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(member, 56.dp)
            Text(stringResource(R.string.activation_title, member.name), fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Text(stringResource(R.string.activation_help), fontSize = 15.sp, color = PosColors.muted)
        OutlinedTextField(
            code,
            { code = it.filter(Char::isDigit).take(8) },
            label = { Text(stringResource(R.string.activation_code)) },
            shape = RoundedCornerShape(12.dp),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            pin,
            { pin = it.filter(Char::isDigit).take(PIN_LENGTH) },
            label = { Text(stringResource(R.string.activation_new_pin)) },
            shape = RoundedCornerShape(12.dp),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = digits,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            confirm,
            { confirm = it.filter(Char::isDigit).take(PIN_LENGTH) },
            label = { Text(stringResource(R.string.activation_confirm_pin)) },
            shape = RoundedCornerShape(12.dp),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = digits,
            modifier = Modifier.fillMaxWidth()
        )
        error?.let { Text(stringResource(it), color = PosColors.unavailable, style = MaterialTheme.typography.bodyMedium) }
        Button(
            enabled = !busy,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().height(60.dp),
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
                            StaffLogin.ActivationResult.Done -> {
                                onDone()
                                null
                            }
                            StaffLogin.ActivationResult.Offline -> R.string.activation_error_offline
                            StaffLogin.ActivationResult.InvalidCode -> R.string.activation_error_code
                            StaffLogin.ActivationResult.TooManyTries -> R.string.activation_error_tries
                            StaffLogin.ActivationResult.WeakPin -> R.string.activation_error_weak
                            StaffLogin.ActivationResult.Failed -> R.string.activation_error_failed
                        }
                }
            }
        ) { Text(stringResource(R.string.activation_submit), fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        onBack?.let {
            TextButton(it, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.activation_back), fontSize = 16.sp)
            }
        }
    }
}
