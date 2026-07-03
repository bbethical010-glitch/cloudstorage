package com.pratham.cloudstorage.ui.theme

import androidx.compose.ui.graphics.Color

// Standardized Cream Paper Design Tokens
val CreamPaperCanvas        = Color(0xFFFAF8F5) // Base background
val CreamPaperSurface       = Color(0xFFF2EFE9) // Card & panel surface
val CreamPaperTextPrimary   = Color(0xFF2C2825) // Primary text
val CreamPaperTextSecondary = Color(0xFF8C857B) // Secondary text
val CreamPaperBorder        = Color(0xFFE5E0D8) // Borders

val DarkBackground get() = CreamPaperCanvas
val DarkSurface get() = CreamPaperSurface
val DarkPanel get() = CreamPaperSurface
val DarkDivider get() = CreamPaperBorder

val PrimaryBlue    = Color(0xFF6FC2FF)   // VaultdropColors.SkyCrayon
val SuccessGreen   = Color(0xFF22C55E)
val HighlightPurple = Color(0xFFA855F7)

val TextPrimary   get() = CreamPaperTextPrimary
val TextSecondary get() = CreamPaperTextSecondary
val TextTitle     get() = CreamPaperTextPrimary