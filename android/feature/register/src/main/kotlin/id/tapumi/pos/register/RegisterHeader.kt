package id.tapumi.pos.register

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons
import java.io.File

/** Sync status as the header shows it; the cashier keeps selling whatever it says. */
enum class SyncBadge { Synced, Syncing, Offline, Failed, Rejected, ClockWrong }

/** What the app shell hands the register: who is selling where, sync state, and the two shell actions. */
data class RegisterChrome(
    val outletName: String,
    val deviceCode: String,
    val sync: SyncBadge,
    val unsent: Int,
    val onSettings: () -> Unit,
    val onLock: () -> Unit,
    /** Outlet setting "PIN per transaksi": the next sale starts with a PIN. */
    val lockAfterSale: Boolean = false,
    /** The outlet's static QRIS for the payment screen, null when not uploaded or not downloaded yet. */
    val qrisImage: File? = null
)

data class RailEntry(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val badge: Int = 0
)

/** Left rail: sections stay one tap away and the menu keeps the full height of the screen. */
@Composable
fun NavRail(
    entries: List<RailEntry>,
    selected: String,
    onSelect: (String) -> Unit,
    staffName: String,
    onLock: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier.width(96.dp).fillMaxHeight().background(PosColors.primary).padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            Modifier.size(48.dp).background(PosColors.highlight, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) { Text("T", color = PosColors.primary, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp) }
        Spacer(Modifier.height(10.dp))
        entries.forEach { e ->
            val on = e.key == selected
            Button(
                onClick = { onSelect(e.key) },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (on) PosColors.highlight else Color.Transparent,
                    contentColor = if (on) PosColors.primary else Color.White.copy(alpha = 0.85f)
                ),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.width(80.dp).heightIn(min = 72.dp)
            ) {
                Box(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.align(Alignment.Center).padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(e.icon, contentDescription = null, modifier = Modifier.size(26.dp))
                        Text(e.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (e.badge > 0) {
                        Box(
                            Modifier.align(Alignment.TopEnd).offset(x = (-8).dp, y = 4.dp)
                                .heightIn(min = 20.dp).background(PosColors.highlight, RoundedCornerShape(10.dp))
                                .border(if (on) 1.dp else 0.dp, PosColors.primary, RoundedCornerShape(10.dp))
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) { Text(e.badge.toString(), color = PosColors.primary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold) }
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        OutlinedButton(
            onClick = onLock,
            shape = CircleShape,
            border = BorderStroke(2.dp, Color.White.copy(alpha = 0.35f)),
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(56.dp)
        ) { Text(staffName.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
        Text(stringResource(R.string.header_lock), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
    }
}

/** Light header: outlet and shift on the left, search in the middle when selling, sync and Settings on the right. */
@Composable
fun RegisterHeader(
    outletName: String,
    subtitle: String,
    sync: SyncBadge,
    unsent: Int,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    search: (@Composable () -> Unit)? = null
) {
    Row(
        modifier.fillMaxWidth().height(72.dp).background(Color.White).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(Modifier.widthIn(max = 320.dp)) {
            Text(outletName, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 13.sp, color = PosColors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.weight(1f)) { search?.invoke() }
        SyncPill(sync, unsent)
        OutlinedButton(
            onClick = onSettings,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, PosColors.line),
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                PosIcons.Settings,
                contentDescription = stringResource(R.string.header_settings),
                tint = PosColors.primary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun SyncPill(
    sync: SyncBadge,
    unsent: Int
) {
    val (label, long) =
        when (sync) {
            SyncBadge.Synced -> R.string.sync_pill_synced to R.string.sync_synced
            SyncBadge.Syncing -> R.string.sync_pill_syncing to R.string.sync_syncing
            SyncBadge.Offline -> R.string.sync_pill_offline to R.string.sync_offline
            SyncBadge.Failed -> R.string.sync_pill_failed to R.string.sync_failed
            SyncBadge.Rejected -> R.string.sync_pill_rejected to R.string.sync_rejected
            SyncBadge.ClockWrong -> R.string.sync_pill_clock to R.string.sync_clock_wrong
        }
    val (bg, fg) =
        when (sync) {
            SyncBadge.Synced, SyncBadge.Syncing -> PosColors.okBg to PosColors.okFg
            SyncBadge.Offline, SyncBadge.Failed -> PosColors.warnBg to PosColors.warnFg
            SyncBadge.Rejected, SyncBadge.ClockWrong -> PosColors.dangerBg to PosColors.dangerFg
        }
    val longText = stringResource(long)
    Column(horizontalAlignment = Alignment.End, modifier = Modifier.semantics { contentDescription = longText }) {
        Row(
            Modifier.height(36.dp).background(bg, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(Modifier.size(8.dp).background(fg, CircleShape))
            Text(stringResource(label), color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        if (unsent > 0) Text(stringResource(R.string.sync_unsent, unsent), fontSize = 12.sp, color = PosColors.muted)
    }
}

/** Search box that also takes a barcode scanner: scanners type the code and press Enter. */
@Composable
fun MenuSearchField(
    query: String,
    onQuery: (String) -> Unit,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String = stringResource(R.string.search_hint)
) {
    fun submit() {
        val q = query.trim()
        if (q.isNotEmpty()) onSubmit(q)
    }
    BasicTextField(
        value = query,
        onValueChange = { onQuery(it.take(60)) },
        singleLine = true,
        textStyle = TextStyle(fontSize = 16.sp, color = PosColors.ink),
        cursorBrush = SolidColor(PosColors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit() }),
        modifier = modifier.fillMaxWidth().onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyUp && (it.key == Key.Enter || it.key == Key.NumPadEnter)) {
                submit()
                true
            } else {
                false
            }
        },
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().height(48.dp).background(PosColors.surface, RoundedCornerShape(14.dp))
                    .border(1.dp, PosColors.line, RoundedCornerShape(14.dp)).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(PosIcons.Search, contentDescription = null, tint = PosColors.muted, modifier = Modifier.size(20.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(hint, color = PosColors.muted, fontSize = 16.sp)
                    inner()
                }
                if (query.isNotEmpty()) {
                    androidx.compose.material3.IconButton(onClick = { onQuery("") }) {
                        Icon(PosIcons.Close, contentDescription = stringResource(R.string.search_clear), tint = PosColors.muted)
                    }
                }
            }
        }
    )
}
