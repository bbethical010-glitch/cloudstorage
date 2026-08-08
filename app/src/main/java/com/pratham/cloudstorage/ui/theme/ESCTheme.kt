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
    val LumenCream = Color(0xFFFFFFEB)
    val VastInk = Color(0xFF1A1A1A)
    val LumenStone = Color(0xFFE4E4D0)
    val Fog = Color(0xFF8A8A80)
    val LavenderWhisper = Color(0xFFF0D7FF)
    val ForestInk = Color(0xFF034F46)
    val EmberGlow = Color(0xFFFFA946)
    val PureWhite = Color(0xFFFFFFFF)
    val Error = Color(0xFFDC2626)
}

object ESCSpacing {
    val Sp8 = 8.dp
    val Sp16 = 16.dp
    val Sp24 = 24.dp
    val Sp32 = 32.dp
    val Sp40 = 40.dp
    val Sp48 = 48.dp
    val Sp56 = 56.dp
    val Sp64 = 64.dp
}

object ESCRadius {
    val Small = 8.dp
    val Medium = 12.dp
    val Large = 32.dp
    val ExtraLarge = 40.dp
    val Pill = 9999.dp
}

val ESCColorScheme = lightColorScheme(
    primary = ESCColors.LavenderWhisper,
    onPrimary = ESCColors.VastInk,
    secondary = ESCColors.ForestInk,
    onSecondary = ESCColors.LumenCream,
    tertiary = ESCColors.EmberGlow,
    onTertiary = ESCColors.VastInk,
    background = ESCColors.LumenCream,
    onBackground = ESCColors.VastInk,
    surface = ESCColors.PureWhite,
    onSurface = ESCColors.VastInk,
    surfaceVariant = ESCColors.LumenCream,
    onSurfaceVariant = ESCColors.Fog,
    outline = ESCColors.VastInk,
    outlineVariant = ESCColors.LumenStone,
    error = ESCColors.Error,
    onError = ESCColors.PureWhite,
    inverseSurface = ESCColors.VastInk,
    inverseOnSurface = ESCColors.LumenCream
)

val ESCTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 64.sp,
        lineHeight = 64.sp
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
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 32.sp,
        lineHeight = 36.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 20.sp,
        lineHeight = 30.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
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
    small = RoundedCornerShape(ESCRadius.Small),
    medium = RoundedCornerShape(ESCRadius.Medium),
    large = RoundedCornerShape(ESCRadius.Large),
    extraLarge = RoundedCornerShape(ESCRadius.ExtraLarge)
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
