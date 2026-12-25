package dev.treequill.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.treequill.app.core.AppThemeMode

/**
 * Distinct Native Android Play-Store palette (Canopy Teal-Emerald & Mineral Mist),
 * intentionally refreshed apart from the website's warm cream-paper CSS.
 */
object TreequillColors {
    val ForestDark = Color(0xFF0B4D3E)
    val ForestAccent = Color(0xFF0F9D76)
    val LeafMint = Color(0xFF6EE7B7)
    val LeafSoft = Color(0xFF34D399)
    val PaperBg = Color(0xFFEFF5F3)
    val PaperSurface = Color(0xFFFFFFFF)
    val PaperSubtle = Color(0xFFE3ECE8)
    val DarkBg = Color(0xFF07110E)
    val DarkSurface = Color(0xFF0E1D19)
    val DarkSubtle = Color(0xFF152923)
    val BarkAmber = Color(0xFFD97706)
    val BorderLight = Color(0xFFD1DFD9)
    val BorderDark = Color(0xFF213C34)
    val TextLight = Color(0xFF0A1F1A)
    val TextMutedLight = Color(0xFF47635B)
    val TextDark = Color(0xFFECF7F3)
    val TextMutedDark = Color(0xFF96B8AE)
    val HeroStart = Color(0xFF093B30)
    val HeroEnd = Color(0xFF11765B)
    val EmeraldGlow = Color(0xFF10B981)
    val ProGold = Color(0xFFD98A16)
    val ProGoldContainer = Color(0xFFFEF3C7)
}

private val LightColors = lightColorScheme(
    primary = TreequillColors.ForestDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFF3E6),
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
    error = Color(0xFFDC2626),
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = TreequillColors.LeafSoft,
    onPrimary = Color(0xFF052019),
    primaryContainer = Color(0xFF114638),
    onPrimaryContainer = TreequillColors.LeafMint,
    secondary = TreequillColors.LeafMint,
    onSecondary = Color(0xFF052019),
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

// Clean modern geometric Android sans-serif hierarchy (distinct from web editorial serif)
private val TreequillTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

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
    MaterialTheme(
        colorScheme = if (useDark) DarkColors else LightColors,
        typography = TreequillTypography,
        content = content
    )
}
