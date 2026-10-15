package com.pratham.cloudstorage.ui.theme

import androidx.compose.ui.graphics.Color

// ── Neo-Bauhaus Design Tokens ──────────────────────────────────────────
// Warm off-white canvas, midnight blue primary, coral flame accent.
// Every color here is referenced through ESCColors or the Material 3
// color scheme — never hardcode hex values in screen code.

// Primary / Brand
val Midnight = Color(0xFF254B73)
val MidnightDark = Color(0xFF1A3A5C)

// Secondary
val IceBlue = Color(0xFFD9EAF7)
val IceBlueDark = Color(0xFFB8D4ED)

// Tertiary / Accent
val CoralFlame = Color(0xFFFF6B57)
val CoralFlameDark = Color(0xFFE85A47)

// Status — consistent everywhere, paired with icon + label (not color alone)
val FreshMint = Color(0xFF2EC4B6)       // Success / connected / completed
val Amber = Color(0xFFF2A541)           // Warning / attention / retrying
val AlertRed = Color(0xFFE63946)        // Error / failed / destructive

// Surfaces
val Canvas = Color(0xFFF5F4EF)          // App background — warm off-white
val Surface = Color(0xFFFFFFFF)         // Cards, sheets, modals on Canvas
val SurfaceElevated = Color(0xFFFAF9F6) // Slightly elevated surface

// Text / Ink
val Ink = Color(0xFF202A35)             // Primary text, bold accents, icons
val InkSecondary = Color(0xFF6B7280)    // Secondary text, captions
val InkSubtle = Color(0xFF9CA3AF)       // Placeholder, disabled text

// Borders & dividers
val BorderDefault = Color(0xFFE5E1D8)
val BorderLight = Color(0xFFF0EDE6)
val BorderHighlight = Color(0xFFD0C9BC)

// Dark mode equivalents — same hue relationships, inverted
val DarkCanvas = Color(0xFF202A35)
val DarkSurface = Color(0xFF254B73)
val DarkSurfaceElevated = Color(0xFF2C5A8A)
val DarkBorder = Color(0x1FFFFFFF)       // 12% white
val DarkBorderHighlight = Color(0x33FFFFFF) // 20% white
val DarkInk = Color(0xFFF5F4EF)          // Canvas color becomes text
val DarkInkSecondary = Color(0x99F5F4EF) // 60% Canvas
val DarkInkSubtle = Color(0x66F5F4EF)    // 40% Canvas

// ── Backward-compatibility aliases ─────────────────────────────────────
// Kept only so existing test suites compile. New code must use the named
// tokens above, never these legacy aliases.
val CreamPaperCanvas        = Canvas
val CreamPaperSurface       = Surface
val CreamPaperTextPrimary   = Ink
val CreamPaperTextSecondary = InkSecondary
val CreamPaperBorder        = BorderDefault

val DarkBackground get() = DarkCanvas
val DarkSurfaceCompat get() = DarkSurface
val DarkPanel get() = DarkSurface
val DarkDivider get() = DarkBorder

val PrimaryBlue    = Midnight
val SuccessGreen   = FreshMint
val HighlightPurple = CoralFlame   // Repurposed — was purple, now coral accent

val TextPrimary   get() = Ink
val TextSecondary get() = InkSecondary
val TextTitle     get() = Ink