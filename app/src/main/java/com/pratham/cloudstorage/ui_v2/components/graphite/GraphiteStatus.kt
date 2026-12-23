package com.pratham.cloudstorage.ui_v2.components.graphite

import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ui_v2.components.ReportProblemLink
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.ui_v2.components.weather.rememberReduceMotion
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteColors
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.GraphiteType

/** Status kinds from the Graphite spec. Every kind always shows an icon and a word, never colour alone. */
enum class GStatus { Uploading, Downloading, Completed, Failed, Paused, Pending, Shared, Syncing, Offline, Online, Warning, Neutral }

/** Default word for each status (sentence case). Callers may pass a more specific word. */
fun GStatus.defaultLabel(): String = when (this) {
    GStatus.Uploading -> "Uploading"
    GStatus.Downloading -> "Downloading"
    GStatus.Completed -> "Completed"
    GStatus.Failed -> "Failed"
    GStatus.Paused -> "Paused"
    GStatus.Pending -> "Pending"
    GStatus.Shared -> "Shared"
    GStatus.Syncing -> "Syncing"
    GStatus.Offline -> "Offline"
    GStatus.Online -> "Online"
    GStatus.Warning -> "Needs review"
    GStatus.Neutral -> "Cancelled"
}

/** Maps a transfer's lifecycle onto a Graphite status. Pure, so it is unit-tested. */
fun TransferStatus.toGStatus(isDownload: Boolean): GStatus = when (this) {
    // One steady state while a file moves (see plainLabel): waits between chunks and the final check included.
    TransferStatus.ACTIVE, TransferStatus.WAITING, TransferStatus.VERIFYING -> if (isDownload) GStatus.Downloading else GStatus.Uploading
    TransferStatus.CANCEL_REQUESTED -> GStatus.Pending
    TransferStatus.COMPLETED -> GStatus.Completed
    TransferStatus.FAILED, TransferStatus.INTERRUPTED -> GStatus.Failed
    TransferStatus.CANCELLED -> GStatus.Neutral
    TransferStatus.NEEDS_REVIEW -> GStatus.Warning
    TransferStatus.PAUSED -> GStatus.Paused
}

internal data class StatusStyle(val container: Color, val content: Color, val icon: ImageVector)

internal fun GraphiteColors.statusStyle(status: GStatus): StatusStyle = when (status) {
    GStatus.Uploading -> StatusStyle(tintRed, text, Lucide.ArrowUp)
    GStatus.Downloading -> StatusStyle(tintBlue, text, Lucide.ArrowDown)
    GStatus.Completed -> StatusStyle(tintGreen, text, Lucide.Check)
    GStatus.Failed -> StatusStyle(errorBg, error, Lucide.X)
    GStatus.Paused -> StatusStyle(surface2, text, Lucide.Pause)
    GStatus.Pending -> StatusStyle(tintMustard, text, Lucide.Clock)
    GStatus.Shared -> StatusStyle(tintBlue, text, Lucide.Link)
    GStatus.Syncing -> StatusStyle(tintBlue, text, Lucide.RefreshCw)
    GStatus.Offline -> StatusStyle(surface2, text, Lucide.WifiOff)
    GStatus.Online -> StatusStyle(tintGreen, text, Lucide.CircleCheck)
    GStatus.Warning -> StatusStyle(tintMustard, text, Lucide.TriangleAlert)
    GStatus.Neutral -> StatusStyle(surface2, text, Lucide.CircleX)
}

@Composable
fun GStatusBadge(
    status: GStatus,
    modifier: Modifier = Modifier,
    label: String = status.defaultLabel(),
    /** Solid red, for the one file moving right now. */
    solid: Boolean = false,
    /** Off for a plain tag that is not a status, such as someone's role. */
    showIcon: Boolean = true,
) {
    val c = GraphiteTheme.colors
    val s = c.statusStyle(status).let { if (solid) it.copy(container = c.primary, content = c.onPrimary) else it }
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(s.container)
            .border(1.5.dp, c.outline, shape)
            .padding(start = if (showIcon) 7.dp else 9.dp, end = 9.dp, top = 4.dp, bottom = 4.dp)
            .clearAndSetSemantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (showIcon) Icon(s.icon, contentDescription = null, tint = s.content, modifier = Modifier.size(14.dp))
        Text(label, style = EnablitTypographyV2.labelMedium, color = s.content) // wraps rather than cutting words at large text
    }
}

/** Progress tones follow the transfer meaning: upload red, download blue, done green, failed red, paused grey. */
enum class GProgressTone { Upload, Download, Success, Error, Paused, Pending }

fun GStatus.progressTone(): GProgressTone = when (this) {
    GStatus.Uploading -> GProgressTone.Upload
    GStatus.Downloading, GStatus.Syncing, GStatus.Shared -> GProgressTone.Download
    GStatus.Completed, GStatus.Online -> GProgressTone.Success
    GStatus.Failed -> GProgressTone.Error
    GStatus.Pending, GStatus.Warning -> GProgressTone.Pending
    GStatus.Paused, GStatus.Offline, GStatus.Neutral -> GProgressTone.Paused
}

/**
 * Chunky outlined progress bar ([height] 12 dp, or 18 dp for the file moving now). [progress] in 0..1, or null for indeterminate. Reports progress to TalkBack; the
 * indeterminate sweep is replaced by a still segment when [reduceMotion] is true.
 */
