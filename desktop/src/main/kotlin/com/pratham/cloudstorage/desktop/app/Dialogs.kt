package com.pratham.cloudstorage.desktop.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.pratham.cloudstorage.MadeReport
import com.pratham.cloudstorage.PasswordStrength
import com.pratham.cloudstorage.ListOrder
import com.pratham.cloudstorage.ProblemKind
import com.pratham.cloudstorage.SetupAgreement
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme


/** Over everything, in the window: it takes the keyboard until it is answered, and Escape is "no". */
@Composable
internal fun Question(title: String, line: String? = null, acts: Acts, close: () -> Unit = { acts.ask(null) }, problem: Wrong? = null, wide: Boolean = false,
                     end: @Composable RowScope.() -> Unit, content: (@Composable ColumnScope.() -> Unit)? = null) {
    val c = GraphiteTheme.colors
    Popup(Alignment.TopStart, onDismissRequest = close, properties = PopupProperties(focusable = true, dismissOnClickOutside = false, clippingEnabled = false)) {
        Box(Modifier.fillMaxSize().background(c.overlay).stopsClicks(), Alignment.Center) {
            val shape = RoundedCornerShape(8.dp)
            Column(Modifier.padding(24.dp).rises(title, 10f, 220).width(if (wide) 700.dp else 484.dp).lifted(5.dp, 8.dp).clip(shape).background(c.surfaceRaised).border(outlined(), shape)
                .verticalScroll(rememberScrollState()).padding(28.dp, 26.dp), Arrangement.spacedBy(14.dp)) {
                Head(title, 25f, weight = FontWeight.Bold, line = 1.12f)
                if (line != null) Say(line)
                content?.invoke(this)
                if (problem != null) Red(problem, acts)
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(12.dp, Alignment.End), Alignment.CenterVertically, end)
            }
        }
    }
}

@Composable internal fun RowScope.Gap() = Box(Modifier.weight(1f))
@Composable internal fun Yes(text: String, enabled: Boolean = true, onClick: () -> Unit) = Btn(text, onClick, kind = BtnKind.PRIMARY, enabled = enabled)

@Composable
private fun Pick(names: List<String>, chosen: Int, onPick: (Int) -> Unit) = Rows(names.mapIndexed { n, name -> { ListRow(selected = n == chosen, role = Role.RadioButton, onClick = { onPick(n) }) { Radio(n == chosen); TwoLines(name) } } })

/** Viewer, Contributor or Manager, each with what it means. */
@Composable
private fun Rights(chosen: Int, onPick: (Int) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Rows(RIGHTS.mapIndexed { n, right -> { ListRow(selected = n == chosen, role = Role.RadioButton, onClick = { onPick(n) }) { Radio(n == chosen); TwoLines(right.name, right.can) } } })
    Say("Only you can invite people, change your settings and turn your cloud on or off.", 14.5f)
}

/** Where typing starts when the question opens. */
@Composable
internal fun first(): Modifier { val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { focus.requestFocus() }; return Modifier.fillMaxWidth().focusRequester(focus) }

