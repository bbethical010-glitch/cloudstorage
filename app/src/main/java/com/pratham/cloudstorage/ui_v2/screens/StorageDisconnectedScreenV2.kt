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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AndroidErrorKind
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorLevel
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherElement
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.copy.problem
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/**
 * P5 "stop" screen: the storage folder is gone (USB unplugged or Android took back access). The person can't use
 * Files until they act, so it is a calm full screen with the weather, one line of why and one main fix.
 * Same callbacks as before: choose the folder again, or try again.
 */
@Composable
fun StorageDisconnectedScreenV2(
    onSelectFolder: () -> Unit,
    onRetry: () -> Unit,
    lastKnownLocation: String = "Your storage folder",
    modifier: Modifier = Modifier,
    /** Stays over it: the way to the files on another device, which are still there. */
    top: (@Composable () -> Unit)? = null
) {
    val c = GraphiteTheme.colors
    val copy = AndroidErrorKind.STORAGE_ACCESS_LOST.problem()
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        top?.invoke()
        WeatherElement(WeatherState.NoFolder, size = 160.dp)
        Text(copy.title, style = EnablitTypographyV2.headlineLarge, color = c.text, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() })
        Text(copy.why, style = EnablitTypographyV2.bodyLarge, color = c.text2, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        GButton(copy.fix?.label ?: "Choose folder again", onSelectFolder, style = GButtonStyle.Primary, icon = Lucide.FolderOpen, fullWidth = true)
        GButton("Try again", onRetry, style = GButtonStyle.Secondary, icon = Lucide.RefreshCw, fullWidth = true)
        ReportProblemLink(AppProblem(copy.title, "STORAGE_GONE"))
        Spacer(Modifier.height(8.dp))
        GErrorCard(
            level = GErrorLevel.Quiet,
            title = "Tip",
            problem = null,
            why = "Keep a USB drive plugged in while your cloud is on, so your laptop can always open your files.",
            supportDetails = "Last place: $lastKnownLocation",
            modifier = Modifier.fillMaxWidth()
        )
    }
}
