package com.pratham.cloudstorage.ui_v2.devices

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.OtherDevice
import com.pratham.cloudstorage.OtherDevicesActions
import com.pratham.cloudstorage.OtherDevicesState
import com.pratham.cloudstorage.SameWifi
import com.pratham.cloudstorage.WifiIdentity
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonSize
import com.pratham.cloudstorage.ui_v2.components.graphite.GCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GDivider
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorLevel
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconTile
import com.pratham.cloudstorage.ui_v2.components.graphite.GListCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GListRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GSectionHeader
import com.pratham.cloudstorage.ui_v2.components.graphite.GSwitchRow
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.screens.MorePage
import com.pratham.cloudstorage.ui_v2.screens.Page
import com.pratham.cloudstorage.ui_v2.screens.Words
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import kotlinx.coroutines.delay

/** A row that leads to [SameWifiPage], with what is on the Wi-Fi now. */
@Composable
internal fun SameWifiRow(state: OtherDevicesState, onOpen: () -> Unit) = GListRow("Same Wi-Fi", when (state.near.size) { 0 -> "Connect without internet"; 1 -> "${state.near.single().name} is here"; else -> "${state.near.size} devices are here" },
    leading = { GIconTile(Lucide.Wifi, GraphiteTheme.colors.tintGreen) }, lineMax = 1, onClick = onOpen)

/** The code of a device, for two people to compare. Read out letter by letter. */
@Composable
internal fun CodeBox(code: String, modifier: Modifier = Modifier) {
    val c = GraphiteTheme.colors; val shape = RoundedCornerShape(GraphiteRadius.Input)
    Row(modifier.fillMaxWidth().clip(shape).background(c.surface2).border(GraphiteStroke.Emphasis, c.outline, shape).semantics(mergeDescendants = true) { contentDescription = code.replace(" ", "").toList().joinToString(" ") }.padding(14.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Lucide.ShieldCheck, contentDescription = null, tint = c.text, modifier = Modifier.size(22.dp))
        Text(code, style = EnablitTypographyV2.titleLarge, color = c.text)
    }
}

/** Phones and computers on the same Wi-Fi: being found, and finding others (docs/production/SAME_WIFI.md). */
@Composable
fun SameWifiPage(state: OtherDevicesState, actions: OtherDevicesActions, shareCode: String, cloudOn: Boolean, onMeet: (String) -> Unit, onBack: () -> Unit) = Page(MorePage.SameWifi, onBack) {
    val c = GraphiteTheme.colors
    DisposableEffect(actions) { actions.lookAround(true); onDispose { actions.lookAround(false) } }
    Words("Connect phones and computers on the same Wi-Fi. Files go straight between them.")
    GCard(contentPadding = 12.dp) {
        val open = state.findable && state.door == SameWifi.Door.OPEN && shareCode.isNotBlank()
        GSwitchRow("Others can find this phone", state.findable, actions::setFindable, description = when {
            !state.findable -> "Off. Switch it on, and others here can see it. They still need a name and password."
            open -> "Shown as “${SameWifi.plainName(OtherDevice.Kind.PHONE, shareCode)}”, only on this Wi-Fi"
            state.door == SameWifi.Door.FAILED -> "This phone can't be found yet."
            cloudOn -> "In a moment"
            else -> "As soon as your cloud is on"
        })
        if (open) Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("This phone's code", style = EnablitTypographyV2.labelMedium, color = c.text)
            CodeBox(WifiIdentity.code(shareCode))
            Text("The other device shows a code before signing in. It has to be this one.", style = EnablitTypographyV2.bodySmall, color = c.text2)
        }
    }
    if (state.findable && state.door == SameWifi.Door.FAILED) GErrorCard(GErrorLevel.Nudge, "Others can't find this phone", "Check that it's on a Wi-Fi, then try again.",
        AppProblem("Others can't find this phone", "WIFI_DOOR"), fixLabel = "Try again", onFix = { actions.setFindable(true) })

    GSectionHeader("Found on this Wi-Fi")
    if (state.near.isEmpty()) {
        // It goes on looking, but doesn't say so for ever.
        var waited by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { delay(8_000); waited = true }
        Text(if (waited) "Nobody found yet" else "Looking around…", style = EnablitTypographyV2.bodyMedium, color = c.text, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    } else GListCard {
        state.near.forEachIndexed { index, one ->
            if (index > 0) GDivider()
            val line = when { one.signedIn -> "Yours, signed in"; one.known != null -> "Sign in again"; else -> "New here" }
            GListRow(one.name, line, leading = { GIconTile(one.kind.icon, c.tintBlue) }, dot = c.success, onClick = { onMeet(one.nodeId) }, onClickLabel = if (one.signedIn) "Open its files" else "Connect",
                trailing = if (one.signedIn) null else ({ GButton("Connect", { onMeet(one.nodeId) }, Modifier.padding(end = 12.dp).semantics { contentDescription = "Connect to ${one.name}" }, size = GButtonSize.Small) }))
        }
    }
    Words("Not there? Open this page on the other device too, and check that both use the same Wi-Fi. Some public Wi-Fi keeps devices apart.")
}
