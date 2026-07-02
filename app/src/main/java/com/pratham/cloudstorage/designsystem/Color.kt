package com.pratham.cloudstorage.designsystem

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import androidx.compose.ui.graphics.Color
import com.pratham.cloudstorage.designsystem.Borders
import com.pratham.cloudstorage.designsystem.EsctTheme
import com.pratham.cloudstorage.designsystem.Radius
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography
import com.pratham.cloudstorage.designsystem.Shadows
import com.pratham.cloudstorage.designsystem.Motion
import com.pratham.cloudstorage.designsystem.ZIndex
import com.pratham.cloudstorage.VaultTheme

/**
 * Easy Storage Cloud Design System Colors
 * Matches the values in /src/design-system/tokens.css
 */
object Color {
    /* ==============================================
       COLORS
       ============================================== */

    /* Canvas & Surfaces */
    val Canvas = Color(0xFFF4EFEA) /* Cream paper - base background */
    val Surface = VaultdropColors.FrostWhite /* Frost white - cards, panels */
    val SurfaceMuted = Color(0xFFF8F8F7) /* Chalk gray - subtle elevations */
    val SurfaceOverlay = Color(0xFFEBF9FF) /* Ice wash - overlays, highlights */

    /* Content */
    val TextPrimary = Color(0xFF383838) /* Charcoal ink - primary text */
    val TextSecondary = Color(0xFFA1A1A1) /* Pencil gray - secondary text */
    val TextMuted = Color(0xFF818181) /* Graphite - muted, hint text */
    val TextInverse = VaultdropColors.FrostWhite /* Frost white - text on dark surfaces */

    /* Primary Actions */
    val Primary = Color(0xFF6FC2FF) /* Sky crayon - primary CTA, links, accent */
    val PrimaryHover = Color(0xFF5CB2EF) /* Darker sky crayon - hover state */
    val PrimaryActive = Color(0xFF4AA3E0) /* Even darker - active state */
    val PrimaryMuted = Color(0x336FC2FF) /* 20% opacity - subtle accents */

    /* Accents & Highlights */
    val Accent = Color(0xFFFFDE00) /* Canary banner - highlights, selections */
    val AccentHover = Color(0xFFE6C800) /* Darker canary - hover */
    val AccentActive = Color(0xFFCCB200) /* Even darker - active */

    /* Semantic Colors */
    val Success = Color(0xFF38C1B0) /* Mint sketch - success states */
    val Warning = Color(0xFFF5B161) /* Peach sketch - warnings */
    val Error = Color(0xFFF38E84) /* Coral sketch - errors, destructive */
    val Info = Color(0xFFB291DE) /* Lilac sketch - informational */

    /* Permission Colors */
    val PermissionViewerBackground = Color(0xFFE3F2FD) /* Light blue */
    val PermissionViewerText = Color(0xFF1976D2) /* Blue */
    val PermissionContributorBackground = Color(0xFFE8F5E9) /* Light green */
    val PermissionContributorText = Color(0xFF388E3C) /* Green */
    val PermissionManagerBackground = Color(0xFFFFF3E0) /* Light orange */
    val PermissionManagerText = Color(0xFFEF6C00) /* Orange */
    val PermissionOwnerBackground = Color(0xFFF3E5F5) /* Light purple */
    val PermissionOwnerText = Color(0xFF6A1B9A) /* Purple */

    /* Expiration Colors */
    val ExpirationExpiredBackground = Color(0xFFFFCDD2)
    val ExpirationExpiredText = Color(0xFFB71C1C)
    val ExpirationExpiringSoonBackground = Color(0xFFFFCCBC)
    val ExpirationExpiringSoonText = Color(0xFFEF6C00)
    val ExpirationValidBackground = Color(0xFFE8F5E9)
    val ExpirationValidText = Color(0xFF388E3C)

    /* Neutral Spectrum */
    val Neutral0 = VaultdropColors.FrostWhite /* Frost white */
    val Neutral50 = Color(0xFFF8F8F7) /* Chalk gray */
    val Neutral100 = Color(0xFFEBF9FF) /* Ice wash */
    val Neutral200 = Color(0xFFF9FBE7) /* Notebook pale */
    val Neutral300 = Color(0xFFFDEDDA) /* Peach blush */
    val Neutral400 = Color(0xFFC0C0C0) /* Soft silver */
    val Neutral500 = Color(0xFFA1A1A1) /* Pencil gray */
    val Neutral600 = Color(0xFF818181) /* Graphite */
    val Neutral700 = Color(0xFF383838) /* Charcoal ink */
    val Neutral800 = Color(0xFF2B2A2A) /* Darker charcoal */
    val Neutral900 = Color(0xFF1F1E1E) /* Darkest */

    /* Border colors (reusing from Borders for consistency) */
    val Border = Borders.Color

    /**
     * Extension to convert Design System Color to Android Compose Color
     */
    fun Color.toAndroidColor(): androidx.compose.ui.graphics.Color = this
}