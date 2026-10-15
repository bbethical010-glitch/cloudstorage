package com.pratham.cloudstorage

import com.pratham.cloudstorage.ui.theme.Canvas
import com.pratham.cloudstorage.ui.theme.DarkCanvas
import com.pratham.cloudstorage.ui.theme.Surface
import com.pratham.cloudstorage.ui.theme.DarkSurface
import com.pratham.cloudstorage.ui.theme.Ink
import com.pratham.cloudstorage.ui.theme.InkSecondary
import com.pratham.cloudstorage.ui.theme.InkSubtle
import com.pratham.cloudstorage.ui.theme.BorderDefault
import com.pratham.cloudstorage.ui.theme.Midnight
import com.pratham.cloudstorage.ui.theme.FreshMint
import com.pratham.cloudstorage.ui.theme.AlertRed
import com.pratham.cloudstorage.ui.theme.Amber

import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * Global theme state singleton. All color getters now redirect to the
 * canonical Neo-Bauhaus tokens defined in `Color.kt`.
 */
object VaultTheme {
    var isDarkTheme by androidx.compose.runtime.mutableStateOf(false)

    // Neo-Bauhaus surfaces
    val BgDeep    get() = if (isDarkTheme) DarkCanvas else Canvas
    val BgPrimary get() = if (isDarkTheme) DarkCanvas else Canvas
    val BgSurface get() = if (isDarkTheme) DarkSurface else Surface
    val BgCard    get() = if (isDarkTheme) DarkSurface else Surface
    val BorderDefault get() = if (isDarkTheme) Color(0x1FFFFFFF) else com.pratham.cloudstorage.ui.theme.BorderDefault

    // Neo-Bauhaus accents
    val AccentBlue  = Midnight
    val AccentGreen = FreshMint
    val AccentRed   = AlertRed
    val FolderGold  = Amber

    // Neo-Bauhaus text
    val TextPrimary get() = if (isDarkTheme) Color(0xFFF5F4EF) else Ink
    val TextMuted   get() = if (isDarkTheme) Color(0x99F5F4EF) else InkSecondary
    val TextHint    get() = if (isDarkTheme) Color(0x66F5F4EF) else InkSubtle
}
