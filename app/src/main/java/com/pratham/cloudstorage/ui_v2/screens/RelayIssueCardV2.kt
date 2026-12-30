package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ui_v2.copy.ProblemCopy
import com.pratham.cloudstorage.ui_v2.copy.problem
import com.pratham.cloudstorage.ui_v2.copy.NoticeKind
import com.pratham.cloudstorage.ui_v2.components.FixCallbacks
import com.pratham.cloudstorage.ui_v2.components.ProblemCard
import com.pratham.cloudstorage.ui_v2.components.weather.rememberDeviceOnline

import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.*
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AndroidErrorCatalog
import com.pratham.cloudstorage.AndroidErrorKind
import com.pratham.cloudstorage.RelayDiagnostics
import com.pratham.cloudstorage.ServerService

/** Why the link doesn't work, and what still does. [onWifi]: its owner lets others on the same Wi-Fi reach this phone. */
internal fun AndroidErrorKind.problemNearby(onWifi: Boolean): ProblemCopy = problem().let {
    it.copy(why = it.why + when {
        !onWifi -> " Your cloud also works on the same Wi-Fi, without internet: tap Same Wi-Fi below."
        this == AndroidErrorKind.NO_INTERNET -> " For devices next to you any Wi-Fi will do, even one without internet."
        else -> " Devices on the same Wi-Fi can still open your files and send you some."
    })
}

/** Why your link is not working right now, or null while connected or stopped. */
@Composable
internal fun rememberConnectionIssue(isNodeRunning: Boolean): AndroidErrorKind? {
    val status by ServerService.tunnelStatusFlow.collectAsState()
    val diagnostics by RelayDiagnostics.state.collectAsState()
    return AndroidErrorCatalog.relayIssue(
        nodeRunning = isNodeRunning,
        status = status,
        category = diagnostics.lastExceptionMessage,
        dnsFailed = diagnostics.dnsError.isNotBlank(),
        deviceOnline = rememberDeviceOnline(),
    )
}

/** [onWifi]: whether others on the same Wi-Fi can reach this phone; null where nothing is said about it. */
@Composable
internal fun RelayIssueCardV2(issue: AndroidErrorKind, modifier: Modifier = Modifier, onWifi: Boolean? = null, onOpenSettings: (() -> Unit)? = null) {
    val status by ServerService.tunnelStatusFlow.collectAsState()
    val diagnostics by RelayDiagnostics.state.collectAsState()
    ProblemCard(
        copy = if (onWifi == null) issue.problem() else issue.problemNearby(onWifi),
        problem = AppProblem(issue.problem().title, "CONNECTION $issue ${diagnostics.lastExceptionMessage}".trim()),
        modifier = modifier.fillMaxWidth(),
        details = listOf(status.name, diagnostics.lastExceptionMessage, diagnostics.dnsError).filter { it.isNotBlank() }.joinToString(" · "),
        callbacks = FixCallbacks(onOpenAdvancedSettings = onOpenSettings),
    )
}
