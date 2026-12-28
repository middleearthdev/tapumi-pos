package id.tapumi.pos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import id.tapumi.pos.auth.SignedInStaff
import id.tapumi.pos.db.DeviceIdentityEntity
import id.tapumi.pos.db.OutletSettingsEntity
import id.tapumi.pos.designsystem.EmptyState
import id.tapumi.pos.designsystem.NoticeBar
import id.tapumi.pos.designsystem.PillTone
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons
import id.tapumi.pos.designsystem.PosTheme
import id.tapumi.pos.designsystem.SoftButton
import id.tapumi.pos.onboarding.PairingScreen
import id.tapumi.pos.register.RegisterChrome
import id.tapumi.pos.register.SaleFinder
import id.tapumi.pos.register.SyncBadge
import id.tapumi.pos.register.counter.CounterRegisterScreen
import id.tapumi.pos.settings.ExportState
import id.tapumi.pos.settings.PrinterSettingsScreen
import id.tapumi.pos.settings.SettingsScreen
import id.tapumi.pos.settings.SettingsTab
import id.tapumi.pos.settings.SyncOverview
import id.tapumi.pos.settings.SyncSettingsScreen
import id.tapumi.pos.staff.StaffLoginScreen
import id.tapumi.pos.sync.DevicePairing
import id.tapumi.pos.sync.OutboxPusher
import id.tapumi.pos.sync.OutletImages
import id.tapumi.pos.sync.SaleLookup
import id.tapumi.pos.sync.SyncScheduler
import id.tapumi.pos.sync.SyncState
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as PosApplication
        setContent {
            PosTheme {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier =
                    Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .pointerInput(Unit) {
                            // any touch counts as activity for the idle lock
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Initial)
                                    app.staffSession.touch()
                                }
                            }
                        }
                ) { AppRoot(app) }
            }
        }
    }

    init {
        // foreground sync: on open, every minute while visible, and as soon as the internet returns
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val app = application as PosApplication
                app.connectivity.online.collectLatest { online ->
                    while (online) {
                        app.outboxPusher.push()
                        app.masterDataSync.pull()
                        delay(FOREGROUND_PULL_MILLIS)
                    }
                }
            }
        }
    }
}

@Composable
private fun AppRoot(app: PosApplication) {
    val device by app.database.device().observe().collectAsStateWithLifecycle(initialValue = LOADING)
    // null until Room answered, so a paired tablet never flashes the pairing screen and its camera request
    val outletRows by remember { app.database.outletSettings().observe().map(::listOfNotNull) }
        .collectAsStateWithLifecycle(initialValue = null)
    val outlet = outletRows?.firstOrNull()
    val staff by app.staffSession.staff.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val current = device
    when {
        current === LOADING || outletRows == null -> Unit
        current == null || outlet == null ->
            PairingScreen(onPair = { code ->
                app.pairing.pair(code).also { if (it == DevicePairing.Outcome.Paired) app.appScope.launch { app.masterDataSync.pull() } }
            })

        current.revoked -> Revoked(app) {
            scope.launch {
                app.staffSession.lock()
                app.pairing.reset()
            }
        }
        staff == null ->
            StaffLoginScreen(
                outletName = outlet!!.name,
                deviceCode = current.deviceCode,
                zone = remember(outlet!!.timezone) { runCatching { ZoneId.of(outlet!!.timezone) }.getOrDefault(ZoneId.systemDefault()) },
                nowMillis = app.clock::nowMillis,
                staffDao = app.database.staff(),
                login = app.staffLogin,
                onSignedIn = app.staffSession::signIn
            )
        else -> Register(app, current, outlet!!, staff!!)
    }
}

@Composable
private fun Register(
    app: PosApplication,
    device: DeviceIdentityEntity,
    outlet: OutletSettingsEntity,
    staff: SignedInStaff
) {
    val sync by app.masterDataSync.status.collectAsStateWithLifecycle()
    val push by app.outboxPusher.status.collectAsStateWithLifecycle()
    val pending by app.outboxPusher.pending.collectAsStateWithLifecycle(initialValue = 0)
    val failed by app.outboxPusher.failed.collectAsStateWithLifecycle(initialValue = 0)
    val skew by app.outboxPusher.clockSkewMillis.collectAsStateWithLifecycle(initialValue = null)
    var settingsTab by rememberSaveable { mutableStateOf<SettingsTab?>(null) }
    settingsTab?.let { tab ->
        SettingsScreen(tab, onTab = { settingsTab = it }, onBack = { settingsTab = null }) { t ->
            when (t) {
                SettingsTab.Printer -> PrinterSettingsScreen(app.printerSettings, app.printers)
                SettingsTab.Sync -> SyncTab(app, outlet)
            }
        }
        return
    }
    val verifier = remember { StaffManagerVerifier(app.database.staff(), app.staffLogin) }
    val online by app.connectivity.online.collectAsStateWithLifecycle()
    val images by app.outletImages.files.collectAsStateWithLifecycle(initialValue = OutletImages.Files())
    LaunchedEffect(outlet.idleLockMinutes) {
        while (true) {
            delay(IDLE_CHECK_MILLIS)
            app.staffSession.lockIfIdle(outlet.idleLockMinutes * 60_000L)
        }
    }
    val chrome =
        RegisterChrome(
            outletName = outlet.name,
            deviceCode = device.deviceCode,
            sync =
            when {
                OutboxPusher.skewed(skew) -> SyncBadge.ClockWrong
                failed > 0 -> SyncBadge.Rejected
                !online || sync == SyncState.Offline || push == SyncState.Offline -> SyncBadge.Offline
                sync == SyncState.Running || push == SyncState.Running -> SyncBadge.Syncing
                sync == SyncState.Failed || push == SyncState.Failed -> SyncBadge.Failed
                else -> SyncBadge.Synced
            },
            unsent = pending,
            onSettings = { settingsTab = if (failed > 0 || OutboxPusher.skewed(skew)) SettingsTab.Sync else SettingsTab.Printer },
            onLock = app.staffSession::lock,
            lockAfterSale = outlet.pinPerTransaction,
            qrisImage = images.qris
        )
    // only the outlet's edition renders; other editions never load (docs/ANDROID.md)
    when (outlet.edition) {
        "counter" ->
            CounterRegisterScreen(
                sales = app.sales,
                catalog = app.database.catalog(),
                settings = outlet,
                staffId = staff.id,
                staffName = staff.name,
                verifier = verifier,
                printer = app.registerPrinter,
                finder = { no ->
                    when (app.saleLookup.fetch(no)) {
                        is SaleLookup.Result.Found -> SaleFinder.Outcome.Found
                        SaleLookup.Result.NotFound -> SaleFinder.Outcome.NotFound
                        SaleLookup.Result.Offline -> SaleFinder.Outcome.Offline
                        SaleLookup.Result.Failed -> SaleFinder.Outcome.Failed
                    }
                },
                chrome = chrome
            )
        else -> EmptyState(stringResource(R.string.edition_unsupported_title), stringResource(R.string.edition_unsupported_message))
    }
}

