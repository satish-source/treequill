package dev.treequill.app.core

import android.content.Context
import android.os.Build
import dev.treequill.app.BuildConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URI
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

@Serializable
data class SanitizedCrashReport(
    val timestampIso: String,
    val versionName: String,
    val versionCode: Int,
    val sdkInt: Int,
    val exceptionClass: String,
    val message: String,
    val stackSummary: String
)

/**
 * Privacy-first crash reporter:
 * 1) Installs an UncaughtExceptionHandler that strips emails, JWT tokens, and coordinates.
 * 2) Persists the last crash report locally inside filesDir for user-initiated diagnostics sharing.
 * 3) Optionally uploads scrubbed crash events to Sentry on next launch when SENTRY_DSN is configured,
 *    while preserving Play Console Android Vitals native reporting.
 */
object CrashReporter {
    private const val CRASH_FILE_NAME = "last_crash_report.json"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val JWT_REGEX = Regex("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{4,}")
    private val BEARER_REGEX = Regex("Bearer\\s+[A-Za-z0-9._~+/-]+=*", RegexOption.IGNORE_CASE)
    private val COORD_REGEX = Regex("(-?\\d{1,3}\\.\\d{4,})")

    @Volatile
    private var installed = false

    fun install(context: Context, httpClient: OkHttpClient? = null) {
        if (installed) return
        installed = true
        val appContext = context.applicationContext
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val report = buildSanitizedReport(throwable)
                crashFile(appContext).writeText(json.encodeToString(report))
            }
            previousHandler?.uncaughtException(thread, throwable)
        }

        val dsn = BuildConfig.SENTRY_DSN.trim()
        if (dsn.isNotEmpty() && httpClient != null) {
            uploadPendingReportIfConfigured(appContext, dsn, httpClient)
        }
    }

    fun readLastCrashSummary(context: Context): SanitizedCrashReport? {
        val file = crashFile(context.applicationContext)
        if (!file.exists()) return null
        return try {
            json.decodeFromString<SanitizedCrashReport>(file.readText())
        } catch (_: Exception) {
            null
        }
    }

    fun clearLastCrashSummary(context: Context) {
        runCatching { crashFile(context.applicationContext).delete() }
    }

    fun buildSanitizedReport(throwable: Throwable): SanitizedCrashReport {
        val topFrames = throwable.stackTrace
            .take(15)
            .joinToString("\n") { frame ->
                "at ${frame.className}.${frame.methodName}(${frame.fileName ?: "Unknown"}:${frame.lineNumber})"
            }
        return SanitizedCrashReport(
            timestampIso = Instant.now().toString(),
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            sdkInt = Build.VERSION.SDK_INT,
            exceptionClass = throwable.javaClass.name,
            message = redactSensitiveText(throwable.message.orEmpty().take(280)),
            stackSummary = redactSensitiveText(topFrames)
        )
    }

    fun redactSensitiveText(raw: String): String {
        if (raw.isEmpty()) return ""
        return raw
            .replace(BEARER_REGEX, "Bearer [REDACTED]")
            .replace(JWT_REGEX, "[REDACTED_JWT]")
            .replace(EMAIL_REGEX, "[REDACTED_EMAIL]")
            .replace(COORD_REGEX, "[REDACTED_COORD]")
    }

    internal fun parseSentryEndpoint(dsn: String): Pair<String, String>? {
        return try {
            val uri = URI(dsn.trim())
            val publicKey = uri.userInfo?.substringBefore(":")?.takeIf { it.isNotBlank() } ?: return null
            val projectId = uri.path.trim('/').substringAfterLast('/').takeIf { it.isNotBlank() } ?: return null
            val portPart = if (uri.port != -1) ":${uri.port}" else ""
            val url = "${uri.scheme}://${uri.host}$portPart/api/$projectId/store/"
            val authHeader = "Sentry sentry_version=7, sentry_key=$publicKey, sentry_client=treequill-android/${BuildConfig.VERSION_NAME}"
            url to authHeader
        } catch (_: Exception) {
            null
        }
    }

    private fun uploadPendingReportIfConfigured(context: Context, dsn: String, httpClient: OkHttpClient) {
        val report = readLastCrashSummary(context) ?: return
        val endpoint = parseSentryEndpoint(dsn) ?: return
        Thread {
            runCatching {
                val payload = buildJsonObject {
                    put("event_id", UUID.randomUUID().toString().replace("-", ""))
                    put("timestamp", report.timestampIso)
                    put("platform", "java")
                    put("level", "fatal")
                    put("release", "dev.treequill.app@${report.versionName}+${report.versionCode}")
                    put("message", "${report.exceptionClass}: ${report.message}\n${report.stackSummary}")
                }.toString()
                val req = Request.Builder()
                    .url(endpoint.first)
                    .addHeader("X-Sentry-Auth", endpoint.second)
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                httpClient.newBuilder()
                    .callTimeout(6, TimeUnit.SECONDS)
                    .build()
                    .newCall(req)
                    .execute()
                    .use { resp ->
                        if (resp.isSuccessful) {
                            clearLastCrashSummary(context)
                        }
                    }
            }
        }.start()
    }

    private fun crashFile(context: Context): File = File(context.filesDir, CRASH_FILE_NAME)
}