@Composable
fun Asked(view: View, acts: Acts) {
    val ask = view.ask ?: return
    val c = GraphiteTheme.colors
    val no = { acts.ask(null) }; val busy = view.working; val drive = view.drive.name
    key(ask) { when (ask) {
        is FarAsk -> AskedAboutDevice(ask, view, acts)
        Ask.How -> Question("How Enablit works", acts = acts, end = { Yes("Got it", onClick = no) }) { Rows(listOf(
            { ListRow { Tile(Lucide.HardDrive); TwoLines("Your files stay on your drive", "Enablit doesn’t keep a copy anywhere else.") } },
            { ListRow { Tile(Lucide.Link, c.tintBlue); TwoLines("You get a private link", "Only people with a name and password can open it.") } },
            { ListRow { Tile(Lucide.ExternalLink, c.tintGreen); TwoLines("Open it anywhere", "At home or on the way, while this computer is on, online and has the drive plugged in.") } })) }

        Ask.TurnOffMoving -> Question(if (view.ownMoving.sumOf { it.files } == 1) "A file is still moving" else "Files are still moving", "If you turn your cloud off now, ${stops(view.ownMoving)}." + if (view.ownMoving.size < view.moving.size) " The ones from or to other devices go on." else "", acts, end = { Btn("Turn off anyway", { acts.turnOff(true) }); Yes("Keep going", onClick = no) })
        Ask.QuitMoving -> Question(if (view.movingFiles == 1) "A file is still moving" else "Files are still moving", "If you quit now, ${stops(view.moving)}" + if (view.phase == Phase.ON) " and your drive goes offline." else ".", acts, end = { Btn("Quit anyway", { acts.quit(true) }); Yes("Keep going", onClick = no) })
        Ask.FirstClose -> Question(if (view.phase == Phase.ON || view.stage is Stage.Waking) "Your cloud stays on" else "Enablit keeps going", if (view.mac) "Enablit keeps running in the menu bar at the top of your screen." else "Enablit keeps running. You find it next to the clock.", acts,
            end = { Btn("Quit instead", { acts.quit() }); Yes("OK") { acts.closeWindow() } })

        Ask.Code, Ask.FirstCode -> Question(if (ask == Ask.Code) "Open it on your phone" else "This is your link",
            if (ask == Ask.Code) "Point your phone’s camera at the code, tap the link and sign in as ${view.owner}." else "Open it on your laptop, or point your phone’s camera at the code. We’ll wait right here.", acts,
            end = { Btn("Copy link", acts::copyLink, icon = Lucide.Copy); Yes("Done", onClick = no) }) { Code(view.link) }
        Ask.SendHelp -> Question("Send yourself a file", "Open your link on your phone or laptop and add any file. It lands here, on your drive.", acts, end = { Btn("Copy link", acts::copyLink, icon = Lucide.Copy); Yes("Got it", onClick = no) })
        Ask.PhoneIsIn -> Question("Your phone is in!", "Someone just signed in as ${view.owner} from a browser. Anything you add there goes straight to your drive.", acts,
            end = { Btn("Wasn’t you?", { acts.ask(Ask.Password) }, kind = BtnKind.LINK); Gap(); Yes("Nice", onClick = no) })

        is Ask.FileMenu -> { val file = ask.file
            Question(file.name, if (file.isFolder) null else "${Words.size(file.size)} · ${Words.day(file.changedAt)}", acts, end = { Btn("Close", no) }) {
                val shown = Shown.can(file, false); val favorite = file.path in view.favorites
                Choices(listOfNotNull(
                    if (file.isFolder) Choice(Lucide.FolderOpen, "Open") { no(); acts.openFolder(file.path) } else if (shown) Choice(Lucide.Eye, "Open") { acts.open(file, listOf(file), null) } else null,
                    Choice(Lucide.ExternalLink, if (shown) "Open in your usual program" else "Open") { acts.openFile(file) }.takeIf { !file.isFolder },
                    Choice(Lucide.Link, "Share a link") { acts.ask(Ask.ShareFile(file)) },
                    Choice(Lucide.Star, if (favorite) "Remove from Favorites" else "Add to Favorites") { acts.favorite(file, !favorite) },
                    Choice(Lucide.Pencil, "Rename") { acts.ask(Ask.Rename(file)) }, Choice(Lucide.FolderInput, "Move to another folder") { acts.ask(Ask.Move(listOf(file))) },
                    Choice(Lucide.Folder, if (view.mac) "Show in Finder" else "Show in File Explorer") { acts.showInFolder(file) }, Choice(Lucide.Trash2, "Move to Bin") { acts.toBin(file) }), busy)
            } }
        is Ask.Move -> MoveTo(ask.files, view.drive.name, view, acts, acts::folders) { acts.move(ask.files, it) }
        is Ask.ToBin -> Question("Move ${ask.files.size} items to the Bin?", "You can put them back for 30 days.", acts, end = { Btn("Cancel", no); Yes(if (busy) "Moving…" else "Move to Bin", !busy) { acts.toBin(ask.files) } })
        Ask.Sort -> Question("What comes first?", acts = acts, end = { Btn("Close", no) }) { val all = listOf(ListOrder.NAME, ListOrder.NEWEST, ListOrder.LARGEST)
            Pick(listOf("By name, A to Z", "The newest", "The largest"), all.indexOf(view.order)) { acts.sortBy(all[it]) } }
        is Ask.Show -> Viewer(ask, view, acts)
        is Ask.Rename -> Typing("Rename", "New name", ask.file.name, "Rename", view, acts) { acts.rename(ask.file, it) }
        Ask.NewFolder -> Typing("New folder", "Its name", "", "Make it", view, acts, acts::makeFolder)
        is Ask.ShareFile -> { var long by remember { mutableStateOf(1) }
            Question("Share ${ask.file.name}", "Anyone with the link can open this ${if (ask.file.isFolder) "folder" else "file"}, and nothing else.", acts,
                end = { Btn("Cancel", no); Yes("Make a link", !busy) { acts.share(ask.file, listOf(1, 24, 168)[long]) } }) {
                Head("How long does the link work?", 16f); Segments(listOf("1 hour", "1 day", "7 days"), long, Modifier.fillMaxWidth(), even = true) { long = it } } }
        is Ask.StopFile -> if (ask.item.id == Adding.ID) Question("Stop adding files?", "What’s already on your drive stays there. The rest isn’t added.", acts,
            end = { Btn("Stop", { acts.stopMoving(ask.item.id) }); Yes("Keep going", onClick = no) })
        else if (ask.item.other != null) Question(if (ask.item.files > 1) "Stop these ${ask.item.files} files?" else "Stop ${if (ask.item.leaving) "sending" else "saving"} “${ask.item.name}”?", if (ask.item.files > 1) "They haven’t started yet. You can begin again any time." else "The part that already arrived is thrown away. You can begin again any time.", acts,
            end = { Btn("Stop", { acts.stopMoving(ask.item.id) }); Yes("Keep going", onClick = no) })
        else Question("Stop sending “${ask.item.name}”?", if (ask.item.leaving) "The part that already left can’t be used. It can be downloaded again later." else "The part that already arrived is thrown away. You can send it again later.", acts,
            end = { Btn("Stop", { acts.stopMoving(ask.item.id) }); Yes("Keep going", onClick = no) })

        Ask.Invite -> { var name by remember { mutableStateOf("") }; var right by remember { mutableStateOf(0) }; val next = { if (!busy) acts.invite(name, right) }
            Question("Invite someone", acts = acts, problem = view.askProblem, end = { Btn("Cancel", no); Yes("Next", !busy && name.isNotBlank(), next) }) {
                Field("Their name", name, { name = it }, first(), limit = 64, onEnter = next); Head("What can they do?", 16f); Rights(right) { right = it }
                Say("If they’re under 18, their parent or guardian has to agree.", 14.5f) } }
        is Ask.Invited -> Question("Send ${ask.name} the invitation", "It has your link and says what to do. ${ask.name} pastes it into Enablit, or opens the link in a browser.", acts,
            end = { Btn("Show code", { acts.ask(Ask.InviteCode(ask.name, ask.password)) }, kind = BtnKind.LINK); Gap(); Btn("Done", { acts.go(Page.SHARING) })
                Btn("Copy invitation", { acts.copyInvitation(ask.name) }, kind = BtnKind.PRIMARY, icon = Lucide.Copy) }) {
            SelectionContainer { Rows(listOf("Link" to shown(view.link), "Name" to ask.name, "Password" to ask.password).map { (what, it) -> { ListRow(48.dp, 14.dp, 11.dp) { Say(what, 16f, Modifier.width(84.dp)); Head(it, 16f, Modifier.weight(1f), maxLines = 1) } } }) }
            Say("The password isn’t in the invitation. Tell ${ask.name} separately, for example in a call. You see it only now. Your own password stays private.", 14.5f)
        }
        is Ask.InviteCode -> Question("Let ${ask.name} scan this", "Then sign in as ${ask.name} with the password ${ask.password}.", acts, end = { Btn("Back", { acts.ask(Ask.Invited(ask.name, ask.password)) }); Yes("Done") { acts.go(Page.SHARING) } }) { Code(view.link) }
        is Ask.ChangePerson -> { var right by remember { mutableStateOf(ask.person.right) }
            Question("What can ${ask.person.name} do?", acts = acts, end = { Btn("Remove ${ask.person.name.take(18)}", { acts.ask(Ask.RemovePerson(ask.person)) }, kind = BtnKind.LINK); Gap(); Btn("Cancel", no); Yes("Save", !busy) { acts.changeRight(ask.person, right) } }) { Rights(right) { right = it } } }
        is Ask.RemovePerson -> Question("Remove ${ask.person.name}?", "${ask.person.name}’s password stops working right away. Files ${ask.person.name} added stay where they are.", acts,
            end = { Btn("Cancel", no); Yes("Remove", !busy) { acts.removePerson(ask.person) } })

        is Ask.DriveBusy -> Question("Your drive is still in use", if (ask.ours) "Enablit is still finishing with a file. Wait a moment, then try again." else "Another program has a file open on it. Close that program, then try again.", acts,
            end = { Btn("Report this problem", { acts.problem(com.pratham.cloudstorage.AppProblem("The drive can't be removed", if (ask.ours) "EJECT_STILL_WORKING" else "EJECT_IN_USE")) }, kind = BtnKind.LINK); Gap(); Btn("Not now", no); Yes("Try again") { acts.removeDrive() } })
        Ask.AnotherDrive -> Question("Use another drive?", "Links to files on $drive will stop working, even if you come back to it. Your files stay on it.", acts, end = { Btn("Keep this one", no); Yes("Use another") { acts.ask(Ask.PickDrive) } })
        Ask.PickDrive -> Question("Which drive?", if (view.found.isEmpty()) "Plug in another drive and it shows up here." else "It goes online instead of $drive.", acts, problem = view.setupProblem,
            end = { Btn("Pick a folder", acts::pickFolder, kind = BtnKind.LINK); Gap(); Btn("Cancel", no); Yes("Use this drive", !busy && view.found.isNotEmpty(), acts::useDrive) }) {
            if (view.found.isEmpty()) Nothing(ComputerIcons.Usb, "Waiting for a drive…", "A USB stick, hard drive or memory card.") else DrivePicker(view, acts) }
        is Ask.EmptyBin -> Question("Empty the Bin?", "${if (ask.count == 1) "1 item" else "${ask.count} items"} will be gone for good. You can’t get ${if (ask.count == 1) "it" else "them"} back.", acts,
            end = { Btn("Keep ${if (ask.count == 1) "it" else "them"}", no); Yes("Empty the Bin", !busy, acts::emptyBin) })

        Ask.Password -> { var now by remember { mutableStateOf("") }; var next by remember { mutableStateOf("") }; val go = { if (!busy && now.isNotEmpty() && next.isNotEmpty()) acts.changePassword(now, next) }
            Question("Change your password", "You sign in as “${view.owner}”. Your phone and other browsers will ask for the new one. Links to single files stop working.", acts, problem = view.askProblem, end = { Btn("Cancel", no); Yes(if (busy) "Changing…" else "Change it", !busy && now.isNotEmpty() && next.isNotEmpty(), go) }) {
                Secret("Password now", now, { now = it }, first()); Secret("New password", next, { next = it }, Modifier.fillMaxWidth(), go); Strength(next, view.owner)
                Btn("I forgot the one I have now", { acts.ask(Ask.NewPassword) }, kind = BtnKind.LINK, size = 15f, pad = PaddingValues(0.dp)) } }
        Ask.NameThis -> Typing("Name this computer", "People who open your files see this name", view.deviceName.orEmpty(), "Save", view, acts, acts::nameThis)
        Ask.NewPassword -> { var next by remember { mutableStateOf("") }; var again by remember { mutableStateOf("") }; val ready = !busy && next.isNotEmpty() && again.isNotEmpty(); val go = { if (ready) acts.newPassword(next, again) }
            Question("Set a new password", "You sign in as “${view.owner}”. Your files, your link and the people you invited stay as they are.", acts, problem = view.askProblem, end = { Btn("Cancel", no); Yes(if (busy) "Waiting…" else "Set it", ready, go) }) {
                Secret("New password", next, { next = it }, first()); Strength(next, view.owner); Secret("The same again", again, { again = it }, Modifier.fillMaxWidth(), go)
                Say("Everyone is signed out and signs in again: you with this one, the others with their own. Links to single files stop working.", 14.5f)
                Say(if (view.mac) "Your Mac then asks for Touch ID or the Mac’s own password, to be sure that it’s you. Enablit never sees it." else "Windows then asks for your PIN or Windows password, to be sure that it’s you. Enablit doesn’t keep it.", 14.5f) } }
        Ask.Advanced -> Question("Advanced", acts = acts, end = { Btn("Close", no) }) { Rows(listOf(
            Triple("Get a new link", "The old one stops working") { acts.ask(Ask.NewLink) },
            Triple("What Enablit shares", "And how to delete it") { acts.ask(Ask.Shares) },
            Triple("Privacy policy", "Opens in your browser") { acts.privacy() }, Triple("Terms of use", "Opens in your browser") { acts.terms() }, Triple("Remove Enablit’s data", "Your files stay on the drive") { acts.ask(Ask.RemoveData) },
            Triple("About Enablit", if (view.about.ready != null) "A new version is ready" else "Version ${view.about.version}") { acts.ask(Ask.About) },
        ).map { (title, line, go) -> { ListRow(onClick = go) { TwoLines(title, line); Ic(Lucide.ChevronRight, 20.dp, quiet) } } }) }
        Ask.About -> view.about.let { about -> Question("About Enablit", "This is version ${about.version}." + (about.ready?.let { " Version ${it.version} is ready." } ?: if (about.newest == true) " It is the newest one." else ""), acts,
            end = { Btn("Close", no); if (about.ready != null) Yes("Get it", onClick = acts::getUpdate) }) {
            Rows(listOf { ListRow(onClick = { acts.ask(Ask.Licences) }) { TwoLines("Made with the work of others", "Whose, and on which terms"); Ic(Lucide.ChevronRight, 20.dp, quiet) } }) } }
        Ask.Licences -> { val text = remember { AppModel::class.java.getResource("/licences.txt")?.readText().orEmpty() }
            Question("Made with the work of others", acts = acts, close = { acts.ask(Ask.About) }, wide = true, end = { Btn("Copy", { acts.copy(text, "Copied") }, icon = Lucide.Copy); Yes("Close", onClick = no) }) { LogText(text) } }
        Ask.Updating -> Question("Get the new version", "The page in your browser shows how. When your download is there, quit Enablit here first. Your cloud is off until you open the new one.", acts,
            end = { Btn("Not now", no); Yes("Quit Enablit") { acts.quit() } })
        Ask.Shares -> if (view.agreement != SetupAgreement.State.ADULT) NothingShared(view, acts, busy, no) else if (view.forgotten) Question("Your record is deleted", "This computer doesn’t check in any more. While your cloud is on, Enablit still uses the code in your link to find it, and looks for new versions.", acts, end = { Btn("Share again", acts::shareAgain, enabled = !busy); Yes("Close", onClick = no) })
            else Question("What Enablit shares", "Every few hours this computer tells us the code in your link, its Enablit version and its ${if (view.mac) "macOS" else "Windows"} version. It also says how much data went through our servers, as an amount only. That way we know what is in use, and can leave you a note.", acts, end = { Btn(if (busy) "Deleting…" else "Delete and stop", acts::deleteRecord, enabled = !busy); Yes("Close", onClick = no) }) {
                Say("It never has your name, your password or anything about your files. Enablit also looks for new versions, which says nothing about this computer.", 15f) }
        Ask.Withdraw -> Question("Take back your agreement?", "This is for the parent or guardian. Your cloud turns off, and nobody can reach its files until a parent or guardian agrees again. Any record of this computer at our service is deleted. The files stay on the drive.", acts,
            end = { Btn("Cancel", no); Yes(if (busy) "Just a moment…" else "Take it back", !busy, acts::withdraw) })
        Ask.NewLink -> Question("Get a new link?", "Your link so far stops working, and so do links to files. Phones and browsers need the new one. Names and passwords stay the same.", acts, end = { Btn("Cancel", no); Yes(if (busy) "Just a moment…" else "Get a new link", !busy, acts::newLink) })
        Ask.RemoveData -> Question("Remove Enablit’s data?", "Your name, password, link and the people you invited are forgotten on this computer. You can’t get them back. Your files stay on the drive.", acts, end = { Btn("Cancel", no); Yes(if (busy) "Removing…" else "Remove", !busy, acts::removeData) })
        is Ask.Report -> { val byHand = ask.problem.kind == ProblemKind.MANUAL; val draft = ask.draft
            // By hand there is nothing else to go by, so it needs a few words.
            Question(if (byHand) "Report a problem" else "Report this problem", if (byHand) "If you can, make it happen once more first. That helps us find it." else "“${ask.problem.title.replace("'", "’")}”", acts,
                end = { Btn("Cancel", no); Yes(if (busy) "Sending…" else "Send", !busy && (!byHand || draft.note.isNotBlank())) { acts.sendReport(ask) } }) {
                Field(if (byHand) "What went wrong?" else "What were you doing?", draft.note, { draft.note = it }, first(), hint = if (byHand) "Tell us in your own words" else "You can leave this empty", lines = 4, limit = Reports.NOTE_LIMIT, size = 16f)
                Rows(listOf { ListRow(48.dp, role = Role.Switch, onClick = { draft.withComputer = !draft.withComputer }) { Say("Say which kind of computer this is", 15f, Modifier.weight(1f), c.text); SwitchArt(draft.withComputer, small = true) } })
                Say("Technical details go along, so we can find the cause. They never have your file names, passwords or links.", 14.5f)
                if (byHand && view.reports.isNotEmpty()) Rows(listOf { ListRow(48.dp, onClick = { acts.ask(Ask.MyReports) }) { TwoLines("Your reports", reportsLine(view)); Ic(Lucide.ChevronRight, 20.dp, quiet) } })
            } }
        Ask.MyReports -> Question("Your reports", if (view.reports.isEmpty()) "You haven’t reported anything yet." else "Kept on this computer only. Click one to copy its number, for when you write to us about it.", acts,
            end = { Btn("Report something new", acts::reportByHand); Yes("Close", onClick = no) }) {
            if (view.reports.isNotEmpty()) Column(Modifier.fillMaxWidth().heightIn(max = 340.dp).verticalScroll(rememberScrollState())) { Rows(view.reports.map { one -> { ListRow(60.dp, 14.dp, 12.dp, onClick = { acts.copy(one.reference, "Number copied") }) {
                TwoLines(one.note?.lines()?.first() ?: one.title.replace("'", "’"), listOf(when (one.state) { MadeReport.State.SENT -> "Sent"; MadeReport.State.WAITING -> "Waiting for internet"; MadeReport.State.NOT_SENT -> "Not sent" }, Words.day(one.at), one.reference).joinToString(" · ")); Ic(Lucide.Copy, 17.dp, quiet)
            } } }) } }
        is Ask.ReportDone -> { val number = ask.of.draft.id.take(8); val failed = ask.outcome == Reports.Outcome.FAILED
            Question(if (failed) "Your report wasn’t sent" else "Thank you!", when (ask.outcome) {
                Reports.Outcome.SENT -> "We got your report. Its number is $number."
                Reports.Outcome.SAVED -> "Your report is saved and goes out by itself when we can be reached. Its number is $number."
                Reports.Outcome.FAILED -> "Try again, or copy it and send it to us another way." }, acts,
                end = { if (failed) Btn("Copy report", { acts.copy(ask.text, "Report copied") }, icon = Lucide.Copy); if (failed) Btn("Try again", { acts.ask(ask.of) }); Yes("Done", onClick = no) }) }
        is Ask.Crashed -> Question(if (ask.problem.code.startsWith("CRASH_NATIVE")) "Enablit closed unexpectedly" else "Something went wrong last time", "Sorry about that. Send us a report, and we can find out why and fix it.", acts,
            end = { Btn("Not now", no); Yes("Report it") { acts.problem(ask.problem) } })
    } }
}

