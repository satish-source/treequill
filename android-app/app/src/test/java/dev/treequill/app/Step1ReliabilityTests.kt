package dev.treequill.app

import androidx.work.ListenableWorker
import dev.treequill.app.core.BackendApiException
import dev.treequill.app.core.GpsCoordinate
import dev.treequill.app.core.LocationHelper
import dev.treequill.app.core.SanitizedPhoto
import dev.treequill.app.data.CheckInDraftPayload
import dev.treequill.app.data.CheckInStatus
import dev.treequill.app.data.PendingCheckInEntity
import dev.treequill.app.data.PendingPlantingEntity
import dev.treequill.app.data.PendingQueueStore
import dev.treequill.app.data.PendingSyncEngine
import dev.treequill.app.data.PlantCondition
import dev.treequill.app.data.PlantingDraftPayload
import dev.treequill.app.data.ReminderType
import dev.treequill.app.data.RemoteSyncGateway
import dev.treequill.app.data.SyncBatchResult
import dev.treequill.app.work.ReminderNotificationWorker
import dev.treequill.app.work.SyncWorker
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.time.Instant

class Step1ReliabilityTests {

    private class FakeQueueStore : PendingQueueStore {
        val plantings = linkedMapOf<String, PendingPlantingEntity>()
        val checkIns = linkedMapOf<String, PendingCheckInEntity>()

        override fun listPendingPlantings(userId: String): List<PendingPlantingEntity> =
            plantings.values.toList()

        override fun updatePendingPlantingProgress(
            clientMutationId: String,
            remotePlantingId: String?,
            photoUploaded: Boolean,
            reminderSynced: Boolean,
            lastError: String?
        ) {
            val prev = plantings[clientMutationId] ?: return
            plantings[clientMutationId] = prev.copy(
                remotePlantingId = remotePlantingId,
                photoUploaded = photoUploaded,
                reminderSynced = reminderSynced,
                lastError = lastError
            )
        }

        override fun removePendingPlanting(clientMutationId: String) {
            plantings.remove(clientMutationId)
        }

        override fun listPendingCheckIns(userId: String): List<PendingCheckInEntity> =
            checkIns.values.toList()

        override fun updatePendingCheckInProgress(
            localId: String,
            remoteCheckInId: String?,
            photoUploaded: Boolean,
            archiveDone: Boolean,
            lastError: String?
        ) {
            val prev = checkIns[localId] ?: return
            checkIns[localId] = prev.copy(
                remoteCheckInId = remoteCheckInId,
                photoUploaded = photoUploaded,
                archiveDone = archiveDone,
                lastError = lastError
            )
        }

        override fun removePendingCheckIn(localId: String) {
            checkIns.remove(localId)
        }
    }

    @Test
    fun checkInSyncCheckpointsRemoteIdToPreventDuplicatesAcrossRetries() = runTest {
        val store = FakeQueueStore()
        store.checkIns["ci-1"] = PendingCheckInEntity(
            localId = "ci-1",
            plantingId = "plant-99",
            draft = CheckInDraftPayload(
                checkedAt = "2026-12-25",
                status = CheckInStatus.DEAD,
                growthStage = PlantCondition.SAPLING,
                survivedCount = 0,
                archiveLostSpot = true
            ),
            localPhotoPath = "/tmp/fake_checkin.jpg",
            createdAt = "2026-12-25T10:00:00Z",
            lastError = null
        )

        var checkInInserts = 0
        var photoUploads = 0
        var archiveCalls = 0
        var failPhotoOnce = true

        val engine = PendingSyncEngine(
            queueStore = store,
            remote = object : RemoteSyncGateway {
                override suspend fun replantPlanting(draft: PlantingDraftPayload, clientMutationId: String) = "unused"
                override suspend fun upsertPlantingIdempotent(draft: PlantingDraftPayload, clientMutationId: String) = "unused"
                override suspend fun insertCheckIn(plantingId: String, draft: CheckInDraftPayload): String {
                    checkInInserts++
                    return "remote-ci-$checkInInserts"
                }

                override suspend fun uploadPhotoAndMeta(
                    userId: String,
                    plantingId: String,
                    checkinId: String?,
                    sanitized: SanitizedPhoto
                ): String {
                    photoUploads++
                    if (failPhotoOnce) {
                        failPhotoOnce = false
                        throw SocketTimeoutException("Simulated mid-upload drop")
                    }
                    return "$userId/$plantingId/proof.jpg"
                }

                override suspend fun insertReminder(
                    plantingId: String,
                    type: ReminderType,
                    title: String,
                    scheduledForIso: String,
                    recurrenceDays: Int,
                    notes: String
                ) = "rem-1"

                override suspend fun archiveLostSpot(plantingId: String) {
                    archiveCalls++
                }
            },
            fileExists = { 1024L },
            deleteLocalFile = {}
        )

        // First attempt: check-in row inserts, then photo upload times out -> must signal retry & keep remoteCheckInId
        val firstPass = engine.runSync("user-1")
        assertTrue(firstPass.hadTransientNetworkFailure)
        assertEquals(0, firstPass.syncedCount)
        assertEquals(1, checkInInserts)
        assertEquals("remote-ci-1", store.checkIns["ci-1"]?.remoteCheckInId)
        assertFalse(store.checkIns["ci-1"]?.photoUploaded ?: true)
        assertEquals(
            ListenableWorker.Result.retry(),
            SyncWorker.decideWorkOutcome(firstPass, hasRemainingPending = true, isOnline = true)
        )

        // Second attempt: reuses remote-ci-1 (NO duplicate insert), uploads photo, archives spot, removes queue item
        val secondPass = engine.runSync("user-1")
        assertFalse(secondPass.hadTransientNetworkFailure)
        assertEquals(1, secondPass.syncedCount)
        assertEquals(1, checkInInserts)
        assertEquals(2, photoUploads)
        assertEquals(1, archiveCalls)
        assertTrue(store.checkIns.isEmpty())
        assertEquals(
            ListenableWorker.Result.success(),
            SyncWorker.decideWorkOutcome(secondPass, hasRemainingPending = false, isOnline = true)
        )
    }

