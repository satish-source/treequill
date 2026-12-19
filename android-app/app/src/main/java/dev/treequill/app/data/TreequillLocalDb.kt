package dev.treequill.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class PendingPlantingEntity(
    val clientMutationId: String,
    val draft: PlantingDraftPayload,
    val localPhotoPath: String?,
    val remotePlantingId: String?,
    val photoUploaded: Boolean,
    val lastError: String?,
    val createdAt: String
)

data class PendingCheckInEntity(
    val localId: String,
    val plantingId: String,
    val draft: CheckInDraftPayload,
    val localPhotoPath: String?,
    val lastError: String?,
    val createdAt: String
)

data class CachedWorkspaceSnapshot(
    val profile: ProfileDto? = null,
    val subscription: SubscriptionDto? = null,
    val species: List<SpeciesDto> = emptyList(),
    val plantings: List<PlantingRecord> = emptyList(),
    val analytics: UserAnalyticsDto? = null,
    val reminders: List<ReminderDto> = emptyList(),
    val certificates: List<CertificateDto> = emptyList(),
    val signedUrls: Map<String, String> = emptyMap()
)

/**
 * ACID SQLite offline store (WAL mode) for Treequill workspace cache, offline plantings,
 * attached compressed proof photo paths, and offline growth check-ins.
 */
class TreequillLocalDb(context: Context) : SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    companion object {
        private const val DB_NAME = "treequill_offline_v2.db"
        private const val DB_VERSION = 1

