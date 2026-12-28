package com.pratham.cloudstorage.desktop.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.Invitation
import com.pratham.cloudstorage.OtherDevice
import com.pratham.cloudstorage.SameWifi
import com.pratham.cloudstorage.nodeIdFromUserInput
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

internal class Choice(val icon: ImageVector, val name: String, val go: () -> Unit)

@Composable
internal fun Choices(all: List<Choice>, busy: Boolean) = Rows(all.map { choice -> { ListRow(48.dp, 14.dp, 12.dp, onClick = { if (!busy) choice.go() }) { Ic(choice.icon, 19.dp); Head(choice.name, 17f, Modifier.weight(1f)) } } })

/** The owner's switch for being found on the same Wi-Fi, with what others compare. */
@Composable
internal fun FindableRow(view: View, acts: Acts) = androidx.compose.foundation.layout.Box(Modifier.semantics(mergeDescendants = true) { stateDescription = if (view.findable) "On" else "Off" }) {
    val name = view.link?.let(::nodeIdFromUserInput)?.let { SameWifi.plainName(OtherDevice.Kind.COMPUTER, it) }
    ListRow(66.dp, 14.dp, 12.dp, role = Role.Switch, onClick = { acts.setFindable(!view.findable || view.door == SameWifi.Door.FAILED) }) {
        TwoLines("Others can find this computer", when {
            !view.findable -> "Only on this Wi-Fi. They still need a name and password"
            view.door == SameWifi.Door.OPEN && name != null -> "Shown as “$name”. Its code: ${view.ownCode}"
            view.door == SameWifi.Door.FAILED -> "This didn’t work. Click to try again"
            else -> "While your cloud is on"
        }); SwitchArt(view.findable)
    }
}

