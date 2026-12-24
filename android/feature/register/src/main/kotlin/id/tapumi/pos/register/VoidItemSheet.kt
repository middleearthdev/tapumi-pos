package id.tapumi.pos.register

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.tapumi.pos.db.OrderLineEntity
import id.tapumi.pos.designsystem.PIN_LENGTH
import id.tapumi.pos.designsystem.PadKey
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons
import id.tapumi.pos.designsystem.QtyStepper
import id.tapumi.pos.designsystem.SoftButton

/**
 * Void of an item already printed to the kitchen in one sheet: how many, why, and the manager PIN (CLAUDE.md rule 6).
 * [onVoid] gets the quantity that stays on the order, as Sales.voidSentItem expects.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoidItemSheet(
    line: OrderLineEntity,
    orderLabel: String,
    requestedQty: Long,
    verifier: ManagerVerifier,
    onVoid: (keepQty: Long, reason: String, approver: Approver) -> Unit,
    onDismiss: () -> Unit
) {
    val sent = line.kitchenQty
    var cancel by remember(line.id) { mutableLongStateOf((sent - requestedQty).coerceIn(1, sent)) }
    val presets = listOf(R.string.void_reason_cancel, R.string.void_reason_mistake, R.string.void_reason_out).map { stringResource(it) }
    val otherLabel = stringResource(R.string.void_sheet_other)
    var preset by remember { mutableStateOf<String?>(null) }
    var other by remember { mutableStateOf("") }
    val reason = if (preset == otherLabel) other.trim() else preset.orEmpty()
    val approvers by produceState<List<Approver>?>(null) { value = verifier.approvers() }
    var chosen by remember { mutableStateOf<Approver?>(null) }
    var approved by remember { mutableStateOf<Approver?>(null) }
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
            ManagerVerifier.Verdict.Approved -> {
                approved = who
                message = null
            }
            is ManagerVerifier.Verdict.Wrong -> message = wrong.format(v.attemptsLeft)
            ManagerVerifier.Verdict.Locked -> message = locked
            ManagerVerifier.Verdict.NotManager -> message = notManager
        }
        pin = ""
        busy = false
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(
            Modifier.fillMaxSize().background(Color(0x8C0F0A2D)).clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
        ) {
            Column(
                Modifier.align(Alignment.CenterEnd).width(640.dp).fillMaxHeight().background(Color.White).safeDrawingPadding()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            ) {
                Row(
                    Modifier.padding(start = 28.dp, end = 28.dp, top = 24.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            stringResource(R.string.void_sheet_label, orderLabel),
                            color = PosColors.unavailable,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(line.itemName, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 32.sp)
                        Text(stringResource(R.string.void_sheet_sent, sent.toInt()), fontSize = 15.sp, color = PosColors.muted)
                    }
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, PosColors.line),
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.size(48.dp)
                    ) { Icon(PosIcons.Close, contentDescription = stringResource(R.string.close_dialog), tint = PosColors.muted) }
                }
                HorizontalDivider(color = PosColors.divider)
                Column(
                    Modifier.weight(1f).padding(horizontal = 28.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.void_sheet_how_many), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            Text(
                                stringResource(R.string.void_sheet_left, (line.qty - cancel).coerceAtLeast(0).toInt()),
                                fontSize = 14.sp,
                                color = PosColors.muted
                            )
                        }
                        QtyStepper(
                            cancel,
                            onMinus = { if (cancel > 1) cancel-- },
                            onPlus = { if (cancel < sent) cancel++ },
                            minusLabel = stringResource(R.string.qty_minus),
                            plusLabel = stringResource(R.string.qty_plus),
                            size = 56.dp
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.void_reason), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            (presets + otherLabel).forEach { p -> Choice(p, preset == p) { preset = p } }
                        }
                        if (preset == otherLabel) {
                            OutlinedTextField(
                                value = other,
                                onValueChange = { other = it.take(120) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                label = { Text(stringResource(R.string.void_reason)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    Row(
                        Modifier.weight(1f).fillMaxWidth().background(Color(0xFFF8F7FD), RoundedCornerShape(20.dp)).padding(18.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(R.string.void_sheet_approval), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            val list = approvers
                            when {
                                list == null -> Unit
                                list.isEmpty() -> Text(
                                    stringResource(R.string.approval_none),
                                    color = PosColors.unavailable,
                                    fontSize = 14.sp
                                )
                                else ->
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        list.forEach { a ->
                                            ApproverChip(a.name, chosen == a, approved == a) {
                                                chosen = a
                                                approved = null
                                                pin = ""
                                                message = null
                                            }
                                        }
                                    }
                            }
                            val who = chosen
                            if (who == null) {
                                Text(stringResource(R.string.void_sheet_pick), fontSize = 14.sp, color = PosColors.muted)
                            } else if (approved == null) {
                                Text(stringResource(R.string.void_sheet_pin, who.name), fontSize = 14.sp, color = PosColors.muted)
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    repeat(PIN_LENGTH) { i ->
                                        Box(
                                            Modifier.size(20.dp).border(2.dp, PosColors.primary, CircleShape)
                                                .background(if (i < pin.length) PosColors.primary else Color.White, CircleShape)
                                        )
                                    }
                                }
                            }
                            message?.let { Text(it, color = PosColors.unavailable, fontSize = 14.sp) }
                            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                            Text(stringResource(R.string.void_sheet_note), fontSize = 13.sp, color = PosColors.muted)
                        }
                        Column(Modifier.width(252.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val enabled = chosen != null && approved == null && !busy
                            listOf("123", "456", "789", "C0<").forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    row.forEach { k ->
                                        PadKey(
                                            label =
                                            when (k) {
                                                'C' -> "Clear"
                                                '<' -> "⌫"
                                                else -> k.toString()
                                            },
                                            onClick = {
                                                when (k) {
                                                    'C' -> pin = ""
                                                    '<' -> pin = pin.dropLast(1)
                                                    else -> if (pin.length < PIN_LENGTH) pin += k
                                                }
                                            },
                                            enabled = enabled,
                                            height = 56.dp,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = PosColors.divider)
                Row(
                    Modifier.padding(start = 28.dp, end = 28.dp, top = 16.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SoftButton(stringResource(R.string.action_cancel), onDismiss, height = 64.dp)
                    val who = approved
                    Button(
                        onClick = { if (who != null) onVoid(sent - cancel, reason, who) },
                        enabled = who != null && reason.isNotBlank(),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.unavailable, contentColor = Color.White),
                        modifier = Modifier.weight(1f).height(64.dp)
                    ) {
                        Text(
                            if (who != null && reason.isNotBlank()) {
                                stringResource(R.string.void_sheet_confirm, cancel.toInt())
                            } else {
                                stringResource(R.string.void_sheet_need)
                            },
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Choice(
    label: String,
    on: Boolean,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(2.dp, if (on) PosColors.primary else PosColors.line),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (on) PosColors.primaryTint else Color.White,
            contentColor = PosColors.primary
        ),
        modifier = Modifier.height(48.dp)
    ) { Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun ApproverChip(
    name: String,
    on: Boolean,
    approved: Boolean,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(if (on) 2.dp else 1.dp, if (on) PosColors.primary else PosColors.line),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.White,
            contentColor = if (on) PosColors.primary else PosColors.muted
        ),
        contentPadding = PaddingValues(start = 6.dp, end = 16.dp),
        modifier = Modifier.height(48.dp)
    ) {
        Box(
            Modifier.size(36.dp).background(
                if (approved) {
                    PosColors.success
                } else if (on) {
                    PosColors.primary
                } else {
                    PosColors.primaryTint
                },
                CircleShape
            ),
            contentAlignment = Alignment.Center
        ) {
            if (approved) {
                Icon(PosIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            } else {
                Text(name.take(1).uppercase(), color = if (on) Color.White else PosColors.primary, fontWeight = FontWeight.Bold)
            }
        }
        Text(name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp))
    }
}
