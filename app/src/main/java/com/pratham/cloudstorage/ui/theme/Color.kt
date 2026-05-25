package com.pratham.cloudstorage.ui.theme

import androidx.compose.ui.graphics.Color

import com.pratham.cloudstorage.VaultTheme

val DarkBackground get() = if (VaultTheme.isDarkTheme) Color(0xFF0B1220) else Color(0xFFF1F5F9)
val DarkSurface get() = if (VaultTheme.isDarkTheme) Color(0xFF111827) else Color(0xFFFFFFFF)
val DarkPanel get() = if (VaultTheme.isDarkTheme) Color(0xFF1F2937) else Color(0xFFE2E8F0)
val DarkDivider get() = if (VaultTheme.isDarkTheme) Color(0xFF374151) else Color(0xFFCBD5E1)

val PrimaryBlue = Color(0xFF2563EB)
val SuccessGreen = Color(0xFF22C55E)
val HighlightPurple = Color(0xFFA855F7)

val TextPrimary get() = if (VaultTheme.isDarkTheme) Color(0xFFE5E7EB) else Color(0xFF0F172A)
val TextSecondary get() = if (VaultTheme.isDarkTheme) Color(0xFF9CA3AF) else Color(0xFF64748B)
val TextTitle get() = if (VaultTheme.isDarkTheme) Color(0xFFFFFFFF) else Color(0xFF0F172A)
