package dev.treequill.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.treequill.app.core.NotificationHelper
import java.util.concurrent.TimeUnit

class ReminderNotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val title = inputData.getString(KEY_TITLE) ?: "Treequill Reminder"
        val body = inputData.getString(KEY_BODY) ?: "Check on your planted trees and log a growth stage photo."
        val notifId = inputData.getInt(KEY_NOTIF_ID, System.currentTimeMillis().toInt())
        NotificationHelper.showReminderNotification(applicationContext, notifId, title, body)
        return Result.success()
    }

    companion object {
        private const val KEY_TITLE = "title"
        private const val KEY_BODY = "body"
        private const val KEY_NOTIF_ID = "notif_id"

        fun schedule(
            context: Context,
            uniqueId: String,
            delayDays: Long,
            title: String,
            body: String
        ) {
            if (delayDays <= 0L) return
            val data = Data.Builder()
                .putString(KEY_TITLE, title)
                .putString(KEY_BODY, body)
                .putInt(KEY_NOTIF_ID, uniqueId.hashCode())
                .build()

            val request = OneTimeWorkRequestBuilder<ReminderNotificationWorker>()
                .setInitialDelay(delayDays, TimeUnit.DAYS)
                .setInputData(data)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "reminder_$uniqueId",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
