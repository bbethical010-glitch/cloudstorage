package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.HostReachability
import com.pratham.cloudstorage.VaultRole
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GDivider
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconTile
import com.pratham.cloudstorage.ui_v2.components.graphite.GListCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GListRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GSectionHeader
import com.pratham.cloudstorage.ui_v2.components.graphite.GSwitchRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextLink
import com.pratham.cloudstorage.ui_v2.components.graphite.folderTint
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/** Someone besides the owner who can sign in. */
data class SharedWith(val name: String, val role: VaultRole)

private fun VaultRole.inShort() = when (this) {
    VaultRole.Viewer -> "Can look at and download"
    VaultRole.Editor -> "Can also add files"
    VaultRole.Manager -> "Can also rename, move and delete"
    VaultRole.Owner -> "Can do everything"
}

/**
 * Sharing: who can open the files. Your own link, the people with a sign-in of their own, and the folder that needs none.
 * Inviting someone is the one thing to do here.
 */
@Composable
fun SharedAccessControlScreenV2(
    shareCode: String,
    onCopyCode: () -> Unit,
    /** S17: the console link the browser accepts (null until the node has a valid id and relay). */
    consoleUrl: String? = null,
    onShareInvite: (VaultRole, Int) -> Unit,
    onManageUsers: () -> Unit,
    modifier: Modifier = Modifier,
    /** Off, the link opens nothing. */
    cloudOn: Boolean = true,
    reachability: HostReachability = HostReachability.REACHABLE,
    /** Null while it isn't known. */
    people: List<SharedWith>? = null,
    publicFolder: Boolean = false,
    onPublicFolder: (Boolean) -> Unit = {},
) {
    val c = GraphiteTheme.colors
    var showLink by remember { mutableStateOf(false) }
    var showInvite by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Sharing", style = EnablitTypographyV2.headlineLarge, color = c.text, modifier = Modifier.weight(1f).semantics { heading() })
            GButton("Invite", { showInvite = true }, Modifier.padding(end = 3.dp), style = GButtonStyle.Primary, icon = Lucide.Plus)
        }

        GListCard {
            GListRow(
                "Your link",
                when { consoleUrl == null -> "Appears once your cloud is on"; !cloudOn -> "Works when your cloud is on"; else -> reachability.linkLine() },
                leading = { GIconTile(Lucide.Globe, c.tintBlue) },
                trailing = if (consoleUrl == null) null else ({
                    Row(Modifier.padding(end = 4.dp)) {
                        GIconButton(Lucide.Copy, "Copy your link", onCopyCode)
                        GIconButton(Lucide.QrCode, "Show your link and its code", { showLink = true })
                    }
                })
            )
        }

        GSectionHeader("People", trailing = { GTextLink("Manage", onManageUsers) })
        if (people.isNullOrEmpty()) {
            if (people != null) Text("Only you so far. Invite someone, and they get their own sign-in.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
        } else GListCard {
            people.take(MOST_PEOPLE).forEachIndexed { index, person ->
                if (index > 0) GDivider()
                GListRow(person.name, person.role.inShort(), leading = { Face(person.name, index) }, onClick = onManageUsers, onClickLabel = "manage people")
            }
            if (people.size > MOST_PEOPLE) { GDivider(); GListRow("And ${people.size - MOST_PEOPLE} more", null, icon = Lucide.Users, onClick = onManageUsers, onClickLabel = "manage people") }
        }

        GCard(contentPadding = 12.dp) {
            GSwitchRow(
                label = "Public folder",
                checked = publicFolder,
                onCheckedChange = onPublicFolder,
                description = if (publicFolder) "Anyone with your link can look at the folder named “Public”, without signing in."
                    else "Off. Everyone has to sign in."
            )
        }

        Text("To share just one file or folder, open its menu on your laptop and choose Share. You pick how long that link works.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
        Spacer(Modifier.height(4.dp))
    }

    if (showLink && consoleUrl != null) LinkSheet(consoleUrl, shareCode, if (cloudOn) reachability else HostReachability.OFFLINE, onCopyCode) { showLink = false }
    if (showInvite) {
        InviteSheet(
            onDismiss = { showInvite = false },
            onCreate = { role, hours ->
                showInvite = false
                onShareInvite(role, hours)
            }
        )
    }
}

private const val MOST_PEOPLE = 5

@Composable
private fun Face(name: String, index: Int) {
    val c = GraphiteTheme.colors
    Box(Modifier.size(42.dp).clip(CircleShape).background(c.folderTint(index + 1)).border(GraphiteStroke.Emphasis, c.outline, CircleShape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).replaceFirstChar(Char::titlecase), style = EnablitTypographyV2.titleMedium, color = c.text)
    }
}
