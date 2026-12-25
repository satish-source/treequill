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
import dev.treequill.app.data.SyncBatchResult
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
        val app = applicationContext as TreequillApplication
        if (app.container.sessionStore.getSession() == null) {
            return Result.success()
        }
        val repo = app.container.repository
        return try {
            val batch = repo.syncPendingQueueDetailed(allowUnvalidatedInternet = true)
            var refreshNetworkFailure = false
            if (batch.syncedCount > 0) {
                try {
                    repo.refreshFromCloud(syncFirst = false)
                } catch (ex: Throwable) {
                    if (SafeErrors.isNetworkError(ex)) {
                        refreshNetworkFailure = true
                    }
                }
            }
            decideWorkOutcome(
                batch = batch,
                hasRemainingPending = repo.pendingTotalCount() > 0,
                isOnline = repo.isNetworkConnected(allowUnvalidatedInternet = true),
                refreshNetworkFailure = refreshNetworkFailure
            )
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

        fun decideWorkOutcome(
            batch: SyncBatchResult,
            hasRemainingPending: Boolean,
            isOnline: Boolean,
            refreshNetworkFailure: Boolean = false
        ): Result {
            if (batch.hadTransientNetworkFailure || refreshNetworkFailure) {
                return Result.retry()
            }
            if (hasRemainingPending && !isOnline) {
                return Result.retry()
            }
            return Result.success()
        }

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
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            )
        }
    }
}
