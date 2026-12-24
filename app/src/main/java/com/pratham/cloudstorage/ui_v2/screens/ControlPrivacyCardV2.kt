package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ui_v2.components.ProblemText
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ControlPlane
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GDialog
import com.pratham.cloudstorage.ui_v2.components.graphite.GSwitchRow
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/**
 * What the app shares with the Enablit service, and the one optional part of it (shown inside More → Privacy).
 * The phone code (node ID), app and Android version, whether
 * notifications are on, a Firebase push token while notifications are allowed; never file names, contents or
 * passwords. Phone model only if the person turns it on, and a problem report only if they send one.
 */
@Composable
fun ControlPrivacyCardV2() {
    val c = GraphiteTheme.colors
    val context = LocalContext.current
    val share = remember { mutableStateOf(ControlPlane.shareDeviceDetails(context)) }
    val flow = remember { ControlPlane.stateFlow(context) }
    val state by flow.collectAsState()
    val scope = rememberCoroutineScope()
    var forgotten by remember { mutableStateOf(ControlPlane.forgotten(context)) }
    var asking by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    if (asking) {
        GDialog(
            title = "Delete this phone's record?",
            message = "This deletes what the check-ins stored: this phone's code, app and Android version, push token and history. " +
                "The phone stops checking in, so you will no longer be told when your cloud stops. While your cloud is on, " +
                "Enablit still uses the phone's code to find it. Your files, people and links stay as they are.",
            confirmLabel = "Delete",
            confirmLoading = deleting,
            destructive = true,
            onDismiss = { asking = false },
            onConfirm = {
                deleting = true
                scope.launch {
                    val deleted = ControlPlane.forget(context)
                    deleting = false
                    asking = false
                    failed = !deleted
                    forgotten = ControlPlane.forgotten(context)
                    share.value = ControlPlane.shareDeviceDetails(context)
                }
            }
        )
    }
    if (forgotten) {
        Column {
            Text("This phone's record was deleted", style = EnablitTypographyV2.titleSmall, color = c.text)
            Text(
                "What the check-ins stored is gone, and this phone no longer checks in. While your cloud is on, Enablit still uses " +
                    "the phone's code to find it. Opening the app still asks " +
                    "whether your version is supported, without saying anything about you or this phone. Turn check-ins on again " +
                    "to be told when your cloud stops.",
                style = EnablitTypographyV2.bodySmall,
                color = c.text2
            )
            GButton("Turn check-ins on", {
                forgotten = false
                scope.launch { ControlPlane.startCheckInsAgain(context) }
            }, style = GButtonStyle.Secondary, modifier = Modifier.padding(top = 8.dp))
        }
        return
    }
    Column {
        Text("What Enablit shares", style = EnablitTypographyV2.titleSmall, color = c.text)
        Text(
            "Every few hours this phone sends the Enablit service its phone code, app version, Android version and " +
                "whether notifications are on. It also says how much data went straight to your other devices and how much " +
                "went through our servers, as amounts only. It gets notices back, such as “time for an update”. While " +
                "notifications are allowed it also sends a push token (through Google Firebase) so you can be told " +
                "when your cloud stops. Opening the app also asks whether your version is still supported, without saying " +
                "anything about you or this phone. File names, contents and passwords are never sent.\n\nWhen something goes " +
                "wrong you can send a report. It goes only when you tap Send, shows you everything in it first, doesn't say whose " +
                "phone it is from, and is deleted after 90 days.",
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
        GButton("Delete this phone's record", { failed = false; asking = true }, style = GButtonStyle.QuietDestructive, modifier = Modifier.padding(top = 8.dp))
        if (failed) {
            ProblemText("It couldn't be deleted now. Check your internet and try again.", AppProblem("Couldn't delete this phone's record", "SERVICE_FORGET"))
        }
    }
}