/** Sales made before the revoke still go out; setting up again waits until nothing is left to send (docs/AUTH.md). */
@Composable
private fun Revoked(
    app: PosApplication,
    onReset: () -> Unit
) {
    val pending by app.outboxPusher.pending.collectAsStateWithLifecycle(initialValue = 0)
    val failed by app.outboxPusher.failed.collectAsStateWithLifecycle(initialValue = 0)
    val push by app.outboxPusher.status.collectAsStateWithLifecycle()
    val export = rememberSupportExport(app)
    val context = LocalContext.current
    LaunchedEffect(Unit) { SyncScheduler.syncNow(context) }
    Column(
        Modifier.fillMaxSize().background(PosColors.surface).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        EmptyState(
            stringResource(R.string.revoked_title),
            stringResource(R.string.revoked_message),
            Modifier.weight(1f, fill = false),
            PosIcons.Lock
        )
        if (pending > 0) {
            NoticeBar(
                stringResource(R.string.revoked_unsent, pending),
                PillTone.Warn,
                Modifier.widthIn(max = 560.dp)
            ) {
                SoftButton(stringResource(R.string.revoked_send), { SyncScheduler.syncNow(context) }, enabled = push != SyncState.Running)
            }
        }
        // the register is unreachable now, so this is the only way to hand over what the server refused
        if (pending + failed > 0) {
            SoftButton(stringResource(R.string.revoked_export), export.start, enabled = export.state != ExportState.Working)
            when (export.state) {
                ExportState.Saved -> Text(stringResource(R.string.revoked_export_saved), color = PosColors.muted)
                ExportState.Failed -> Text(stringResource(R.string.revoked_export_failed), color = PosColors.unavailable)
                else -> Unit
            }
        }
        Button(onClick = onReset, enabled = pending == 0, modifier = Modifier.height(56.dp)) {
            Text(stringResource(R.string.revoked_action), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SyncTab(
    app: PosApplication,
    outlet: OutletSettingsEntity
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pending by app.outboxPusher.pending.collectAsStateWithLifecycle(initialValue = 0)
    val rejected by app.outboxPusher.rejected.collectAsStateWithLifecycle(initialValue = emptyList())
    val lastPush by app.outboxPusher.lastPushMillis.collectAsStateWithLifecycle(initialValue = null)
    val lastPull by app.masterDataSync.lastPullMillis.collectAsStateWithLifecycle(initialValue = null)
    val skew by app.outboxPusher.clockSkewMillis.collectAsStateWithLifecycle(initialValue = null)
    val online by app.connectivity.online.collectAsStateWithLifecycle()
    val push by app.outboxPusher.status.collectAsStateWithLifecycle()
    val pull by app.masterDataSync.status.collectAsStateWithLifecycle()
    val export = rememberSupportExport(app)
    val zone = remember(outlet.timezone) { runCatching { ZoneId.of(outlet.timezone) }.getOrDefault(ZoneId.systemDefault()) }
    SyncSettingsScreen(
        overview =
        SyncOverview(
            pending = pending,
            rejected = rejected,
            lastPushMillis = lastPush,
            lastPullMillis = lastPull,
            clockSkewMillis = skew,
            clockWrong = OutboxPusher.skewed(skew),
            online = online,
            running = push == SyncState.Running || pull == SyncState.Running,
            revoked = push == SyncState.Revoked
        ),
        zone = zone,
        onSyncNow = { SyncScheduler.syncNow(context) },
        onSendAgain = {
            scope.launch {
                app.outboxPusher.retryRejected()
                SyncScheduler.syncNow(context)
            }
        },
        onExport = export.start,
        exportState = export.state
    )
}

private val LOADING = DeviceIdentityEntity("", "", "", "", 0, false)
private const val IDLE_CHECK_MILLIS = 30_000L
private const val FOREGROUND_PULL_MILLIS = 60_000L
