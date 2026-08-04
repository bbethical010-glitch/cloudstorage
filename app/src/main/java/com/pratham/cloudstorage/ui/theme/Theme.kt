package com.pratham.cloudstorage.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.pratham.cloudstorage.VaultTheme

private val DarkColorScheme = darkColorScheme(
    primary = PremiumGold,
    secondary = Stone,
    tertiary = HighlightPurple,
    background = DeepSlate,
    surface = Stone,
    onPrimary = DeepSlate,
    onSecondary = FrostWhite,
    onTertiary = FrostWhite,
    onBackground = FrostWhite,
    onSurface = FrostWhite,
    onSurfaceVariant = FrostWhiteMuted,
    outline = GlassBorderLight,
    surfaceVariant = GlassBackgroundLight,
    error = DestructiveRed
)

private val LightColorScheme = lightColorScheme(
    primary = PremiumGold,
    secondary = LightPanel,
    tertiary = HighlightPurple,
    background = LightCanvas,
    surface = LightPanel,
    onPrimary = DeepSlate,
    onSecondary = DarkText,
    onTertiary = FrostWhite,
    onBackground = DarkText,
    onSurface = DarkText,
    onSurfaceVariant = MutedDarkText,
    outline = GlassBorderLight,
    surfaceVariant = LightPanel,
    error = DestructiveRed
)

@Composable
fun CloudStorageTheme(
    darkTheme: Boolean = VaultTheme.isDarkTheme || isSystemInDarkTheme(),
    dynamicColor: Boolean = false, // Liquid Glass relies on our specific palette
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.background.toArgb()
            window.navigationBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}