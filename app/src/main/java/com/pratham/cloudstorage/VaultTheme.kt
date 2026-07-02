package com.pratham.cloudstorage

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

object VaultTheme {
    var isDarkTheme by androidx.compose.runtime.mutableStateOf(true)

    // Using MotherDuck neo-brutalist theme for both modes to satisfy redesign requirements
    val BgDeep    get() = Color(0xFFF4EFEA) // Cream paper
    val BgPrimary get() = Color(0xFFF4EFEA) // Cream paper
    val BgSurface get() = VaultdropColors.FrostWhite // Frost white
    val BgCard    get() = VaultdropColors.FrostWhite // Frost white
    val BorderDefault get() = Color(0xFF383838) // Charcoal ink
    
    val AccentBlue  = Color(0xFF6FC2FF) // Sky crayon
    val AccentGreen = Color(0xFF38C1B0) // Mint sketch
    val AccentRed   = Color(0xFFF38E84) // Coral sketch
    val FolderGold  = Color(0xFFFFDE00) // Canary banner
    
    val TextPrimary get() = Color(0xFF383838) // Charcoal ink
    val TextMuted   get() = Color(0xFFA1A1A1) // Pencil gray
    val TextHint    get() = Color(0xFFC0C0C0) // Soft silver
}
