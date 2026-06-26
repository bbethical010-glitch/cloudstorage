package com.pratham.cloudstorage.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography as M3Typography
import androidx.compose.runtime.Composable
import com.pratham.cloudstorage.designsystem.Color
import com.pratham.cloudstorage.designsystem.EsctTheme
import com.pratham.cloudstorage.designsystem.Motion
import com.pratham.cloudstorage.designsystem.Radius
import com.pratham.cloudstorage.designsystem.Shadows
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Borders
import com.pratham.cloudstorage.VaultTheme
import androidx.compose.foundation.shape.RoundedCornerShape

// Dark color scheme using our design system tokens
val DarkColorScheme = darkColorScheme(
    primary = Color.Primary,
    secondary = Color.Accent,
    tertiary = Color.Success,
    background = Color.Canvas,
    surface = Color.Surface,
    onPrimary = Color.TextPrimary,
    onSecondary = Color.TextPrimary,
    onTertiary = Color.TextPrimary,
    onBackground = Color.TextPrimary,
    onSurface = Color.TextPrimary,
    onSurfaceVariant = Color.TextSecondary,
    outline = Borders.Color,
    surfaceVariant = Color.SurfaceMuted
)

// Light color scheme using our design system tokens
val LightColorScheme = lightColorScheme(
    primary = Color.Primary,
    secondary = Color.Accent,
    tertiary = Color.Success,
    background = Color.Canvas,
    surface = Color.Surface,
    onPrimary = Color.TextPrimary,
    onSecondary = Color.TextPrimary,
    onTertiary = Color.TextPrimary,
    onBackground = Color.TextPrimary,
    onSurface = Color.TextPrimary,
    onSurfaceVariant = Color.TextSecondary,
    outline = Borders.Color,
    surfaceVariant = Color.SurfaceMuted
)

@Composable
fun CloudStorageTheme(
    useDarkTheme: Boolean = VaultTheme.isDarkTheme,
    content: @Composable () -> Unit
) {
    val colors = if (useDarkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colors,
        typography = M3Typography(),
        shapes = Shapes,
        content = content
    )
}

// Shapes based on our radius tokens
val Shapes = androidx.compose.material3.Shapes(
    small = RoundedCornerShape(Radius.XS),
    medium = RoundedCornerShape(Radius.SM),
    large = RoundedCornerShape(Radius.MD),
    extraLarge = RoundedCornerShape(Radius.LG)
)