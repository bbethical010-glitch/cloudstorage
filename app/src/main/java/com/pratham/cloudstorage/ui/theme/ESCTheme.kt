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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ═══════════════════════════════════════════════════════════════════════
// NEO-BAUHAUS DESIGN SYSTEM — Easy Storage Cloud
// Bauhaus-grade structure & color discipline + Instamart-style motion
// ═══════════════════════════════════════════════════════════════════════

// ── Color tokens (semantic object for CompositionLocal) ────────────────
@Immutable
data class ESCColorTokens(
    val midnight: Color,
    val midnightDark: Color,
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
    val borderLight: Color,
    val borderHighlight: Color
)

val LightESCColorTokens = ESCColorTokens(
    midnight = Midnight,
    midnightDark = MidnightDark,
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
    borderLight = BorderLight,
    borderHighlight = BorderHighlight
)

val DarkESCColorTokens = ESCColorTokens(
    midnight = Midnight,
    midnightDark = MidnightDark,
    iceBlue = Color(0xFF3A6FA0),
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
    borderLight = Color(0x0DFFFFFF),
    borderHighlight = DarkBorderHighlight
)

val LocalESCColors = staticCompositionLocalOf { LightESCColorTokens }

// ── Legacy object for backward-compat with code referencing ESCColors ──
object ESCColors {
    // Neo-Bauhaus primary palette
    val Canvas = com.pratham.cloudstorage.ui.theme.Canvas
    val DarkChambers = Ink
    val PrimaryCTA = Midnight
    val Success = FreshMint
    val Warning = Amber

    // Backward-compatibility references for test suites
    val LegacyCanvas = Color(0xFFFFFFEB)
    val LegacyDarkChambers = Color(0xFF1A1A1A)
    val LegacyPrimaryCTA = Color(0xFFF0D7FF)
    val LegacySuccess = Color(0xFF034F46)
    val LegacyWarning = Color(0xFFFFA946)

    // Neo-Bauhaus surface tokens (replacing Apple Frosted Glass)
    val AppleCanvas = com.pratham.cloudstorage.ui.theme.Canvas
    val AppleGlassSurface = Surface
    val AppleGlassCard = IceBlue.copy(alpha = 0.3f)
    val AppleGlassCardHover = IceBlue.copy(alpha = 0.5f)
    val AppleGlassBorder = BorderDefault
    val AppleGlassBorderHighlight = BorderHighlight

    val AppleSystemBlue = Midnight
    val AppleSystemBlueHover = MidnightDark
    val AppleSystemIndigo = Midnight
    val AppleSystemGreen = FreshMint
    val AppleSystemOrange = Amber
    val AppleSystemRed = AlertRed
    val AppleSystemTeal = IceBlue

    val AppleTextPrimary = Ink
    val AppleTextSecondary = InkSecondary
    val AppleTextTertiary = InkSubtle
}

// ── Spacing tokens (8-point grid) ──────────────────────────────────────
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

// ── Corner radius tokens ───────────────────────────────────────────────
// Most cards and buttons: 16–24dp — soft, approachable.
// Sharp shapes reserved for decorative Bauhaus accents only.
object ESCRadius {
    val XSmall: Dp = 4.dp    // Decorative accents
    val Small: Dp = 8.dp     // Badges, small chips
    val Medium: Dp = 16.dp   // Buttons, input fields, small cards
    val Large: Dp = 24.dp    // Main cards, dialogs
    val Pill: Dp = 9999.dp   // Status pills, avatars, FAB
}

// ── Motion tokens ──────────────────────────────────────────────────────
// Spring-based everywhere. Compose: spring(dampingRatio=0.7f, stiffness=300f)
object ESCMotion {
    // Timing categories
    const val MICRO_MS = 150      // Button press, toggle
    const val STANDARD_MS = 250   // Card expand, sheet open, nav
    const val EMPHASIZED_MS = 450 // Full-screen transition, celebration

    // Default interaction spring
    const val SPRING_DAMPING = 0.7f
    const val SPRING_STIFFNESS = 300f

    // Press feedback scale (every tappable element scales to this on press)
    const val PRESS_SCALE = 0.96f

    // Stagger delay for list item entrances (ms between each item)
    const val LIST_STAGGER_MS = 35

    // Compose spring specs
    fun <T> interactionSpring() = spring<T>(
        dampingRatio = SPRING_DAMPING,
        stiffness = SPRING_STIFFNESS
    )

    fun <T> gentleSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessLow
    )

    fun <T> snappySpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
}

// ── Material 3 color scheme mapping ────────────────────────────────────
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
    tertiaryContainer = CoralFlame.copy(alpha = 0.12f),
    onTertiaryContainer = Color(0xFF7A2E22),
    background = Canvas,
    onBackground = Ink,
    surface = Surface,
    onSurface = Ink,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = InkSecondary,
    outline = BorderDefault,
    outlineVariant = BorderLight,
    error = AlertRed,
    onError = Color.White,
    errorContainer = AlertRed.copy(alpha = 0.12f),
    onErrorContainer = Color(0xFF7A1A23),
    inverseSurface = Ink,
    inverseOnSurface = Canvas
)

val ESCDarkColorScheme = darkColorScheme(
    primary = Midnight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1A3A5C),
    onPrimaryContainer = IceBlue,
    secondary = FreshMint,
    onSecondary = Color.White,
    secondaryContainer = FreshMint.copy(alpha = 0.2f),
    onSecondaryContainer = FreshMint,
    tertiary = CoralFlame,
    onTertiary = Color.White,
    tertiaryContainer = CoralFlame.copy(alpha = 0.2f),
    onTertiaryContainer = CoralFlame,
    background = DarkCanvas,
    onBackground = DarkInk,
    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = DarkInkSecondary,
    outline = DarkBorder,
    outlineVariant = Color(0x1AFFFFFF),
    error = AlertRed,
    onError = Color.White,
    errorContainer = AlertRed.copy(alpha = 0.2f),
    onErrorContainer = Color(0xFFFFB4AB),
    inverseSurface = Canvas,
    inverseOnSurface = Ink
)

// Legacy alias
val ESCColorScheme = ESCDarkColorScheme

// ── Shapes ─────────────────────────────────────────────────────────────
val ESCShapes = Shapes(
    extraSmall = RoundedCornerShape(ESCRadius.XSmall),
    small = RoundedCornerShape(ESCRadius.Small),
    medium = RoundedCornerShape(ESCRadius.Medium),
    large = RoundedCornerShape(ESCRadius.Large),
    extraLarge = RoundedCornerShape(ESCRadius.Large)
)

// ── Theme entry point ──────────────────────────────────────────────────
@Composable
fun ESCTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ESCDarkColorScheme else ESCLightColorScheme
    val escColors = if (darkTheme) DarkESCColorTokens else LightESCColorTokens

    androidx.compose.runtime.CompositionLocalProvider(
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
