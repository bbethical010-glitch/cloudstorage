package com.pratham.cloudstorage.ui_v2.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Shared with the computer app (desktop/build.gradle.kts, "sharedLook"): no Android here.

/**
 * Graphite Signal theme (owner decision 2026-12-14). Colours come from the generated [GraphiteColors]
 * (`design/tokens/graphite-signal.json`); screens read them through [GraphiteTheme.colors] so light and dark
 * both work. Never use raw `Color(0x…)` values outside this package.
 */
val LocalGraphiteColors = staticCompositionLocalOf { GraphiteLightColors }

object GraphiteTheme {
    val colors: GraphiteColors
        @Composable @ReadOnlyComposable get() = LocalGraphiteColors.current
}

/** The user's saved appearance choice. SYSTEM follows the phone's dark-theme setting. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Material 3 roles for stock components (buttons, fields, switches, dialogs), mapped from Graphite roles. */
fun graphiteColorScheme(c: GraphiteColors): ColorScheme {
    val scheme = if (c.isDark) darkColorScheme() else lightColorScheme()
    return scheme.copy(
        primary = c.primary,
        onPrimary = c.onPrimary,
        primaryContainer = c.primarySubtle,
        onPrimaryContainer = c.primaryText,
        inversePrimary = c.primaryText,
        secondary = c.secondary,
        onSecondary = c.onSecondary,
        secondaryContainer = c.surface2,
        onSecondaryContainer = c.text,
        tertiary = c.info,
        onTertiary = c.surface,
        tertiaryContainer = c.infoBg,
        onTertiaryContainer = c.info,
        background = c.bg,
        onBackground = c.text,
        surface = c.surface,
        onSurface = c.text,
        surfaceVariant = c.surface2,
        onSurfaceVariant = c.text2,
        surfaceTint = Color.Transparent,
        inverseSurface = c.text,
        inverseOnSurface = c.bg,
        error = c.error,
        onError = c.onError,
        errorContainer = c.errorBg,
        onErrorContainer = c.error,
        outline = c.controlBorder,
        outlineVariant = c.border,
        scrim = c.overlay,
    )
}

val GraphiteShapes = Shapes(
    extraSmall = RoundedCornerShape(GraphiteRadius.Button),
    small = RoundedCornerShape(GraphiteRadius.Button),
    medium = RoundedCornerShape(GraphiteRadius.Card),
    large = RoundedCornerShape(GraphiteRadius.Dialog),
    extraLarge = RoundedCornerShape(GraphiteRadius.Sheet),
)
