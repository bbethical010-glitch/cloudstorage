package com.pratham.cloudstorage.ui_v2.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.R

/**
 * Enablit type (owner approved 2026-12-22): Space Grotesk, Enablit's earlier typeface, for headings, buttons, tabs and
 * large numbers; Inter for reading text; IBM Plex Mono only for real code (logs, support details).
 */
val SpaceGroteskV2 = FontFamily(
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_semibold, FontWeight.SemiBold),
    Font(R.font.space_grotesk_bold, FontWeight.Bold)
)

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

private fun grotesk(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) =
    inter(size, line, weight, tracking).copy(fontFamily = SpaceGroteskV2)

/**
 * Material roles mapped onto the Graphite scale (design/tokens/graphite-signal.json "type"):
 * display 32/700 · page heading 28/700 · section 20/600 · card heading 16/600 · body large 16 ·
 * body 14 · label 13/500 · caption 12. Nothing renders below 12 sp.
 */
val EnablitTypographyV2 = Typography(
    displayLarge = grotesk(32, 40, FontWeight.Bold, -0.6),
    displayMedium = grotesk(32, 40, FontWeight.Bold, -0.6),
    displaySmall = grotesk(28, 34, FontWeight.Bold, -0.5),
    headlineLarge = grotesk(28, 34, FontWeight.Bold, -0.5),
    headlineMedium = grotesk(20, 28, FontWeight.SemiBold, -0.1),
    headlineSmall = grotesk(18, 24, FontWeight.SemiBold),
    titleLarge = grotesk(20, 28, FontWeight.SemiBold, -0.1),
    titleMedium = grotesk(16, 22, FontWeight.SemiBold),
    titleSmall = grotesk(14, 20, FontWeight.SemiBold),
    bodyLarge = inter(16, 24, FontWeight.Normal),
    bodyMedium = inter(14, 20, FontWeight.Normal),
    bodySmall = inter(12, 16, FontWeight.Normal),
    labelLarge = grotesk(14, 20, FontWeight.SemiBold),
    labelMedium = grotesk(13, 18, FontWeight.Medium),
    labelSmall = grotesk(12, 16, FontWeight.Medium)
)

object GraphiteType {
    /** Sizes, speeds, counts, dates and links: Inter with figures of one width, so they do not jump as they change. */
    val technical = TextStyle(
        fontFamily = InterV2,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum"
    )

    /** Real code only: event lists and support details. */
    val code = TextStyle(
        fontFamily = PlexMonoV2,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )

    /** A large figure, such as a transfer's percentage. */
    val figure = TextStyle(
        fontFamily = SpaceGroteskV2,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.4).sp,
        fontFeatureSettings = "tnum"
    )
}