    @Test
    fun replantAndLinkedPendingCheckInSyncInSingleBatchWithoutDuplicateReminders() = runTest {
        val store = FakeQueueStore()
        store.plantings["mut-1"] = PendingPlantingEntity(
            clientMutationId = "mut-1",
            draft = PlantingDraftPayload(
                customSpeciesName = "Neem",
                speciesDisplayName = "Neem",
                treesCount = 1,
                plantingDate = "2026-12-25",
                latitude = 12.97,
                longitude = 77.59,
                replantedFromId = "old-spot-1",
                scheduleReminderDays = 30
            ),
            localPhotoPath = "/tmp/neem.jpg",
            remotePlantingId = null,
            photoUploaded = false,
            reminderSynced = false,
            lastError = null,
            createdAt = "2026-12-25T10:00:00Z"
        )
        store.checkIns["ci-linked"] = PendingCheckInEntity(
            localId = "ci-linked",
            plantingId = "pending-mut-1",
            draft = CheckInDraftPayload(
                checkedAt = "2026-12-25",
                status = CheckInStatus.HEALTHY,
                growthStage = PlantCondition.SAPLING,
                survivedCount = 1
            ),
            localPhotoPath = null,
            createdAt = "2026-12-25T10:05:00Z",
            lastError = null
        )

        var replantCalls = 0
        var photoCalls = 0
        var reminderCalls = 0
        var capturedCheckInPlantingId: String? = null
        var failReminderOnce = true

        val engine = PendingSyncEngine(
            queueStore = store,
            remote = object : RemoteSyncGateway {
                override suspend fun replantPlanting(draft: PlantingDraftPayload, clientMutationId: String): String {
                    replantCalls++
                    return "new-spot-77"
                }

                override suspend fun upsertPlantingIdempotent(draft: PlantingDraftPayload, clientMutationId: String) = "unused"
                override suspend fun insertCheckIn(plantingId: String, draft: CheckInDraftPayload): String {
                    capturedCheckInPlantingId = plantingId
                    return "ci-remote-77"
                }

                override suspend fun uploadPhotoAndMeta(
                    userId: String,
                    plantingId: String,
                    checkinId: String?,
                    sanitized: SanitizedPhoto
                ): String {
                    photoCalls++
                    return "$userId/$plantingId/neem.jpg"
                }

                override suspend fun insertReminder(
                    plantingId: String,
                    type: ReminderType,
                    title: String,
                    scheduledForIso: String,
                    recurrenceDays: Int,
                    notes: String
                ): String {
                    reminderCalls++
                    if (failReminderOnce) {
                        failReminderOnce = false
                        throw SocketTimeoutException("Reminder network timeout")
                    }
                    return "rem-99"
                }

                override suspend fun archiveLostSpot(plantingId: String) = Unit
            },
            fileExists = { 2048L },
            deleteLocalFile = {},
            nowProvider = { Instant.parse("2026-12-25T10:00:00Z") }
        )

        // Attempt 1: replant & photo succeed, reminder times out -> checkpoints remotePlantingId + photoUploaded
        val first = engine.runSync("user-1")
        assertTrue(first.hadTransientNetworkFailure)
        assertEquals(1, replantCalls)
        assertEquals(1, photoCalls)
        assertEquals("new-spot-77", store.plantings["mut-1"]?.remotePlantingId)
        assertTrue(store.plantings["mut-1"]?.photoUploaded ?: false)
        assertFalse(store.plantings["mut-1"]?.reminderSynced ?: true)
        assertNull(capturedCheckInPlantingId) // Check-in waited cleanly while transient error halted batch

        // Attempt 2: skips replant & photo, finishes reminder, resolves pending-mut-1 -> new-spot-77 for check-in!
        val second = engine.runSync("user-1")
        assertFalse(second.hadTransientNetworkFailure)
        assertEquals(2, second.syncedCount)
        assertEquals(1, replantCalls)
        assertEquals(1, photoCalls)
        assertEquals(2, reminderCalls)
        assertEquals("new-spot-77", capturedCheckInPlantingId)
        assertEquals(listOf("planting_mut-1"), second.cancelledOfflineWorkIds)
        assertEquals("rem_rem-99", second.scheduledReminders.firstOrNull()?.uniqueId)
        assertTrue(store.plantings.isEmpty())
        assertTrue(store.checkIns.isEmpty())
    }

