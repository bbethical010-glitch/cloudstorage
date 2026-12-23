package com.pratham.cloudstorage.ui_v2.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
