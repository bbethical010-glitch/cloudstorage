package com.pratham.cloudstorage

import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

object VaultTheme {
    var isDarkTheme by androidx.compose.runtime.mutableStateOf(true)

    val BgDeep    get() = if (isDarkTheme) Color(0xFF060A14) else Color(0xFFF1F5F9)
    val BgPrimary get() = if (isDarkTheme) Color(0xFF0B1220) else Color(0xFFE2E8F0)
    val BgSurface get() = if (isDarkTheme) Color(0xFF111827) else Color(0xFFFFFFFF)
    val BgCard    get() = if (isDarkTheme) Color(0xFF161E2E) else Color(0xFFF8FAFC)
    val BorderDefault get() = if (isDarkTheme) Color(0xFF1E293B) else Color(0xFFCBD5E1)
    val AccentBlue  = Color(0xFF3B82F6)
    val AccentGreen = Color(0xFF22C55E)
    val AccentRed   = Color(0xFFEF4444)
    val FolderGold  = Color(0xFFFBBF24)
    val TextPrimary get() = if (isDarkTheme) Color(0xFFE2E8F0) else Color(0xFF0F172A)
    val TextMuted   get() = if (isDarkTheme) Color(0xFF94A3B8) else Color(0xFF64748B)
    val TextHint    get() = if (isDarkTheme) Color(0xFF475569) else Color(0xFF94A3B8)
}
