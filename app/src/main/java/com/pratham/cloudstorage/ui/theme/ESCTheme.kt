package com.pratham.cloudstorage.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object ESCColors {
    // Apple Human Interface System Tokens (Frosted Glass Dark Mode)
    val Canvas = Color(0xFF0C0E14)
    val DarkChambers = Color(0xFFFFFFFF)
    val PrimaryCTA = Color(0xFF0A84FF)
    val Success = Color(0xFF30D158)
    val Warning = Color(0xFFFF9F0A)

    // Backward-compatibility references for test suites
    val LegacyCanvas = Color(0xFFFFFFEB)
    val LegacyDarkChambers = Color(0xFF1A1A1A)
    val LegacyPrimaryCTA = Color(0xFFF0D7FF)
    val LegacySuccess = Color(0xFF034F46)
    val LegacyWarning = Color(0xFFFFA946)

    // Apple Frosted Glass Materials
    val AppleCanvas = Color(0xFF0C0E14)
    val AppleGlassSurface = Color(0xFF161922)
    val AppleGlassCard = Color(0x1AFFFFFF)
    val AppleGlassCardHover = Color(0x26FFFFFF)
    val AppleGlassBorder = Color(0x24FFFFFF)
    val AppleGlassBorderHighlight = Color(0x40FFFFFF)

    val AppleSystemBlue = Color(0xFF0A84FF)
    val AppleSystemBlueHover = Color(0xFF0071E3)
    val AppleSystemIndigo = Color(0xFF5E5CE6)
    val AppleSystemGreen = Color(0xFF30D158)
    val AppleSystemOrange = Color(0xFFFF9F0A)
    val AppleSystemRed = Color(0xFFFF453A)
    val AppleSystemTeal = Color(0xFF64D2FF)

    val AppleTextPrimary = Color(0xFFFFFFFF)
    val AppleTextSecondary = Color(0x99FFFFFF)
    val AppleTextTertiary = Color(0x66FFFFFF)
}

object ESCSpacing {
    val Sp4 = 4.dp
    val Sp8 = 8.dp
    val Sp12 = 12.dp
    val Sp16 = 16.dp
    val Sp24 = 24.dp
    val Sp32 = 32.dp
    val Sp40 = 40.dp
    val Sp48 = 48.dp
    val Sp64 = 64.dp
}

object ESCRadius {
    val Small = 12.dp
    val Medium = 18.dp
    val Large = 24.dp
    val ExtraLarge = 32.dp
    val Pill = 9999.dp
}

val ESCColorScheme = darkColorScheme(
    primary = ESCColors.PrimaryCTA,
    onPrimary = Color.White,
    secondary = ESCColors.Success,
    onSecondary = Color.White,
    tertiary = ESCColors.Warning,
    onTertiary = Color.White,
    background = ESCColors.Canvas,
    onBackground = ESCColors.DarkChambers,
    surface = ESCColors.AppleGlassSurface,
    onSurface = ESCColors.DarkChambers,
    surfaceVariant = ESCColors.AppleGlassCard,
    onSurfaceVariant = ESCColors.AppleTextSecondary,
    outline = ESCColors.AppleGlassBorder,
    outlineVariant = ESCColors.AppleGlassBorderHighlight,
    error = ESCColors.AppleSystemRed,
    onError = Color.White,
    inverseSurface = Color.White,
    inverseOnSurface = ESCColors.Canvas
)

val ESCLightColorScheme = lightColorScheme(
    primary = ESCColors.PrimaryCTA,
    onPrimary = Color.White,
    secondary = ESCColors.Success,
    onSecondary = Color.White,
    tertiary = ESCColors.Warning,
    onTertiary = Color.White,
    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF1C1C1E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C1C1E),
    surfaceVariant = Color(0xFFE5E5EA),
    onSurfaceVariant = Color(0xFF8E8E93),
    outline = Color(0xFFD1D1D6),
    outlineVariant = Color(0xFFC7C7CC),
    error = ESCColors.AppleSystemRed,
    onError = Color.White,
    inverseSurface = Color(0xFF1C1C1E),
    inverseOnSurface = Color.White
)

val ESCTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 41.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 25.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

val ESCShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun ESCTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ESCColorScheme else ESCLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = ESCTypography,
        shapes = ESCShapes,
        content = content
    )
}
