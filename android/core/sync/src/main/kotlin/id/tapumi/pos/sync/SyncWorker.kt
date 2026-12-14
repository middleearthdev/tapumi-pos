package id.tapumi.pos.sync

import android.content.Context
import androidx.work.BackoffPolicy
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
    val outboxPusher: OutboxPusher
}

/** Pushes the outbox, then pulls master data; both are idempotent, so WorkManager may run this as often as it likes. */
class SyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val host = applicationContext as SyncHost
        val pushed = host.outboxPusher.push()
        if (pushed == SyncState.Revoked) return Result.success()
        val pulled = host.masterDataSync.pull()
        return when {
            pushed == SyncState.Offline || pushed == SyncState.Failed -> Result.retry()
            pulled == SyncState.Offline || pulled == SyncState.Failed -> Result.retry()
            else -> Result.success()
        }
    }
}

/** Periodic sync every 15 minutes with a network, plus one right after a sale (docs/OFFLINE_SYNC.md → Pemicu sinkron). */
object SyncScheduler {
    private const val PERIODIC = "sync-periodic"
    private const val NOW = "sync-now"

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun schedule(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(LEGACY_PERIODIC)
        wm.enqueueUniquePeriodicWork(
            PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(network).build()
        )
        syncNow(context)
    }

    /** Runs once as soon as there is a network; a request while one waits is merged into it. */
    fun syncNow(context: Context) {
        WorkManager
            .getInstance(context)
            .enqueueUniqueWork(
                NOW,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(network)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build()
            )
    }

    // P1 name of the periodic pull, replaced by PERIODIC
    private const val LEGACY_PERIODIC = "master-data-pull"
}