@Composable
fun GProgressBar(
    progress: Float?,
    tone: GProgressTone,
    modifier: Modifier = Modifier,
    reduceMotion: Boolean = rememberReduceMotion(),
    height: Dp = 12.dp,
) {
    val c = GraphiteTheme.colors
    val fill = when (tone) {
        GProgressTone.Upload -> c.primary
        GProgressTone.Download -> c.info
        GProgressTone.Success -> c.success
        GProgressTone.Error -> c.error
        GProgressTone.Paused -> c.neutral
        GProgressTone.Pending -> c.warning
    }
    val shape = RoundedCornerShape(4.dp)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(c.surface)
            .border(GraphiteStroke.Emphasis, c.outline, shape)
            .semantics {
                progressBarRangeInfo = if (progress != null) ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f)
                else ProgressBarRangeInfo.Indeterminate
            }
    ) {
        if (progress != null) {
            val p = progress.coerceIn(0f, 1f)
            // A 2 dp edge closes the fill, except at the ends where the bar's own outline does it.
            if (p > 0f) Row(Modifier.fillMaxHeight().fillMaxWidth(p)) {
                Box(Modifier.weight(1f).fillMaxHeight().background(fill))
                if (p < 1f) Box(Modifier.width(GraphiteStroke.Emphasis).fillMaxHeight().background(c.outline))
            }
        } else {
            val segment = maxWidth * 0.3f
            if (reduceMotion) {
                // Still segment, fully visible, instead of a sweep.
                Box(Modifier.width(segment).fillMaxHeight().background(fill))
            } else {
                val t = rememberInfiniteTransition(label = "gprogress")
                val v by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "sweep")
                Box(Modifier.offset(x = (maxWidth + segment) * v - segment).width(segment).fillMaxHeight().background(fill))
            }
        }
    }
}

/** Error severity from the P5 rule: Quiet fixes itself, Nudge offers one fix, Stop blocks until acted on. */
enum class GErrorLevel { Quiet, Nudge, Stop }

/**
 * Error card (P5): what happened (title), why (one line), one fix the app can really perform. When the app is
 * fixing it itself ([selfFixing]) it shows progress instead of a button. Technical details stay behind
 * "Details for support". [problem] has no default on purpose: every error can be reported (docs/production/PROBLEM_REPORTS.md),
 * and only a card that is a tip or a notice passes null.
 */
@Composable
fun GErrorCard(
    level: GErrorLevel,
    title: String,
    why: String,
    problem: AppProblem?,
    modifier: Modifier = Modifier,
    fixLabel: String? = null,
    onFix: (() -> Unit)? = null,
    selfFixing: Boolean = false,
    supportDetails: String? = null,
    /** "Copy details for support": copies the details (the app has no other support channel yet). */
    onCopyDetails: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    val c = GraphiteTheme.colors
    val tint = when (level) {
        GErrorLevel.Quiet -> c.tintBlue
        GErrorLevel.Nudge -> c.tintMustard
        GErrorLevel.Stop -> c.tintRed
    }
    val icon = when (level) {
        GErrorLevel.Quiet -> Lucide.Info
        GErrorLevel.Nudge -> Lucide.TriangleAlert
        GErrorLevel.Stop -> Lucide.CircleAlert
    }
    var showDetails by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(GraphiteRadius.Card)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(GraphiteStroke.Emphasis, c.outline, shape)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GIconTile(icon, tint, size = 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = EnablitTypographyV2.titleMedium, color = c.text, modifier = Modifier.semantics { heading() })
                Text(why, style = EnablitTypographyV2.bodyMedium, color = c.text2)
            }
        }
        when {
            selfFixing -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GProgressBar(progress = null, tone = GProgressTone.Download)
                Text("Enablit is fixing this. No need to do anything.", style = EnablitTypographyV2.bodySmall, color = c.text2)
            }
            fixLabel != null && onFix != null -> GButton(
                text = fixLabel,
                onClick = onFix,
                style = if (level == GErrorLevel.Stop) GButtonStyle.Primary else GButtonStyle.Secondary,
                fullWidth = true
            )
        }
        if (secondaryLabel != null && onSecondary != null) {
            GButton(secondaryLabel, onSecondary, style = GButtonStyle.Tertiary, fullWidth = true)
        }
        if (supportDetails != null) {
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClickLabel = if (showDetails) "Hide details" else "Show details") { showDetails = !showDetails }
                    .semantics { stateDescription = if (showDetails) "Expanded" else "Collapsed" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(if (showDetails) Lucide.ChevronUp else Lucide.ChevronDown, contentDescription = null, tint = c.text2, modifier = Modifier.size(16.dp))
                Text("Details for support", style = EnablitTypographyV2.labelMedium, color = c.text2)
            }
            if (showDetails) {
                Text(
                    supportDetails,
                    style = GraphiteType.code,
                    color = c.text2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(GraphiteRadius.Input))
                        .background(c.surface2)
                        .padding(12.dp)
                )
                if (onCopyDetails != null) {
                    GButton("Copy details for support", onCopyDetails, style = GButtonStyle.Tertiary, size = GButtonSize.Small, icon = Lucide.Copy)
                }
            }
        }
        if (problem != null) ReportProblemLink(problem)
    }
}
