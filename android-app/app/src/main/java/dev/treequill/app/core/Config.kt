package dev.treequill.app.core

import android.content.Context
import dev.treequill.app.BuildConfig
import dev.treequill.app.data.PlanTier
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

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

data class BillingRuntimeConfig(
    val stripeProMonthly: String,
    val stripeProYearly: String,
    val stripeTeamMonthly: String,
    val stripeTeamYearly: String,
    val stripePortalUrl: String,
    val razorpayEnabled: Boolean,
    val razorpayProLink: String,
    val razorpayTeamLink: String
)

/**
 * Pure Kotlin helpers for Play Store product mapping and Stripe/Razorpay checkout URL construction.
 */
object BillingUrlHelper {
    const val PLAY_PRO_MONTHLY = "treequill_pro_monthly"
    const val PLAY_PRO_YEARLY = "treequill_pro_yearly"
    const val PLAY_TEAM_MONTHLY = "treequill_team_monthly"
    const val PLAY_TEAM_YEARLY = "treequill_team_yearly"

    val ALL_PLAY_SUBSCRIPTION_IDS = listOf(
        PLAY_PRO_MONTHLY,
        PLAY_PRO_YEARLY,
        PLAY_TEAM_MONTHLY,
        PLAY_TEAM_YEARLY
    )

    fun resolvePlanTierFromPlayProduct(productId: String): PlanTier =
        if (productId.lowercase().contains("team")) PlanTier.TEAM else PlanTier.PRO

    fun buildStripeCheckoutUrl(baseUrl: String, userId: String, email: String): String? {
        val clean = baseUrl.trim()
        if (!clean.startsWith("https://") && !clean.startsWith("http://")) return null
        val sep = if (clean.contains("?")) "&" else "?"
        val params = buildList {
            if (userId.isNotBlank()) add("client_reference_id=${encode(userId)}")
            if (email.isNotBlank()) add("prefilled_email=${encode(email)}")
        }
        return if (params.isEmpty()) clean else "$clean$sep${params.joinToString("&")}"
    }

    fun buildRazorpayCheckoutUrl(baseUrl: String, userId: String, email: String, plan: PlanTier): String? {
        val clean = baseUrl.trim()
        if (!clean.startsWith("https://") && !clean.startsWith("http://")) return null
        val sep = if (clean.contains("?")) "&" else "?"
        val planStr = if (plan == PlanTier.TEAM) "team" else "pro"
        val params = buildList {
            if (userId.isNotBlank()) add("${encode("notes[user_id]")}=${encode(userId)}")
            add("${encode("notes[plan]")}=$planStr")
            if (email.isNotBlank()) add("${encode("prefill[email]")}=${encode(email)}")
        }
        return "$clean$sep${params.joinToString("&")}"
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())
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

    fun getBillingConfig(): BillingRuntimeConfig = BillingRuntimeConfig(
        stripeProMonthly = BuildConfig.STRIPE_PRO_MONTHLY_LINK.trim(),
        stripeProYearly = BuildConfig.STRIPE_PRO_YEARLY_LINK.trim(),
        stripeTeamMonthly = BuildConfig.STRIPE_TEAM_MONTHLY_LINK.trim(),
        stripeTeamYearly = BuildConfig.STRIPE_TEAM_YEARLY_LINK.trim(),
        stripePortalUrl = BuildConfig.STRIPE_PORTAL_URL.trim(),
        razorpayEnabled = BuildConfig.RAZORPAY_ENABLED,
        razorpayProLink = BuildConfig.RAZORPAY_PRO_LINK.trim(),
        razorpayTeamLink = BuildConfig.RAZORPAY_TEAM_LINK.trim()
    )

    fun saveCustomSupabaseConfig(context: Context, url: String, anonKey: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_URL, url.trim().trimEnd('/'))
            .putString(KEY_ANON, anonKey.trim())
            .apply()
    }
}
