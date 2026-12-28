package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.clickable
import com.pratham.cloudstorage.ui_v2.theme.fileTypeClassOf
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.components.graphite.hardShadow
import com.pratham.cloudstorage.ui_v2.components.graphite.GLift
import com.pratham.cloudstorage.ui_v2.components.graphite.GFileTypeIcon
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorLevel
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonSize
import com.pratham.cloudstorage.ui_v2.components.TabTitle
import com.pratham.cloudstorage.FileLinksState
import com.pratham.cloudstorage.FileLink
import com.pratham.cloudstorage.AppProblem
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.Invited
import com.pratham.cloudstorage.HostReachability
import com.pratham.cloudstorage.VaultRole
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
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
 * Sharing: the three ways to let someone at the files, then who can open them now: your own link, the links to single
 * files, the people with a sign-in of their own, and the folder that needs none.
 */
@Composable
fun SharedAccessControlScreenV2(
    shareCode: String,
    onCopyCode: () -> Unit,
    /** S17: the console link the browser accepts (null until the node has a valid id and relay). */
    consoleUrl: String? = null,
    onShareInvite: suspend (String, VaultRole) -> Invited,
    onManageUsers: () -> Unit,
    modifier: Modifier = Modifier,
    /** Off, the link opens nothing. */
    cloudOn: Boolean = true,
    reachability: HostReachability = HostReachability.REACHABLE,
    /** Null while it isn't known. */
    people: List<SharedWith>? = null,
    publicFolder: Boolean = false,
    onPublicFolder: (Boolean) -> Unit = {},
    /** Links to single files. */
    links: FileLinksState = FileLinksState(),
    onLinks: () -> Unit = {},
    onStopLink: (FileLink) -> Unit = {},
    onShareFile: () -> Unit = {},
    onSameWifi: () -> Unit = {},
    nowMs: Long = System.currentTimeMillis(),
) {
    val c = GraphiteTheme.colors
    var showLink by remember { mutableStateOf(false) }
    var showInvite by remember { mutableStateOf(false) }
    var showing by remember { mutableStateOf<FileLink?>(null) }
    var allLinks by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(cloudOn) { onLinks() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TabTitle("Sharing")
        Ways(listOf(
            Way(Lucide.FileUp, "Share a file", c.tintMustard, onShareFile),
            Way(Lucide.UserPlus, "Invite someone", c.tintBlue) { showInvite = true },
            Way(Lucide.Wifi, "Same Wi-Fi", c.tintGreen, onSameWifi)))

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

        val shared = links.all.orEmpty()
        if (links.unread) GErrorCard(GErrorLevel.Nudge, "Couldn't read your links", "The links to files you shared still work. Try again in a moment.", AppProblem("Couldn't read the links to files", "LINKS_READ"), fixLabel = "Try again", onFix = onLinks)
        if (shared.isNotEmpty()) {
            GSectionHeader("Shared with a link", trailing = if (shared.size > MOST_LINKS) ({ GTextLink(if (allLinks) "Show fewer" else "See all", { allLinks = !allLinks }) }) else null)
            GListCard {
                (if (allLinks) shared else shared.take(MOST_LINKS)).forEachIndexed { index, link ->
                    if (index > 0) GDivider()
                    val stopping = link.token in links.stopping
                    GListRow(link.name, "Anyone with the link · ${linkLeft(link.expiresAt, nowMs)}", leading = { GFileTypeIcon(fileTypeClassOf(link.directory, null, link.name)) },
                        onClick = { showing = link }, onClickLabel = "Send or copy the link",
                        trailing = { GButton("Stop", { onStopLink(link) }, Modifier.padding(end = 12.dp).semantics { contentDescription = "Stop the link to ${link.name}" }, size = GButtonSize.Small, enabled = !stopping, loading = stopping) })
                }
            }
        }

        val nothingYet = people != null && people.isEmpty() && shared.isEmpty()
        if (nothingYet) {
            GSectionHeader("Which one do I need?")
            GListCard {
                GListRow("One file, for anyone", "You pick how long the link works", icon = Lucide.FileUp, onClick = onShareFile); GDivider()
                GListRow("Family or a friend", "They get a name and password of their own", icon = Lucide.UserPlus, onClick = { showInvite = true }); GDivider()
                GListRow("Someone in the same room", "No internet needed", icon = Lucide.Wifi, onClick = onSameWifi)
            }
        } else GSectionHeader("People", trailing = { GTextLink("Manage", onManageUsers) })
        if (people.isNullOrEmpty()) {
            if (people != null && !nothingYet) Text("Only you so far. Invite someone, and they get their own sign-in.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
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

        if (!cloudOn) Text("Everything here works while your cloud is on.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
        Spacer(Modifier.height(4.dp))
    }

    if (showLink && consoleUrl != null) LinkSheet(consoleUrl, shareCode, if (cloudOn) reachability else HostReachability.OFFLINE, onCopyCode) { showLink = false }
    showing?.let { link -> FileLinkSheet(link, "Shared with a link", { onStopLink(link) }) { showing = null } }
    if (showInvite) {
        InviteSheet({ showInvite = false }, onShareInvite)
    }
}

private const val MOST_PEOPLE = 5
private const val MOST_LINKS = 3

private class Way(val icon: ImageVector, val name: String, val tint: Color, val act: () -> Unit)

/** The ways to share, side by side. With large text each has a line of its own. */
@Composable
private fun Ways(ways: List<Way>) {
    val c = GraphiteTheme.colors
    if (LocalDensity.current.fontScale > 1.3f) GListCard { ways.forEachIndexed { index, way -> if (index > 0) GDivider(); GListRow(way.name, null, leading = { GIconTile(way.icon, way.tint) }, onClick = way.act) } }
    else Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val shape = RoundedCornerShape(GraphiteRadius.Card)
        ways.forEach { way ->
            Column(
                Modifier.weight(1f).fillMaxHeight().hardShadow(c.hardShadow, GLift.Card, GraphiteRadius.Card).clip(shape).background(way.tint).border(GraphiteStroke.Emphasis, c.outline, shape)
                    .clickable(role = Role.Button, onClick = way.act).heightIn(min = 96.dp).padding(horizontal = 6.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(way.icon, contentDescription = null, tint = c.text, modifier = Modifier.size(26.dp))
                Text(way.name, style = EnablitTypographyV2.titleSmall, color = c.text, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun Face(name: String, index: Int) {
    val c = GraphiteTheme.colors
    Box(Modifier.size(42.dp).clip(CircleShape).background(c.folderTint(index + 1)).border(GraphiteStroke.Emphasis, c.outline, CircleShape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).replaceFirstChar(Char::titlecase), style = EnablitTypographyV2.titleMedium, color = c.text)
    }
}
