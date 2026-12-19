package dev.treequill.app.core

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

sealed class ParsedOAuthRedirect {
    data class AuthorizationCode(val code: String) : ParsedOAuthRedirect()
    data class ImplicitTokens(
        val accessToken: String,
        val refreshToken: String?,
        val expiresInSec: Long?
    ) : ParsedOAuthRedirect()
    data class Error(val message: String) : ParsedOAuthRedirect()
    data object EmptyAuthCallback : ParsedOAuthRedirect()
    data object Ignored : ParsedOAuthRedirect()
}

/**
 * Parses Supabase OAuth redirect URIs across both query (?code=...) and fragment (#access_token=...)
 * parameters without depending on Android framework Uri stubs, so JVM unit tests verify exact logic.
 */
object OAuthRedirectParser {

    fun parse(rawUri: String?): ParsedOAuthRedirect {
        if (rawUri.isNullOrBlank()) return ParsedOAuthRedirect.Ignored
        val uri = runCatching { URI(rawUri.trim()) }.getOrNull() ?: return ParsedOAuthRedirect.Ignored

        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()

        val params = LinkedHashMap<String, String>()
        parseParamString(uri.rawQuery, params)
        parseParamString(uri.rawFragment, params)

        val isCustomSchemeCallback = scheme == "dev.treequill.app" && host == "auth"
        val hasAuthParams = params.containsKey("code") ||
            params.containsKey("access_token") ||
            params.containsKey("error") ||
            params.containsKey("error_description")
        val isWebFallbackCallback = scheme == "https" && host == "treequill.pages.dev" && hasAuthParams

        if (!isCustomSchemeCallback && !isWebFallbackCallback) {
            return ParsedOAuthRedirect.Ignored
        }

        val err = params["error_description"]?.takeIf { it.isNotBlank() }
            ?: params["error"]?.takeIf { it.isNotBlank() }
        if (err != null) {
            return ParsedOAuthRedirect.Error("Google sign-in canceled or denied: $err")
        }

        val code = params["code"]?.takeIf { it.isNotBlank() }
        if (code != null) {
            return ParsedOAuthRedirect.AuthorizationCode(code)
        }

        val accessToken = params["access_token"]?.takeIf { it.isNotBlank() }
        if (accessToken != null) {
            return ParsedOAuthRedirect.ImplicitTokens(
                accessToken = accessToken,
                refreshToken = params["refresh_token"]?.takeIf { it.isNotBlank() },
                expiresInSec = params["expires_in"]?.toLongOrNull()
            )
        }

        return if (isCustomSchemeCallback) {
            ParsedOAuthRedirect.EmptyAuthCallback
        } else {
            ParsedOAuthRedirect.Ignored
        }
    }

    private fun parseParamString(raw: String?, dest: MutableMap<String, String>) {
        if (raw.isNullOrBlank()) return
        for (pair in raw.split('&')) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            val rawKey = if (idx >= 0) pair.substring(0, idx) else pair
            val rawVal = if (idx >= 0) pair.substring(idx + 1) else ""
            val key = decodePart(rawKey)
            val value = decodePart(rawVal)
            if (key.isNotBlank() && !dest.containsKey(key)) {
                dest[key] = value
            }
        }
    }

    private fun decodePart(value: String): String =
        runCatching { URLDecoder.decode(value, StandardCharsets.UTF_8.name()) }.getOrDefault(value)
}
