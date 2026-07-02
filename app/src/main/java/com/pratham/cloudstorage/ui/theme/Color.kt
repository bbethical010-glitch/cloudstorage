package com.pratham.cloudstorage.ui.theme

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import androidx.compose.ui.graphics.Color
import com.pratham.cloudstorage.designsystem.Borders
import com.pratham.cloudstorage.designsystem.Color as DesignColor
import com.pratham.cloudstorage.designsystem.EsctTheme
import com.pratham.cloudstorage.VaultTheme

// Colors that maintain backward compatibility with existing usage
// but now derive from our design system tokens
val DarkBackground get() = if (VaultTheme.isDarkTheme) VaultdropColors.CreamPaper else DesignColor.Canvas
val DarkSurface get() = if (VaultTheme.isDarkTheme) VaultdropColors.FrostWhite else DesignColor.Surface
val DarkPanel get() = if (VaultTheme.isDarkTheme) VaultdropColors.ChalkGray else DesignColor.SurfaceMuted
val DarkDivider get() = if (VaultTheme.isDarkTheme) VaultdropColors.CharcoalInk else Borders.Color

val PrimaryBlue = DesignColor.Primary
val SuccessGreen = DesignColor.Success
val HighlightPurple = Color(0xFFA855F7) // Keeping this as it's not in our design system but was used before

val TextPrimary get() = if (VaultTheme.isDarkTheme) VaultdropColors.CharcoalInk else DesignColor.TextPrimary
val TextSecondary get() = if (VaultTheme.isDarkTheme) VaultdropColors.PencilGray else DesignColor.TextSecondary
val TextTitle get() = if (VaultTheme.isDarkTheme) VaultdropColors.FrostWhite else DesignColor.TextPrimary