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

object TreequillColors {
    val ForestDark = Color(0xFF163020)
    val ForestAccent = Color(0xFF2E6F40)
    val LeafMint = Color(0xFF74C69D)
    val LeafSoft = Color(0xFF52B788)
    val PaperBg = Color(0xFFFAF9F6)
    val PaperSurface = Color(0xFFFFFFFF)
    val PaperSubtle = Color(0xFFF0EFEA)
    val DarkBg = Color(0xFF0B140E)
    val DarkSurface = Color(0xFF121F17)
    val DarkSubtle = Color(0xFF1A2B21)
    val BarkAmber = Color(0xFF9C5A3C)
    val BorderLight = Color(0xFFD9DFDA)
    val BorderDark = Color(0xFF263B2D)
    val TextLight = Color(0xFF111C15)
    val TextMutedLight = Color(0xFF4B5C50)
    val TextDark = Color(0xFFF1F5F2)
    val TextMutedDark = Color(0xFFA7B8AD)
    val HeroStart = Color(0xFF12281B)
    val HeroEnd = Color(0xFF245435)
    val EmeraldGlow = Color(0xFF2D9D61)
    val ProGold = Color(0xFFC88A1E)
    val ProGoldContainer = Color(0xFFFAF0D7)
}

private val LightColors = lightColorScheme(
    primary = TreequillColors.ForestDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7EADF),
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
    error = Color(0xFFB3261E),
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = TreequillColors.LeafSoft,
    onPrimary = Color(0xFF0A170F),
    primaryContainer = TreequillColors.ForestDark,
    onPrimaryContainer = TreequillColors.LeafMint,
    secondary = TreequillColors.LeafMint,
    onSecondary = Color(0xFF0A170F),
    secondaryContainer = TreequillColors.DarkSubtle,
    onSecondaryContainer = TreequillColors.TextDark,
    tertiary = Color(0xFFE09F7D),
    onTertiary = Color(0xFF27130B),
    background = TreequillColors.DarkBg,
    onBackground = TreequillColors.TextDark,
    surface = TreequillColors.DarkSurface,
    onSurface = TreequillColors.TextDark,
    surfaceVariant = TreequillColors.DarkSubtle,
    onSurfaceVariant = TreequillColors.TextMutedDark,
    outline = TreequillColors.BorderDark,
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410)
)

private val TreequillTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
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
