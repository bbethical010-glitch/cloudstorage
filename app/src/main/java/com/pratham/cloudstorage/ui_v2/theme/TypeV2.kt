package com.pratham.cloudstorage.ui_v2.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Shared with the computer app (desktop/build.gradle.kts, "sharedLook"): the font files are in FontsV2.kt.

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
