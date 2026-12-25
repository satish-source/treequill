package dev.treequill.app.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import dev.treequill.app.core.AuthSessionStorage
import dev.treequill.app.core.BackendApiException
import dev.treequill.app.core.Config
import dev.treequill.app.core.StoredAuthSession
import dev.treequill.app.core.SupabaseRuntimeConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.dnsoverhttps.DnsOverHttps
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URLEncoder
import java.net.UnknownHostException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

@Serializable
private data class AuthUserDto(
    val id: String = "",
    val email: String? = null
)

@Serializable
private data class AuthTokenResponseDto(
    val access_token: String? = null,
    val refresh_token: String? = null,
    val expires_in: Long? = null,
    val expires_at: Long? = null,
    val user: AuthUserDto? = null
)

class SupabaseClient(
    private val context: Context?,
    private val sessionStore: AuthSessionStorage,
    private val configProvider: () -> SupabaseRuntimeConfig = {
        Config.getSupabaseConfig(requireNotNull(context) { "Context or configProvider required" })
    },
    private val customDns: Dns? = null
) {
    /**
     * Resolves hostnames via Cloudflare DoH -> Google DoH -> System DNS with IPv4 prioritized,
     * preventing mobile carrier/ISP DNS blocks or IPv6 stalls on *.supabase.co endpoints.
     */
    private val resilientDns: Dns by lazy {
        val bootstrapClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .cache(null)
            .build()

        val cloudflareDoh = runCatching {
            DnsOverHttps.Builder()
                .client(bootstrapClient)
                .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
                .bootstrapDnsHosts(
                    InetAddress.getByAddress(byteArrayOf(1, 1, 1, 1)),
                    InetAddress.getByAddress(byteArrayOf(1, 0, 0, 1))
                )
                .includeIPv6(false)
                .build()
        }.getOrNull()

        val googleDoh = runCatching {
            DnsOverHttps.Builder()
                .client(bootstrapClient)
                .url("https://dns.google/dns-query".toHttpUrl())
                .bootstrapDnsHosts(
                    InetAddress.getByAddress(byteArrayOf(8, 8, 8, 8)),
                    InetAddress.getByAddress(byteArrayOf(8, 8, 4, 4))
                )
                .includeIPv6(false)
                .build()
        }.getOrNull()

        object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val resolved = listOfNotNull(cloudflareDoh, googleDoh, Dns.SYSTEM)
                    .firstNotNullOfOrNull { resolver ->
                        runCatching { resolver.lookup(hostname) }
                            .getOrNull()
                            ?.takeIf { it.isNotEmpty() }
                    }
                    ?: throw UnknownHostException("Unable to resolve $hostname")
                return resolved.sortedBy { if (it is Inet4Address) 0 else 1 }
            }
        }
    }

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(customDns ?: resilientDns)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val refreshMutex = Mutex()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun requireConfig(): SupabaseRuntimeConfig {
        val cfg = configProvider()
        if (!cfg.isConfigured) {
            throw BackendApiException("SUPABASE_NOT_CONFIGURED")
        }
        return cfg
    }

    // -------------------------------------------------------------------------
    // Authentication (Email/Password + OAuth PKCE)
    // -------------------------------------------------------------------------

    suspend fun signInWithPassword(email: String, password: String): StoredAuthSession {
        val cfg = requireConfig()
        val body = buildJsonObject {
            put("email", email.trim())
            put("password", password)
        }.toString()
        val req = Request.Builder()
            .url("${cfg.url}/auth/v1/token?grant_type=password")
            .addHeader("apikey", cfg.anonKey)
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody(jsonMedia))
            .build()
        val raw = executeRaw(req)
        return parseAndPersistSession(raw, fallbackEmail = email.trim())
    }

    suspend fun signUp(fullName: String, email: String, password: String): Boolean {
        val cfg = requireConfig()
        val redirect = URLEncoder.encode("${cfg.siteUrl}/verify-email", "UTF-8")
        val body = buildJsonObject {
            put("email", email.trim())
            put("password", password)
            put("data", buildJsonObject { put("full_name", fullName.trim()) })
        }.toString()
        val req = Request.Builder()
            .url("${cfg.url}/auth/v1/signup?redirect_to=$redirect")
            .addHeader("apikey", cfg.anonKey)
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody(jsonMedia))
            .build()
        val raw = executeRaw(req)
        val parsed = json.decodeFromString<AuthTokenResponseDto>(raw)
        if (!parsed.access_token.isNullOrBlank() && !parsed.refresh_token.isNullOrBlank()) {
            parseAndPersistSession(raw, fallbackEmail = email.trim())
            return true // immediate session
        }
        return false // email confirmation required
    }

    suspend fun resendSignupConfirmation(email: String) {
        val cfg = requireConfig()
        val body = buildJsonObject {
            put("type", "signup")
            put("email", email.trim())
        }.toString()
        val req = Request.Builder()
            .url("${cfg.url}/auth/v1/resend")
            .addHeader("apikey", cfg.anonKey)
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody(jsonMedia))
            .build()
        executeRaw(req)
    }

    suspend fun sendPasswordReset(email: String) {
        val cfg = requireConfig()
        val redirect = URLEncoder.encode("${cfg.siteUrl}/reset-password", "UTF-8")
        val body = buildJsonObject {
            put("email", email.trim())
        }.toString()
        val req = Request.Builder()
            .url("${cfg.url}/auth/v1/recover?redirect_to=$redirect")
            .addHeader("apikey", cfg.anonKey)
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody(jsonMedia))
            .build()
        executeRaw(req)
    }

    fun buildGoogleOAuthUrl(): Uri {
        val cfg = requireConfig()
        val verifierBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.encodeToString(verifierBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        sessionStore.savePkceVerifier(verifier)

        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val challenge = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

        return Uri.parse("${cfg.url}/auth/v1/authorize").buildUpon()
            .appendQueryParameter("provider", "google")
            .appendQueryParameter("redirect_to", Config.OAUTH_REDIRECT_URI)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
    }

    suspend fun exchangeOAuthCode(authCode: String): StoredAuthSession {
        val cfg = requireConfig()
        val verifier = sessionStore.getPkceVerifier()
            ?: throw BackendApiException("PKCE_VERIFIER_MISSING: Sign-in session expired on this device. Tap Continue with Google to try again.")
        val body = buildJsonObject {
            put("auth_code", authCode)
            put("code_verifier", verifier)
        }.toString()
        val req = Request.Builder()
            .url("${cfg.url}/auth/v1/token?grant_type=pkce")
            .addHeader("apikey", cfg.anonKey)
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody(jsonMedia))
            .build()
        val raw = try {
            executeRaw(req)
        } catch (ex: BackendApiException) {
            sessionStore.clearPkceVerifier()
            throw ex
        }
        sessionStore.clearPkceVerifier()
        return parseAndPersistSession(raw)
    }

    suspend fun completeImplicitOAuthSession(
        accessToken: String,
        refreshToken: String?,
        expiresInSec: Long?
    ): StoredAuthSession {
        val cfg = requireConfig()
        val cleanRefresh = refreshToken?.takeIf { it.isNotBlank() }
            ?: throw BackendApiException("Google sign-in returned an incomplete session. Tap Continue with Google to try again.")
        val req = Request.Builder()
            .url("${cfg.url}/auth/v1/user")
            .addHeader("apikey", cfg.anonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .get()
            .build()
        val raw = executeRaw(req)
        val user = json.decodeFromString<AuthUserDto>(raw)
        val userId = user.id.ifBlank { throw BackendApiException("Missing user id") }
        val nowSec = System.currentTimeMillis() / 1000L
        val session = StoredAuthSession(
            accessToken = accessToken,
            refreshToken = cleanRefresh,
            expiresAtEpochSec = nowSec + (expiresInSec ?: 3600L),
            userId = userId,
            email = user.email.orEmpty()
        )
        sessionStore.consumePkceVerifier()
        sessionStore.saveSession(session)
        return session
    }

    suspend fun signOut() {
        val session = sessionStore.getSession()
        sessionStore.clearSession()
        if (session == null) return
        val cfg = configProvider()
        if (!cfg.isConfigured) return
        try {
            val req = Request.Builder()
                .url("${cfg.url}/auth/v1/logout")
                .addHeader("apikey", cfg.anonKey)
                .addHeader("Authorization", "Bearer ${session.accessToken}")
                .post(ByteArray(0).toRequestBody(null))
                .build()
            executeRaw(req)
        } catch (_: Exception) {
            // Local tokens already wiped
        }
    }

    suspend fun ensureValidSession(): StoredAuthSession {
        val current = sessionStore.getSession()
            ?: throw BackendApiException("Session missing", statusCode = 401)
        val nowSec = System.currentTimeMillis() / 1000L
        if (current.expiresAtEpochSec > nowSec + 45L) {
            return current
        }
        return refreshSessionLocked()
    }

    private suspend fun refreshSessionLocked(failedAccessToken: String? = null): StoredAuthSession = refreshMutex.withLock {
        val current = sessionStore.getSession()
            ?: throw BackendApiException("Session missing", statusCode = 401)
        val nowSec = System.currentTimeMillis() / 1000L
        // Refresh unconditionally if the token that just failed with 401 is still active locally
        // (handles clock skew, revoked tokens, and stale test JWTs), while skipping duplicate
        // refreshes if a concurrent coroutine already rotated it.
        val tokenStillFailed = failedAccessToken != null && current.accessToken == failedAccessToken
        if (!tokenStillFailed && current.expiresAtEpochSec > nowSec + 45L) {
            return@withLock current
        }
        val cfg = requireConfig()
        val body = buildJsonObject { put("refresh_token", current.refreshToken) }.toString()
        val req = Request.Builder()
            .url("${cfg.url}/auth/v1/token?grant_type=refresh_token")
            .addHeader("apikey", cfg.anonKey)
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody(jsonMedia))
            .build()
        val raw = try {
            executeRaw(req)
        } catch (ex: BackendApiException) {
            if (ex.statusCode == 400 || ex.statusCode == 401) {
                sessionStore.clearSession()
            }
            throw ex
        }
        return@withLock parseAndPersistSession(raw, fallbackEmail = current.email)
    }

    private fun parseAndPersistSession(raw: String, fallbackEmail: String = ""): StoredAuthSession {
        val dto = json.decodeFromString<AuthTokenResponseDto>(raw)
        val access = dto.access_token ?: throw BackendApiException("Invalid auth response", statusCode = 401)
        val refresh = dto.refresh_token ?: throw BackendApiException("Missing refresh token", statusCode = 401)
        val nowSec = System.currentTimeMillis() / 1000L
        val exp = dto.expires_at ?: (nowSec + (dto.expires_in ?: 3600L))
        val userId = dto.user?.id.orEmpty().ifBlank { throw BackendApiException("Missing user id") }
        val email = dto.user?.email ?: fallbackEmail
        val session = StoredAuthSession(
            accessToken = access,
            refreshToken = refresh,
            expiresAtEpochSec = exp,
            userId = userId,
            email = email
        )
        sessionStore.saveSession(session)
        return session
    }

    // -------------------------------------------------------------------------
    // PostgREST / RPC / Storage Authorized Calls
    // -------------------------------------------------------------------------

    suspend fun fetchProfile(userId: String): ProfileDto? {
        val encUid = URLEncoder.encode(userId, "UTF-8")
        val raw = authedGet("/rest/v1/profiles?id=eq.$encUid&select=*")
        return json.decodeFromString<List<ProfileDto>>(raw).firstOrNull()
    }

    suspend fun updateProfile(
        userId: String,
        username: String,
        displayName: String,
        bio: String?,
        location: String?,
        isPublic: Boolean
    ): ProfileDto {
        val encUid = URLEncoder.encode(userId, "UTF-8")
        val body = buildJsonObject {
            put("username", username.trim().lowercase())
            put("display_name", displayName.trim())
            put("bio", bio?.trim()?.takeIf { it.isNotEmpty() })
            put("location", location?.trim()?.takeIf { it.isNotEmpty() })
            put("is_profile_public", isPublic)
        }.toString()
        val raw = authedPatch(
            "/rest/v1/profiles?id=eq.$encUid&select=*",
            body,
            extraHeaders = mapOf("Prefer" to "return=representation")
        )
        return json.decodeFromString<List<ProfileDto>>(raw).first()
    }

    suspend fun fetchSubscription(userId: String): SubscriptionDto? {
        val encUid = URLEncoder.encode(userId, "UTF-8")
        val raw = authedGet("/rest/v1/subscriptions?user_id=eq.$encUid&select=*")
        return json.decodeFromString<List<SubscriptionDto>>(raw).firstOrNull()
    }

    suspend fun fetchSpecies(): List<SpeciesDto> {
        val raw = authedGet("/rest/v1/species?select=*&order=common_name.asc")
        return json.decodeFromString(raw)
    }

    suspend fun fetchPlantings(userId: String): List<PlantingRecord> {
        val encUid = URLEncoder.encode(userId, "UTF-8")
        val select = URLEncoder.encode("*,species(*),planting_photos(*)", "UTF-8")
        val raw = authedGet(
            "/rest/v1/plantings?user_id=eq.$encUid&organization_id=is.null&deleted_at=is.null&select=$select&order=planting_date.desc,created_at.desc&limit=250"
        )
        return json.decodeFromString(raw)
    }

    suspend fun fetchUserAnalytics(): UserAnalyticsDto? {
        val raw = authedPost("/rest/v1/rpc/get_user_analytics", "{}")
        if (raw.isBlank() || raw == "null") return null
        return json.decodeFromString<UserAnalyticsDto>(raw)
    }

    suspend fun upsertPlantingIdempotent(
        draft: PlantingDraftPayload,
        clientMutationId: String
    ): String {
        val payload = buildJsonObject {
            put("species_id", draft.speciesId)
            put("custom_species_name", draft.customSpeciesName?.trim()?.takeIf { it.isNotEmpty() })
            put("condition", draft.condition.wireValue)
            put("purpose", draft.purpose.wireValue)
            put("protection_type", draft.protectionType.wireValue)
            put("trees_count", draft.treesCount)
            put("planting_date", draft.plantingDate)
            put("latitude", draft.latitude)
            put("longitude", draft.longitude)
            put("location_name", draft.locationName?.trim()?.takeIf { it.isNotEmpty() })
            put("notes", draft.notes?.trim()?.takeIf { it.isNotEmpty() })
            put("is_public", draft.isPublic)
            put("client_mutation_id", clientMutationId)
        }.toString()

        val raw = authedPost(
            "/rest/v1/plantings?on_conflict=client_mutation_id&select=id",
            payload,
            extraHeaders = mapOf("Prefer" to "resolution=ignore-duplicates,return=representation")
        )
        val rows = json.parseToJsonElement(raw).jsonArray
        if (rows.isNotEmpty()) {
            return rows[0].jsonObject["id"]?.jsonPrimitive?.content
                ?: throw BackendApiException("Missing saved planting ID")
        }
        val existingRaw = authedGet("/rest/v1/plantings?client_mutation_id=eq.$clientMutationId&select=id")
        val existingRows = json.parseToJsonElement(existingRaw).jsonArray
        return existingRows.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.content
            ?: throw BackendApiException("Could not resolve saved planting record")
    }

    suspend fun updatePlanting(plantingId: String, draft: PlantingDraftPayload) {
        val encId = URLEncoder.encode(plantingId, "UTF-8")
        val payload = buildJsonObject {
            put("species_id", draft.speciesId)
            put("custom_species_name", draft.customSpeciesName?.trim()?.takeIf { it.isNotEmpty() })
            put("condition", draft.condition.wireValue)
            put("purpose", draft.purpose.wireValue)
            put("protection_type", draft.protectionType.wireValue)
            put("trees_count", draft.treesCount)
            put("planting_date", draft.plantingDate)
            put("latitude", draft.latitude)
            put("longitude", draft.longitude)
            put("location_name", draft.locationName?.trim()?.takeIf { it.isNotEmpty() })
            put("notes", draft.notes?.trim()?.takeIf { it.isNotEmpty() })
            put("is_public", draft.isPublic)
        }.toString()
        authedPatch("/rest/v1/plantings?id=eq.$encId", payload)
    }

    suspend fun replantPlanting(
        draft: PlantingDraftPayload,
        clientMutationId: String
    ): String {
        val prevId = draft.replantedFromId ?: throw BackendApiException("Missing previous planting ID")
        val body = buildJsonObject {
            put("p_previous_planting_id", prevId)
            put("p_archive_previous", draft.archivePreviousSpot)
            put("p_species_id", draft.speciesId)
            put("p_custom_species_name", draft.customSpeciesName?.trim()?.takeIf { it.isNotEmpty() })
            put("p_condition", draft.condition.wireValue)
            put("p_purpose", draft.purpose.wireValue)
            put("p_protection_type", draft.protectionType.wireValue)
            put("p_trees_count", draft.treesCount)
            put("p_planting_date", draft.plantingDate)
            put("p_latitude", draft.latitude)
            put("p_longitude", draft.longitude)
            put("p_location_name", draft.locationName?.trim()?.takeIf { it.isNotEmpty() })
            put("p_notes", draft.notes?.trim()?.takeIf { it.isNotEmpty() })
            put("p_is_public", draft.isPublic)
            put("p_client_mutation_id", clientMutationId)
        }.toString()
        val raw = authedPost("/rest/v1/rpc/replant_planting", body)
        return json.parseToJsonElement(raw).jsonPrimitive.content
    }

    suspend fun softDeletePlanting(plantingId: String) {
        val encId = URLEncoder.encode(plantingId, "UTF-8")
        val body = buildJsonObject { put("deleted_at", java.time.Instant.now().toString()) }.toString()
        authedPatch("/rest/v1/plantings?id=eq.$encId", body)
    }

    suspend fun hardDeletePlanting(plantingId: String) {
        val encId = URLEncoder.encode(plantingId, "UTF-8")
        authedDelete("/rest/v1/plantings?id=eq.$encId")
    }

    suspend fun uploadPlantingPhoto(
        storagePath: String,
        localFile: File,
        mimeType: String
    ) {
        val cfg = requireConfig()
        var session = ensureValidSession()
        val mediaType = mimeType.toMediaType()
        val url = "${cfg.url}/storage/v1/object/planting-photos/$storagePath"

        suspend fun attempt(token: String) {
            val req = Request.Builder()
                .url(url)
                .addHeader("apikey", cfg.anonKey)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("x-upsert", "false")
                .post(localFile.asRequestBody(mediaType))
                .build()
            executeRaw(req)
        }

        try {
            attempt(session.accessToken)
        } catch (ex: BackendApiException) {
            if (ex.statusCode == 401) {
                session = refreshSessionLocked(failedAccessToken = session.accessToken)
                attempt(session.accessToken)
            } else {
                throw ex
            }
        }
    }

    suspend fun deleteStorageObjectBestEffort(storagePath: String) {
        try {
            authedDelete("/storage/v1/object/planting-photos/$storagePath")
        } catch (_: Exception) {
            // Cleanup best-effort only
        }
    }

    suspend fun insertPlantingPhotoMeta(
        plantingId: String,
        checkinId: String? = null,
        storagePath: String,
        mimeType: String,
        sizeBytes: Int
    ) {
        val body = buildJsonObject {
            put("planting_id", plantingId)
            if (checkinId != null) put("checkin_id", checkinId)
            put("storage_path", storagePath)
            put("mime_type", mimeType)
            put("size_bytes", sizeBytes)
        }.toString()
        authedPost("/rest/v1/planting_photos", body)
    }

    suspend fun deletePlantingPhoto(photo: PlantingPhotoDto) {
        deleteStorageObjectBestEffort(photo.storagePath)
        val encId = URLEncoder.encode(photo.id, "UTF-8")
        authedDelete("/rest/v1/planting_photos?id=eq.$encId")
    }

    suspend fun signPhotoUrls(paths: List<String>): Map<String, String> {
        if (paths.isEmpty()) return emptyMap()
        val cfg = requireConfig()
        val body = buildJsonObject {
            put("expiresIn", 3600)
            put("paths", buildJsonArray { paths.forEach { add(JsonPrimitive(it)) } })
        }.toString()
        return try {
            val raw = authedPost("/storage/v1/object/sign/planting-photos", body)
            val arr = json.parseToJsonElement(raw).jsonArray
            val out = mutableMapOf<String, String>()
            for (i in 0 until arr.size) {
                val obj = arr[i].jsonObject
                val origPath = obj["path"]?.jsonPrimitive?.contentOrNull ?: paths.getOrNull(i) ?: continue
                val signed = obj["signedURL"]?.jsonPrimitive?.contentOrNull ?: continue
                val resolved = if (signed.startsWith("http")) signed else "${cfg.url}/storage/v1$signed"
                out[origPath] = resolved
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    suspend fun fetchCheckIns(plantingId: String): List<GrowthCheckInDto> {
        val encId = URLEncoder.encode(plantingId, "UTF-8")
        val raw = authedGet("/rest/v1/growth_checkins?planting_id=eq.$encId&select=*&order=checked_at.desc,created_at.desc")
        return json.decodeFromString(raw)
    }

    suspend fun insertCheckIn(plantingId: String, draft: CheckInDraftPayload): String {
        val body = buildJsonObject {
            put("planting_id", plantingId)
            put("checked_at", draft.checkedAt)
            put("status", draft.status.wireValue)
            put("growth_stage", draft.growthStage.wireValue)
            put("survived_count", draft.survivedCount)
            put("height_cm", draft.heightCm)
            put("loss_cause", draft.lossCause?.wireValue)
            put("notes", draft.notes?.trim()?.takeIf { it.isNotEmpty() })
        }.toString()
        val raw = authedPost(
            "/rest/v1/growth_checkins?select=id",
            body,
            extraHeaders = mapOf("Prefer" to "return=representation")
        )
        return json.parseToJsonElement(raw).jsonArray[0].jsonObject["id"]!!.jsonPrimitive.content
    }

    suspend fun deleteCheckIn(checkinId: String) {
        val encId = URLEncoder.encode(checkinId, "UTF-8")
        authedDelete("/rest/v1/growth_checkins?id=eq.$encId")
    }

    suspend fun updatePlantingSiteStatusAndPublic(plantingId: String, siteStatus: SiteStatus? = null, isPublic: Boolean? = null) {
        val encId = URLEncoder.encode(plantingId, "UTF-8")
        val body = buildJsonObject {
            if (siteStatus != null) put("site_status", siteStatus.wireValue)
            if (isPublic != null) put("is_public", isPublic)
        }.toString()
        authedPatch("/rest/v1/plantings?id=eq.$encId", body)
    }

    suspend fun fetchReminders(userId: String): List<ReminderDto> {
        val encUid = URLEncoder.encode(userId, "UTF-8")
        val raw = authedGet("/rest/v1/reminders?user_id=eq.$encUid&select=*&order=scheduled_for.asc&limit=50")
        return json.decodeFromString(raw)
    }

    suspend fun insertReminder(
        plantingId: String?,
        type: ReminderType,
        title: String,
        scheduledForIso: String,
        recurrenceDays: Int?,
        notes: String?
    ): String {
        val body = buildJsonObject {
            if (plantingId != null) put("planting_id", plantingId)
            put("type", type.wireValue)
            put("title", title.trim())
            put("scheduled_for", scheduledForIso)
            put("recurrence_days", recurrenceDays)
            put("notes", notes?.trim()?.takeIf { it.isNotEmpty() })
        }.toString()
        val raw = authedPost(
            "/rest/v1/reminders?select=id",
            body,
            extraHeaders = mapOf("Prefer" to "return=representation")
        )
        return json.parseToJsonElement(raw).jsonArray.firstOrNull()
            ?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
            ?: "rem_${title.trim().hashCode()}_${scheduledForIso.hashCode()}"
    }

    suspend fun deleteReminder(reminderId: String) {
        val encId = URLEncoder.encode(reminderId, "UTF-8")
        authedDelete("/rest/v1/reminders?id=eq.$encId")
    }

    suspend fun fetchCertificates(userId: String): List<CertificateDto> {
        val encUid = URLEncoder.encode(userId, "UTF-8")
        val raw = authedGet("/rest/v1/certificates?user_id=eq.$encUid&select=*&order=issued_at.desc")
        return json.decodeFromString(raw)
    }

    suspend fun issueCertificate(recipientName: String): CertificateDto {
        val body = buildJsonObject { put("p_recipient_name", recipientName.trim()) }.toString()
        val raw = authedPost("/rest/v1/rpc/issue_certificate", body)
        return json.decodeFromString(raw)
    }

    suspend fun fetchPublicLeaderboard(limit: Int = 25, offset: Int = 0): List<LeaderboardEntryDto> {
        val cfg = requireConfig()
        val body = buildJsonObject {
            put("p_limit", limit.coerceIn(1, 100))
            put("p_offset", offset.coerceAtLeast(0))
        }.toString()
        val req = Request.Builder()
            .url("${cfg.url}/rest/v1/rpc/get_public_leaderboard")
            .addHeader("apikey", cfg.anonKey)
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody(jsonMedia))
            .build()
        val raw = executeRaw(req)
        return json.decodeFromString(raw)
    }

    suspend fun verifyGooglePlaySubscription(
        purchaseToken: String,
        productId: String,
        packageName: String
    ) {
        val body = buildJsonObject {
            put("purchaseToken", purchaseToken)
            put("productId", productId)
            put("packageName", packageName)
        }.toString()
        authedPost("/functions/v1/verify-play-subscription", body)
    }

    suspend fun deleteAccount() {
        authedPost("/functions/v1/delete-account", "{}")
        sessionStore.clearSession()
    }

    suspend fun fetchCommunityGrowthFeed(limit: Int = 24, offset: Int = 0): List<CommunityFeedEventDto> {
        val body = buildJsonObject {
            put("p_limit", limit.coerceIn(1, 50))
            put("p_offset", offset.coerceAtLeast(0))
        }.toString()
        val raw = publicPost("/rest/v1/rpc/get_community_growth_feed", body)
        return if (raw.isBlank() || raw == "null") emptyList() else json.decodeFromString(raw)
    }

    suspend fun verifyCertificateCode(code: String): VerifiedCertificateDto? {
        val body = buildJsonObject { put("p_code", code.trim()) }.toString()
        val raw = publicPost("/rest/v1/rpc/verify_certificate", body)
        if (raw.isBlank() || raw == "null") return null
        return json.decodeFromString<VerifiedCertificateDto>(raw)
    }

    suspend fun fetchPublicPlanting(plantingId: String): VerifiedTreeDto? {
        val body = buildJsonObject { put("p_id", plantingId.trim()) }.toString()
        val raw = publicPost("/rest/v1/rpc/get_public_planting", body)
        if (raw.isBlank() || raw == "null") return null
        return json.decodeFromString<VerifiedTreeDto>(raw)
    }

    suspend fun fetchSponsorProjects(): List<SponsorProjectDto> {
        val select = URLEncoder.encode("*,partner_organizations(name,status)", "UTF-8")
        val raw = publicGet("/rest/v1/sponsor_projects?select=$select&is_active=eq.true&order=created_at.desc")
        return if (raw.isBlank() || raw == "null") emptyList() else json.decodeFromString(raw)
    }

    suspend fun applyAsPartner(
        ownerUserId: String,
        name: String,
        country: String,
        description: String,
        website: String?
    ) {
        val slug = name.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "partner" }
        val body = buildJsonObject {
            put("owner_user_id", ownerUserId)
            put("name", name.trim())
            put("slug", slug)
            put("country", country.trim())
            put("description", description.trim())
            put("website", website?.trim()?.takeIf { it.isNotEmpty() })
        }.toString()
        authedPost("/rest/v1/partner_organizations", body)
    }

    suspend fun fetchMyOrganizations(userId: String): List<OrganizationSummaryDto> {
        val encUid = URLEncoder.encode(userId, "UTF-8")
        val select = URLEncoder.encode("role,organizations(id,name,slug,description,brand_color,seat_limit)", "UTF-8")
        val raw = authedGet("/rest/v1/org_members?select=$select&user_id=eq.$encUid")
        val arr = json.parseToJsonElement(raw).jsonArray
        return arr.mapNotNull { el ->
            val obj = el.jsonObject
            val orgObj = obj["organizations"] as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
            val id = orgObj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            OrganizationSummaryDto(
                id = id,
                name = orgObj["name"]?.jsonPrimitive?.contentOrNull ?: "Organization",
                slug = orgObj["slug"]?.jsonPrimitive?.contentOrNull ?: "org",
                description = orgObj["description"]?.jsonPrimitive?.contentOrNull,
                brandColor = orgObj["brand_color"]?.jsonPrimitive?.contentOrNull ?: "#163020",
                seatLimit = orgObj["seat_limit"]?.jsonPrimitive?.intOrNull ?: 5,
                myRole = obj["role"]?.jsonPrimitive?.contentOrNull ?: "member"
            )
        }
    }

    suspend fun fetchOrgMembers(orgId: String): List<OrgMemberDto> {
        val encId = URLEncoder.encode(orgId, "UTF-8")
        val select = URLEncoder.encode("id,user_id,role,profiles(username,display_name)", "UTF-8")
        val raw = authedGet("/rest/v1/org_members?select=$select&organization_id=eq.$encId")
        return json.decodeFromString(raw)
    }

    suspend fun fetchOrgChallenges(orgId: String): List<OrgChallengeDto> {
        val encId = URLEncoder.encode(orgId, "UTF-8")
        val raw = authedGet("/rest/v1/org_challenges?select=*&organization_id=eq.$encId&order=ends_at.asc")
        return json.decodeFromString(raw)
    }

    suspend fun fetchOrgAnalytics(orgId: String): OrgAnalyticsDto? {
        val body = buildJsonObject { put("p_org_id", orgId) }.toString()
        val raw = authedPost("/rest/v1/rpc/get_org_analytics", body)
        if (raw.isBlank() || raw == "null") return null
        return json.decodeFromString(raw)
    }

    suspend fun createOrganization(name: String, slug: String, brandColor: String): String {
        val cleanSlug = slug.trim().lowercase().replace(Regex("[^a-z0-9-]+"), "-").trim('-')
        val body = buildJsonObject {
            put("name", name.trim())
            put("slug", cleanSlug)
            put("brand_color", brandColor.trim().ifEmpty { "#163020" })
        }.toString()
        val raw = authedPost(
            "/rest/v1/organizations?select=id",
            body,
            extraHeaders = mapOf("Prefer" to "return=representation")
        )
        val rows = json.parseToJsonElement(raw).jsonArray
        return rows.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
            ?: throw BackendApiException("Organization created without ID.")
    }

    suspend fun inviteOrgMember(orgId: String, email: String, role: String) {
        val body = buildJsonObject {
            put("organizationId", orgId)
            put("email", email.trim())
            put("role", role)
        }.toString()
        authedPost("/functions/v1/send-org-invite", body)
    }

    suspend fun createOrgChallenge(orgId: String, title: String, targetTrees: Int, endsAtIso: String) {
        val body = buildJsonObject {
            put("organization_id", orgId)
            put("title", title.trim())
            put("target_trees", targetTrees)
            put("starts_at", java.time.Instant.now().toString())
            put("ends_at", endsAtIso)
        }.toString()
        authedPost("/rest/v1/org_challenges", body)
    }

    suspend fun acceptOrgInvite(rawToken: String) {
        val body = buildJsonObject { put("p_raw_token", rawToken.trim()) }.toString()
        authedPost("/rest/v1/rpc/accept_org_invite", body)
    }

    suspend fun fetchAdminOverview(): AdminOverviewDto? {
        val raw = authedPost("/rest/v1/rpc/admin_platform_overview", "{}")
        if (raw.isBlank() || raw == "null") return null
        return json.decodeFromString(raw)
    }

    suspend fun fetchContentReports(): List<ContentReportDto> {
        val raw = authedGet("/rest/v1/content_reports?select=*&order=created_at.desc&limit=25")
        return json.decodeFromString(raw)
    }

    suspend fun resolveContentReport(reportId: String, status: String) {
        val body = buildJsonObject {
            put("p_report_id", reportId)
            put("p_status", status)
        }.toString()
        authedPost("/rest/v1/rpc/admin_resolve_report", body)
    }

    suspend fun fetchPartnerApplications(): List<PartnerOrgDto> {
        val raw = authedGet("/rest/v1/partner_organizations?select=id,name,country,status,website&order=created_at.desc&limit=25")
        return json.decodeFromString(raw)
    }

    suspend fun updatePartnerStatus(partnerId: String, status: String) {
        val body = buildJsonObject {
            put("p_partner_id", partnerId)
            put("p_status", status)
        }.toString()
        authedPost("/rest/v1/rpc/admin_update_partner_status", body)
    }

    private suspend fun publicGet(pathAndQuery: String): String {
        val cfg = requireConfig()
        val req = Request.Builder()
            .url("${cfg.url}$pathAndQuery")
            .addHeader("apikey", cfg.anonKey)
            .get()
            .build()
        return executeRaw(req)
    }

    private suspend fun publicPost(pathAndQuery: String, body: String): String {
        val cfg = requireConfig()
        val req = Request.Builder()
            .url("${cfg.url}$pathAndQuery")
            .addHeader("apikey", cfg.anonKey)
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody(jsonMedia))
            .build()
        return executeRaw(req)
    }

    suspend fun exportFullUserBundle(userId: String, email: String, profile: ProfileDto?): String {
        val encUid = URLEncoder.encode(userId, "UTF-8")
        val plantingsRaw = authedGet("/rest/v1/plantings?user_id=eq.$encUid&select=*")
        val checkinsRaw = authedGet("/rest/v1/growth_checkins?user_id=eq.$encUid&select=*")
        val remindersRaw = authedGet("/rest/v1/reminders?user_id=eq.$encUid&select=*")
        val certsRaw = authedGet("/rest/v1/certificates?user_id=eq.$encUid&select=*")

        val bundle = buildJsonObject {
            put("exportedAt", java.time.Instant.now().toString())
            put("account", buildJsonObject { put("id", userId); put("email", email) })
            if (profile != null) put("profile", json.parseToJsonElement(json.encodeToString(ProfileDto.serializer(), profile)))
            put("plantings", safeJsonElement(plantingsRaw))
            put("growthCheckIns", safeJsonElement(checkinsRaw))
            put("reminders", safeJsonElement(remindersRaw))
            put("certificates", safeJsonElement(certsRaw))
        }
        return Json { prettyPrint = true }.encodeToString(JsonElement.serializer(), bundle)
    }

    private fun safeJsonElement(raw: String): JsonElement = try {
        json.parseToJsonElement(raw)
    } catch (_: Exception) {
        JsonArray(emptyList())
    }

    // -------------------------------------------------------------------------
    // Internal Request + Auto-Refresh Handling
    // -------------------------------------------------------------------------

    private suspend fun authedGet(pathAndQuery: String): String =
        executeAuthed("GET", pathAndQuery, null, emptyMap())

    private suspend fun authedPost(
        pathAndQuery: String,
        body: String,
        extraHeaders: Map<String, String> = emptyMap()
    ): String = executeAuthed("POST", pathAndQuery, body, extraHeaders)

    private suspend fun authedPatch(
        pathAndQuery: String,
        body: String,
        extraHeaders: Map<String, String> = emptyMap()
    ): String = executeAuthed("PATCH", pathAndQuery, body, extraHeaders)

    private suspend fun authedDelete(pathAndQuery: String): String =
        executeAuthed("DELETE", pathAndQuery, null, emptyMap())

    private suspend fun executeAuthed(
        method: String,
        pathAndQuery: String,
        body: String?,
        extraHeaders: Map<String, String>
    ): String {
        val cfg = requireConfig()
        var session = ensureValidSession()

        fun buildReq(token: String): Request {
            val builder = Request.Builder()
                .url("${cfg.url}$pathAndQuery")
                .addHeader("apikey", cfg.anonKey)
                .addHeader("Authorization", "Bearer $token")
            for ((k, v) in extraHeaders) builder.addHeader(k, v)

            val reqBody = body?.toRequestBody(jsonMedia)
            return when (method) {
                "GET" -> builder.get().build()
                "DELETE" -> if (reqBody != null) builder.delete(reqBody).build() else builder.delete().build()
                "PATCH" -> builder.patch(reqBody ?: "{}".toRequestBody(jsonMedia)).build()
                else -> builder.post(reqBody ?: "{}".toRequestBody(jsonMedia)).build()
            }
        }

        return try {
            executeRaw(buildReq(session.accessToken))
        } catch (ex: BackendApiException) {
            if (ex.statusCode == 401) {
                session = refreshSessionLocked(failedAccessToken = session.accessToken)
                executeRaw(buildReq(session.accessToken))
            } else {
                throw ex
            }
        }
    }

    private suspend fun executeRaw(request: Request): String = withContext(Dispatchers.IO) {
        http.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (response.isSuccessful) {
                return@withContext rawBody
            }
            throw parseBackendException(rawBody, response.code, response.message)
        }
    }

    private fun parseBackendException(rawBody: String, httpCode: Int, statusMessage: String): BackendApiException {
        return try {
            val obj = json.parseToJsonElement(rawBody).jsonObject
            val msg = listOfNotNull(
                obj["message"]?.jsonPrimitive?.contentOrNull,
                obj["msg"]?.jsonPrimitive?.contentOrNull,
                obj["error_description"]?.jsonPrimitive?.contentOrNull,
                obj["error"]?.jsonPrimitive?.contentOrNull
            ).firstOrNull { it.isNotBlank() } ?: statusMessage.ifBlank { "HTTP $httpCode" }

            val code = obj["code"]?.jsonPrimitive?.contentOrNull
                ?: obj["error_code"]?.jsonPrimitive?.contentOrNull
            val statusCode = obj["statusCode"]?.jsonPrimitive?.intOrNull
                ?: obj["statusCode"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: httpCode
            val details = obj["details"]?.jsonPrimitive?.contentOrNull
                ?: obj["hint"]?.jsonPrimitive?.contentOrNull

            BackendApiException(message = msg, code = code, statusCode = statusCode, details = details)
        } catch (_: Exception) {
            BackendApiException(
                message = rawBody.takeIf { it.isNotBlank() && it.length < 300 } ?: statusMessage.ifBlank { "HTTP $httpCode" },
                statusCode = httpCode
            )
        }
    }
}
