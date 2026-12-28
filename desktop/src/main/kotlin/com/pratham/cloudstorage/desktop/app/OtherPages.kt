package com.pratham.cloudstorage.desktop.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.VaultRole
import com.pratham.cloudstorage.ProblemKind
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

@Composable
fun ActivityPage(view: View, acts: Acts) = PageBody {
    val c = GraphiteTheme.colors
    PageHead("Activity", "What’s moving now, and who did what on your drive.")
    if (view.notFinished.isNotEmpty()) Column {
        PartHead("Needs a look")
        Rows(view.notFinished.map { item -> { ListRow {
            Tile(Lucide.TriangleAlert, c.tintRed); TwoLines("${item.name} didn’t finish", if (item.other == null) "Send it again from where you sent it. It carries on where it stopped." else if (item.leaving) "Nothing of it is on ${item.other}. Send it again from Files." else "Nothing of it is on this computer. Save it again from ${item.other}.")
            ReportLink(acts, AppProblem("A file didn't finish", "TRANSFER_NOT_FINISHED", screen = "activity")); IconBtn(Lucide.X, "Hide ${item.name}", { acts.forgetNotFinished(item.id) })
        } } })
    }
    if (view.moving.isNotEmpty()) Column { PartHead("Moving now") { if (view.movingFiles > 1) Say(Words.moving(view.moving, view.movingFiles), 14.5f) }; Rows(view.moving.map { item -> { MovingRow(item) { acts.ask(Ask.StopFile(item)) } } }) }
    view.happened.groupBy { Words.day(it.at) }.forEach { (day, rows) -> Column { PartHead(day); Rows(rows.map { { DayRow(it) } }) } }
    if (view.notFinished.isEmpty() && view.moving.isEmpty() && view.happened.isEmpty()) Nothing(Lucide.ArrowUpDown, "Nothing yet", "Files show up here while they move. After that you see who added, opened or changed what.")
}

/** What someone may be, as on the phone and in the browser. In the order of [AppModel.ROLES]; [NodeAuthorization] holds everyone to it. */
class Right(val name: String, val can: String)
val RIGHTS = listOf(
    Right(VaultRole.Viewer.displayName, "Can look and download"),
    Right(VaultRole.Editor.displayName, "Can look, download, add files and make folders"),
    Right(VaultRole.Manager.displayName, "Can do all that, and also rename, move, delete and share links to files"),
)

@Composable
fun SharingPage(view: View, acts: Acts) = PageBody {
    val c = GraphiteTheme.colors; val shared = view.shared
    PageHead("Sharing", "Who can open your drive, and what they can do.")
    LinkCard(view, acts)
    Column {
        PartHead("People")
        Rows(view.people.mapIndexed { n, person -> { ListRow(57.dp) {
            Avatar(person.name, c.tint(n + 2)); TwoLines(person.name, if (person.you) "You" else RIGHTS[person.right].name + if (person.signedIn) "" else " · Hasn’t signed in yet")
            if (!person.you) Btn("Change", { acts.ask(Ask.ChangePerson(person)) })
        } } })
        if (view.people.size == 1) Say("Invite someone and they get a name and password of their own.", 14.5f, Modifier.padding(top = 8.dp))
    }
    if (view.far.near != null) Column {
        PartHead("Same Wi-Fi") { Btn("Connect to a device", { acts.ask(FarAsk.Add) }, icon = Lucide.Wifi) }
        Rows(listOf { FindableRow(view, acts) })
        if (view.findable && view.door == com.pratham.cloudstorage.SameWifi.Door.FAILED) ReportLink(acts, AppProblem("Others can't find this computer", "WIFI_DOOR_OPEN", screen = "sharing"))
        Say("Phones and computers on the same Wi-Fi open your files straight from here, also without internet. Leave it off on a public Wi-Fi.", 14.5f, Modifier.padding(top = 8.dp))
    }
    val off = view.face == Face.OFF
    if (off) Say("Files you shared with a link are listed here while your cloud is on.", 14.5f)
    if (!off && shared is Loaded.Failed) CouldNotShow("Your shared files didn’t come up", shared.problem, acts) { acts.go(Page.SHARING) }
    val files = shared.orNull.orEmpty()
    if (!off && files.isNotEmpty()) Column {
        PartHead("Files you shared with a link")
        Rows(files.map { file -> { ListRow(57.dp) {
            FileTile(file.path.substringAfterLast('/'), file.isFolder); TwoLines(file.path.trimEnd('/').substringAfterLast('/'), "Anyone with the link can open it · ${Words.until(file.expiresAt)}")
            Btn("Stop", { acts.stopSharing(file) })
        } } })
    }
}