        private const val TBL_WORKSPACE = "workspace_cache"
        private const val TBL_PENDING_PLANTINGS = "pending_plantings"
        private const val TBL_PENDING_CHECKINS = "pending_checkins"
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TBL_WORKSPACE (
                user_id TEXT PRIMARY KEY,
                snapshot_json TEXT NOT NULL,
                updated_at TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TBL_PENDING_PLANTINGS (
                client_mutation_id TEXT PRIMARY KEY,
                user_id TEXT NOT NULL,
                draft_json TEXT NOT NULL,
                local_photo_path TEXT,
                remote_planting_id TEXT,
                photo_uploaded INTEGER NOT NULL DEFAULT 0,
                last_error TEXT,
                created_at TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TBL_PENDING_CHECKINS (
                local_id TEXT PRIMARY KEY,
                user_id TEXT NOT NULL,
                planting_id TEXT NOT NULL,
                draft_json TEXT NOT NULL,
                local_photo_path TEXT,
                last_error TEXT,
                created_at TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    @Synchronized
    fun saveWorkspaceSnapshot(userId: String, snapshot: CachedWorkspaceSnapshot) {
        val dto = WorkspaceSnapshotJsonDto(
            profile = snapshot.profile,
            subscription = snapshot.subscription,
            species = snapshot.species,
            plantings = snapshot.plantings,
            analytics = snapshot.analytics,
            reminders = snapshot.reminders,
            certificates = snapshot.certificates,
            signedUrls = snapshot.signedUrls
        )
        val cv = ContentValues().apply {
            put("user_id", userId)
            put("snapshot_json", json.encodeToString(dto))
            put("updated_at", java.time.Instant.now().toString())
        }
        writableDatabase.insertWithOnConflict(TBL_WORKSPACE, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun loadWorkspaceSnapshot(userId: String): CachedWorkspaceSnapshot? {
        readableDatabase.rawQuery(
            "SELECT snapshot_json FROM $TBL_WORKSPACE WHERE user_id = ? LIMIT 1",
            arrayOf(userId)
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            return try {
                val dto = json.decodeFromString<WorkspaceSnapshotJsonDto>(cursor.getString(0))
                CachedWorkspaceSnapshot(
                    profile = dto.profile,
                    subscription = dto.subscription,
                    species = dto.species,
                    plantings = dto.plantings,
                    analytics = dto.analytics,
                    reminders = dto.reminders,
                    certificates = dto.certificates,
                    signedUrls = dto.signedUrls
                )
            } catch (_: Exception) {
                null
            }
        }
    }

    @Synchronized
    fun enqueuePendingPlanting(userId: String, item: PendingPlantingEntity) {
        val cv = ContentValues().apply {
            put("client_mutation_id", item.clientMutationId)
            put("user_id", userId)
            put("draft_json", json.encodeToString(item.draft))
            put("local_photo_path", item.localPhotoPath)
            put("remote_planting_id", item.remotePlantingId)
            put("photo_uploaded", if (item.photoUploaded) 1 else 0)
            put("last_error", item.lastError)
            put("created_at", item.createdAt)
        }
        writableDatabase.insertWithOnConflict(TBL_PENDING_PLANTINGS, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun listPendingPlantings(userId: String): List<PendingPlantingEntity> {
        val list = mutableListOf<PendingPlantingEntity>()
        readableDatabase.rawQuery(
            "SELECT client_mutation_id, draft_json, local_photo_path, remote_planting_id, photo_uploaded, last_error, created_at FROM $TBL_PENDING_PLANTINGS WHERE user_id = ? ORDER BY created_at ASC",
            arrayOf(userId)
        ).use { c ->
            while (c.moveToNext()) {
                val draft = try {
                    json.decodeFromString<PlantingDraftPayload>(c.getString(1))
                } catch (_: Exception) {
                    continue
                }
                list.add(
                    PendingPlantingEntity(
                        clientMutationId = c.getString(0),
                        draft = draft,
                        localPhotoPath = c.getString(2),
                        remotePlantingId = c.getString(3),
                        photoUploaded = c.getInt(4) == 1,
                        lastError = c.getString(5),
                        createdAt = c.getString(6)
                    )
                )
            }
        }
        return list
    }

    @Synchronized
    fun updatePendingPlantingProgress(
        clientMutationId: String,
        remotePlantingId: String?,
        photoUploaded: Boolean,
        lastError: String?
    ) {
        val cv = ContentValues().apply {
            put("remote_planting_id", remotePlantingId)
            put("photo_uploaded", if (photoUploaded) 1 else 0)
            put("last_error", lastError)
        }
        writableDatabase.update(
            TBL_PENDING_PLANTINGS,
            cv,
            "client_mutation_id = ?",
            arrayOf(clientMutationId)
        )
    }

    @Synchronized
    fun removePendingPlanting(clientMutationId: String) {
        writableDatabase.delete(TBL_PENDING_PLANTINGS, "client_mutation_id = ?", arrayOf(clientMutationId))
    }

    @Synchronized
    fun enqueuePendingCheckIn(userId: String, item: PendingCheckInEntity) {
        val cv = ContentValues().apply {
            put("local_id", item.localId)
            put("user_id", userId)
            put("planting_id", item.plantingId)
            put("draft_json", json.encodeToString(item.draft))
            put("local_photo_path", item.localPhotoPath)
            put("last_error", item.lastError)
            put("created_at", item.createdAt)
        }
        writableDatabase.insertWithOnConflict(TBL_PENDING_CHECKINS, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun listPendingCheckIns(userId: String): List<PendingCheckInEntity> {
        val list = mutableListOf<PendingCheckInEntity>()
        readableDatabase.rawQuery(
            "SELECT local_id, planting_id, draft_json, local_photo_path, last_error, created_at FROM $TBL_PENDING_CHECKINS WHERE user_id = ? ORDER BY created_at ASC",
            arrayOf(userId)
        ).use { c ->
            while (c.moveToNext()) {
                val draft = try {
                    json.decodeFromString<CheckInDraftPayload>(c.getString(2))
                } catch (_: Exception) {
                    continue
                }
                list.add(
                    PendingCheckInEntity(
                        localId = c.getString(0),
                        plantingId = c.getString(1),
                        draft = draft,
                        localPhotoPath = c.getString(3),
                        lastError = c.getString(4),
                        createdAt = c.getString(5)
                    )
                )
            }
        }
        return list
    }

    @Synchronized
    fun updatePendingCheckInError(localId: String, lastError: String?) {
        val cv = ContentValues().apply { put("last_error", lastError) }
        writableDatabase.update(TBL_PENDING_CHECKINS, cv, "local_id = ?", arrayOf(localId))
    }

    @Synchronized
    fun removePendingCheckIn(localId: String) {
        writableDatabase.delete(TBL_PENDING_CHECKINS, "local_id = ?", arrayOf(localId))
    }

    @Synchronized
    fun clearUserCache(userId: String) {
        writableDatabase.delete(TBL_WORKSPACE, "user_id = ?", arrayOf(userId))
        writableDatabase.delete(TBL_PENDING_PLANTINGS, "user_id = ?", arrayOf(userId))
        writableDatabase.delete(TBL_PENDING_CHECKINS, "user_id = ?", arrayOf(userId))
    }
}

@kotlinx.serialization.Serializable
internal data class WorkspaceSnapshotJsonDto(
    val profile: ProfileDto? = null,
    val subscription: SubscriptionDto? = null,
    val species: List<SpeciesDto> = emptyList(),
    val plantings: List<PlantingRecord> = emptyList(),
    val analytics: UserAnalyticsDto? = null,
    val reminders: List<ReminderDto> = emptyList(),
    val certificates: List<CertificateDto> = emptyList(),
    val signedUrls: Map<String, String> = emptyMap()
)
