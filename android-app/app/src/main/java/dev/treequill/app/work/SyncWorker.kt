package dev.treequill.app.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.treequill.app.TreequillApplication
import dev.treequill.app.core.SafeErrors
import java.util.concurrent.TimeUnit

/**
 * Automatically uploads queued offline plantings, compressed proof photos,
 * and growth check-ins whenever the device regains internet connectivity.
 */
class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = (applicationContext as TreequillApplication).container.repository
        return try {
            val uploaded = repo.syncPendingQueue()
            if (uploaded > 0) {
                repo.refreshFromCloud(syncFirst = false)
            }
            Result.success()
        } catch (ex: Throwable) {
            if (SafeErrors.isNetworkError(ex)) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }

    companion object {
        private const val WORK_NAME = "treequill_offline_sync"

        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
