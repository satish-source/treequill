package dev.treequill.app.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
data class StoredAuthSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSec: Long,
    val userId: String,
    val email: String
)

enum class AppThemeMode(val storedValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromStored(value: String?): AppThemeMode =
            entries.firstOrNull { it.storedValue == value } ?: SYSTEM
    }
}

interface AuthSessionStorage {
    fun getSession(): StoredAuthSession?
    fun saveSession(session: StoredAuthSession)
    fun clearSession()
    fun savePkceVerifier(verifier: String)
    fun getPkceVerifier(): String?
    fun clearPkceVerifier()
    fun consumePkceVerifier(): String?
}

/**
 * Persists Supabase tokens encrypted with an AES-256-GCM key backed by AndroidKeyStore,
 * plus PKCE verifier state for OAuth sign-in via Chrome Custom Tabs.
 */
class SessionStore(context: Context) : AuthSessionStorage {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    companion object {
        private const val PREFS_NAME = "treequill_secure_session"
        private const val KEY_ALIAS = "treequill_session_aes_v1"
        private const val KEY_SESSION_CIPHERTEXT = "session_v1"
        private const val KEY_PKCE_VERIFIER = "pkce_verifier"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed_v1"
        private const val KEY_RECOVERY_NOTICE = "session_recovery_notice"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }

    @Synchronized
    override fun getSession(): StoredAuthSession? {
        val encoded = prefs.getString(KEY_SESSION_CIPHERTEXT, null)
        if (encoded.isNullOrBlank()) return null
        return try {
            val decryptedJson = decrypt(encoded)
            if (decryptedJson.isNullOrBlank()) {
                handleCorruptSession("Your saved login token could not be verified. Please sign in again.")
                null
            } else {
                json.decodeFromString<StoredAuthSession>(decryptedJson)
            }
        } catch (_: Exception) {
            handleCorruptSession("Your saved login token had to be reset after a device security key change. Please sign in again.")
            null
        }
    }

    @Synchronized
    override fun saveSession(session: StoredAuthSession) {
        val raw = json.encodeToString(session)
        val encrypted = encrypt(raw)
        prefs.edit()
            .putString(KEY_SESSION_CIPHERTEXT, encrypted)
            .remove(KEY_RECOVERY_NOTICE)
            .apply()
    }

    @Synchronized
    fun consumeSessionRecoveryNotice(): String? {
        val notice = prefs.getString(KEY_RECOVERY_NOTICE, null)
        if (notice != null) {
            prefs.edit().remove(KEY_RECOVERY_NOTICE).apply()
        }
        return notice
    }

    private fun handleCorruptSession(message: String) {
        prefs.edit()
            .remove(KEY_SESSION_CIPHERTEXT)
            .putString(KEY_RECOVERY_NOTICE, message)
            .apply()
    }

    @Synchronized
    override fun clearSession() {
        prefs.edit()
            .remove(KEY_SESSION_CIPHERTEXT)
            .remove(KEY_PKCE_VERIFIER)
            .apply()
    }

    override fun savePkceVerifier(verifier: String) {
        prefs.edit().putString(KEY_PKCE_VERIFIER, verifier).apply()
    }

    override fun getPkceVerifier(): String? = prefs.getString(KEY_PKCE_VERIFIER, null)

    override fun clearPkceVerifier() {
        prefs.edit().remove(KEY_PKCE_VERIFIER).apply()
    }

    override fun consumePkceVerifier(): String? {
        val v = prefs.getString(KEY_PKCE_VERIFIER, null)
        prefs.edit().remove(KEY_PKCE_VERIFIER).apply()
        return v
    }

    fun getThemeMode(): AppThemeMode = AppThemeMode.fromStored(prefs.getString(KEY_THEME_MODE, null))

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.storedValue).apply()
    }

    fun hasCompletedOnboarding(): Boolean = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)

    fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, completed).apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + cipherBytes.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String? {
        val raw = Base64.decode(encoded, Base64.NO_WRAP)
        if (raw.isEmpty()) return null
        val ivLen = raw[0].toInt() and 0xFF
        if (raw.size <= 1 + ivLen) return null
        val iv = raw.copyOfRange(1, 1 + ivLen)
        val cipherBytes = raw.copyOfRange(1 + ivLen, raw.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(cipherBytes)
        return String(plain, Charsets.UTF_8)
    }
}
