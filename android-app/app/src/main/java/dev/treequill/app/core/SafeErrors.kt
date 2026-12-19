package dev.treequill.app.core

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class UserFacingException(message: String) : Exception(message)

class BackendApiException(
    message: String,
    val code: String? = null,
    val statusCode: Int? = null,
    val details: String? = null
) : Exception(message)

object SafeErrors {
    private val SAFE_REF_REGEX = Regex("^(PGRST\\d+|[0-9]{3}|[0-9A-Z]{5})$")
    private val NETWORK_REGEX = Regex(
        "failed to fetch|networkerror|unable to resolve host|failed to connect|timed out|timeout|software caused connection abort|reset by peer",
        RegexOption.IGNORE_CASE
    )
    private val COL_NOT_EXIST_REGEX = Regex("column .* does not exist", RegexOption.IGNORE_CASE)
    private val FN_NOT_EXIST_REGEX = Regex("function .* does not exist", RegexOption.IGNORE_CASE)

    fun isNetworkError(error: Throwable?): Boolean {
        if (error == null) return false
        if (error is UnknownHostException || error is SocketTimeoutException || error is ConnectException || error is SSLException) {
            return true
        }
        val msg = error.message.orEmpty()
        return (error is IOException && error !is BackendApiException) || NETWORK_REGEX.containsMatchIn(msg)
    }

    /**
     * Auth-specific message mapper (never tells users "Planting changes stay saved on device" during login/signup).
     */
    fun toAuthMessage(error: Throwable?): String {
        if (error == null) return "Could not sign in right now. Please try again."
        if (error is SocketTimeoutException || error.message.orEmpty().contains("timed out", ignoreCase = true)) {
            return "Server took too long to respond (timeout). Check your connection, try 'Continue with Google', or retry in a few seconds."
        }
        if (error is UnknownHostException || error.message.orEmpty().contains("Unable to resolve host", ignoreCase = true)) {
            return "Could not reach Supabase server (DNS failed). Check Wi-Fi/mobile data or disable restrictive carrier DNS."
        }
        if (error is ConnectException || error is SSLException) {
            return "Could not establish a secure connection to Supabase. Check your internet connection or VPN/firewall and retry."
        }
        if (isNetworkError(error)) {
            return "Network connection dropped before completing sign-in. Check Wi-Fi/mobile data and try again."
        }

        val apiErr = error as? BackendApiException
        val combined = listOfNotNull(error.message, apiErr?.details, apiErr?.code)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        val lower = combined.lowercase()
        val status = apiErr?.statusCode

        if (
            lower.contains("pkce_verifier_missing") ||
            lower.contains("code verifier") ||
            lower.contains("both auth code and code verifier")
        ) {
            return "Google sign-in session expired or did not match this device. Tap Continue with Google to try again."
        }
        if (lower.contains("signup_disabled") || lower.contains("signups not allowed")) {
            return "New account signups are currently disabled in Supabase Auth settings."
        }
        if (lower.contains("email_address_invalid") || lower.contains("unable to validate email")) {
            return "Supabase rejected that email address format. Check for typos and try again."
        }
        if (lower.contains("weak_password") || lower.contains("password should be at least")) {
            return "Password does not meet Supabase security requirements."
        }
        if (lower.contains("database error saving new user")) {
            return "Database update required. Run supabase/UPGRADE_DATABASE.sql in Supabase SQL Editor and retry."
        }
        if (status == 401 && !lower.contains("invalid login credentials") && !lower.contains("invalid_grant")) {
            return "Supabase rejected sign-in credentials or the project anon key (HTTP 401)."
        }
        if (status == 403) {
            return "Sign-in was blocked by Supabase permissions or email provider rules (HTTP 403)."
        }

        return toSafeMessage(error)
    }

