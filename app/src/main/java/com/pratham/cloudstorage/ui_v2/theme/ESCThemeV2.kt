package com.pratham.cloudstorage.ui_v2.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.core.view.WindowCompat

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

object ThemePreferences {
    const val PREFS_NAME = "enablit_appearance"
    private const val KEY_MODE = "theme_mode"

    fun read(context: Context): ThemeMode {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_MODE, null)
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    fun write(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_MODE, mode.name).apply()
    }
}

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

@Composable
fun EnablitThemeV2(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = if (dark) GraphiteDarkColors else GraphiteLightColors
    SystemBarAppearance(colors)
    CompositionLocalProvider(LocalGraphiteColors provides colors) {
        MaterialTheme(
            colorScheme = graphiteColorScheme(colors),
            typography = EnablitTypographyV2,
            shapes = GraphiteShapes,
        ) {
            CompositionLocalProvider(LocalContentColor provides colors.text, content = content)
        }
    }
}

/** Status- and navigation-bar icons follow the theme, so they stay readable in both. */
@Composable
private fun SystemBarAppearance(colors: GraphiteColors) {
    if (LocalInspectionMode.current) return
    val activity = LocalContext.current.findActivity() ?: return
    SideEffect {
        val window = activity.window
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            @Suppress("DEPRECATION")
            window.statusBarColor = colors.bg.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = colors.surface.toArgb()
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !colors.isDark
            isAppearanceLightNavigationBars = !colors.isDark
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
