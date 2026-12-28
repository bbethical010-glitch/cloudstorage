package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ui_v2.components.ProblemText
import com.pratham.cloudstorage.ui_v2.components.RECORD_NOT_DELETED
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
import com.pratham.cloudstorage.SetupAgreement
import com.pratham.cloudstorage.setupAgreement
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
 * A cloud for someone under 18 shares none of it, and is not offered to: [NoCheckIns].
 */
@Composable
fun ControlPrivacyCardV2(age: AgeAnswers = AgeAnswers.ANSWERED) {
    if (age.state != SetupAgreement.State.ADULT) return NoCheckIns(age)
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
        // Android 13 and newer have a switch of their own for this.
        if (ControlPlane.pushIsAskedHere(context)) {
            var push by remember { mutableStateOf(ControlPlane.pushAgreed(context)) }
            GSwitchRow("Tell me when my cloud stops", push, { push = it; ControlPlane.answerPush(context, it) }, description = "Sends a push token, so that a notification can reach this phone.")
        }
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
            ProblemText("It couldn't be deleted now. Check your internet and try again.", RECORD_NOT_DELETED)
        }
    }
}

/** For someone under 18, and after a parent or guardian took their agreement back. Nothing here turns check-ins on. */
@Composable
private fun NoCheckIns(age: AgeAnswers) {
    val c = GraphiteTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val deleteFailed by ControlPlane.deleteFailed.collectAsState()
    var asking by remember { mutableStateOf(false) }
    var notSaved by remember { mutableStateOf(false) }
    var trying by remember { mutableStateOf(false) }
    // Read again after every answer and every try.
    val recordLeft = remember(age.state, deleteFailed, trying) { context.setupAgreement().deletePending }
    if (asking) GDialog(
        title = "Take back your agreement?",
        message = "This is for the parent or guardian. Your cloud turns off, and nobody can reach its files until a parent or guardian agrees again. " +
            "Any record of this phone at our service is deleted. The files stay on the drive.",
        confirmLabel = "Take it back", destructive = true,
        onDismiss = { asking = false }, onConfirm = { asking = false; notSaved = !age.onWithdraw() },
    )
    val withdrawn = age.state == SetupAgreement.State.WITHDRAWN
    Column {
        Text("What Enablit shares", style = EnablitTypographyV2.titleSmall, color = c.text)
        Text(
            if (withdrawn) "The agreement was taken back, so your cloud is off and nothing is sent. Your files are still on the drive. When you turn the cloud on, Enablit asks again who will use it."
            else "This phone doesn't check in with Enablit: no phone model, no push token and no data amounts are sent. While your cloud is on, our online service " +
                "uses the phone's code and internet address to connect people to it. Opening the app also asks whether your version is still supported, without saying " +
                "anything about you or this phone.\n\nWhen something goes wrong you can send a report. It goes only when you tap Send, shows you everything in it first, " +
                "doesn't say whose phone it is from, and is deleted after 90 days.",
            style = EnablitTypographyV2.bodySmall, color = c.text2
        )
        if (recordLeft) {
            Text("The record from this phone's earlier check-ins still has to be deleted. Enablit keeps trying by itself.",
                style = EnablitTypographyV2.bodySmall, color = c.text2, modifier = Modifier.padding(top = 8.dp))
            if (deleteFailed) ProblemText("It couldn't be deleted yet. Check your internet.", RECORD_NOT_DELETED)
            GButton("Try now", { trying = true; scope.launch { ControlPlane.agreementChanged(context); trying = false } }, style = GButtonStyle.Secondary,
                loading = trying, modifier = Modifier.padding(top = 8.dp))
        }
        if (notSaved) ProblemText("That couldn't be saved. Try again.", AppProblem("Couldn't save your answer", "SETUP_SAVE"))
        if (!withdrawn) GButton("Take back the agreement", { asking = true }, style = GButtonStyle.QuietDestructive, modifier = Modifier.padding(top = 8.dp))
    }
}
