package dev.treequill.app.core

import android.content.Context
import dev.treequill.app.BuildConfig

data class SupabaseRuntimeConfig(
    val url: String,
    val anonKey: String,
    val siteUrl: String
) {
    val isConfigured: Boolean
        get() {
            val u = url.trim().lowercase()
            val k = anonKey.trim().lowercase()
            if (u.isEmpty() || k.isEmpty()) return false
            if (u.contains("your-project-ref") || u.contains("example.supabase.co")) return false
            if (k.contains("replace-with") || k.contains("example-anon-key")) return false
            return u.startsWith("https://") || u.startsWith("http://")
        }
}

object Config {
    const val OAUTH_REDIRECT_URI = "dev.treequill.app://auth/callback"
    private const val PREF_NAME = "treequill_runtime_config"
    private const val KEY_URL = "supabase_url"
    private const val KEY_ANON = "supabase_anon_key"

    fun getSupabaseConfig(context: Context): SupabaseRuntimeConfig {
        val builtUrl = BuildConfig.SUPABASE_URL.trim().trimEnd('/')
        val builtAnon = BuildConfig.SUPABASE_ANON_KEY.trim()
        val site = BuildConfig.SITE_URL.trim().trimEnd('/').ifEmpty { "https://treequill.pages.dev" }

        val built = SupabaseRuntimeConfig(builtUrl, builtAnon, site)
        if (built.isConfigured) return built

        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val savedUrl = prefs.getString(KEY_URL, "")?.trim()?.trimEnd('/').orEmpty()
        val savedAnon = prefs.getString(KEY_ANON, "")?.trim().orEmpty()
        return SupabaseRuntimeConfig(savedUrl, savedAnon, site)
    }

    fun saveCustomSupabaseConfig(context: Context, url: String, anonKey: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_URL, url.trim().trimEnd('/'))
            .putString(KEY_ANON, anonKey.trim())
            .apply()
    }
}