private fun stops(moving: List<Moving>): String = when (val files = moving.sumOf { it.files }) { 1 -> moving[0].let { "${it.name} stops" + (it.percent?.let { p -> " at $p%" } ?: "") }; else -> "$files files stop" }

/** A password being typed, with the way to see it. */
@Composable
private fun Secret(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier, onEnter: () -> Unit = {}) {
    var seen by remember { mutableStateOf(false) }
    Field(label, value, onChange, modifier, hidden = !seen, limit = 1024, onEnter = onEnter) { Btn(if (seen) "Hide" else "Show", { seen = !seen }, kind = BtnKind.LINK, size = 14.5f, pad = PaddingValues(4.dp, 0.dp), says = "${if (seen) "Hide" else "Show"} ${label.lowercase()}") }
}

/** Three bars and a word for how good the new password is. */
@Composable
private fun Strength(password: String, name: String) {
    val c = GraphiteTheme.colors; val now = PasswordStrength.of(password, name)
    if (password.isEmpty()) { Say("At least 8 characters. Three or four words are easy to remember and hard to guess.", 14.5f); return }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { n -> Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(if (n < now.bars) (if (now.bars == 1) c.warning else c.success) else c.surface3).border(1.dp, c.outline, RoundedCornerShape(4.dp))) }
        Say(now.label, 14.5f, Modifier.width(98.dp), c.text)
    }
}

