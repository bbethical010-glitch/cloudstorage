package com.pratham.cloudstorage.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ── Semantic Color Tokens ──────────────────────────────────────────────
@Immutable
data class ESCColorTokens(
    val midnight: Color,
    val iceBlue: Color,
    val coralFlame: Color,
    val freshMint: Color,
    val amber: Color,
    val alertRed: Color,
    val canvas: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val ink: Color,
    val inkSecondary: Color,
    val inkSubtle: Color,
    val border: Color,
    val borderLight: Color
)

val LightESCColorTokens = ESCColorTokens(
    midnight = Midnight,
    iceBlue = IceBlue,
    coralFlame = CoralFlame,
    freshMint = FreshMint,
    amber = Amber,
    alertRed = AlertRed,
    canvas = Canvas,
    surface = Surface,
    surfaceElevated = SurfaceElevated,
    ink = Ink,
    inkSecondary = InkSecondary,
    inkSubtle = InkSubtle,
    border = BorderDefault,
    borderLight = BorderLight
)

val DarkESCColorTokens = ESCColorTokens(
    midnight = Midnight,
    iceBlue = IceBlue,
    coralFlame = CoralFlame,
    freshMint = FreshMint,
    amber = Amber,
    alertRed = AlertRed,
    canvas = DarkCanvas,
    surface = DarkSurface,
    surfaceElevated = DarkSurfaceElevated,
    ink = DarkInk,
    inkSecondary = DarkInkSecondary,
    inkSubtle = DarkInkSubtle,
    border = DarkBorder,
    borderLight = DarkBorder
)

val LocalESCColors = staticCompositionLocalOf { LightESCColorTokens }

// ── Spacing Tokens (8-point grid) ──────────────────────────────────────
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

// ── Corner Radius Tokens ───────────────────────────────────────────────
object ESCRadius {
    val XSmall: Dp = 4.dp
    val Small: Dp = 8.dp
    val Medium: Dp = 16.dp
    val Large: Dp = 24.dp
    val Pill: Dp = 9999.dp
}

// ── Motion Tokens ──────────────────────────────────────────────────────
object ESCMotion {
    const val MICRO_MS = 150
    const val STANDARD_MS = 250
    const val EMPHASIZED_MS = 450

    const val SPRING_DAMPING = 0.7f
    const val SPRING_STIFFNESS = 300f
    const val PRESS_SCALE = 0.96f

    fun <T> interactionSpring() = spring<T>(
        dampingRatio = SPRING_DAMPING,
        stiffness = SPRING_STIFFNESS
    )

    fun <T> gentleSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessLow
    )
}

// ── Material 3 Color Schemes ───────────────────────────────────────────
val ESCLightColorScheme = lightColorScheme(
    primary = Midnight,
    onPrimary = Color.White,
    primaryContainer = IceBlue,
    onPrimaryContainer = Midnight,
    secondary = FreshMint,
    onSecondary = Color.White,
    secondaryContainer = FreshMint.copy(alpha = 0.15f),
    onSecondaryContainer = Color(0xFF0D5C55),
    tertiary = CoralFlame,
    onTertiary = Color.White,
    tertiaryContainer = CoralFlame.copy(alpha = 0.15f),
    onTertiaryContainer = CoralFlame,
    background = Canvas,
    onBackground = Ink,
    surface = Surface,
    onSurface = Ink,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = InkSecondary,
    outline = BorderDefault,
    outlineVariant = BorderLight,
    error = AlertRed,
    onError = Color.White
)

val ESCDarkColorScheme = darkColorScheme(
    primary = IceBlue,
    onPrimary = Midnight,
    primaryContainer = Midnight,
    onPrimaryContainer = Color.White,
    secondary = FreshMint,
    onSecondary = Color.White,
    secondaryContainer = FreshMint.copy(alpha = 0.2f),
    onSecondaryContainer = FreshMint,
    tertiary = CoralFlame,
    onTertiary = Color.White,
    background = DarkCanvas,
    onBackground = DarkInk,
    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = DarkInkSecondary,
    outline = DarkBorder,
    error = AlertRed,
    onError = Color.White
)

val ESCShapes = Shapes(
    extraSmall = RoundedCornerShape(ESCRadius.XSmall),
    small = RoundedCornerShape(ESCRadius.Small),
    medium = RoundedCornerShape(ESCRadius.Medium),
    large = RoundedCornerShape(ESCRadius.Large),
    extraLarge = RoundedCornerShape(ESCRadius.Large)
)

@Composable
fun ESCTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ESCDarkColorScheme else ESCLightColorScheme
    val escColors = if (darkTheme) DarkESCColorTokens else LightESCColorTokens

    CompositionLocalProvider(
        LocalESCColors provides escColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ESCTypography,
            shapes = ESCShapes,
            content = content
        )
    }
}
