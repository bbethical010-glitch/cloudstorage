package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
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
import com.pratham.cloudstorage.ui_v2.theme.CharcoalV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitYellowV2
import com.pratham.cloudstorage.ui_v2.theme.SurfaceContainerLowestV2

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

    BrutalistCard(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = SurfaceContainerLowestV2,
        shadowColor = CharcoalV2,
        shadowOffset = 4.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(imageVector = Icons.Filled.RestartAlt, contentDescription = null, tint = CharcoalV2)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = "RESTART AFTER REBOOT", color = CharcoalV2, fontWeight = FontWeight.Bold)
                    Text(
                        text = "This phone only restarts apps after a reboot if you allow it. Without that, " +
                            "your cloud stays offline until you open the app. ${AutoLaunchGuidance.steps(family)}",
                        color = CharcoalV2
                    )
                }
            }
            BrutalistButton(
                text = "OPEN SETTINGS",
                onClick = { AutoLaunchGuidance.openSettings(context) },
                backgroundColor = EnablitYellowV2,
                textColor = CharcoalV2,
                shadowColor = CharcoalV2,
                icon = Icons.Filled.Settings,
                modifier = Modifier.fillMaxWidth()
            )
            BrutalistButton(
                text = "IT'S ON",
                onClick = {
                    AutoLaunchGuidance.acknowledge(context)
                    acknowledged.value = true
                },
                icon = Icons.Filled.Check,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
