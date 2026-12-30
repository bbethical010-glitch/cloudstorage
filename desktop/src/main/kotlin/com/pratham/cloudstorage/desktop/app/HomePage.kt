package com.pratham.cloudstorage.desktop.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/** In the phone's order: the weather is the switch, then the drive, your link, other devices, your files and what happened. */
@Composable
fun HomePage(view: View, acts: Acts) = PageBody(least = 640.dp + 95.dp * (1 + listOfNotNull(view.note, view.update).size) + if (view.far.devices.isEmpty()) 0.dp else 68.dp) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(18.dp)) {
        Hero(view, acts, Modifier.weight(1.42f).fillMaxHeight().part(Part.HERO))
        TheDrive(view, acts, Modifier.weight(1f).fillMaxHeight().part(Part.DRIVE))
    }
    view.note?.let { note ->
        Card(Modifier.fillMaxWidth(), pad = PaddingValues(20.dp, 14.dp)) { Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Tile(Lucide.Megaphone); Column(Modifier.weight(1f)) { Head("A note from Enablit", 17f); Say(note, 15f) }
        } }
    }
    view.update?.let { new ->
        Card(Modifier.fillMaxWidth(), pad = PaddingValues(20.dp, 14.dp)) { Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Tile(Lucide.Sparkles); Column(Modifier.weight(1f)) { Head("A new version of Enablit is ready", 17f); Say("Version ${new.version}. It takes a few minutes, and your files stay where they are.", 15f) }
            Btn("Later", acts::laterUpdate, kind = BtnKind.LINK); Btn("Get it", acts::getUpdate, icon = Lucide.Download)
        } }
    }
    LinkCard(view, acts, Modifier.part(Part.LINK))
    DevicesCard(view, acts, Modifier.part(Part.LINK, 1))
    val low = Modifier.fillMaxWidth().weight(1f, fill = false).height(305.dp)
    val folders = view.homeFolders; val here = view.face.driveHere; val off = view.face == Face.OFF
    when {
        view.showMissions && (here || off) -> GettingStarted(view, acts, Modifier.fillMaxWidth())
        view.moving.isEmpty() && view.happened.isEmpty() -> Column(low) { YourFiles(view, acts, folders, here, 4) }
        else -> Row(low, Arrangement.spacedBy(22.dp)) {
            Column(Modifier.weight(1.18f).fillMaxHeight()) { YourFiles(view, acts, folders, here, 3) }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                PartHead(if (view.moving.isEmpty()) "Recent activity" else "Moving now", Modifier.part(Part.HEAD, 1)) { SeeAll { acts.go(Page.ACTIVITY) } }
                val moving = view.moving.take(3)
                val rows = moving.map<Moving, @Composable () -> Unit> { { MovingRow(it, null) } } + view.happened.take(5 - (moving.size * 3 + 1) / 2).map { { EventRow(it) } }
                Rows(rows, Modifier.part(Part.FILES, 6).then(if (rows.size > 3) Modifier.weight(1f) else Modifier), fill = rows.size > 3)
            }
        }
    }
}

@Composable
private fun SeeAll(go: () -> Unit) = Btn("See all", go, kind = BtnKind.LINK)

