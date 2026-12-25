package dev.treequill.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.treequill.app.core.NotificationHelper
import java.time.Instant
import java.util.concurrent.TimeUnit

class ReminderNotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val uniqueId = inputData.getString(KEY_UNIQUE_ID).orEmpty()
        val title = inputData.getString(KEY_TITLE) ?: "Treequill Reminder"
        val body = inputData.getString(KEY_BODY) ?: "Check on your planted trees and log a growth stage photo."
        val notifId = inputData.getInt(KEY_NOTIF_ID, System.currentTimeMillis().toInt())
        val recurrenceDays = inputData.getInt(KEY_RECURRENCE_DAYS, 0)

        NotificationHelper.showReminderNotification(applicationContext, notifId, title, body)

        if (recurrenceDays > 0 && uniqueId.isNotBlank()) {
            scheduleMillis(
                context = applicationContext,
                uniqueId = uniqueId,
                delayMillis = TimeUnit.DAYS.toMillis(recurrenceDays.toLong()),
                title = title,
                body = body,
                recurrenceDays = recurrenceDays
            )
        }
        return Result.success()
    }

    companion object {
        private const val KEY_UNIQUE_ID = "unique_id"
        private const val KEY_TITLE = "title"
        private const val KEY_BODY = "body"
        private const val KEY_NOTIF_ID = "notif_id"
        private const val KEY_RECURRENCE_DAYS = "recurrence_days"

        fun schedule(
            context: Context,
            uniqueId: String,
            delayDays: Long,
            title: String,
            body: String,
            recurrenceDays: Int = 0
        ) {
            if (delayDays <= 0L) return
            scheduleMillis(
                context = context,
                uniqueId = uniqueId,
                delayMillis = TimeUnit.DAYS.toMillis(delayDays),
                title = title,
                body = body,
                recurrenceDays = recurrenceDays
            )
        }

        fun scheduleAtIso(
            context: Context,
            uniqueId: String,
            scheduledForIso: String,
            title: String,
            body: String,
            recurrenceDays: Int = 0,
            nowMillis: Long = System.currentTimeMillis()
        ) {
            val delayMillis = computeDelayMillis(scheduledForIso, recurrenceDays, nowMillis) ?: return
            scheduleMillis(
                context = context,
                uniqueId = uniqueId,
                delayMillis = delayMillis,
                title = title,
                body = body,
                recurrenceDays = recurrenceDays
            )
        }

        fun scheduleMillis(
            context: Context,
            uniqueId: String,
            delayMillis: Long,
            title: String,
            body: String,
            recurrenceDays: Int = 0
        ) {
            if (delayMillis <= 0L || uniqueId.isBlank()) return
            val data = Data.Builder()
                .putString(KEY_UNIQUE_ID, uniqueId)
                .putString(KEY_TITLE, title)
                .putString(KEY_BODY, body)
                .putInt(KEY_NOTIF_ID, uniqueId.hashCode())
                .putInt(KEY_RECURRENCE_DAYS, recurrenceDays.coerceAtLeast(0))
                .build()

            val request = OneTimeWorkRequestBuilder<ReminderNotificationWorker>()
                .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
                .setInputData(data)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                workName(uniqueId),
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancel(context: Context, uniqueId: String) {
            if (uniqueId.isBlank()) return
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(workName(uniqueId))
        }

        /**
         * Computes remaining delay in milliseconds until a reminder should fire.
         * If an overdue recurring reminder was already missed while offline/powered off,
         * advances to the next future cycle cleanly rather than firing stale backlog alerts.
         */
        fun computeDelayMillis(
            scheduledForIso: String,
            recurrenceDays: Int = 0,
            nowMillis: Long = System.currentTimeMillis()
        ): Long? {
            val targetMs = try {
                Instant.parse(scheduledForIso).toEpochMilli()
            } catch (_: Exception) {
                return null
            }
            if (targetMs > nowMillis) {
                return targetMs - nowMillis
            }
            if (recurrenceDays > 0) {
                val periodMs = TimeUnit.DAYS.toMillis(recurrenceDays.toLong())
                if (periodMs > 0L) {
                    val elapsed = nowMillis - targetMs
                    val periodsPassed = (elapsed / periodMs) + 1L
                    val nextTarget = targetMs + periodsPassed * periodMs
                    return (nextTarget - nowMillis).coerceAtLeast(60_000L)
                }
            }
            return null
        }

        private fun workName(uniqueId: String): String = "reminder_$uniqueId"
    }
}
