package id.tapumi.pos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import id.tapumi.pos.auth.SignedInStaff
import id.tapumi.pos.db.DeviceIdentityEntity
import id.tapumi.pos.db.OutletSettingsEntity
import id.tapumi.pos.designsystem.EmptyState
import id.tapumi.pos.designsystem.PosTheme
import id.tapumi.pos.onboarding.PairingScreen
import id.tapumi.pos.register.RegisterHeader
import id.tapumi.pos.register.SyncBadge
import id.tapumi.pos.register.counter.CounterRegisterScreen
import id.tapumi.pos.settings.PrinterSettingsScreen
import id.tapumi.pos.staff.StaffLoginScreen
import id.tapumi.pos.sync.DevicePairing
import id.tapumi.pos.sync.OutboxPusher
import id.tapumi.pos.sync.SyncState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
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
    val outlet by app.database.outletSettings().observe().collectAsStateWithLifecycle(initialValue = null)
    val staff by app.staffSession.staff.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val current = device
    when {
        current === LOADING -> Unit
        current == null || outlet == null ->
            PairingScreen(onPair = { code ->
                app.pairing.pair(code).also { if (it == DevicePairing.Outcome.Paired) app.appScope.launch { app.masterDataSync.pull() } }
            })

        current.revoked -> Revoked {
            scope.launch {
                app.staffSession.lock()
                app.pairing.reset()
            }
        }
        staff == null -> StaffLoginScreen(outlet!!.name, app.database.staff(), app.staffLogin, onSignedIn = app.staffSession::signIn)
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
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    if (settingsOpen) {
        PrinterSettingsScreen(app.printerSettings, app.printers, onBack = { settingsOpen = false })
        return
    }
    val verifier = remember { StaffManagerVerifier(app.database.staff(), app.staffLogin) }
    val online by app.connectivity.online.collectAsStateWithLifecycle()
    LaunchedEffect(outlet.idleLockMinutes) {
        while (true) {
            delay(IDLE_CHECK_MILLIS)
            app.staffSession.lockIfIdle(outlet.idleLockMinutes * 60_000L)
        }
    }
    Column(Modifier.fillMaxSize()) {
        RegisterHeader(
            outletName = outlet.name,
            deviceCode = device.deviceCode,
            staffName = staff.name,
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
            onSettings = { settingsOpen = true },
            onLock = app.staffSession::lock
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
                    printer = app.registerPrinter
                )
            else -> EmptyState(stringResource(R.string.edition_unsupported_title), stringResource(R.string.edition_unsupported_message))
        }
    }
}

@Composable
private fun Revoked(onReset: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        EmptyState(stringResource(R.string.revoked_title), stringResource(R.string.revoked_message), Modifier.weight(1f, fill = false))
        Button(onClick = onReset) { Text(stringResource(R.string.revoked_action)) }
    }
}

private val LOADING = DeviceIdentityEntity("", "", "", "", 0, false)
private const val IDLE_CHECK_MILLIS = 30_000L
private const val FOREGROUND_PULL_MILLIS = 60_000L