@Composable
private fun Hero(view: View, acts: Acts, modifier: Modifier) {
    val c = GraphiteTheme.colors
    val face = view.face; val good = face == Face.ON || face == Face.MOVING
    val source = remember { MutableInteractionSource() }; val pressed by source.collectIsPressedAsState()
    val shape = RoundedCornerShape(8.dp)
    val fill = when (face) { Face.ON, Face.MOVING -> c.tintBlue; Face.DRIVE_AWAY, Face.FOLDER_GONE, Face.NOT_ALLOWED, Face.BLOCKED -> c.tintRed; Face.OFF -> if (view.stage.problem == null) c.tintViolet else c.tintRed; else -> c.surface3 }
    val computer = if (view.mac) "Your Mac" else "Windows"
    // They could, but the owner has not allowed it yet.
    val offerWifi = (face == Face.RECONNECTING || face == Face.NO_INTERNET) && !view.onWifi && view.far.near != null
    val (title, line) = when (face) {
        Face.ON -> "Your cloud is on" to "Open your drive on any phone or computer."
        Face.MOVING -> "Your cloud is on" to when (view.movingFiles) { 0 -> "Open your drive on any phone or computer."; 1 -> "1 file is on its way."; else -> "${view.movingFiles} files are on their way." }
        Face.RECONNECTING -> if (view.onWifi) "Only on your Wi-Fi" to "Enablit can’t reach the internet and keeps trying. Devices on the same Wi-Fi can still open your files and send you some."
            else "Reconnecting…" to "Your cloud comes back by itself. Your files still open on this computer" + if (offerWifi) ", and on the same Wi-Fi if you allow it." else "."
        Face.NO_INTERNET -> "Waiting for internet" to "Your files still open on this computer." + if (view.far.near == null) " Your cloud comes back when your internet does." else " To share them with devices next to you, any Wi-Fi will do, even one without internet."
        Face.DRIVE_AWAY -> "Can’t find your drive" to "Plug it back in and it goes online by itself."
        Face.FOLDER_GONE -> "Can’t find your folder" to "Put it back where it was and it goes online by itself."
        Face.REMOVED -> "You can unplug it now" to "Plug it in again and your cloud comes back by itself."
        Face.ALMOST_REMOVED -> "One more step" to "Everything is saved. Click the USB icon next to the clock, choose ${view.drive.name}, then unplug it."
        Face.NOT_ALLOWED -> "Needs your help" to "$computer isn’t letting Enablit use the drive." + if (view.mac) " Allow “Removable Volumes”." else " Allow it in your settings."
        Face.PAUSED -> "Taking a short break" to "We’re fixing something at Enablit. Your cloud comes back by itself. Your files still open on this computer" + if (view.onWifi) " and on the same Wi-Fi." else "."
        Face.OFF -> lookOf(view.stage, view).let { it.title to it.line }
        Face.BLOCKED -> "This computer can’t go online" to "Enablit has stopped it. Your files are safe on your drive. If you think this is a mistake, tell us."
    }
    Row(modifier.heightIn(min = 180.dp).then(if (good) Modifier.focusLine(source, 8.dp).lifted(4.dp, 8.dp, pressed) else Modifier.lifted(4.dp, 8.dp)).clip(shape).background(fill).border(outlined(), shape)
        .then(if (good) Modifier.press(source) { acts.turnOff() } else Modifier).padding(22.dp, 16.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
        Box(Modifier.weatherCard()) { Weather(if (face == Face.OFF) lookOf(view.stage, view).weather else lookOf(face).weather, if (good || view.stage.problem == null && face == Face.OFF) 122.dp else 104.dp) }
        Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
            Head(title, 27f, Modifier.padding(bottom = 4.dp), FontWeight.Bold, line = 1.15f)
            Say(line, 16f)
            if (good) Say("Click here to turn it off", 14.5f, Modifier.padding(top = 9.dp), c.text, FontWeight.Medium, underline = true)
            else if (face == Face.OFF) WhileOff(view, acts, drive = false, centered = false, Modifier.padding(top = 10.dp))
            else if (face != Face.ALMOST_REMOVED && face != Face.PAUSED) Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                if (face == Face.NOT_ALLOWED) Btn("Open settings", acts::allowInSystem, kind = BtnKind.PRIMARY)
                if (offerWifi) Btn("Use Wi-Fi", { acts.go(Page.SHARING) }, icon = Lucide.Wifi)
                if (face == Face.REMOVED) Btn("Use another drive", { acts.ask(Ask.AnotherDrive) })
                else ReportLink(acts, AppProblem(title.replace("’", "'"), "HOME_$face", screen = "home"))
            }
        }
    }
}

