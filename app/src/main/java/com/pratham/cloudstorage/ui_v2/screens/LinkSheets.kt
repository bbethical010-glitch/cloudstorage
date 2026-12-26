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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.HostReachability
import com.pratham.cloudstorage.JoinLinkContract
import com.pratham.cloudstorage.VaultRole
import com.pratham.cloudstorage.ui_v2.components.QrPicture
import com.pratham.cloudstorage.ui_v2.components.ReportProblemLink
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
import kotlinx.coroutines.launch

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

/** How inviting someone went. */
sealed interface Invited {
    /** [message] is what to send. [password] isn't in it. */
    data class Yes(val name: String, val password: String, val message: String) : Invited
    data class No(val why: String, val problem: AppProblem) : Invited
}

/** A name and what they can do; then the message to send, and the password to tell them. */
@Composable
internal fun InviteSheet(onDismiss: () -> Unit, onCreate: suspend (String, VaultRole) -> Invited) {
    val c = GraphiteTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf<VaultRole>(VaultRole.Editor) }
    var working by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Invited?>(null) }
    val made = result as? Invited.Yes
    if (made != null) GBottomSheet(onDismiss, "Send ${made.name} the invitation") {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("It has your link and says what to do. ${made.name} pastes it into Enablit, or opens the link in a browser.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(GraphiteRadius.Input)).background(c.surface2).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Password", style = EnablitTypographyV2.bodySmall, color = c.text2)
                SelectionContainer { Text(made.password, style = EnablitTypographyV2.titleMedium, color = c.text) }
            }
            Text("The password isn't in the invitation. Tell ${made.name} separately, for example in a call. You see it only now; under Sharing you can set a new one.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
            GButton("Send invitation", {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, made.message)
                try { context.startActivity(Intent.createChooser(send, "Send the invitation").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                catch (e: ActivityNotFoundException) { DebugEventLogger.failure("INVITE_SEND", e); result = Invited.No("This phone has no app to send it with.", AppProblem("Couldn't send the invitation", "INVITE_SEND")) }
            }, Modifier.padding(end = 3.dp, bottom = 3.dp), style = GButtonStyle.Primary, icon = Lucide.Share2, fullWidth = true)
            GButton("Done", onDismiss, fullWidth = true)
        }
    } else GBottomSheet(onDismiss, "Invite someone") {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GTextField(name, { name = it.take(64) }, "Their name", enabled = !working)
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
            (result as? Invited.No)?.let { no ->
                Text(no.why, style = EnablitTypographyV2.bodyMedium, color = c.primaryText)
                ReportProblemLink(no.problem)
            }
            GButton("Next", { working = true; scope.launch { try { result = onCreate(name.trim(), role) } finally { working = false } } },
                style = GButtonStyle.Primary, enabled = name.isNotBlank() && !working, loading = working, fullWidth = true)
            Text("They get a name and password of their own. You can change or remove them under Sharing.", style = EnablitTypographyV2.bodySmall, color = c.text2)
        }
    }
}