/** Questions about other devices: adding one, and what to do with its files. */
@Composable
internal fun AskedAboutDevice(ask: FarAsk, view: View, acts: Acts) {
    val c = GraphiteTheme.colors
    val no = { acts.ask(null) }; val busy = view.working
    when (ask) {
        FarAsk.Add -> { var link by remember { mutableStateOf("") }; val go = { if (!busy && link.isNotBlank()) acts.findDevice(link) }
            // A pasted invitation or link needs no further click.
            val typed: (String) -> Unit = { now -> val pasted = now.length > link.length + 20; link = now; if (pasted && Invitation.read(now) != null) go() }
            Question("Connect to a device", acts = acts, problem = view.askProblem, end = { Btn("Cancel", no); Yes(if (busy) "Looking for it…" else "Continue", !busy && link.isNotBlank(), go) }) {
                view.far.near?.let { near ->
                    Head("On this Wi-Fi", 17f)
                    if (near.isEmpty()) Say("Nobody yet. On the other device, open Enablit, turn its cloud on and switch on “Others can find this phone” or “computer”.", 15f)
                    else Rows(near.map { one -> { ListRow(56.dp, 14.dp, 12.dp, says = "Connect to ${one.name}", onClick = { acts.meetDevice(one.id) }) {
                        Tile(one.kind.icon, c.tintBlue, 36.dp); TwoLines(one.name, if (one.signedIn) "Yours, signed in" else if (one.known != null) "Sign in again" else "New here"); Ic(Lucide.ChevronRight, 20.dp, quiet)
                    } } })
                    Rows(listOf { FindableRow(view, acts) })
                    Head("Somewhere else", 17f, Modifier.padding(top = 4.dp))
                }
                Say("Someone else’s: they press “Invite someone” and send you the message. Your own: press “Copy link” on it. Paste it here.", 15f)
                Field("Invitation or link", link, typed, if (view.far.near == null) first() else Modifier.fillMaxWidth(), hint = "Paste it here", limit = Invitation.MOST, onEnter = go)
            } }

        is FarAsk.SignIn -> { var name by remember { mutableStateOf(ask.user) }; var password by remember { mutableStateOf("") }; var called by remember { mutableStateOf(ask.name) }
            val ready = !busy && name.isNotBlank() && password.isNotEmpty(); val go = { if (ready) acts.signInDevice(ask, name, password, called) }
            val what = when (ask.kind) { OtherDevice.Kind.COMPUTER -> "computer"; OtherDevice.Kind.PHONE -> "phone"; OtherDevice.Kind.UNKNOWN -> "device" }
            Question(if (ask.known) "Sign in to ${ask.name}" else "Sign in to that $what", acts = acts, problem = view.askProblem, end = { Btn("Cancel", no); Yes(if (busy) "Signing in…" else "Sign in", ready, go) }) {
                if (!ask.known || !ask.online) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(if (ask.online) c.success else c.text3); Say(if (ask.code != null) "Found on this Wi-Fi." else if (ask.online) "Found it. Its cloud is on." else "Its cloud is off. Open Enablit there and turn it on first.", 16f, color = c.text)
                }
                if (ask.code != null) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Head("Is this the code on the other device?", 16f); LinkBox(ask.code, Modifier.fillMaxWidth(), icon = Lucide.ShieldCheck)
                    Say("You find it there under Sharing, Same Wi-Fi. If it’s different, don’t sign in.", 14.5f)
                }
                // Whoever was invited has the name already, and only types the password.
                val invited = ask.from != null && ask.user.isNotEmpty()
                Say(if (invited) "Type the password ${ask.from} told you." else "Use the name and password of that $what, not the ones for this computer.")
                val cursor = first()
                Field("Name", name, { name = it }, if (ask.user.isEmpty()) cursor else Modifier.fillMaxWidth(), limit = 128); Field("Password", password, { password = it }, if (ask.user.isEmpty()) Modifier.fillMaxWidth() else cursor, hidden = true, limit = 1024, onEnter = go)
                Field("What should it be called here?", called, { called = it }, Modifier.fillMaxWidth(), limit = 40, onEnter = go)
            } }

        is FarAsk.DeviceMenu -> { val device = ask.device
            Question(device.name, listOfNotNull(device.drive, "signed in as ${device.user}").joinToString(" · "), acts, end = { Btn("Close", no) }) { Choices(listOf(
                Choice(Lucide.RefreshCw, "Look for changes", acts::farReload), Choice(Lucide.Pencil, "Call it something else") { acts.ask(FarAsk.NameDevice(device)) },
                Choice(Lucide.X, "Remove it from here") { acts.ask(FarAsk.Remove(device)) }), busy) } }
        is FarAsk.NameDevice -> Typing("What should it be called here?", "Only this computer calls it that", ask.device.name, "Save", view, acts) { acts.nameDevice(ask.device, it) }
        is FarAsk.Remove -> Question("Remove ${ask.device.name}?", "This computer forgets it and signs out. Nothing is deleted there, and you can add it again any time.", acts,
            end = { Btn("Cancel", no); Yes("Remove", !busy) { acts.removeDevice(ask.device) } })

        is FarAsk.FileMenu -> { val file = ask.file; val device = ask.device
            Question(file.name, (if (file.isFolder) "Folder" else Words.size(file.size)) + " · On ${device.name}", acts, end = { Btn("Close", no) }) { Choices(listOfNotNull(
                Choice(Lucide.Eye, "Look at it here") { acts.open(file, listOf(file), device) }.takeIf { Shown.can(file, true) && device.may("DOWNLOAD") },
                Choice(Lucide.ExternalLink, "Open the copy on this computer") { acts.openCopy(device, file) }.takeIf { ask.saved },
                Choice(Lucide.Folder, if (view.mac) "Show the copy in Finder" else "Show the copy in File Explorer") { acts.showCopy(device, file) }.takeIf { ask.saved },
                Choice(Lucide.Download, "Save to this computer") { acts.save(device, file) }.takeIf { !file.isFolder && !ask.saved && device.may("DOWNLOAD") },
                Choice(Lucide.Pencil, "Rename") { acts.ask(FarAsk.Rename(device, file)) }.takeIf { device.may("RENAME") },
                Choice(Lucide.FolderInput, "Move to another folder") { acts.ask(FarAsk.Move(device, listOf(file))) }.takeIf { device.may("RENAME") },
                Choice(Lucide.Trash2, "Move to the Bin of ${device.name}") { acts.ask(FarAsk.Delete(device, listOf(file))) }.takeIf { device.may("DELETE") }), busy) } }
        is FarAsk.NewFolder -> Typing("New folder on ${ask.device.name}", "Its name", "", "Make it", view, acts) { acts.farMakeFolder(ask, it) }
        is FarAsk.Rename -> Typing("Rename", "New name", ask.file.name, "Rename", view, acts) { acts.farRename(ask, it) }
        is FarAsk.Delete -> Question(if (ask.files.size == 1) "Delete it on ${ask.device.name}?" else "Delete ${ask.files.size} on ${ask.device.name}?", ask.files.singleOrNull()?.let { "“${it.name}” moves to the Bin of ${ask.device.name}. You can put it back there for 30 days." } ?: "They move to the Bin of ${ask.device.name}. You can put them back there for 30 days.", acts,
            end = { Btn("Cancel", no); Yes("Move to its Bin", !busy) { acts.farDelete(ask) } })
        is FarAsk.SavedBefore -> Question("You already saved this", "“${ask.file.name}” is in your Downloads folder and hasn’t changed since.", acts,
            end = { Btn("Save another copy", { acts.save(ask.device, ask.file, again = true) }); Yes("Show it", !busy) { acts.showCopy(ask.device, ask.file) } })
        is FarAsk.Move -> MoveTo(ask.files, ask.device.name, view, acts, { acts.farFolders(ask.device, it) }) { acts.farMove(ask, it) }
    }
}

