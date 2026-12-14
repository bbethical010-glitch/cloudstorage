package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.ui_v2.copy.problem
import com.pratham.cloudstorage.ui_v2.copy.NoticeKind
import com.pratham.cloudstorage.ui_v2.components.FixCallbacks
import com.pratham.cloudstorage.ui_v2.components.ProblemCard
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.BuildConfig
import com.pratham.cloudstorage.ControlPlane
import com.pratham.cloudstorage.ControlPolicy
import com.pratham.cloudstorage.ControlState
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard

/** The single most important notice from the operator's remote config, if any, with any extra text to show. */
internal data class ControlNotice(val kind: NoticeKind, val body: String? = null, val details: String? = null)

internal fun controlNoticeFor(state: ControlState, versionCode: Long, versionName: String, now: Long): ControlNotice? = when {
    state.blocked -> ControlNotice(NoticeKind.BLOCKED, details = "Blocked by the operator · version $versionName")
    !ControlPolicy.remoteAccessAllowed(state, now) -> ControlNotice(NoticeKind.REMOTE_PAUSED)
    ControlPolicy.updateRequired(state, versionCode) -> ControlNotice(NoticeKind.UPDATE_REQUIRED, details = "Version $versionName is older than the oldest supported version.")
    state.maintenanceBanner.isNotBlank() -> ControlNotice(NoticeKind.MAINTENANCE, body = state.maintenanceBanner)
    else -> null
}

@Composable
fun ControlNoticeCardV2(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val flow = remember { ControlPlane.stateFlow(context) }
    val state by flow.collectAsState()
    val notice = state?.let { controlNoticeFor(it, BuildConfig.VERSION_CODE.toLong(), BuildConfig.VERSION_NAME, System.currentTimeMillis()) } ?: return

    val copy = notice.kind.problem()
    ProblemCard(
        copy = copy,
        modifier = modifier.fillMaxWidth(),
        why = notice.body ?: copy.why,
        details = notice.details,
    )
}
