package com.pratham.cloudstorage.ui.theme

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// ── Color Tokens ─────────────────────────────────────────────────
object VaultdropColors {
    val CreamPaper    = Color(0xFFFAF8F5)
    val FrostWhite    = Color(0xFFF2EFE9)
    val ChalkGray     = Color(0xFFFAF8F5)
    val CharcoalInk   = Color(0xFF2C2825)
    val PencilGray    = Color(0xFF8C857B)
    val Graphite      = Color(0xFF8C857B)
    val SoftSilver    = Color(0xFFE5E0D8)
    val SkyCrayon     = Color(0xFF6FC2FF)
    val CanaryBanner  = Color(0xFFFFDE00)
    val CoralSketch   = Color(0xFFF38E84)
    val PeachSketch   = Color(0xFFF5B161)
    val MintSketch    = Color(0xFF38C1B0)
    val LilacSketch   = Color(0xFFB291DE)
    val LimeSketch    = Color(0xFFB3C419)
    val PeriwinkleSketch = Color(0xFF7597EE)
    val PeachBlush    = Color(0xFFFDEDDA)
    val DuckBillOrange = Color(0xFFFF9538)
}

// ── Typography ────────────────────────────────────────────────────
val AeonikMono = FontFamily.Monospace
val InterFamily = FontFamily.SansSerif

val VaultdropTypography = Typography(
    // Body text — 14sp Inter
    bodyMedium = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.4.sp,
        letterSpacing = 0.28.sp
    ),
    // Body large — 16sp Inter
    bodyLarge = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 25.6.sp,
        letterSpacing = 0.32.sp
    ),
    // Caption / label — 11sp monospace uppercase
    labelSmall = TextStyle(
        fontFamily = AeonikMono,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 15.4.sp,
        letterSpacing = 0.22.sp
    ),
    // Section headings — 18sp Inter
    titleMedium = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 25.2.sp,
        letterSpacing = 0.36.sp
    ),
    // Screen titles — 24sp Inter bold
    headlineSmall = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 31.2.sp,
        letterSpacing = 0.48.sp
    ),
    // Large headings — 32sp Inter bold
    headlineMedium = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.4.sp,
        letterSpacing = 0.64.sp
    )
)

// ── Material3 Color Scheme ────────────────────────────────────────
val VaultdropColorScheme = lightColorScheme(
    background           = VaultdropColors.CreamPaper,
    surface              = VaultdropColors.FrostWhite,
    surfaceVariant       = VaultdropColors.ChalkGray,
    onBackground         = VaultdropColors.CharcoalInk,
    onSurface            = VaultdropColors.CharcoalInk,
    onSurfaceVariant     = VaultdropColors.Graphite,
    primary              = VaultdropColors.SkyCrayon,
    onPrimary            = VaultdropColors.CharcoalInk,
    secondary            = VaultdropColors.MintSketch,
    onSecondary          = VaultdropColors.CharcoalInk,
    tertiary             = VaultdropColors.LilacSketch,
    onTertiary           = VaultdropColors.CharcoalInk,
    error                = VaultdropColors.CoralSketch,
    onError              = VaultdropColors.CharcoalInk,
    outline              = VaultdropColors.CharcoalInk,
    outlineVariant       = VaultdropColors.SoftSilver,
    inverseSurface       = VaultdropColors.CharcoalInk,
    inverseOnSurface     = VaultdropColors.CreamPaper,
)

// ── Theme Entry Point ─────────────────────────────────────────────
@Composable
fun VaultdropTheme(
    darkTheme: Boolean = isSystemInDarkTheme(), // Kept the toggle infrastructure as requested
    content: @Composable () -> Unit
) {
    // Both modes use the cream paper palette
    MaterialTheme(
        colorScheme = VaultdropColorScheme,
        typography  = VaultdropTypography,
        content     = content
    )
}
