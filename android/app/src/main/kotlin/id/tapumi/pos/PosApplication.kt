package id.tapumi.pos

import android.app.Application
import id.tapumi.pos.auth.Argon2KtRaw
import id.tapumi.pos.auth.Clock
import id.tapumi.pos.auth.DeviceTokenStore
import id.tapumi.pos.auth.PinHasher
import id.tapumi.pos.auth.StaffSession
import id.tapumi.pos.db.PosDatabase
import id.tapumi.pos.printing.PrintDocs
import id.tapumi.pos.printing.PrinterSettingsStore
import id.tapumi.pos.printing.Printers
import id.tapumi.pos.sales.PinLockouts
import id.tapumi.pos.sales.Sales
import id.tapumi.pos.staff.StaffLogin
import id.tapumi.pos.sync.Connectivity
import id.tapumi.pos.sync.DevicePairing
import id.tapumi.pos.sync.MasterDataSync
import id.tapumi.pos.sync.OutboxPusher
import id.tapumi.pos.sync.OutletImages
import id.tapumi.pos.sync.PosApi
import id.tapumi.pos.sync.SaleLookup
import id.tapumi.pos.sync.SupportExport
import id.tapumi.pos.sync.SyncHost
import id.tapumi.pos.sync.SyncScheduler
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** Manual DI root (docs/ANDROID.md → Stack): singletons live here and are passed down explicitly. */
class PosApplication :
    Application(),
    SyncHost {
    val clock: Clock = Clock.System
    val database: PosDatabase by lazy { PosDatabase.open(this) }
    private val tokens by lazy { DeviceTokenStore(this) }
    private val api by lazy { PosApi(BuildConfig.API_BASE_URL, tokens::read, BuildConfig.VERSION_NAME) }
    val outletImages by lazy { OutletImages(File(filesDir, "outlet-images"), database, api) }
    override val masterDataSync by lazy { MasterDataSync(database, api, clock, outletImages) }
    override val outboxPusher by lazy { OutboxPusher(database, api, clock) }
    val saleLookup by lazy { SaleLookup(database, api) }
    val supportExport by lazy {
        SupportExport(database, clock, BuildConfig.VERSION_NAME, ::supportKey)
    }
    val pairing by lazy { DevicePairing(database, api, tokens, clock) }
    val staffLogin by lazy {
        StaffLogin(database.staff(), PinLockouts(database, clock), PinHasher(Argon2KtRaw()), clock, api, masterDataSync)
    }
    val staffSession by lazy { StaffSession(clock) }
    val connectivity by lazy { Connectivity(this) }
    val sales by lazy { Sales(database, clock) }
    val printerSettings by lazy { PrinterSettingsStore(this) }
    val printers by lazy { Printers(Printers.transports(this)) }
    val registerPrinter by lazy {
        AppRegisterPrinter(printerSettings, printers, PrintDocs(database), appScope) { outletImages.current().logo }
    }

    private fun supportKey() = assets.open(SUPPORT_KEY).bufferedReader().use { it.readText() }

    // outlives screens, so a pull started from a screen is not cancelled when that screen leaves
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        SyncScheduler.schedule(this)
        // every new outbox row (paid order, closed shift, cash movement) asks for a push as soon as there is a network
        appScope.launch {
            outboxPusher.pending
                .distinctUntilChanged()
                .filter { it > 0 }
                .debounce(PUSH_DEBOUNCE_MILLIS)
                .collect { SyncScheduler.syncNow(this@PosApplication) }
        }
    }

    private companion object {
        const val SUPPORT_KEY = "support_public_key.pem"
        const val PUSH_DEBOUNCE_MILLIS = 2_000L
    }
}
