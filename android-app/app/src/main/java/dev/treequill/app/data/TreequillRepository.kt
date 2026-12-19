package dev.treequill.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dev.treequill.app.core.SafeErrors
import dev.treequill.app.core.SanitizedPhoto
import dev.treequill.app.core.SessionStore
import dev.treequill.app.core.StoredAuthSession
import dev.treequill.app.work.ReminderNotificationWorker
import dev.treequill.app.work.SyncWorker
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.time.Instant
import java.util.UUID

data class WorkspaceUiState(
    val session: StoredAuthSession? = null,
    val isLoading: Boolean = false,
    val isSyncing: Boolean = false,
    val isOffline: Boolean = false,
    val profile: ProfileDto? = null,
    val subscription: SubscriptionDto? = null,
    val species: List<SpeciesDto> = emptyList(),
    val syncedPlantings: List<PlantingRecord> = emptyList(),
    val pendingPlantings: List<PendingPlantingEntity> = emptyList(),
    val pendingCheckInsCount: Int = 0,
    val analytics: UserAnalyticsDto? = null,
    val reminders: List<ReminderDto> = emptyList(),
    val certificates: List<CertificateDto> = emptyList(),
    val signedPhotoUrls: Map<String, String> = emptyMap(),
    val bannerMessage: String? = null,
    val errorMessage: String? = null
) {
    val effectivePlan: PlanTier
        get() = resolveEffectivePlan(subscription)

    val allPlantings: List<PlantingRecord>
        get() {
            val pendingMapped = pendingPlantings.map { pending ->
                PlantingRecord(
                    id = "pending-${pending.clientMutationId}",
                    userId = session?.userId.orEmpty(),
                    speciesId = pending.draft.speciesId,
                    customSpeciesName = pending.draft.speciesDisplayName.ifBlank { pending.draft.customSpeciesName ?: "Tree" },
                    condition = pending.draft.condition,
                    purpose = pending.draft.purpose,
                    treesCount = pending.draft.treesCount,
                    plantingDate = pending.draft.plantingDate,
                    latitude = pending.draft.latitude,
                    longitude = pending.draft.longitude,
                    locationName = pending.draft.locationName,
                    notes = pending.draft.notes,
                    isPublic = pending.draft.isPublic,
                    protectionType = pending.draft.protectionType,
                    replantedFromId = pending.draft.replantedFromId,
                    clientMutationId = pending.clientMutationId,
                    createdAt = pending.createdAt,
                    isPendingSync = true,
                    localPhotoPath = pending.localPhotoPath,
                    syncError = pending.lastError
                )
            }
            return pendingMapped + syncedPlantings
        }
}

sealed class SavePlantingResult {
    data class SyncedOnline(val message: String) : SavePlantingResult()
    data class QueuedOffline(val message: String) : SavePlantingResult()
}

/**
 * Offline-first repository orchestrating SQLite cache, background photo & record sync,
 * atomic cleanup on online failure, and encrypted Supabase auth state.
 */
