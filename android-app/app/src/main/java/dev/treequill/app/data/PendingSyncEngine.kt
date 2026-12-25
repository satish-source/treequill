package dev.treequill.app.data

import dev.treequill.app.core.SafeErrors
import dev.treequill.app.core.SanitizedPhoto
import java.io.File
import java.time.Instant

data class SyncBatchResult(
    val syncedCount: Int = 0,
    val hadTransientNetworkFailure: Boolean = false,
    val permanentFailureCount: Int = 0,
    val cancelledOfflineWorkIds: List<String> = emptyList(),
    val scheduledReminders: List<ScheduledLocalReminder> = emptyList()
)

data class ScheduledLocalReminder(
    val uniqueId: String,
    val delayDays: Long,
    val title: String,
    val body: String,
    val recurrenceDays: Int
)

interface PendingQueueStore {
    fun listPendingPlantings(userId: String): List<PendingPlantingEntity>
    fun updatePendingPlantingProgress(
        clientMutationId: String,
        remotePlantingId: String?,
        photoUploaded: Boolean,
        reminderSynced: Boolean,
        lastError: String?
    )
    fun removePendingPlanting(clientMutationId: String)

    fun listPendingCheckIns(userId: String): List<PendingCheckInEntity>
    fun updatePendingCheckInProgress(
        localId: String,
        remoteCheckInId: String?,
        photoUploaded: Boolean,
        archiveDone: Boolean,
        lastError: String?
    )
    fun removePendingCheckIn(localId: String)
}

interface RemoteSyncGateway {
    suspend fun replantPlanting(draft: PlantingDraftPayload, clientMutationId: String): String
    suspend fun upsertPlantingIdempotent(draft: PlantingDraftPayload, clientMutationId: String): String
    suspend fun insertCheckIn(plantingId: String, draft: CheckInDraftPayload): String
    suspend fun uploadPhotoAndMeta(
        userId: String,
        plantingId: String,
        checkinId: String?,
        sanitized: SanitizedPhoto
    ): String
    suspend fun insertReminder(
        plantingId: String,
        type: ReminderType,
        title: String,
        scheduledForIso: String,
        recurrenceDays: Int,
        notes: String
    ): String
    suspend fun archiveLostSpot(plantingId: String)
}

/**
 * Pure Kotlin crash-safe sync processor that persists per-step progress (`remotePlantingId`,
 * `remoteCheckInId`, `photoUploaded`, `reminderSynced`, `archiveDone`) so partial failures never
 * create duplicate plantings, check-ins, or reminders on retry.
 */