@Composable
private fun Go(title: String, line: String?, icon: androidx.compose.ui.graphics.vector.ImageVector = Lucide.ChevronRight, min: Int = 72, onClick: () -> Unit) = ListRow(min.dp, onClick = onClick) { TwoLines(title, line); Ic(icon, 20.dp, quiet) }
@Composable
private fun Switch(title: String, line: String, on: Boolean, onChange: (Boolean) -> Unit) = Box(Modifier.semantics(mergeDescendants = true) { stateDescription = if (on) "On" else "Off" }) {
    ListRow(72.dp, role = Role.Switch, onClick = { onChange(!on) }) { TwoLines(title, line); SwitchArt(on) }
}
@Composable
private fun Group(title: String, modifier: Modifier, rows: List<@Composable () -> Unit>) = Column(modifier, Arrangement.spacedBy(8.dp)) { Head(title, 19f); Rows(rows) }
@Composable
private fun Pair(left: @Composable (Modifier) -> Unit, right: @Composable (Modifier) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { left(Modifier.weight(1f)); right(Modifier.weight(1f)) }

internal fun reportsLine(view: View): String { val waiting = view.reports.count { it.state == com.pratham.cloudstorage.MadeReport.State.WAITING }
    return if (view.reports.isEmpty()) "None yet" else listOfNotNull(if (view.reports.size == 1) "1 report" else "${view.reports.size} reports", if (waiting > 0) "$waiting waiting for internet" else null).joinToString(" · ") }
@Composable
private fun KeepRunning(view: View, acts: Acts, modifier: Modifier) = Group("Keep it running", modifier, listOf(
    { Switch("Start with my computer", "So your cloud is on by itself", view.atLogin, acts::setAtLogin) }, { Switch("Keep my computer awake", "Your drive is offline while it sleeps", view.stayAwake, acts::setStayAwake) },
    { Switch("Tell me what happened", "When files finish or your cloud stops", view.tells, acts::setTells) }))
@Composable
private fun You(view: View, acts: Acts, modifier: Modifier) = Group("You", modifier, listOf(
    { Go("Name of this computer", view.deviceName ?: "Give it one, so people know whose it is") { acts.ask(Ask.NameThis) } },
    { Go("Change my password", "Your other devices sign in again") { acts.ask(Ask.Password) } }))
@Composable
private fun Help(view: View, acts: Acts, modifier: Modifier) = Group("Help", modifier, listOf(
    { Go("Report a problem", "Tell us what went wrong") { acts.reportByHand() } }, { Go("Your reports", reportsLine(view)) { acts.ask(Ask.MyReports) } }, { Go("Get help", "Questions and answers, in your browser") { acts.help() } }))
@Composable
private fun AdvancedRow(acts: Acts, min: Int = 63) = Go("Advanced", "New link, privacy, about Enablit", min = min) { acts.ask(Ask.Advanced) }

@Composable
fun MorePage(view: View, acts: Acts) = PageBody {
    PageHead("More", "Everything works without changing anything here.")
    Pair({ KeepRunning(view, acts, it) }) { Group("Your drive", it, listOf(
        { Go("Use another drive", "You choose which one is online") { acts.ask(Ask.AnotherDrive) } }, { Go("Bin", "Deleted files, kept for 30 days") { acts.go(Page.BIN) } })) }
    Pair({ You(view, acts, it) }) { Help(view, acts, it) }
    Pair({ Rows(listOf { Go("Show me around", "Play “Getting started” again", min = 63) { acts.showMissions() } }, it) }) { Rows(listOf { AdvancedRow(acts) }, it) }
}

/** Reached from the start screen, while the cloud is off. */
@Composable
fun RestSettings(view: View, acts: Acts) {
    val c = GraphiteTheme.colors
    Box(Modifier.fillMaxSize().background(c.bg), Alignment.TopCenter) { Box(Modifier.widthIn(max = 880.dp)) { PageBody {
        PageHead("Settings", "Your cloud is off. Your files and people come back when you turn it on.", { acts.openSettings(false) }) { LightDark(view) }
        val drive = mutableListOf<@Composable () -> Unit>()
        if (view.drive.canRemove || !view.driveHere && !view.drive.folder) drive += {
            if (view.driveHere) ListRow(72.dp, onClick = acts::removeDrive) { TwoLines("Safely remove", if (view.ejecting) "Just a moment…" else "So you can unplug ${view.drive.name}"); Ic(ComputerIcons.Eject, 20.dp) }
            else ListRow(72.dp, fade = true) { TwoLines("Safely remove", "Your drive isn’t plugged in") }
        }
        drive += { Go("Use another drive", "You choose which one is online") { acts.ask(Ask.AnotherDrive) } }
        Pair({ Group("Your drive", it, drive) }) { KeepRunning(view, acts, it) }
        Pair({ You(view, acts, it) }) { Help(view, acts, it) }
        Rows(listOf { AdvancedRow(acts) })
    } } }
}
