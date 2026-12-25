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
    val reminderSynced: Boolean = false,
    val lastError: String?,
    val createdAt: String
)

data class PendingCheckInEntity(
    val localId: String,
    val plantingId: String,
    val draft: CheckInDraftPayload,
    val localPhotoPath: String?,
    val remoteCheckInId: String? = null,
    val photoUploaded: Boolean = false,
    val archiveDone: Boolean = false,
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
 * attached compressed proof photo paths, and checkpointed offline growth check-ins.
 */
class TreequillLocalDb(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION),
    PendingQueueStore {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    companion object {
        private const val DB_NAME = "treequill_offline_v2.db"
        private const val DB_VERSION = 4

        private const val TBL_WORKSPACE = "workspace_cache"
        private const val TBL_PENDING_PLANTINGS = "pending_plantings"
        private const val TBL_PENDING_CHECKINS = "pending_checkins"
        private const val TBL_RECORD_DRAFTS = "record_drafts"
        private const val TBL_CHECKIN_CACHE = "checkin_cache"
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
                reminder_synced INTEGER NOT NULL DEFAULT 0,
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
                remote_checkin_id TEXT,
                photo_uploaded INTEGER NOT NULL DEFAULT 0,
                archive_done INTEGER NOT NULL DEFAULT 0,
                last_error TEXT,
                created_at TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TBL_RECORD_DRAFTS (
                user_id TEXT PRIMARY KEY,
                draft_json TEXT NOT NULL,
                updated_at TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TBL_CHECKIN_CACHE (
                planting_id TEXT PRIMARY KEY,
                user_id TEXT NOT NULL,
                checkins_json TEXT NOT NULL,
                updated_at TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            ensureColumn(db, TBL_PENDING_PLANTINGS, "reminder_synced", "INTEGER NOT NULL DEFAULT 0")
            ensureColumn(db, TBL_PENDING_CHECKINS, "remote_checkin_id", "TEXT")
            ensureColumn(db, TBL_PENDING_CHECKINS, "photo_uploaded", "INTEGER NOT NULL DEFAULT 0")
            ensureColumn(db, TBL_PENDING_CHECKINS, "archive_done", "INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 3) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TBL_RECORD_DRAFTS (
                    user_id TEXT PRIMARY KEY,
                    draft_json TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                )
                """.trimIndent()
            )
        }
        if (oldVersion < 4) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TBL_CHECKIN_CACHE (
                    planting_id TEXT PRIMARY KEY,
                    user_id TEXT NOT NULL,
                    checkins_json TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                )
                """.trimIndent()
            )
        }
    }

    private fun ensureColumn(db: SQLiteDatabase, table: String, column: String, columnDef: String) {
        val exists = db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            val nameIdx = cursor.getColumnIndex("name")
            var found = false
            while (cursor.moveToNext()) {
                if (nameIdx >= 0 && cursor.getString(nameIdx) == column) {
                    found = true
                    break
                }
            }
            found
        }
        if (!exists) {
            db.execSQL("ALTER TABLE $table ADD COLUMN $column $columnDef")
        }
    }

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
            put("reminder_synced", if (item.reminderSynced) 1 else 0)
            put("last_error", item.lastError)
            put("created_at", item.createdAt)
        }
        writableDatabase.insertWithOnConflict(TBL_PENDING_PLANTINGS, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    override fun listPendingPlantings(userId: String): List<PendingPlantingEntity> {
        val list = mutableListOf<PendingPlantingEntity>()
        readableDatabase.rawQuery(
            "SELECT client_mutation_id, draft_json, local_photo_path, remote_planting_id, photo_uploaded, reminder_synced, last_error, created_at FROM $TBL_PENDING_PLANTINGS WHERE user_id = ? ORDER BY created_at ASC",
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
                        reminderSynced = c.getInt(5) == 1,
                        lastError = c.getString(6),
                        createdAt = c.getString(7)
                    )
                )
            }
        }
        return list
    }

    @Synchronized
    override fun updatePendingPlantingProgress(
        clientMutationId: String,
        remotePlantingId: String?,
        photoUploaded: Boolean,
        reminderSynced: Boolean,
        lastError: String?
    ) {
        val cv = ContentValues().apply {
            put("remote_planting_id", remotePlantingId)
            put("photo_uploaded", if (photoUploaded) 1 else 0)
            put("reminder_synced", if (reminderSynced) 1 else 0)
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
    override fun removePendingPlanting(clientMutationId: String) {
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
            put("remote_checkin_id", item.remoteCheckInId)
            put("photo_uploaded", if (item.photoUploaded) 1 else 0)
            put("archive_done", if (item.archiveDone) 1 else 0)
            put("last_error", item.lastError)
            put("created_at", item.createdAt)
        }
        writableDatabase.insertWithOnConflict(TBL_PENDING_CHECKINS, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    override fun listPendingCheckIns(userId: String): List<PendingCheckInEntity> {
        val list = mutableListOf<PendingCheckInEntity>()
        readableDatabase.rawQuery(
            "SELECT local_id, planting_id, draft_json, local_photo_path, remote_checkin_id, photo_uploaded, archive_done, last_error, created_at FROM $TBL_PENDING_CHECKINS WHERE user_id = ? ORDER BY created_at ASC",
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
                        remoteCheckInId = c.getString(4),
                        photoUploaded = c.getInt(5) == 1,
                        archiveDone = c.getInt(6) == 1,
                        lastError = c.getString(7),
                        createdAt = c.getString(8)
                    )
                )
            }
        }
        return list
    }

    @Synchronized
    override fun updatePendingCheckInProgress(
        localId: String,
        remoteCheckInId: String?,
        photoUploaded: Boolean,
        archiveDone: Boolean,
        lastError: String?
    ) {
        val cv = ContentValues().apply {
            put("remote_checkin_id", remoteCheckInId)
            put("photo_uploaded", if (photoUploaded) 1 else 0)
            put("archive_done", if (archiveDone) 1 else 0)
            put("last_error", lastError)
        }
        writableDatabase.update(TBL_PENDING_CHECKINS, cv, "local_id = ?", arrayOf(localId))
    }

    @Synchronized
    override fun removePendingCheckIn(localId: String) {
        writableDatabase.delete(TBL_PENDING_CHECKINS, "local_id = ?", arrayOf(localId))
    }

    @Synchronized
    fun saveRecordDraft(userId: String, draft: SavedPlantingFormDraft) {
        val cv = ContentValues().apply {
            put("user_id", userId)
            put("draft_json", json.encodeToString(draft))
            put("updated_at", java.time.Instant.now().toString())
        }
        writableDatabase.insertWithOnConflict(TBL_RECORD_DRAFTS, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun loadRecordDraft(userId: String): SavedPlantingFormDraft? {
        readableDatabase.rawQuery(
            "SELECT draft_json FROM $TBL_RECORD_DRAFTS WHERE user_id = ? LIMIT 1",
            arrayOf(userId)
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            return try {
                json.decodeFromString<SavedPlantingFormDraft>(cursor.getString(0))
            } catch (_: Exception) {
                null
            }
        }
    }

    @Synchronized
    fun clearRecordDraft(userId: String) {
        writableDatabase.delete(TBL_RECORD_DRAFTS, "user_id = ?", arrayOf(userId))
    }

    @Synchronized
    fun saveCheckInsCache(userId: String, plantingId: String, checkIns: List<GrowthCheckInDto>) {
        val cv = ContentValues().apply {
            put("planting_id", plantingId)
            put("user_id", userId)
            put("checkins_json", json.encodeToString(checkIns))
            put("updated_at", java.time.Instant.now().toString())
        }
        writableDatabase.insertWithOnConflict(TBL_CHECKIN_CACHE, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun loadCheckInsCache(userId: String, plantingId: String): List<GrowthCheckInDto> {
        readableDatabase.rawQuery(
            "SELECT checkins_json FROM $TBL_CHECKIN_CACHE WHERE user_id = ? AND planting_id = ? LIMIT 1",
            arrayOf(userId, plantingId)
        ).use { cursor ->
            if (!cursor.moveToFirst()) return emptyList()
            return try {
                json.decodeFromString<List<GrowthCheckInDto>>(cursor.getString(0))
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    @Synchronized
    fun clearUserCache(userId: String) {
        writableDatabase.delete(TBL_WORKSPACE, "user_id = ?", arrayOf(userId))
        writableDatabase.delete(TBL_PENDING_PLANTINGS, "user_id = ?", arrayOf(userId))
        writableDatabase.delete(TBL_PENDING_CHECKINS, "user_id = ?", arrayOf(userId))
        writableDatabase.delete(TBL_RECORD_DRAFTS, "user_id = ?", arrayOf(userId))
        writableDatabase.delete(TBL_CHECKIN_CACHE, "user_id = ?", arrayOf(userId))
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