class PendingSyncEngine(
    private val queueStore: PendingQueueStore,
    private val remote: RemoteSyncGateway,
    private val fileExists: (String) -> Long? = { path ->
        val f = File(path)
        if (f.exists() && f.length() > 0L) f.length() else null
    },
    private val deleteLocalFile: (String) -> Unit = { path ->
        runCatching { File(path).delete() }
    },
    private val nowProvider: () -> Instant = { Instant.now() }
) {
    suspend fun runSync(userId: String): SyncBatchResult {
        val pendingPlantings = queueStore.listPendingPlantings(userId)
        val pendingCheckIns = queueStore.listPendingCheckIns(userId)
        if (pendingPlantings.isEmpty() && pendingCheckIns.isEmpty()) {
            return SyncBatchResult()
        }

        var syncedCount = 0
        var permanentFailureCount = 0
        var hadTransientNetworkFailure = false
        val remoteIdByPendingKey = mutableMapOf<String, String>()
        val cancelledWorkIds = mutableListOf<String>()
        val scheduledReminders = mutableListOf<ScheduledLocalReminder>()

        for (item in pendingPlantings) {
            var remoteId = item.remotePlantingId
            var photoUploaded = item.photoUploaded
            var reminderSynced = item.reminderSynced
            try {
                if (remoteId == null) {
                    remoteId = if (item.draft.replantedFromId != null) {
                        remote.replantPlanting(item.draft, item.clientMutationId)
                    } else {
                        remote.upsertPlantingIdempotent(item.draft, item.clientMutationId)
                    }
                    queueStore.updatePendingPlantingProgress(
                        clientMutationId = item.clientMutationId,
                        remotePlantingId = remoteId,
                        photoUploaded = photoUploaded,
                        reminderSynced = reminderSynced,
                        lastError = null
                    )
                }
                remoteIdByPendingKey["pending-${item.clientMutationId}"] = remoteId

                if (!photoUploaded && !item.localPhotoPath.isNullOrBlank()) {
                    val fileSize = fileExists(item.localPhotoPath)
                    if (fileSize != null && fileSize > 0L) {
                        val sanitized = sanitizeDescriptorFromPath(item.localPhotoPath, fileSize.toInt())
                        remote.uploadPhotoAndMeta(
                            userId = userId,
                            plantingId = remoteId,
                            checkinId = null,
                            sanitized = sanitized
                        )
                        deleteLocalFile(item.localPhotoPath)
                    }
                    photoUploaded = true
                    queueStore.updatePendingPlantingProgress(
                        clientMutationId = item.clientMutationId,
                        remotePlantingId = remoteId,
                        photoUploaded = true,
                        reminderSynced = reminderSynced,
                        lastError = null
                    )
                }

                val remDays = item.draft.scheduleReminderDays
                if (!reminderSynced && remDays != null && remDays > 0) {
                    val label = item.draft.speciesDisplayName.ifBlank { item.draft.customSpeciesName ?: "your tree" }
                    val title = "Log growth stage update for $label"
                    val dueIso = nowProvider().plusSeconds(remDays * 86_400L).toString()
                    try {
                        val remId = remote.insertReminder(
                            plantingId = remoteId,
                            type = ReminderType.CHECKIN,
                            title = title,
                            scheduledForIso = dueIso,
                            recurrenceDays = remDays,
                            notes = "Check survival, height, and update current growth stage."
                        )
                        cancelledWorkIds.add("planting_${item.clientMutationId}")
                        scheduledReminders.add(
                            ScheduledLocalReminder(
                                uniqueId = "rem_$remId",
                                delayDays = remDays.toLong(),
                                title = "Treequill growth check-in due",
                                body = "Time to log survival & photo update for $label.",
                                recurrenceDays = remDays
                            )
                        )
                    } catch (ex: Throwable) {
                        if (SafeErrors.isNetworkError(ex)) throw ex
                        // Plan limit (3 free reminders) should not block syncing the planting itself.
                    }
                    reminderSynced = true
                    queueStore.updatePendingPlantingProgress(
                        clientMutationId = item.clientMutationId,
                        remotePlantingId = remoteId,
                        photoUploaded = photoUploaded,
                        reminderSynced = true,
                        lastError = null
                    )
                }

                queueStore.removePendingPlanting(item.clientMutationId)
                syncedCount++
            } catch (ex: Throwable) {
                if (SafeErrors.isNetworkError(ex)) {
                    hadTransientNetworkFailure = true
                    break
                }
                permanentFailureCount++
                queueStore.updatePendingPlantingProgress(
                    clientMutationId = item.clientMutationId,
                    remotePlantingId = remoteId,
                    photoUploaded = photoUploaded,
                    reminderSynced = reminderSynced,
                    lastError = SafeErrors.toSafeMessage(ex)
                )
            }
        }

        if (!hadTransientNetworkFailure) {
            for (ci in pendingCheckIns) {
                val targetPlantingId = remoteIdByPendingKey[ci.plantingId] ?: ci.plantingId
                if (targetPlantingId.startsWith("pending-")) continue

                var remoteCheckInId = ci.remoteCheckInId
                var photoUploaded = ci.photoUploaded
                var archiveDone = ci.archiveDone
                try {
                    if (remoteCheckInId == null) {
                        remoteCheckInId = remote.insertCheckIn(targetPlantingId, ci.draft)
                        queueStore.updatePendingCheckInProgress(
                            localId = ci.localId,
                            remoteCheckInId = remoteCheckInId,
                            photoUploaded = photoUploaded,
                            archiveDone = archiveDone,
                            lastError = null
                        )
                    }

                    if (!photoUploaded && !ci.localPhotoPath.isNullOrBlank()) {
                        val fileSize = fileExists(ci.localPhotoPath)
                        if (fileSize != null && fileSize > 0L) {
                            val sanitized = sanitizeDescriptorFromPath(ci.localPhotoPath, fileSize.toInt())
                            remote.uploadPhotoAndMeta(
                                userId = userId,
                                plantingId = targetPlantingId,
                                checkinId = remoteCheckInId,
                                sanitized = sanitized
                            )
                            deleteLocalFile(ci.localPhotoPath)
                        }
                        photoUploaded = true
                        queueStore.updatePendingCheckInProgress(
                            localId = ci.localId,
                            remoteCheckInId = remoteCheckInId,
                            photoUploaded = true,
                            archiveDone = archiveDone,
                            lastError = null
                        )
                    }

                    if (ci.draft.archiveLostSpot && !archiveDone) {
                        remote.archiveLostSpot(targetPlantingId)
                        archiveDone = true
                        queueStore.updatePendingCheckInProgress(
                            localId = ci.localId,
                            remoteCheckInId = remoteCheckInId,
                            photoUploaded = photoUploaded,
                            archiveDone = true,
                            lastError = null
                        )
                    }

                    queueStore.removePendingCheckIn(ci.localId)
                    syncedCount++
                } catch (ex: Throwable) {
                    if (SafeErrors.isNetworkError(ex)) {
                        hadTransientNetworkFailure = true
                        break
                    }
                    permanentFailureCount++
                    queueStore.updatePendingCheckInProgress(
                        localId = ci.localId,
                        remoteCheckInId = remoteCheckInId,
                        photoUploaded = photoUploaded,
                        archiveDone = archiveDone,
                        lastError = SafeErrors.toSafeMessage(ex)
                    )
                }
            }
        }

        return SyncBatchResult(
            syncedCount = syncedCount,
            hadTransientNetworkFailure = hadTransientNetworkFailure,
            permanentFailureCount = permanentFailureCount,
            cancelledOfflineWorkIds = cancelledWorkIds,
            scheduledReminders = scheduledReminders
        )
    }

    companion object {
        fun sanitizeDescriptorFromPath(localPath: String, sizeBytes: Int): SanitizedPhoto {
            val lower = localPath.lowercase()
            return when {
                lower.endsWith(".png") -> SanitizedPhoto(localPath, mimeType = "image/png", ext = "png", sizeBytes = sizeBytes)
                lower.endsWith(".webp") -> SanitizedPhoto(localPath, mimeType = "image/webp", ext = "webp", sizeBytes = sizeBytes)
                else -> SanitizedPhoto(localPath, mimeType = "image/jpeg", ext = "jpg", sizeBytes = sizeBytes)
            }
        }
    }
}
