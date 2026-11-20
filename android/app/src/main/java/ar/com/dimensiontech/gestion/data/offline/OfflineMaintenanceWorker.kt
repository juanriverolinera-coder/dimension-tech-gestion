package ar.com.dimensiontech.gestion.data.offline

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Removes expired read-only snapshots. User drafts are deliberately never auto-deleted or replayed. */
class OfflineMaintenanceWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = try {
        OfflineDatabase.get(applicationContext).offlineDao()
            .deleteExpiredSnapshots(System.currentTimeMillis())
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }
}

object OfflineMaintenanceScheduler {
    private const val UNIQUE_WORK = "dimension-tech-offline-cache-maintenance"

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<OfflineMaintenanceWorker>(24, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
                    .build()
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}
