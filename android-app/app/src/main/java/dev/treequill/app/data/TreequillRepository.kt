package dev.treequill.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dev.treequill.app.core.BackendApiException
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
 * atomic cleanup on online failure, local reminder reconciliation, and encrypted Supabase auth state.
 */
class TreequillRepository(
    private val context: Context,
    private val sessionStore: SessionStore,
    val api: SupabaseClient,
    private val localDb: TreequillLocalDb
) {
    private val _state = MutableStateFlow(WorkspaceUiState(session = sessionStore.getSession()))
    val state: StateFlow<WorkspaceUiState> = _state.asStateFlow()

    private val syncMutex = Mutex()

    private val remoteSyncGateway = object : RemoteSyncGateway {
        override suspend fun replantPlanting(draft: PlantingDraftPayload, clientMutationId: String): String =
            api.replantPlanting(draft, clientMutationId)

        override suspend fun upsertPlantingIdempotent(draft: PlantingDraftPayload, clientMutationId: String): String =
            api.upsertPlantingIdempotent(draft, clientMutationId)

        override suspend fun insertCheckIn(plantingId: String, draft: CheckInDraftPayload): String =
            api.insertCheckIn(plantingId, draft)

        override suspend fun uploadPhotoAndMeta(
            userId: String,
            plantingId: String,
            checkinId: String?,
            sanitized: SanitizedPhoto
        ): String = this@TreequillRepository.uploadPhotoAndMeta(userId, plantingId, checkinId, sanitized)

        override suspend fun insertReminder(
            plantingId: String,
            type: ReminderType,
            title: String,
            scheduledForIso: String,
            recurrenceDays: Int,
            notes: String
        ): String = api.insertReminder(plantingId, type, title, scheduledForIso, recurrenceDays, notes)

        override suspend fun archiveLostSpot(plantingId: String) {
            api.updatePlantingSiteStatusAndPublic(plantingId, siteStatus = SiteStatus.LOST_ARCHIVED)
        }
    }

    private val pendingSyncEngine = PendingSyncEngine(
        queueStore = localDb,
        remote = remoteSyncGateway
    )

    init {
        sessionStore.getSession()?.let { sess ->
            loadCachedSnapshotIntoState(sess)
        }
    }

    fun isNetworkConnected(allowUnvalidatedInternet: Boolean = false): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return allowUnvalidatedInternet || caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun pendingTotalCount(): Int {
        val uid = sessionStore.getSession()?.userId ?: return 0
        return localDb.listPendingPlantings(uid).size + localDb.listPendingCheckIns(uid).size
    }

    fun loadPlantingFormDraft(): SavedPlantingFormDraft? {
        val uid = sessionStore.getSession()?.userId ?: return null
        return localDb.loadRecordDraft(uid)
    }

    fun savePlantingFormDraft(draft: SavedPlantingFormDraft) {
        val uid = sessionStore.getSession()?.userId ?: return
        localDb.saveRecordDraft(uid, draft)
    }

    fun clearPlantingFormDraft(deletePhoto: Boolean = false) {
        val uid = sessionStore.getSession()?.userId ?: return
        if (deletePhoto) {
            localDb.loadRecordDraft(uid)?.localPhotoPath?.let { path ->
                runCatching { File(path).delete() }
            }
        }
        localDb.clearRecordDraft(uid)
    }

    fun listPendingCheckInsForPlanting(plantingId: String): List<PendingCheckInEntity> {
        val uid = sessionStore.getSession()?.userId ?: return emptyList()
        return localDb.listPendingCheckIns(uid).filter { it.plantingId == plantingId }
    }

    fun loadCachedCheckIns(plantingId: String): List<GrowthCheckInDto> {
        val uid = sessionStore.getSession()?.userId ?: return emptyList()
        return localDb.loadCheckInsCache(uid, plantingId)
    }

    suspend fun fetchCheckInsWithCache(plantingId: String): List<GrowthCheckInDto> {
        val uid = sessionStore.getSession()?.userId ?: return emptyList()
        if (plantingId.startsWith("pending-") || !isNetworkConnected()) {
            return localDb.loadCheckInsCache(uid, plantingId)
        }
        val remote = api.fetchCheckIns(plantingId)
        localDb.saveCheckInsCache(uid, plantingId, remote)
        return remote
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
            if (syncFirst && isNetworkConnected(allowUnvalidatedInternet = true)) {
                syncPendingQueueInternal(session.userId, allowUnvalidatedInternet = true)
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

            reconcileCloudReminderSchedules(reminders)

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
            val currentSession = sessionStore.getSession()
            val expiredAuth = currentSession == null || (ex is BackendApiException && ex.statusCode == 401)
            _state.update {
                it.copy(
                    session = currentSession,
                    isLoading = false,
                    isOffline = netDown || !isNetworkConnected(),
                    errorMessage = when {
                        expiredAuth -> "Your sign-in session expired. Please sign in again."
                        netDown -> null
                        else -> SafeErrors.toSafeMessage(ex)
                    }
                )
            }
        }
    }

    private fun reconcileCloudReminderSchedules(reminders: List<ReminderDto>) {
        reminders.forEach { rem ->
            val uniqueId = "rem_${rem.id}"
            if (rem.status == "pending") {
                ReminderNotificationWorker.scheduleAtIso(
                    context = context,
                    uniqueId = uniqueId,
                    scheduledForIso = rem.scheduledFor,
                    title = "Treequill: ${rem.title}",
                    body = rem.notes?.takeIf { it.isNotBlank() }
                        ?: "Scheduled ${rem.type.label.lowercase()} care check-in is due.",
                    recurrenceDays = rem.recurrenceDays ?: 0
                )
            } else {
                ReminderNotificationWorker.cancel(context, uniqueId)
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
        var reminderSynced = false
        return try {
            val savedId = if (draft.replantedFromId != null) {
                api.replantPlanting(draft, mutationId).also { newlyCreatedId = it }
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
                    val remId = api.insertReminder(
                        plantingId = savedId,
                        type = ReminderType.CHECKIN,
                        title = "Log growth stage update for $label",
                        scheduledForIso = dueIso,
                        recurrenceDays = remDays,
                        notes = "Check survival, height, and update current growth stage."
                    )
                    reminderSynced = true
                    ReminderNotificationWorker.schedule(
                        context = context,
                        uniqueId = "rem_$remId",
                        delayDays = remDays.toLong(),
                        title = "Treequill growth check-in due",
                        body = "Time to log survival & photo update for $label.",
                        recurrenceDays = remDays
                    )
                } catch (remEx: Throwable) {
                    if (SafeErrors.isNetworkError(remEx)) throw remEx
                    reminderSynced = true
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
                    reminderSynced = reminderSynced,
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
        reminderSynced: Boolean = false,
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
                reminderSynced = reminderSynced,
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
                    body = "Time to log survival & photo update for $label.",
                    recurrenceDays = remDays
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
                    remoteCheckInId = null,
                    photoUploaded = false,
                    archiveDone = false,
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
        var archiveDone = false
        try {
            createdId = api.insertCheckIn(plantingId, draft)
            if (sanitizedPhoto != null) {
                uploadedPath = uploadPhotoAndMeta(uid, plantingId, createdId, sanitizedPhoto)
                File(sanitizedPhoto.localPath).delete()
            }
            if (draft.archiveLostSpot) {
                api.updatePlantingSiteStatusAndPublic(plantingId, siteStatus = SiteStatus.LOST_ARCHIVED)
                archiveDone = true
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
                        remoteCheckInId = createdId,
                        photoUploaded = uploadedPath != null,
                        archiveDone = archiveDone,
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

    suspend fun syncPendingQueue(allowUnvalidatedInternet: Boolean = false): Int =
        syncPendingQueueDetailed(allowUnvalidatedInternet).syncedCount

    suspend fun syncPendingQueueDetailed(allowUnvalidatedInternet: Boolean = false): SyncBatchResult {
        val uid = sessionStore.getSession()?.userId ?: return SyncBatchResult()
        return syncPendingQueueInternal(uid, allowUnvalidatedInternet)
    }

    private suspend fun syncPendingQueueInternal(
        userId: String,
        allowUnvalidatedInternet: Boolean = false
    ): SyncBatchResult = syncMutex.withLock {
        val pendingPlantings = localDb.listPendingPlantings(userId)
        val pendingCheckIns = localDb.listPendingCheckIns(userId)
        if (pendingPlantings.isEmpty() && pendingCheckIns.isEmpty()) {
            return@withLock SyncBatchResult()
        }
        if (!isNetworkConnected(allowUnvalidatedInternet)) {
            return@withLock SyncBatchResult(hadTransientNetworkFailure = true)
        }

        _state.update { it.copy(isSyncing = true) }
        return@withLock try {
            val result = pendingSyncEngine.runSync(userId)
            result.cancelledOfflineWorkIds.forEach { ReminderNotificationWorker.cancel(context, it) }
            result.scheduledReminders.forEach { rem ->
                ReminderNotificationWorker.schedule(
                    context = context,
                    uniqueId = rem.uniqueId,
                    delayDays = rem.delayDays,
                    title = rem.title,
                    body = rem.body,
                    recurrenceDays = rem.recurrenceDays
                )
            }
            result
        } finally {
            val refreshedSession = sessionStore.getSession()
            if (refreshedSession != null) {
                loadCachedSnapshotIntoState(refreshedSession)
            } else {
                _state.update { it.copy(session = null) }
            }
            _state.update { it.copy(isSyncing = false) }
        }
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
        ReminderNotificationWorker.cancel(context, "planting_$clientMutationId")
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
