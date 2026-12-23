package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ControlPlane
import com.pratham.cloudstorage.ui_v2.components.graphite.GSwitchRow
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import java.text.DateFormat
import java.util.Date

/**
 * What the app shares with the Enablit service, and the one optional part of it (shown inside More → Privacy).
 * The disclosure is unchanged in substance: the phone code (node ID), app and Android version, whether
 * notifications are on, a Firebase push token while notifications are allowed; never file names, contents or
 * passwords. Phone model only if the person turns it on.
 */
@Composable
fun ControlPrivacyCardV2() {
    val c = GraphiteTheme.colors
    val context = LocalContext.current
    val share = remember { mutableStateOf(ControlPlane.shareDeviceDetails(context)) }
    val flow = remember { ControlPlane.stateFlow(context) }
    val state by flow.collectAsState()
    Column {
        Text("What Enablit shares", style = EnablitTypographyV2.titleSmall, color = c.text)
        Text(
            "Every few hours this phone sends the Enablit service its phone code, app version, Android version and " +
                "whether notifications are on, and gets notices back, such as “time for an update”. While " +
                "notifications are allowed it also sends a push token (through Google Firebase) so you can be told " +
                "when your cloud stops. Opening the app also asks whether your version is still supported, without saying " +
                "anything about you or this phone. File names, contents and passwords are never sent.",
            style = EnablitTypographyV2.bodySmall,
            color = c.text2
        )
        Spacer(Modifier.height(8.dp))
        GSwitchRow(
            label = "Also share my phone model",
            checked = share.value,
            onCheckedChange = { checked ->
                ControlPlane.setShareDeviceDetails(context, checked)
                share.value = checked
            },
            description = "The maker and model help fix problems on specific phones. Off unless you turn it on."
        )
        val current = state
        Text(
            when {
                current == null || current.lastAttemptAt == 0L -> "Hasn't checked in yet."
                current.lastError == null -> "Last check-in: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(current.lastCheckinAt))
                else -> "The last check-in didn't go through. It tries again by itself."
            },
            style = EnablitTypographyV2.bodySmall,
            color = c.text2
        )
    }
}
