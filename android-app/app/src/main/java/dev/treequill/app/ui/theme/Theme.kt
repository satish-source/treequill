package dev.treequill.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.treequill.app.core.AppThemeMode

/**
 * Treequill official brand palette matched to https://treequill.pages.dev:
 * Deep forest canopy green, warm paper off-white, and a single bright living-leaf accent.
 */
object TreequillColors {
    val ForestDark = Color(0xFF163020)       // --color-canopy
    val ForestAccent = Color(0xFF2E6F40)     // --color-moss (bright forest accent)
    val LeafMint = Color(0xFF74C69D)         // dark-mode primary leaf accent
    val LeafSoft = Color(0xFF52B788)         // dark-mode secondary leaf accent

    val PaperBg = Color(0xFFFAF9F6)          // --color-paper (warm off-white)
    val PaperSurface = Color(0xFFFFFFFF)     // --bg-surface
    val PaperSubtle = Color(0xFFF2EFE8)      // --color-paper-subtle

    val DarkBg = Color(0xFF111613)           // dark --bg-page
    val DarkSurface = Color(0xFF18201B)      // dark --bg-surface
    val DarkSubtle = Color(0xFF202B24)       // dark --bg-subtle

    val BarkAmber = Color(0xFFB45309)        // high-contrast amber warning in daylight
    val BarkWarm = Color(0xFF9C5A3C)         // --color-bark
    val BorderLight = Color(0xFFDBD7CC)      // --color-border-stone
    val BorderDark = Color(0xFF2C3A31)       // dark --border-color

    val TextLight = Color(0xFF1A211C)        // --text-primary
    val TextMutedLight = Color(0xFF4B584F)   // --text-secondary (WCAG AA/AAA in sunlight)
    val TextDark = Color(0xFFF1F4F0)         // dark --text-primary
    val TextMutedDark = Color(0xFFB5C2B8)    // dark --text-secondary

    val HeroStart = Color(0xFF163020)
    val HeroEnd = Color(0xFF2E6F40)
    val EmeraldGlow = Color(0xFF52B788)
    val ProGold = Color(0xFFD98A16)
    val ProGoldContainer = Color(0xFFFEF3C7)
}

private val LightColors = lightColorScheme(
    primary = TreequillColors.ForestDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE2F0E6),
    onPrimaryContainer = TreequillColors.ForestDark,
    secondary = TreequillColors.ForestAccent,
    onSecondary = Color.White,
    secondaryContainer = TreequillColors.PaperSubtle,
    onSecondaryContainer = TreequillColors.TextLight,
    tertiary = TreequillColors.BarkAmber,
    onTertiary = Color.White,
    background = TreequillColors.PaperBg,
    onBackground = TreequillColors.TextLight,
    surface = TreequillColors.PaperSurface,
    onSurface = TreequillColors.TextLight,
    surfaceVariant = TreequillColors.PaperSubtle,
    onSurfaceVariant = TreequillColors.TextMutedLight,
    outline = TreequillColors.BorderLight,
    error = Color(0xFFB91C1C),
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = TreequillColors.LeafMint,
    onPrimary = Color(0xFF0A1D12),
    primaryContainer = Color(0xFF1B3A26),
    onPrimaryContainer = TreequillColors.LeafMint,
    secondary = TreequillColors.LeafSoft,
    onSecondary = Color(0xFF0A1D12),
    secondaryContainer = TreequillColors.DarkSubtle,
    onSecondaryContainer = TreequillColors.TextDark,
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF2B1902),
    background = TreequillColors.DarkBg,
    onBackground = TreequillColors.TextDark,
    surface = TreequillColors.DarkSurface,
    onSurface = TreequillColors.TextDark,
    surfaceVariant = TreequillColors.DarkSubtle,
    onSurfaceVariant = TreequillColors.TextMutedDark,
    outline = TreequillColors.BorderDark,
    error = Color(0xFFFCA5A5),
    onError = Color(0xFF5C1111)
)

// Editorial Serif headlines paired with large, high-legibility SansSerif body copy for sunlight readability
private val TreequillTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.25).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 23.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

private tailrec fun Context.findThemeActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findThemeActivity()
    else -> null
}

@Composable
fun TreequillTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findThemeActivity() ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = !useDark
            controller.isAppearanceLightNavigationBars = !useDark
        }
    }
    MaterialTheme(
        colorScheme = if (useDark) DarkColors else LightColors,
        typography = TreequillTypography,
        content = content
    )
}
