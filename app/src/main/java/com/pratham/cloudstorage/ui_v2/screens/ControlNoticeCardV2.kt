package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.SystemUpdate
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
import com.pratham.cloudstorage.ui_v2.theme.CharcoalV2
import com.pratham.cloudstorage.ui_v2.theme.SurfaceContainerLowestV2

/** The single most important notice from the operator's remote config, if any. */
internal data class ControlNotice(val icon: ImageVector, val title: String, val body: String)

internal fun controlNoticeFor(state: ControlState, versionCode: Long, versionName: String, now: Long): ControlNotice? = when {
    state.blocked -> ControlNotice(
        Icons.Filled.Block,
        "BLOCKED BY THE OPERATOR",
        "The service operator has blocked this device from the shared relay. Files stay on this phone. Contact support if you think this is a mistake."
    )
    !ControlPolicy.remoteAccessAllowed(state, now) -> ControlNotice(
        Icons.Filled.PauseCircle,
        "REMOTE ACCESS PAUSED",
        "The operator has paused remote access for all phones, usually during an incident. Your files are safe and still work on your local network. It resumes automatically."
    )
    ControlPolicy.updateRequired(state, versionCode) -> ControlNotice(
        Icons.Filled.SystemUpdate,
        "UPDATE REQUIRED",
        "This version ($versionName) is older than the oldest version the operator supports. Install the latest version to keep remote access working."
    )
    state.maintenanceBanner.isNotBlank() -> ControlNotice(Icons.Filled.Campaign, "NOTICE", state.maintenanceBanner)
    else -> null
}

@Composable
fun ControlNoticeCardV2(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val flow = remember { ControlPlane.stateFlow(context) }
    val state by flow.collectAsState()
    val notice = state?.let { controlNoticeFor(it, BuildConfig.VERSION_CODE.toLong(), BuildConfig.VERSION_NAME, System.currentTimeMillis()) } ?: return

    BrutalistCard(
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        backgroundColor = SurfaceContainerLowestV2,
        shadowColor = CharcoalV2,
        shadowOffset = 4.dp
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(imageVector = notice.icon, contentDescription = null, tint = CharcoalV2)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = notice.title, color = CharcoalV2, fontWeight = FontWeight.Bold)
                Text(text = notice.body, color = CharcoalV2)
            }
        }
    }
}
