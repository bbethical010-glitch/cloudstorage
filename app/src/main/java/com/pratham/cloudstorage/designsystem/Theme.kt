package com.pratham.cloudstorage.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography as M3Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.pratham.cloudstorage.designsystem.Color
import androidx.compose.ui.graphics.Color as AndroidColor
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape

/**
 * Easy Storage Cloud Design System Theme
 * Provides access to our design tokens for use in Compose
 */
object EsctTheme {

    /**
     * Light color scheme based on our design tokens
     */
    val LightColors = lightColorScheme(
        primary = Color.Primary,
        onPrimary = Color.Surface,
        secondary = Color.Accent,
        onSecondary = Color.Surface,
        background = Color.Canvas,
        onBackground = Color.TextPrimary,
        surface = Color.Surface,
        onSurface = Color.TextPrimary,
        error = Color.Error,
        onError = Color.Surface
    )

    /**
     * Dark color scheme based on our design tokens
     */
    val DarkColors = darkColorScheme(
        primary = Color.Primary,
        onPrimary = Color.Surface,
        secondary = Color.Accent,
        onSecondary = Color.Surface,
        background = AndroidColor(0xFF121212), // Dark background
        onBackground = Color.TextPrimary,
        surface = AndroidColor(0xFF1E1E1E),   // Dark surface
        onSurface = Color.TextPrimary,
        error = Color.Error,
        onError = Color.Surface
    )

    /**
     * Main theme composable
     */
    @Composable
    fun EsctTheme(
        content: @Composable () -> Unit,
        darkTheme: Boolean = isSystemInDarkTheme()
    ) {
        val colors = if (darkTheme) DarkColors else LightColors

        MaterialTheme(
            colorScheme = colors,
            typography = androidx.compose.material3.Typography(),
            shapes = Shapes,
            content = content
        )
    }

    /**
     * Shapes based on our radius tokens
     */
    val Shapes = Shapes(
        small = RoundedCornerShape(Radius.XS),
        medium = RoundedCornerShape(Radius.MD),
        large = RoundedCornerShape(Radius.LG)
    )
}