@Composable
internal fun Typing(title: String, label: String, start: String, yes: String, view: View, acts: Acts, done: (String) -> Unit) {
    var name by remember { mutableStateOf(start) }; val go = { if (!view.working && name.isNotBlank()) done(name) }
    Question(title, acts = acts, problem = view.askProblem, end = { Btn("Cancel", { acts.ask(null) }); Yes(yes, !view.working && name.isNotBlank(), go) }) { Field(label, name, { name = it }, first(), onEnter = go) }
}

@Composable
private fun LogText(text: String) {
    val c = GraphiteTheme.colors; val shape = RoundedCornerShape(6.dp)
    Box(Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(shape).background(c.surface2).border(outlined(), shape).verticalScroll(rememberScrollState()).padding(14.dp)) { SelectionContainer { Say(text.ifEmpty { "Nothing yet." }, 13f, color = c.text) } }
}

/** Always dark on white, with the empty edge that cameras need. */
@Composable
private fun ColumnScope.Code(link: String?) {
    val dots = remember(link) { link?.let { QRCodeWriter().encode(it, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 4, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)) } } ?: return
    val shape = RoundedCornerShape(6.dp)
    Canvas(Modifier.align(Alignment.CenterHorizontally).size(236.dp).clip(shape).background(Color.White).border(outlined(), shape).semantics { contentDescription = "QR code of your link" }) {
        // Whole pixels, or thin light lines would run through the code.
        val dot = kotlin.math.floor(size.width / dots.width); val from = (size.width - dot * dots.width) / 2
        for (x in 0 until dots.width) for (y in 0 until dots.height) if (dots[x, y]) drawRect(Color(0xFF222629), Offset(from + x * dot, from + y * dot), Size(dot, dot))
    }
}

