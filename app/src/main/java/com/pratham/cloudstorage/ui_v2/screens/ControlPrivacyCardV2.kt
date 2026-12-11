package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ControlPlane
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard
import com.pratham.cloudstorage.ui_v2.theme.CharcoalMutedV2
import com.pratham.cloudstorage.ui_v2.theme.CharcoalV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitYellowV2
import com.pratham.cloudstorage.ui_v2.theme.SurfaceContainerHighestV2
import com.pratham.cloudstorage.ui_v2.theme.SurfaceContainerLowV2
import com.pratham.cloudstorage.ui_v2.theme.SurfaceContainerLowestV2
import java.text.DateFormat
import java.util.Date

/** What the app shares with the service operator, and the one optional part of it. */
@Composable
fun ControlPrivacyCardV2() {
    val context = LocalContext.current
    val share = remember { mutableStateOf(ControlPlane.shareDeviceDetails(context)) }
    val flow = remember { ControlPlane.stateFlow(context) }
    val state by flow.collectAsState()

    BrutalistCard(backgroundColor = SurfaceContainerLowestV2, shadowColor = CharcoalV2, shadowOffset = 4.dp) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(text = "SERVICE CHECK-IN", style = EnablitTypographyV2.titleMedium, color = CharcoalV2, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Every few hours this phone tells the service operator its node ID, app version, Android version " +
                    "and whether notifications are on, and receives notices such as \"update required\". " +
                    "While notifications are allowed it also sends a push token (via Google Firebase) so you can be told " +
                    "when your cloud stops. File names, contents and passwords are never sent.",
                style = EnablitTypographyV2.bodySmall,
                color = CharcoalMutedV2
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceContainerLowV2)
                    .border(1.5.dp, CharcoalV2)
                    .toggleable(value = share.value, role = Role.Switch) { checked ->
                        ControlPlane.setShareDeviceDetails(context, checked)
                        share.value = checked
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "ALSO SHARE PHONE MODEL", style = EnablitTypographyV2.labelSmall, color = CharcoalV2, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Manufacturer and model help the operator fix phone-specific problems. Off unless you turn it on.",
                        style = EnablitTypographyV2.bodySmall,
                        color = CharcoalMutedV2
                    )
                }
                Switch(
                    checked = share.value,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = CharcoalV2,
                        checkedTrackColor = EnablitYellowV2,
                        uncheckedThumbColor = CharcoalMutedV2,
                        uncheckedTrackColor = SurfaceContainerHighestV2
                    )
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            val current = state
            Text(
                text = when {
                    current == null || current.lastAttemptAt == 0L -> "Not checked in yet."
                    current.lastError == null -> "Last check-in: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(current.lastCheckinAt))
                    else -> "Last attempt failed (${current.lastError}). It retries automatically."
                },
                style = EnablitTypographyV2.bodySmall,
                color = CharcoalMutedV2
            )
        }
    }
}
