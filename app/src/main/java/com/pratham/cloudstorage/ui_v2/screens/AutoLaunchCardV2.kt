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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AutoLaunchGuidance
import com.pratham.cloudstorage.BackgroundAccess
import com.pratham.cloudstorage.ui_v2.components.BrutalistButton
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard

/**
 * Shown on phones whose OEM blocks start-after-reboot unless "Auto launch" is allowed, once the
 * battery exemption is in place (one card at a time), until the owner confirms it is on.
 */
@Composable
fun AutoLaunchCardV2(isNodeRunning: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val family = remember { AutoLaunchGuidance.currentFamily() } ?: return
    val acknowledged = remember { mutableStateOf(AutoLaunchGuidance.isAcknowledged(context)) }
    if (!isNodeRunning || acknowledged.value || !BackgroundAccess.isExempt(context)) return

    val copy = NoticeKind.AUTO_LAUNCH.problem()
    ProblemCard(
        copy = copy,
        modifier = modifier.fillMaxWidth(),
        why = "${copy.why} ${AutoLaunchGuidance.steps(family)}",
        secondaryLabel = "It's on",
        onSecondary = {
            AutoLaunchGuidance.acknowledge(context)
            acknowledged.value = true
        },
    )
}