/** Which folder to move [files] into. [home] is what the drive is called; [load] shows the folders in one, [done] moves them. */
@Composable
internal fun MoveTo(files: List<CloudFile>, home: String, view: View, acts: Acts, load: (String) -> Unit, done: (String) -> Unit) {
    // Files that were searched for can come from many folders.
    val from = files.map { LocalCloud.parentOf(it.path) }.distinct().singleOrNull(); val shown = view.targets; val moved = files.mapTo(HashSet()) { it.path }
    LaunchedEffect(Unit) { load(from.orEmpty()) }
    Question(files.singleOrNull()?.let { "Move “${it.name}”" } ?: "Move ${files.size} items", "To ${view.target.ifEmpty { home }.replace("/", " / ")}", acts, problem = view.askProblem,
        end = { Btn("Cancel", { acts.ask(null) }); Yes(if (view.working) "Moving…" else if (view.target == from) (if (files.size == 1) "It’s already here" else "They’re already here") else "Move here", !view.working && view.target != from && shown is Loaded.Here) { done(view.target) } }) {
        Column(Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
            if (view.target.isNotEmpty()) Btn("Up one folder", { load(LocalCloud.parentOf(view.target)) }, icon = Lucide.ArrowLeft)
            when (shown) {
                is Loaded.Loading -> AMoment()
                is Loaded.Failed -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Say("Its folders didn’t come up.", 16f, Modifier.weight(1f)); ReportLink(acts, shown.problem); Btn("Try again", { load(view.target) }) }
                is Loaded.Here -> { val folders = shown.value.filter { it !in moved }
                    if (folders.isEmpty()) Say("No folders in here.", 16f) else Rows(folders.map { path -> { ListRow(48.dp, 14.dp, 12.dp, onClick = { load(path) }) { Ic(Lucide.Folder, 19.dp); Head(path.substringAfterLast('/'), 17f, Modifier.weight(1f), maxLines = 1); Ic(Lucide.ChevronRight, 18.dp, quiet) } } }) }
            }
        }
    }
}
