package com.pratham.cloudstorage.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// ── VaultdropColors — Redirected to Neo-Bauhaus tokens ────────────────
// Kept as an object so existing code referencing VaultdropColors.X compiles
// without a multi-file rename. All values now map to the canonical palette.
object VaultdropColors {
    val CreamPaper    = Canvas
    val FrostWhite    = Surface
    val ChalkGray     = SurfaceElevated
    val CharcoalInk   = Ink
    val PencilGray    = InkSecondary
    val Graphite      = InkSecondary
    val SoftSilver    = BorderDefault
    val SkyCrayon     = Midnight       // Primary action
    val CanaryBanner  = Amber          // Warning / attention
    val CoralSketch   = CoralFlame     // Accent / error
    val PeachSketch   = Amber
    val MintSketch    = FreshMint      // Success
    val LilacSketch   = Midnight       // Was purple, now unified
    val LimeSketch    = FreshMint
    val PeriwinkleSketch = IceBlue
    val PeachBlush    = IceBlue
    val DuckBillOrange = CoralFlame
}

// ── VaultdropTypography — Delegates to the shared ESCTypography ──────
val VaultdropTypography = ESCTypography

// ── Material3 Color Scheme — Maps to the canonical Neo-Bauhaus light ──
val VaultdropColorScheme = ESCLightColorScheme

// ── Theme Entry Point (delegates to ESCTheme) ────────────────────────
@Composable
fun VaultdropTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    ESCTheme(darkTheme = darkTheme, content = content)
}
