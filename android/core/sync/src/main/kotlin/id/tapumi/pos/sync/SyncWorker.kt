package id.tapumi.pos.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Implemented by the Application, the manual DI root. */
interface SyncHost {
    val masterDataSync: MasterDataSync
}

/** Pulls master data; idempotent, so WorkManager may run it as often as it likes. */
class SyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val sync = (applicationContext as SyncHost).masterDataSync
        return when (sync.pull()) {
            SyncState.Idle, SyncState.Revoked -> Result.success()
            SyncState.Offline -> Result.retry()
            SyncState.Failed, SyncState.Running -> Result.retry()
        }
    }
}

/** Periodic pull every 15 minutes with a network, plus one right away (docs/OFFLINE_SYNC.md → Pemicu sinkron). */
object SyncScheduler {
    private const val PERIODIC = "master-data-pull"
    private const val NOW = "master-data-pull-now"

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun schedule(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniquePeriodicWork(
            PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(network).build()
        )
        pullNow(context)
    }

    fun pullNow(context: Context) {
        WorkManager
            .getInstance(context)
            .enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(network).build())
    }
}