/** "What Enablit shares" for a cloud that doesn't check in: someone under 18 uses it, or a parent or guardian took their agreement back. Nothing here turns check-ins on. */
@Composable
private fun NothingShared(view: View, acts: Acts, busy: Boolean, no: () -> Unit) {
    val withdrawn = view.agreement == SetupAgreement.State.WITHDRAWN
    Question("What Enablit shares", if (withdrawn) "The agreement was taken back, so your cloud is off and nothing is sent. Your files are still on the drive. When you turn the cloud on, Enablit asks again who will use it."
        else "This computer doesn’t check in with us, so no versions and no data amounts are sent. While your cloud is on, our online service uses the code in your link and your internet address to connect people to it.", acts, problem = view.askProblem,
        end = { if (!withdrawn) Btn("Take back the agreement", { acts.ask(Ask.Withdraw) }, enabled = !busy); Yes("Close", onClick = no) }) {
        if (view.recordLeft) {
            Say("The record from this computer’s earlier check-ins still has to be deleted. Enablit keeps trying by itself.", 15f)
            Btn(if (busy) "Trying…" else "Try now", acts::deleteRecordLeft, enabled = !busy)
        }
        Say("Enablit also looks for new versions, which says nothing about this computer. A problem report goes only when you press Send.", 15f)
    }
}
