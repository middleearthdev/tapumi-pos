package id.tapumi.pos

import android.app.Application
import id.tapumi.pos.auth.Argon2KtRaw
import id.tapumi.pos.auth.Clock
import id.tapumi.pos.auth.DeviceTokenStore
import id.tapumi.pos.auth.PinHasher
import id.tapumi.pos.auth.StaffSession
import id.tapumi.pos.db.PosDatabase
import id.tapumi.pos.sales.Sales
import id.tapumi.pos.staff.StaffLogin
import id.tapumi.pos.sync.Connectivity
import id.tapumi.pos.sync.DevicePairing
import id.tapumi.pos.sync.MasterDataSync
import id.tapumi.pos.sync.PosApi
import id.tapumi.pos.sync.SyncHost
import id.tapumi.pos.sync.SyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual DI root (docs/ANDROID.md → Stack): singletons live here and are passed down explicitly. */
class PosApplication :
    Application(),
    SyncHost {
    val clock: Clock = Clock.System
    val database: PosDatabase by lazy { PosDatabase.open(this) }
    private val tokens by lazy { DeviceTokenStore(this) }
    private val api by lazy { PosApi(BuildConfig.API_BASE_URL, tokens::read, BuildConfig.VERSION_NAME) }
    override val masterDataSync by lazy { MasterDataSync(database, api, clock) }
    val pairing by lazy { DevicePairing(database, api, tokens, clock) }
    val staffLogin by lazy { StaffLogin(database.staff(), PinHasher(Argon2KtRaw()), clock, api, masterDataSync) }
    val staffSession by lazy { StaffSession(clock) }
    val connectivity by lazy { Connectivity(this) }
    val sales by lazy { Sales(database, clock) }

    // outlives screens, so a pull started from a screen is not cancelled when that screen leaves
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        SyncScheduler.schedule(this)
    }
}
