package com.pratham.cloudstorage.ui.theme

import androidx.compose.ui.graphics.Color
import com.pratham.cloudstorage.designsystem.Borders
import com.pratham.cloudstorage.designsystem.Color as DesignColor
import com.pratham.cloudstorage.designsystem.EsctTheme
import com.pratham.cloudstorage.VaultTheme

// Colors that maintain backward compatibility with existing usage
// but now derive from our design system tokens
val DarkBackground get() = if (VaultTheme.isDarkTheme) Color(0xFFF4EFEA) else DesignColor.Canvas
val DarkSurface get() = if (VaultTheme.isDarkTheme) Color(0xFFFFFFFF) else DesignColor.Surface
val DarkPanel get() = if (VaultTheme.isDarkTheme) Color(0xFF1F2937) else DesignColor.SurfaceMuted
val DarkDivider get() = if (VaultTheme.isDarkTheme) Color(0xFF374151) else Borders.Color

val PrimaryBlue = DesignColor.Primary
val SuccessGreen = DesignColor.Success
val HighlightPurple = Color(0xFFA855F7) // Keeping this as it's not in our design system but was used before

val TextPrimary get() = if (VaultTheme.isDarkTheme) Color(0xFFE5E7EB) else DesignColor.TextPrimary
val TextSecondary get() = if (VaultTheme.isDarkTheme) Color(0xFF9CA3AF) else DesignColor.TextSecondary
val TextTitle get() = if (VaultTheme.isDarkTheme) Color(0xFFFFFFFF) else DesignColor.TextPrimary