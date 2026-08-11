package com.pratham.cloudstorage.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object ESCColors {
    val Canvas = Color(0xFFFFFFEB)
    val DarkChambers = Color(0xFF1A1A1A)
    val PrimaryCTA = Color(0xFFF0D7FF)
    val Success = Color(0xFF034F46)
    val Warning = Color(0xFFFFA946)
}

object ESCSpacing {
    val Sp8 = 8.dp
    val Sp16 = 16.dp
    val Sp24 = 24.dp
    val Sp32 = 32.dp
    val Sp40 = 40.dp
    val Sp48 = 48.dp
    val Sp64 = 64.dp
}

object ESCRadius {
    val Small = 12.dp
    val Medium = 20.dp
    val Large = 32.dp
    val ExtraLarge = 40.dp
    val Pill = 9999.dp
}

val ESCColorScheme = lightColorScheme(
    primary = ESCColors.PrimaryCTA,
    onPrimary = ESCColors.DarkChambers,
    secondary = ESCColors.Success,
    onSecondary = ESCColors.Canvas,
    tertiary = ESCColors.Warning,
    onTertiary = ESCColors.DarkChambers,
    background = ESCColors.Canvas,
    onBackground = ESCColors.DarkChambers,
    surface = ESCColors.Canvas,
    onSurface = ESCColors.DarkChambers,
    surfaceVariant = ESCColors.PrimaryCTA,
    onSurfaceVariant = ESCColors.DarkChambers,
    outline = ESCColors.DarkChambers,
    outlineVariant = ESCColors.DarkChambers,
    error = ESCColors.Warning,
    onError = ESCColors.DarkChambers,
    inverseSurface = ESCColors.DarkChambers,
    inverseOnSurface = ESCColors.Canvas
)

val ESCTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 64.sp,
        lineHeight = 68.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 48.sp,
        lineHeight = 52.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 32.sp,
        lineHeight = 36.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp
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
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(32.dp),
    extraLarge = RoundedCornerShape(40.dp)
)

@Composable
fun ESCTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ESCColorScheme,
        typography = ESCTypography,
        shapes = ESCShapes,
        content = content
    )
}
