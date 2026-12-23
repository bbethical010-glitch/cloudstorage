package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ui_v2.components.ReportProblemLink
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui_v2.components.FixCallbacks
import com.pratham.cloudstorage.ui_v2.components.ProblemCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherElement
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.copy.NoticeKind
import com.pratham.cloudstorage.ui_v2.copy.problem
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/**
 * Shows [content], or only the update screen while an update is required. The app's screens are left out rather than
 * covered: their dialogs and sheets are windows of their own and would sit on top of a cover. The cloud itself runs in
 * its service and is not touched.
 */
@Composable
fun UpdateGateV2(required: Boolean, updateScreen: @Composable () -> Unit, content: @Composable () -> Unit) {
    if (required) updateScreen() else content()
}

/** P5 "stop" screen: this version may no longer be used. The only ways on are updating and leaving the app. */
@Composable
fun UpdateRequiredScreenV2(
    versionName: String,
    opening: Boolean,
    failed: Boolean,
    /** Files being sent or received right now; updating would stop them. */
    filesMoving: Int,
    onUpdate: () -> Unit,
    onOpenStore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = GraphiteTheme.colors
    val copy = NoticeKind.UPDATE_REQUIRED.problem()
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        WeatherElement(copy.weather ?: WeatherState.Needs, size = 184.dp)
        Text(copy.title, style = EnablitTypographyV2.headlineLarge, color = c.text, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() })
        Text(copy.why, style = EnablitTypographyV2.bodyLarge, color = c.text2, textAlign = TextAlign.Center)
        if (filesMoving > 0) {
            Text(
                if (filesMoving == 1) "1 file is still moving. Let it finish first, or it stops when you update."
                else "$filesMoving files are still moving. Let them finish first, or they stop when you update.",
                style = EnablitTypographyV2.bodyLarge, color = c.text, textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(12.dp))
        GButton(copy.fix?.label ?: "Update Enablit", onUpdate, style = GButtonStyle.Primary, icon = Lucide.Download, loading = opening, fullWidth = true)
        if (failed) {
            Text("The update didn't start. Try again, or update from Google Play.", style = EnablitTypographyV2.bodyMedium, color = c.text,
                textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            GButton("Open Google Play", onOpenStore, style = GButtonStyle.Secondary, icon = Lucide.ExternalLink, fullWidth = true)
            ReportProblemLink(UPDATE_PROBLEM)
        }
        Text("You have version $versionName", style = EnablitTypographyV2.bodySmall, color = c.text2, textAlign = TextAlign.Center)
    }
}

private val UPDATE_PROBLEM = AppProblem("The update didn't start", "UPDATE_START")

/** A newer version that nobody has to take: what the Home card needs. */
class UpdateOfferV2(val opening: Boolean, val failed: Boolean, val onUpdate: () -> Unit, val onLater: () -> Unit)

@Composable
fun UpdateAvailableCardV2(offer: UpdateOfferV2, modifier: Modifier = Modifier) {
    val copy = NoticeKind.UPDATE_AVAILABLE.problem()
    ProblemCard(
        copy = copy,
        problem = UPDATE_PROBLEM.takeIf { offer.failed },
        modifier = modifier.fillMaxWidth(),
        why = if (offer.failed) "The update didn't start. Try again in a moment." else copy.why,
        callbacks = FixCallbacks(onUpdateApp = { if (!offer.opening) offer.onUpdate() }),
        secondaryLabel = "Later",
        onSecondary = offer.onLater,
    )
}
