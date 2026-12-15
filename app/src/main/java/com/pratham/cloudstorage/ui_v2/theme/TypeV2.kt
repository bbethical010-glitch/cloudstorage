package com.pratham.cloudstorage.ui_v2.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.R

/** Graphite Signal type: Inter for the interface, IBM Plex Mono for sizes, speeds, times and IDs. */
val InterV2 = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

val PlexMonoV2 = FontFamily(
    Font(R.font.ibm_plex_mono_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_mono_medium, FontWeight.Medium)
)

private fun inter(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) = TextStyle(
    fontFamily = InterV2,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp
)

/**
 * Material roles mapped onto the Graphite scale (design/tokens/graphite-signal.json "type"):
 * display 32/700 · page heading 26/700 · section 20/600 · card heading 16/600 · body large 16 ·
 * body 14 · label 13/500 · caption 12. Nothing renders below 12 sp.
 */
val EnablitTypographyV2 = Typography(
    displayLarge = inter(32, 40, FontWeight.Bold, -0.3),
    displayMedium = inter(32, 40, FontWeight.Bold, -0.3),
    displaySmall = inter(26, 32, FontWeight.Bold, -0.2),
    headlineLarge = inter(26, 32, FontWeight.Bold, -0.2),
    headlineMedium = inter(20, 28, FontWeight.SemiBold, -0.1),
    headlineSmall = inter(18, 24, FontWeight.SemiBold),
    titleLarge = inter(20, 28, FontWeight.SemiBold, -0.1),
    titleMedium = inter(16, 22, FontWeight.SemiBold),
    titleSmall = inter(14, 20, FontWeight.SemiBold),
    bodyLarge = inter(16, 24, FontWeight.Normal),
    bodyMedium = inter(14, 20, FontWeight.Normal),
    bodySmall = inter(12, 16, FontWeight.Normal),
    labelLarge = inter(14, 20, FontWeight.SemiBold),
    labelMedium = inter(13, 18, FontWeight.Medium),
    labelSmall = inter(12, 16, FontWeight.Medium)
)

object GraphiteType {
    /** Sizes, speeds, timestamps and identifiers. */
    val technical = TextStyle(
        fontFamily = PlexMonoV2,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )

    /** Rare uppercase section identifiers (spec: use sparingly). */
    val microLabel = TextStyle(
        fontFamily = PlexMonoV2,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.8.sp
    )
}
