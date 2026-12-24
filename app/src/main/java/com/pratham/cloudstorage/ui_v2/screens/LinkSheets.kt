package com.pratham.cloudstorage.ui_v2.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.HostReachability
import com.pratham.cloudstorage.JoinLinkContract
import com.pratham.cloudstorage.VaultRole
import com.pratham.cloudstorage.ui_v2.components.QrPicture
import com.pratham.cloudstorage.ui_v2.components.graphite.GBottomSheet
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GSegmented
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.GraphiteType

/** S09: "works in any browser" only when the cloud is really reachable online. */
internal fun HostReachability.linkLine(): String = when (this) {
    HostReachability.REACHABLE -> "Works in any browser"
    HostReachability.STARTING -> "Getting it ready…"
    else -> "Works once you're back online"
}

/** The address of this phone's files: as text to send or copy, and as a code to scan. */
@Composable
internal fun LinkSheet(link: String, shareCode: String, reachability: HostReachability, onCopy: () -> Unit, onDismiss: () -> Unit) {
    val c = GraphiteTheme.colors
    val context = LocalContext.current
    GBottomSheet(onDismiss, "Your link") {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Open it in any browser, then sign in. Or scan the code with another phone.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
            if (reachability != HostReachability.REACHABLE) Text("${reachability.linkLine()}.", style = EnablitTypographyV2.bodyMedium, color = c.text)
            QrPicture(JoinLinkContract.qrPayload(shareCode), Modifier.align(Alignment.CenterHorizontally))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(GraphiteRadius.Input)).background(c.surface2).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(link, style = GraphiteType.technical, color = c.text, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
                GIconButton(Lucide.Copy, "Copy your link", onCopy)
            }
            GButton("Send link", {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
                try { context.startActivity(Intent.createChooser(send, "Send your link").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                catch (e: ActivityNotFoundException) { DebugEventLogger.failure("LINK_SEND", e); onCopy() }
            }, Modifier.padding(end = 3.dp, bottom = 3.dp), style = GButtonStyle.Primary, icon = Lucide.Share2, fullWidth = true)
        }
    }
}

private val inviteRoles = listOf(VaultRole.Viewer to "Viewer", VaultRole.Editor to "Contributor", VaultRole.Manager to "Manager")
private const val CUSTOM = -1

internal fun inviteDuration(hours: Int): String = when {
    hours < 24 -> "$hours ${if (hours == 1) "hour" else "hours"}"
    hours % 24 == 0 -> "${hours / 24} ${if (hours / 24 == 1) "day" else "days"}"
    else -> "$hours hours"
}

/** Who can do what, and for how long. Same choices as before: three roles, five lengths or a custom one. */
@Composable
internal fun InviteSheet(onDismiss: () -> Unit, onCreate: (VaultRole, Int) -> Unit) {
    val c = GraphiteTheme.colors
    var role by remember { mutableStateOf<VaultRole>(VaultRole.Editor) }
    var preset by remember { mutableIntStateOf(24) }
    var customAmount by remember { mutableStateOf("3") }
    var customDays by remember { mutableStateOf(false) }
    val hours = if (preset != CUSTOM) preset else {
        val amount = customAmount.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
        if (customDays) amount * 24 else amount
    }
    GBottomSheet(onDismiss = onDismiss, title = "Invite someone") {
        Text("What can they do?", style = EnablitTypographyV2.titleSmall, color = c.text)
        GSegmented(inviteRoles, role, { role = it })
        Text(
            when (role) {
                VaultRole.Viewer -> "They can look at and download files."
                VaultRole.Editor -> "They can look at, download and add files."
                VaultRole.Manager -> "They can do everything: add, rename and delete."
                VaultRole.Owner -> "Everything, like you."
            },
            style = EnablitTypographyV2.bodySmall,
            color = c.text2
        )
        Text("How long does the link work?", style = EnablitTypographyV2.titleSmall, color = c.text)
        GSegmented(listOf(1 to "1 hour", 6 to "6 hours", 24 to "1 day"), preset, { preset = it })
        GSegmented(listOf(168 to "7 days", 720 to "30 days", CUSTOM to "Other"), preset, { preset = it })
        if (preset == CUSTOM) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                GTextField(
                    value = customAmount,
                    onValueChange = { v -> customAmount = v.filter(Char::isDigit).take(4) },
                    label = "How many",
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                GSegmented(listOf(false to "Hours", true to "Days"), customDays, { customDays = it }, Modifier.weight(1f))
            }
        }
        Text("The link works for ${inviteDuration(hours)}.", style = EnablitTypographyV2.bodySmall, color = c.text2)
        GButton("Make invite link", { onCreate(role, hours) }, style = GButtonStyle.Primary, icon = Lucide.Share2, fullWidth = true)
    }
}