    @Test
    fun permanentValidationErrorDoesNotTriggerWorkManagerRetryOrBlockOtherItems() = runTest {
        val store = FakeQueueStore()
        store.plantings["bad-1"] = PendingPlantingEntity(
            clientMutationId = "bad-1",
            draft = PlantingDraftPayload(
                customSpeciesName = "Teak",
                speciesDisplayName = "Teak",
                treesCount = 30,
                plantingDate = "2026-12-25",
                latitude = 12.97,
                longitude = 77.59
            ),
            localPhotoPath = null,
            remotePlantingId = null,
            photoUploaded = false,
            lastError = null,
            createdAt = "2026-12-25T10:00:00Z"
        )
        store.plantings["ok-2"] = store.plantings["bad-1"]!!.copy(
            clientMutationId = "ok-2",
            draft = PlantingDraftPayload(
                customSpeciesName = "Banyan",
                speciesDisplayName = "Banyan",
                treesCount = 1,
                plantingDate = "2026-12-25",
                latitude = 12.97,
                longitude = 77.59
            ),
            createdAt = "2026-12-25T10:01:00Z"
        )

        val engine = PendingSyncEngine(
            queueStore = store,
            remote = object : RemoteSyncGateway {
                override suspend fun replantPlanting(draft: PlantingDraftPayload, clientMutationId: String) = "unused"
                override suspend fun upsertPlantingIdempotent(draft: PlantingDraftPayload, clientMutationId: String): String {
                    if (clientMutationId == "bad-1") {
                        throw BackendApiException("PLAN_LIMIT_EXCEEDED: Free plan limit 25 reached")
                    }
                    return "ok-remote-2"
                }
                override suspend fun insertCheckIn(plantingId: String, draft: CheckInDraftPayload) = "unused"
                override suspend fun uploadPhotoAndMeta(userId: String, plantingId: String, checkinId: String?, sanitized: SanitizedPhoto) = ""
                override suspend fun insertReminder(plantingId: String, type: ReminderType, title: String, scheduledForIso: String, recurrenceDays: Int, notes: String) = ""
                override suspend fun archiveLostSpot(plantingId: String) = Unit
            }
        )

        val result = engine.runSync("user-1")
        assertFalse(result.hadTransientNetworkFailure)
        assertEquals(1, result.permanentFailureCount)
        assertEquals(1, result.syncedCount)
        assertNotNull(store.plantings["bad-1"]?.lastError)
        assertNull(store.plantings["ok-2"])
        assertEquals(
            ListenableWorker.Result.success(),
            SyncWorker.decideWorkOutcome(result, hasRemainingPending = true, isOnline = true)
        )
        assertEquals(
            ListenableWorker.Result.retry(),
            SyncWorker.decideWorkOutcome(
                SyncBatchResult(syncedCount = 1, hadTransientNetworkFailure = false),
                hasRemainingPending = true,
                isOnline = false
            )
        )
        assertEquals(
            ListenableWorker.Result.retry(),
            SyncWorker.decideWorkOutcome(
                SyncBatchResult(syncedCount = 1, hadTransientNetworkFailure = false),
                hasRemainingPending = false,
                isOnline = true,
                refreshNetworkFailure = true
            )
        )
    }

    @Test
    fun selectsBestLocationCandidateAndAdvancesOverdueRecurringReminders() {
        val goodGps = GpsCoordinate(12.9716, 77.5946, accuracyMeters = 12f)
        val network = GpsCoordinate(12.9720, 77.5950, accuracyMeters = 180f)
        assertEquals(goodGps, LocationHelper.selectBestLocationCandidate(goodGps, network))
        assertEquals(network, LocationHelper.selectBestLocationCandidate(null, network))

        val weakGps = GpsCoordinate(12.9716, 77.5946, accuracyMeters = 500f)
        assertEquals(network, LocationHelper.selectBestLocationCandidate(weakGps, network))

        val now = Instant.parse("2026-12-25T12:00:00Z").toEpochMilli()
        val futureDelay = ReminderNotificationWorker.computeDelayMillis(
            scheduledForIso = "2026-12-27T12:00:00Z",
            recurrenceDays = 14,
            nowMillis = now
        )
        assertEquals(2L * 86_400_000L, futureDelay)

        val missedOneShot = ReminderNotificationWorker.computeDelayMillis(
            scheduledForIso = "2026-12-20T12:00:00Z",
            recurrenceDays = 0,
            nowMillis = now
        )
        assertNull(missedOneShot)

        // Missed 5 days ago on a 14-day cycle -> next alert is 9 days from now
        val rolledRecurring = ReminderNotificationWorker.computeDelayMillis(
            scheduledForIso = "2026-12-20T12:00:00Z",
            recurrenceDays = 14,
            nowMillis = now
        )
        assertEquals(9L * 86_400_000L, rolledRecurring)
    }
}