    fun toSafeMessage(error: Throwable?): String {
        if (error == null) return "Something went wrong. Please try again."
        if (error is UserFacingException && !error.message.isNullOrBlank()) {
            return error.message!!
        }
        if (error is SocketTimeoutException) {
            return "Connection timed out. Planting changes stay safely saved on this device until connected."
        }
        if (isNetworkError(error)) {
            return "Network unavailable. Planting changes stay safely saved on this device until connected."
        }

        val apiErr = error as? BackendApiException
        val msg = error.message.orEmpty()
        val details = apiErr?.details.orEmpty()
        val code = apiErr?.code.orEmpty()
        val statusStr = apiErr?.statusCode?.toString().orEmpty()
        val raw = listOf(msg, details).filter { it.isNotBlank() }.joinToString(" ")
        val lower = listOf(raw, code, statusStr).filter { it.isNotBlank() }.joinToString(" ").lowercase()

        if (raw.isBlank() && code.isBlank() && statusStr.isBlank()) {
            return "Something went wrong. Please try again."
        }
        if (raw.contains("SUPABASE_NOT_CONFIGURED")) {
            return "Supabase URL and anon key are not configured yet."
        }
        if (raw.contains("PLAN_LIMIT_EXCEEDED")) {
            val idx = raw.indexOf("PLAN_LIMIT_EXCEEDED")
            val after = raw.substring(idx)
            val colonIdx = after.indexOf(':')
            return if (colonIdx != -1) {
                after.substring(colonIdx + 1).trim()
            } else {
                "This action exceeds your current plan limit. Upgrade in Billing to continue."
            }
        }
        if (raw.contains("OWNERSHIP_IMMUTABLE") || raw.contains("FORBIDDEN")) {
            return "You do not have permission to make that change."
        }
        if (raw.contains("NO_PLANTINGS")) {
            return "Upload at least one planting proof photo before issuing a certificate."
        }
        if (raw.contains("Invalid login credentials", ignoreCase = true) || raw.contains("invalid_grant", ignoreCase = true)) {
            return "Incorrect email or password."
        }
        if (raw.contains("Email not confirmed", ignoreCase = true)) {
            return "Please verify your email address using the link sent to your inbox before signing in."
        }
        if (raw.contains("User already registered", ignoreCase = true)) {
            return "An account with this email already exists. Try signing in instead."
        }
        if (lower.contains("email rate limit") || raw.contains("over_email_send_rate_limit")) {
            return "Email sending limit reached temporarily. Wait a few minutes before retrying."
        }
        if (lower.contains("rate limit") || statusStr == "429") {
            return "Too many requests. Please wait a minute before trying again."
        }
        if (
            lower.contains("jwt") ||
            lower.contains("invalid refresh token") ||
            lower.contains("not authenticated") ||
            statusStr == "401"
        ) {
            return "Your sign-in session expired. Please sign in again."
        }
        if (
            code == "PGRST204" ||
            code == "PGRST202" ||
            code == "42703" ||
            code == "42883" ||
            code == "42P01" ||
            lower.contains("schema cache") ||
            lower.contains("could not find the") ||
            COL_NOT_EXIST_REGEX.containsMatchIn(raw) ||
            FN_NOT_EXIST_REGEX.containsMatchIn(raw)
        ) {
            return "Database update required. Run supabase/UPGRADE_DATABASE.sql in Supabase SQL Editor and refresh."
        }
        if (lower.contains("bucket not found")) {
            return "Photo storage bucket is missing. Run supabase/UPGRADE_DATABASE.sql in Supabase SQL Editor."
        }
        if (lower.contains("exceeded the maximum allowed size") || lower.contains("payload too large") || statusStr == "413") {
            return "Photo exceeds the 5 MB upload limit. Choose a smaller photo or retake it."
        }
        if (lower.contains("mime") || (lower.contains("not supported") && lower.contains("type"))) {
            return "Unsupported image format. Capture with camera or choose JPEG, PNG, or WebP."
        }
        if (lower.contains("row-level security") || code == "42501" || lower.contains("unauthorized") || statusStr == "403") {
            if (lower.contains("storage") || lower.includesStorageHint() || statusStr == "403") {
                return "Photo upload or record change was blocked by storage permissions. Make sure migration 0009 is applied."
            }
            return "Action blocked by account or plan permissions."
        }
        if (code == "23505" || lower.contains("duplicate key")) {
            return "That username or identifier is already taken. Try another value."
        }
        if (code == "23514" || lower.contains("check constraint")) {
            return "One of the entered values violates a database rule. Check your inputs."
        }
        if (code == "22P02" || lower.contains("invalid input syntax")) {
            return "One of the submitted fields has an invalid format. Check date, species, and coordinates."
        }

        val safeRef = listOf(code, statusStr).firstOrNull { SAFE_REF_REGEX.matches(it) }
        return if (safeRef != null) {
            "Unable to complete the request right now. Please check your input and try again. (Ref: $safeRef)"
        } else {
            "Unable to complete the request right now. Please check your input and try again."
        }
    }

    private fun String.includesStorageHint(): Boolean =
        contains("bucket") || contains("unauthorized")
}