@Composable
private fun TheDrive(view: View, acts: Acts, modifier: Modifier) {
    val drive = view.drive; val off = view.face == Face.OFF; val here = if (off) view.driveHere else view.face.driveHere
    val says = when (view.face) {
        Face.REMOVED -> "Safely removed"; Face.ALMOST_REMOVED -> "Everything is saved"; Face.DRIVE_AWAY -> "Not plugged in"; Face.FOLDER_GONE -> "Not found"
        Face.NOT_ALLOWED -> if (drive.canRemove) "Plugged in, not allowed yet" else "Not allowed yet"
        else -> if (here && drive.free != null && drive.total != null) "${Words.size(drive.free)} free of ${Words.size(drive.total)}" else if (off) driveSays(view.stage, drive.folder) else "Online"
    }
    Card(modifier, pad = PaddingValues(20.dp, 18.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Tile(if (drive.folder) Lucide.Folder else Lucide.HardDrive); Column(Modifier.weight(1f)) { Head(drive.name, 19f, maxLines = 1); Say(says, 14.5f, maxLines = 1) }
        }
        Box(Modifier.weight(1f))
        val used = if (drive.free != null && drive.total != null && drive.total > 0) 1 - drive.free.toFloat() / drive.total else 0f
        Fill(if (used > 0f) used.coerceAtLeast(.02f) else 0f, Modifier.alpha(if (here) 1f else .45f))
        Box(Modifier.weight(1f))
        Row(Modifier.heightIn(min = 45.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            when (view.face) {
                Face.REMOVED -> Say("Waiting for you to plug it in again", 14.5f)
                Face.ALMOST_REMOVED -> Say("Waiting for you to unplug it", 14.5f)
                Face.DRIVE_AWAY, Face.FOLDER_GONE -> Btn("Use another drive", { acts.ask(Ask.AnotherDrive) })
                Face.NOT_ALLOWED -> Say("Your files are safe on the drive", 14.5f)
                Face.OFF -> if (here) { ShowDrive(view, acts); Btn("Change", { acts.ask(Ask.AnotherDrive) }, kind = BtnKind.LINK) } else Btn("Use another drive", { acts.ask(Ask.AnotherDrive) })
                else -> { Btn("Open files", { acts.go(Page.FILES) }); Btn("Change", { acts.ask(Ask.AnotherDrive) }, kind = BtnKind.LINK) }
            }
        }
    }
}

@Composable
private fun ColumnScope.YourFiles(view: View, acts: Acts, folders: Loaded<List<HomeFolder>>, here: Boolean, across: Int) {
    val c = GraphiteTheme.colors
    PartHead("Your files", Modifier.part(Part.HEAD)) { if (here) SeeAll { acts.go(Page.FILES) } }
    val list = folders.orNull
    when {
        view.face == Face.OFF -> Nothing(Lucide.Folder, "Your files show up here", "Turn on your cloud to see them here, and to open them from anywhere.")
        folders is Loaded.Failed -> CouldNotShow("Your folders didn’t come up", folders.problem, acts) { acts.go(Page.HOME) }
        list == null -> Box(Modifier.fillMaxSize())
        list.isEmpty() -> Dashed(Modifier.fillMaxWidth().part(Part.FILES)) {
            Row(Modifier.padding(22.dp, 20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Tile(Lucide.ArrowUp); Column(Modifier.weight(1f)) { Head("Add your first files", 18f); Say("Drop them here, or add them from your phone.", 14.5f) }; if (here) Btn("Add files", acts::pickFiles)
            }
        }
        else -> Column(Modifier.fillMaxWidth().weight(1f).padding(top = 2.dp).alpha(if (here) 1f else .45f), Arrangement.spacedBy(11.dp)) {
            repeat(2) { line ->
                Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(12.dp)) {
                    repeat(across) { n ->
                        val folder = list.getOrNull(line * across + n)
                        if (folder == null) Box(Modifier.weight(1f)) else FolderCard(folder.name, view.counts(folder.name)?.let(Words::files), c.tint(line * across + n), Modifier.weight(1f).fillMaxHeight().part(Part.FILES, line * across + n), here, tall = true) { acts.openFolder(folder.name) }
                    }
                }
            }
        }
    }
}

@Composable
private fun GettingStarted(view: View, acts: Acts, modifier: Modifier) = Column(modifier) {
    val on = view.face != Face.OFF
    val steps = listOf<Triple<String, Boolean, () -> Unit>>(Triple("Turn on your cloud", on, acts::turnOn), Triple("Open it on your phone or laptop", Mission.OPEN in view.missions) { acts.ask(Ask.FirstCode) },
        Triple("Send yourself a file", Mission.SEND in view.missions) { acts.ask(Ask.SendHelp) }, Triple("Share something", Mission.SHARE in view.missions) { acts.ask(Ask.Invite) })
    PartHead("Getting started", Modifier.part(Part.HEAD)) { Say("${steps.count { it.second }} of 4 done", 14.5f); Btn("Hide", acts::hideMissions, kind = BtnKind.LINK) }
    Rows(steps.mapIndexed { n, (name, done, show) -> { ListRow(55.dp, 14.dp, 11.dp) {
        StepMark(done, false, "${n + 1}"); Head(name, 17f, Modifier.weight(1f), color = if (done) quiet else ink); if (done) Say("Done", 14.5f) else if (on || n == 0) Btn(if (n == 0) "Turn on" else "Show me", show, size = 15f, pad = PaddingValues(16.dp, 7.dp), enabled = n > 0 || view.stage == Stage.Ready || view.stage == Stage.Resting)
    } } }, Modifier.part(Part.FILES))
}
