package com.pratham.cloudstorage.ui_v2.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.core.view.WindowCompat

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