class TreequillRepository(
    private val context: Context,
    private val sessionStore: SessionStore,
    val api: SupabaseClient,
    private val localDb: TreequillLocalDb
) {
    private val _state = MutableStateFlow(WorkspaceUiState(session = sessionStore.getSession()))
    val state: StateFlow<WorkspaceUiState> = _state.asStateFlow()

    init {
        sessionStore.getSession()?.let { sess ->
            loadCachedSnapshotIntoState(sess)
        }
    }

    fun isNetworkConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun refreshLocalSnapshotOnly() {
        val sess = sessionStore.getSession()
        _state.update { it.copy(session = sess) }
        if (sess != null) {
            loadCachedSnapshotIntoState(sess)
        }
    }

    private fun loadCachedSnapshotIntoState(session: StoredAuthSession) {
        val cached = localDb.loadWorkspaceSnapshot(session.userId)
        val pendingPlantings = localDb.listPendingPlantings(session.userId)
        val pendingCheckIns = localDb.listPendingCheckIns(session.userId)
        _state.update { prev ->
            prev.copy(
                session = session,
                profile = cached?.profile ?: prev.profile,
                subscription = cached?.subscription ?: prev.subscription,
                species = cached?.species ?: prev.species,
                syncedPlantings = cached?.plantings ?: prev.syncedPlantings,
                analytics = cached?.analytics ?: prev.analytics,
                reminders = cached?.reminders ?: prev.reminders,
                certificates = cached?.certificates ?: prev.certificates,
                signedPhotoUrls = cached?.signedUrls ?: prev.signedPhotoUrls,
                pendingPlantings = pendingPlantings,
                pendingCheckInsCount = pendingCheckIns.size
            )
        }
    }

    suspend fun refreshFromCloud(syncFirst: Boolean = true) {
        val session = sessionStore.getSession() ?: return
        loadCachedSnapshotIntoState(session)
        _state.update { it.copy(isLoading = true, isOffline = !isNetworkConnected()) }

        try {
            if (syncFirst && isNetworkConnected()) {
                syncPendingQueueInternal(session.userId)
            }

            val freshSession = api.ensureValidSession()
            val uid = freshSession.userId

            val (profile, subscription, species, plantings, analytics, reminders, certs) = coroutineScope {
                val pDef = async { runCatching { api.fetchProfile(uid) }.getOrNull() }
                val subDef = async { runCatching { api.fetchSubscription(uid) }.getOrNull() }
                val spDef = async { api.fetchSpecies() }
                val plDef = async { api.fetchPlantings(uid) }
                val anDef = async { runCatching { api.fetchUserAnalytics() }.getOrNull() }
                val remDef = async { runCatching { api.fetchReminders(uid) }.getOrDefault(emptyList()) }
                val certDef = async { runCatching { api.fetchCertificates(uid) }.getOrDefault(emptyList()) }
                Septet(
                    pDef.await(),
                    subDef.await(),
                    spDef.await(),
                    plDef.await(),
                    anDef.await(),
                    remDef.await(),
                    certDef.await()
                )
            }

            val photoPaths = plantings.flatMap { it.plantingPhotos.map { p -> p.storagePath } }.distinct().take(120)
            val signedUrls = api.signPhotoUrls(photoPaths)

            val resolvedProfile = profile ?: _state.value.profile ?: ProfileDto(
                id = uid,
                username = freshSession.email.substringBefore("@").lowercase().replace(Regex("[^a-z0-9_-]"), "").take(20).ifEmpty { "planter" },
                displayName = freshSession.email.substringBefore("@").ifBlank { "Planter" }
            )

            val snapshot = CachedWorkspaceSnapshot(
                profile = resolvedProfile,
                subscription = subscription,
                species = species,
                plantings = plantings,
                analytics = analytics,
                reminders = reminders,
                certificates = certs,
                signedUrls = signedUrls
            )
            localDb.saveWorkspaceSnapshot(uid, snapshot)

            _state.update {
                it.copy(
                    session = freshSession,
                    isLoading = false,
                    isOffline = false,
                    profile = resolvedProfile,
                    subscription = subscription,
                    species = species,
                    syncedPlantings = plantings,
                    analytics = analytics,
                    reminders = reminders,
                    certificates = certs,
                    signedPhotoUrls = signedUrls,
                    pendingPlantings = localDb.listPendingPlantings(uid),
                    pendingCheckInsCount = localDb.listPendingCheckIns(uid).size,
                    errorMessage = null
                )
            }
        } catch (ex: Throwable) {
            val netDown = SafeErrors.isNetworkError(ex)
            _state.update {
                it.copy(
                    isLoading = false,
                    isOffline = netDown || !isNetworkConnected(),
                    errorMessage = if (netDown) null else SafeErrors.toSafeMessage(ex)
                )
            }
        }
    }

    suspend fun savePlantingOfflineFirst(
        editingPlantingId: String?,
        draft: PlantingDraftPayload,
        sanitizedPhoto: SanitizedPhoto?
    ): SavePlantingResult {
        val session = sessionStore.getSession()
            ?: throw IllegalStateException("Please sign in first.")
        val uid = session.userId

        if (editingPlantingId != null) {
            api.updatePlanting(editingPlantingId, draft)
            if (sanitizedPhoto != null) {
                uploadPhotoAndMeta(uid, editingPlantingId, null, sanitizedPhoto)
                File(sanitizedPhoto.localPath).delete()
            }
            refreshFromCloud(syncFirst = false)
            return SavePlantingResult.SyncedOnline(
                if (sanitizedPhoto != null) "Planting updated & proof photo verified." else "Planting record updated."
            )
        }

        val mutationId = UUID.randomUUID().toString()
        if (!isNetworkConnected()) {
            enqueueAndScheduleSync(uid, mutationId, draft, sanitizedPhoto, lastError = null)
            return SavePlantingResult.QueuedOffline(
                if (sanitizedPhoto != null) {
                    "Saved offline with proof photo! Will auto-upload when back online."
                } else {
                    "Saved offline cleanly (add a proof photo once online to verify tree count)."
                }
            )
        }

        var newlyCreatedId: String? = null
        var uploadedStoragePath: String? = null
        return try {
            val savedId = if (draft.replantedFromId != null) {
                api.replantPlanting(draft, mutationId)
            } else {
                api.upsertPlantingIdempotent(draft, mutationId).also { newlyCreatedId = it }
            }

            if (sanitizedPhoto != null) {
                uploadedStoragePath = uploadPhotoAndMeta(uid, savedId, null, sanitizedPhoto)
                File(sanitizedPhoto.localPath).delete()
            }

            var reminderMsg = ""
            val remDays = draft.scheduleReminderDays
            if (remDays != null && remDays > 0) {
                val label = draft.speciesDisplayName.ifBlank { draft.customSpeciesName ?: "your tree" }
                val dueIso = Instant.now().plusSeconds(remDays * 86_400L).toString()
                try {
                    api.insertReminder(
                        plantingId = savedId,
                        type = ReminderType.CHECKIN,
                        title = "Log growth stage update for $label",
                        scheduledForIso = dueIso,
                        recurrenceDays = remDays,
                        notes = "Check survival, height, and update current growth stage."
                    )
                    ReminderNotificationWorker.schedule(
                        context = context,
                        uniqueId = "planting_$savedId",
                        delayDays = remDays.toLong(),
                        title = "Treequill growth check-in due",
                        body = "Time to log survival & photo update for $label."
                    )
                } catch (_: Throwable) {
                    reminderMsg = " (Auto-reminder skipped: plan limit reached.)"
                }
            }

            refreshFromCloud(syncFirst = false)
            val proofSuffix = if (sanitizedPhoto != null) {
                " Photo proof verified — trees counted."
            } else {
                " Saved without photo proof (showing 0 planted until a photo is added)."
            }
            SavePlantingResult.SyncedOnline("Planting saved.$proofSuffix$reminderMsg")
        } catch (ex: Throwable) {
            if (SafeErrors.isNetworkError(ex)) {
                enqueueAndScheduleSync(
                    uid = uid,
                    clientMutationId = mutationId,
                    draft = draft,
                    sanitizedPhoto = sanitizedPhoto,
                    remoteId = newlyCreatedId,
                    photoUploaded = uploadedStoragePath != null,
                    lastError = null
                )
                return SavePlantingResult.QueuedOffline(
                    "Connection dropped — saved locally with photo on device and queued for automatic upload."
                )
            }

            // Rollback newly created orphan row if photo upload failed due to non-network policy/validation error
            if (uploadedStoragePath != null) {
                api.deleteStorageObjectBestEffort(uploadedStoragePath)
            }
            newlyCreatedId?.let { created ->
                runCatching { api.hardDeletePlanting(created) }
            }
            sanitizedPhoto?.let { File(it.localPath).delete() }
            throw ex
        }
    }

    private fun enqueueAndScheduleSync(
        uid: String,
        clientMutationId: String,
        draft: PlantingDraftPayload,
        sanitizedPhoto: SanitizedPhoto?,
        remoteId: String? = null,
        photoUploaded: Boolean = false,
        lastError: String? = null
    ) {
        localDb.enqueuePendingPlanting(
            uid,
            PendingPlantingEntity(
                clientMutationId = clientMutationId,
                draft = draft,
                localPhotoPath = sanitizedPhoto?.localPath,
                remotePlantingId = remoteId,
                photoUploaded = photoUploaded,
                lastError = lastError,
                createdAt = Instant.now().toString()
            )
        )
        draft.scheduleReminderDays?.let { remDays ->
            if (remDays > 0) {
                val label = draft.speciesDisplayName.ifBlank { draft.customSpeciesName ?: "your tree" }
                ReminderNotificationWorker.schedule(
                    context = context,
                    uniqueId = "planting_$clientMutationId",
                    delayDays = remDays.toLong(),
                    title = "Treequill growth check-in due",
                    body = "Time to log survival & photo update for $label."
                )
            }
        }
        loadCachedSnapshotIntoState(sessionStore.getSession() ?: return)
        SyncWorker.enqueue(context)
    }

    suspend fun saveCheckInOfflineFirst(
        plantingId: String,
        draft: CheckInDraftPayload,
        sanitizedPhoto: SanitizedPhoto?
    ): String {
        val session = sessionStore.getSession()
            ?: throw IllegalStateException("Please sign in first.")
        val uid = session.userId

        if (!isNetworkConnected() || plantingId.startsWith("pending-")) {
            val localId = UUID.randomUUID().toString()
            localDb.enqueuePendingCheckIn(
                uid,
                PendingCheckInEntity(
                    localId = localId,
                    plantingId = plantingId,
                    draft = draft,
                    localPhotoPath = sanitizedPhoto?.localPath,
                    lastError = null,
                    createdAt = Instant.now().toString()
                )
            )
            loadCachedSnapshotIntoState(session)
            SyncWorker.enqueue(context)
            return "Check-in saved locally and queued for upload."
        }

        var createdId: String? = null
        var uploadedPath: String? = null
        try {
            createdId = api.insertCheckIn(plantingId, draft)
            if (sanitizedPhoto != null) {
                uploadedPath = uploadPhotoAndMeta(uid, plantingId, createdId, sanitizedPhoto)
                File(sanitizedPhoto.localPath).delete()
            }
            if (draft.archiveLostSpot) {
                api.updatePlantingSiteStatusAndPublic(plantingId, siteStatus = SiteStatus.LOST_ARCHIVED)
            }
            refreshFromCloud(syncFirst = false)
            return "Growth check-in recorded."
        } catch (ex: Throwable) {
            if (SafeErrors.isNetworkError(ex)) {
                localDb.enqueuePendingCheckIn(
                    uid,
                    PendingCheckInEntity(
                        localId = UUID.randomUUID().toString(),
                        plantingId = plantingId,
                        draft = draft,
                        localPhotoPath = sanitizedPhoto?.localPath,
                        lastError = null,
                        createdAt = Instant.now().toString()
                    )
                )
                loadCachedSnapshotIntoState(session)
                SyncWorker.enqueue(context)
                return "Offline — check-in & photo saved locally for background sync."
            }
            if (uploadedPath != null) api.deleteStorageObjectBestEffort(uploadedPath)
            createdId?.let { created ->
                runCatching { api.deleteCheckIn(created) }
            }
            sanitizedPhoto?.let { File(it.localPath).delete() }
            throw ex
        }
    }

    suspend fun syncPendingQueue(): Int {
        val uid = sessionStore.getSession()?.userId ?: return 0
        return syncPendingQueueInternal(uid)
    }

    private suspend fun syncPendingQueueInternal(userId: String): Int {
        if (!isNetworkConnected()) return 0
        val pendingPlantings = localDb.listPendingPlantings(userId)
        val pendingCheckIns = localDb.listPendingCheckIns(userId)
        if (pendingPlantings.isEmpty() && pendingCheckIns.isEmpty()) return 0

        _state.update { it.copy(isSyncing = true) }
        var syncedCount = 0
        val remoteIdByPendingKey = mutableMapOf<String, String>()

        try {
            for (item in pendingPlantings) {
                try {
                    val remoteId = item.remotePlantingId ?: if (item.draft.replantedFromId != null) {
                        api.replantPlanting(item.draft, item.clientMutationId)
                    } else {
                        api.upsertPlantingIdempotent(item.draft, item.clientMutationId)
                    }
                    remoteIdByPendingKey["pending-${item.clientMutationId}"] = remoteId

                    if (!item.photoUploaded && !item.localPhotoPath.isNullOrBlank()) {
                        val photoFile = File(item.localPhotoPath)
                        if (photoFile.exists() && photoFile.length() > 0L) {
                            uploadPhotoAndMeta(
                                userId = userId,
                                plantingId = remoteId,
                                checkinId = null,
                                sanitized = SanitizedPhoto(
                                    localPath = photoFile.absolutePath,
                                    sizeBytes = photoFile.length().toInt()
                                )
                            )
                            photoFile.delete()
                        }
                    }

                    val remDays = item.draft.scheduleReminderDays
                    if (remDays != null && remDays > 0) {
                        val label = item.draft.speciesDisplayName.ifBlank { item.draft.customSpeciesName ?: "your tree" }
                        runCatching {
                            api.insertReminder(
                                plantingId = remoteId,
                                type = ReminderType.CHECKIN,
                                title = "Log growth stage update for $label",
                                scheduledForIso = Instant.now().plusSeconds(remDays * 86_400L).toString(),
                                recurrenceDays = remDays,
                                notes = "Check survival, height, and update current growth stage."
                            )
                        }
                    }

                    localDb.removePendingPlanting(item.clientMutationId)
                    syncedCount++
                } catch (ex: Throwable) {
                    if (SafeErrors.isNetworkError(ex)) break
                    localDb.updatePendingPlantingProgress(
                        clientMutationId = item.clientMutationId,
                        remotePlantingId = item.remotePlantingId,
                        photoUploaded = item.photoUploaded,
                        lastError = SafeErrors.toSafeMessage(ex)
                    )
                }
            }

            for (ci in pendingCheckIns) {
                val targetPlantingId = remoteIdByPendingKey[ci.plantingId] ?: ci.plantingId
                if (targetPlantingId.startsWith("pending-")) continue
                try {
                    val createdId = api.insertCheckIn(targetPlantingId, ci.draft)
                    if (!ci.localPhotoPath.isNullOrBlank()) {
                        val photoFile = File(ci.localPhotoPath)
                        if (photoFile.exists() && photoFile.length() > 0L) {
                            uploadPhotoAndMeta(
                                userId = userId,
                                plantingId = targetPlantingId,
                                checkinId = createdId,
                                sanitized = SanitizedPhoto(
                                    localPath = photoFile.absolutePath,
                                    sizeBytes = photoFile.length().toInt()
                                )
                            )
                            photoFile.delete()
                        }
                    }
                    if (ci.draft.archiveLostSpot) {
                        api.updatePlantingSiteStatusAndPublic(targetPlantingId, siteStatus = SiteStatus.LOST_ARCHIVED)
                    }
                    localDb.removePendingCheckIn(ci.localId)
                    syncedCount++
                } catch (ex: Throwable) {
                    if (SafeErrors.isNetworkError(ex)) break
                    localDb.updatePendingCheckInError(ci.localId, SafeErrors.toSafeMessage(ex))
                }
            }
        } finally {
            sessionStore.getSession()?.let { loadCachedSnapshotIntoState(it) }
            _state.update { it.copy(isSyncing = false) }
        }
        return syncedCount
    }

    private suspend fun uploadPhotoAndMeta(
        userId: String,
        plantingId: String,
        checkinId: String?,
        sanitized: SanitizedPhoto
    ): String {
        val localFile = File(sanitized.localPath)
        val path = "$userId/$plantingId/${UUID.randomUUID()}.${sanitized.ext}"
        api.uploadPlantingPhoto(path, localFile, sanitized.mimeType)
        try {
            api.insertPlantingPhotoMeta(
                plantingId = plantingId,
                checkinId = checkinId,
                storagePath = path,
                mimeType = sanitized.mimeType,
                sizeBytes = localFile.length().toInt().coerceAtLeast(1)
            )
        } catch (ex: Throwable) {
            api.deleteStorageObjectBestEffort(path)
            throw ex
        }
        return path
    }

    fun removePendingPlanting(clientMutationId: String) {
        val uid = sessionStore.getSession()?.userId ?: return
        val existing = localDb.listPendingPlantings(uid).firstOrNull { it.clientMutationId == clientMutationId }
        existing?.localPhotoPath?.let { File(it).delete() }
        localDb.removePendingPlanting(clientMutationId)
        loadCachedSnapshotIntoState(sessionStore.getSession() ?: return)
    }

    fun clearBannerAndError() {
        _state.update { it.copy(bannerMessage = null, errorMessage = null) }
    }

    fun setBannerMessage(msg: String?) {
        _state.update { it.copy(bannerMessage = msg) }
    }

    suspend fun signOutAndWipeCache() {
        val uid = sessionStore.getSession()?.userId
        api.signOut()
        if (uid != null) {
            localDb.clearUserCache(uid)
        }
        File(context.filesDir, "proof_photos").deleteRecursively()
        _state.value = WorkspaceUiState(session = null)
    }

    private data class Septet<A, B, C, D, E, F, G>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E,
        val sixth: F,
        val seventh: G
    )
}
