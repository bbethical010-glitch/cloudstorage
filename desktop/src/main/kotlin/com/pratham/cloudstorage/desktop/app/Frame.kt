package com.pratham.cloudstorage.desktop.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.FileTypeClass
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.fileTypeClassOf

/** What each face says in the corner and which weather goes with it. */
class FaceLook(val weather: WeatherState, val corner: String, val dot: Int, val away: String? = null)
fun lookOf(face: Face): FaceLook = when (face) {
    Face.ON -> FaceLook(WeatherState.On, "Cloud is on", 0)
    Face.MOVING -> FaceLook(WeatherState.Busy, "Cloud is on", 0)
    Face.RECONNECTING -> FaceLook(WeatherState.Starting, "Reconnecting", 1)
    Face.NO_INTERNET -> FaceLook(WeatherState.Offline, "No internet", 2)
    Face.DRIVE_AWAY -> FaceLook(WeatherState.NoFolder, "Unplugged", 2, "Not plugged in")
    Face.FOLDER_GONE -> FaceLook(WeatherState.NoFolder, "Not found", 2, "Not found")
    Face.REMOVED -> FaceLook(WeatherState.Waiting, "Removed", 1, "Removed")
    Face.ALMOST_REMOVED -> FaceLook(WeatherState.Waiting, "Almost done", 1, "Removed")
    Face.NOT_ALLOWED -> FaceLook(WeatherState.Needs, "Needs help", 2)
    Face.PAUSED -> FaceLook(WeatherState.Local, "Short break", 1)
    Face.BLOCKED -> FaceLook(WeatherState.Needs, "Not online", 2)
    Face.OFF -> FaceLook(WeatherState.Off, "Cloud is off", 1)
}

/** Turns the window light or dark, in one click from every page. */
internal val LocalLightDark = compositionLocalOf<() -> Unit> { {} }
@Composable
internal fun LightDark(view: View) { val dark = isDark(view.look); IconBtn(if (dark) Lucide.Sun else Lucide.Moon, if (dark) "Turn it light" else "Turn it dark", LocalLightDark.current) }

/** The phone's five places, and under them the things people need at any moment. */
@Composable
fun Frame(view: View, acts: Acts, page: @Composable () -> Unit) {
    val c = GraphiteTheme.colors
    val look = if (view.face == Face.RECONNECTING && view.onWifi) FaceLook(WeatherState.Local, "Wi-Fi only", 1) else if (view.face != Face.OFF) lookOf(view.face) else cornerOf(view.stage).let { (corner, dot) -> FaceLook(lookOf(view.stage, view).weather, corner, dot, if (view.driveHere) null else driveSays(view.stage, view.drive.folder)) }
    Row(Modifier.fillMaxSize()) {
        Row(Modifier.width(218.dp).fillMaxHeight().part(Part.SIDE).background(c.surface)) {
            Column(Modifier.weight(1f).padding(14.dp, 20.dp, 14.dp, 12.dp), Arrangement.spacedBy(5.dp)) {
                Row(Modifier.padding(8.dp, 0.dp, 0.dp, 14.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { Weather(look.weather, 34.dp, still = true); Head("Enablit", 23f, Modifier.weight(1f), FontWeight.Bold); LightDark(view) }
                val places = listOf(Triple(Page.HOME, "Home", Lucide.House), Triple(Page.FILES, "Files", Lucide.Folder), Triple(Page.ACTIVITY, "Activity", Lucide.ArrowUpDown),
                    Triple(Page.SHARING, "Sharing", Lucide.Link), Triple(Page.MORE, "More", Lucide.Ellipsis))
                places.forEachIndexed { n, (place, name, icon) -> Place(name, icon, place == view.page || place == Page.FILES && view.page == Page.BIN, Modifier.part(Part.SIDE_BUTTON, n)) { acts.go(place) } }
                Box(Modifier.weight(1f))
                ReportPlace(acts::reportByHand, Modifier.part(Part.DOCK))
                Dock(view, acts, look, Modifier.part(Part.DOCK))
            }
            Box(Modifier.width(Line).fillMaxHeight().background(c.outline))
        }
        Box(Modifier.weight(1f).fillMaxHeight()) { page() }
    }
}

@Composable
private fun Place(name: String, icon: ImageVector, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = GraphiteTheme.colors
    val source = remember { MutableInteractionSource() }; val hover by source.collectIsHoveredAsState()
    val shape = RoundedCornerShape(6.dp); val color = if (on) c.onSecondary else c.text
    Row(modifier.fillMaxWidth().focusLine(source, 6.dp).clip(shape).background(if (on) c.secondary else if (hover) c.surface2 else Color.Transparent)
        .border(Line, if (on) c.outline else Color.Transparent, shape).press(source, role = Role.Tab, onClick = onClick).semantics { selected = on }.padding(14.dp, 11.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Ic(icon, 20.dp, color); Head(name, 16.5f, color = color, line = 1.45f) }
}

/** Always in sight, and quieter than the places above it: it opens a question, not a page. */
@Composable
private fun ReportPlace(onClick: () -> Unit, modifier: Modifier) {
    val c = GraphiteTheme.colors
    val source = remember { MutableInteractionSource() }; val hover by source.collectIsHoveredAsState()
    Row(modifier.fillMaxWidth().focusLine(source, 6.dp).clip(RoundedCornerShape(6.dp)).background(if (hover) c.surface2 else Color.Transparent).press(source, role = Role.Button, onClick = onClick).padding(14.dp, 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Ic(Lucide.Bug, 18.dp, c.text2); Say("Report a problem", 14.5f) }
}

@Composable
private fun Dock(view: View, acts: Acts, look: FaceLook, modifier: Modifier) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(8.dp); val small = PaddingValues(12.dp, 8.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(c.surface2).border(outlined(), shape).padding(12.dp), Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            Dot(when (look.dot) { 0 -> c.success; 1 -> c.text3; else -> c.errorFill })
            Head(look.corner, 14.5f, Modifier.weight(1f), maxLines = 1)
            val source = remember { MutableInteractionSource() }
            // While it wakes up, or waits for the internet, the switch is on already: another click stops that.
            val on = view.face != Face.OFF || view.stage is Stage.Waking || view.stage == Stage.Awake || view.stage == Stage.NoInternet
            Box(Modifier.focusLine(source, 12.dp).press(source, role = Role.Switch) { if (on) acts.turnOff() else acts.turnOn() }.semantics { contentDescription = "Your cloud"; stateDescription = if (on) "On" else "Off" }) { SwitchArt(on, small = true) }
        }
        Btn("Copy link", acts::copyLink, Modifier.fillMaxWidth(), icon = Lucide.Copy, size = 15f, pad = small, wide = true, enabled = view.link != null)
        if (view.drive.canRemove) Btn(if (view.ejecting) "Removing…" else look.away ?: "Safely remove", acts::removeDrive, Modifier.fillMaxWidth(), icon = ComputerIcons.Eject, size = 15f, pad = small, wide = true, enabled = look.away == null && !view.ejecting)
    }
}

/** A page: its name, one sentence, what can be done, then the rest. */
@Composable
fun PageBody(least: Dp = 0.dp, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    if (!scroll) { Column(Modifier.fillMaxSize().padding(28.dp, 24.dp), Arrangement.spacedBy(18.dp), content = content); return }
    // As high as the window, or higher: then it scrolls.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val high = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().then(if (least > 0.dp) Modifier.heightIn(maxOf(high, least), maxOf(high, least)) else Modifier.heightIn(min = high)).padding(28.dp, 24.dp), Arrangement.spacedBy(18.dp), content = content)
        }
    }
}

/** Said only when it takes long enough to wonder. */
@Composable
fun AMoment() { var long by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { delay(400); long = true }; if (long) Say("Just a moment…", 16f) }

@Composable
fun PageHead(title: String, line: String, back: (() -> Unit)? = null, acts: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (back != null) IconBtn(Lucide.ArrowLeft, "Back", back)
        Column(Modifier.weight(1f)) { Head(title, 31f, weight = FontWeight.Bold, line = 1.12f, maxLines = 1); Say(line, 16f, Modifier.padding(top = 3.dp), maxLines = 2) }
        acts()
    }

/** A heading over a list, with something small at its end. */
@Composable
fun PartHead(title: String, modifier: Modifier = Modifier, end: @Composable RowScope.() -> Unit = {}) =
    Row(modifier.fillMaxWidth().heightIn(min = 43.dp).padding(bottom = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Head(title, 19f, Modifier.weight(1f), maxLines = 1); end() }

@Composable
fun LinkBox(text: String, modifier: Modifier = Modifier, dim: Boolean = false, icon: ImageVector = Lucide.Link) {
    val c = GraphiteTheme.colors; val shape = RoundedCornerShape(6.dp)
    Row(modifier.heightIn(min = 45.dp).alpha(if (dim) .45f else 1f).clip(shape).background(c.surface2).border(outlined(), shape).padding(14.dp, 10.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
        Ic(icon, 17.dp); Say(text, 15.5f, color = c.text, maxLines = 1)
    }
}
fun shown(link: String?): String = link.orEmpty().removePrefix("https://").removePrefix("http://")

/** Your link, on Home and on Sharing: copy it, show it as a code, or invite someone. */
@Composable
fun LinkCard(view: View, acts: Acts, modifier: Modifier = Modifier) {
    val works = view.face.linkWorks
    val says = when { works -> "Works in any browser"; view.face == Face.NO_INTERNET || view.face == Face.RECONNECTING -> "Works once you’re back online"; view.face == Face.PAUSED -> "Works again after the break"; view.face == Face.BLOCKED -> "Doesn’t work now"; view.face == Face.OFF -> "Works while your cloud is on"; else -> "Works again once your drive is back" }
    Card(modifier.fillMaxWidth(), pad = PaddingValues(20.dp, 14.dp, 20.dp, 18.dp), gap = 8.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) { Head("Your link", 19f, Modifier.weight(1f)); Say(says, 14.5f) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            LinkBox(shown(view.link).ifEmpty { "You get it when you turn on your cloud" }, Modifier.weight(1f), !works)
            // While the cloud is off, turning it on comes first.
            Btn("Copy link", acts::copyLink, kind = if (view.face == Face.OFF) BtnKind.PLAIN else BtnKind.PRIMARY, icon = Lucide.Copy, enabled = view.link != null)
            Btn("Show code", { acts.ask(Ask.Code) }, icon = Lucide.QrCode, enabled = view.link != null)
            Btn("Invite someone", { acts.ask(Ask.Invite) }, icon = Lucide.Users, enabled = view.link != null)
        }
    }
}

@Composable
fun ReportLink(acts: Acts, problem: AppProblem, modifier: Modifier = Modifier) = Btn("Report this problem", { acts.problem(problem) }, modifier, BtnKind.LINK, pad = PaddingValues(4.dp, 8.dp))

/** What is wrong with what was typed or picked, right there. */
@Composable
fun Red(wrong: Wrong, acts: Acts) = Column(horizontalAlignment = Alignment.Start) {
    Say(wrong.text, 15f, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, GraphiteTheme.colors.error, FontWeight.Medium)
    Btn("Report this problem", { acts.problem(wrong.problem) }, kind = BtnKind.LINK, size = 14.5f, pad = PaddingValues(0.dp, 4.dp))
}

/** Something that should be here didn't come: say so, offer to try again, and to report it. */
@Composable
fun CouldNotShow(text: String, problem: AppProblem, acts: Acts, again: () -> Unit) = Dashed(Modifier.fillMaxWidth()) {
    Row(Modifier.padding(22.dp, 18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Tile(Lucide.TriangleAlert, GraphiteTheme.colors.tintRed); Head(text, 17f, Modifier.weight(1f)); ReportLink(acts, problem); Btn("Try again", again)
    }
}

/** The tile and colour of a file by its kind; folders are mustard. */
@Composable
fun FileTile(name: String, folder: Boolean, size: Dp = 42.dp) {
    val c = GraphiteTheme.colors
    val (icon, fill) = when (fileTypeClassOf(folder, null, name)) {
        FileTypeClass.FOLDER -> Lucide.Folder to c.tintMustard
        FileTypeClass.IMAGE -> Lucide.Image to c.tintGreen
        FileTypeClass.VIDEO -> Lucide.Film to c.tintViolet
        FileTypeClass.AUDIO -> Lucide.Music to c.tintRed
        FileTypeClass.ARCHIVE -> Lucide.FolderArchive to c.tintMustard
        FileTypeClass.CODE -> Lucide.FileCode to c.tintBlue
        FileTypeClass.PDF, FileTypeClass.DOCUMENT -> Lucide.FileText to c.tintBlue
        FileTypeClass.OTHER -> Lucide.File to c.surface2
    }
    Tile(icon, fill, size)
}

@Composable
fun EventRow(event: Happened) {
    val c = GraphiteTheme.colors
    ListRow(46.dp, 14.dp, 11.dp) { Tile(event.icon, c.tint(event.tint), 31.dp); Say(event.text, 16f, Modifier.weight(1f), c.text, maxLines = 1); Say(Words.time(event.at), 14.5f) }
}

/** The same in the list of one day, with the folder and always the time of day. */
@Composable
fun DayRow(event: Happened) {
    val c = GraphiteTheme.colors
    ListRow(46.dp, 14.dp, 11.dp) {
        Tile(event.icon, c.tint(event.tint), 31.dp); Say(event.text, 16f, Modifier.weight(1f), c.text, maxLines = 1)
        event.place?.takeIf { it.startsWith("In ") }?.let { Say(it, 14.5f, Modifier.widthIn(max = 260.dp), maxLines = 1) }
        Say(Words.clock(event.at), 14.5f)
    }
}

private fun line(vararg parts: String) = parts.filter { it.isNotEmpty() }.joinToString(" · ")

@Composable
fun MovingRow(item: Moving, onStop: (() -> Unit)?) {
    val c = GraphiteTheme.colors
    ListRow {
        FileTile(item.name, false)
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Head(item.name, 17f, Modifier.weight(1f), maxLines = 1)
                val percent = item.percent?.let { "$it%" }.orEmpty()
                Say(if (onStop == null) item.left.ifEmpty { percent } else percent, 14.5f, color = if (onStop == null) quiet else c.text)
            }
            Fill((item.percent ?: 0) / 100f, color = if (item.leaving) c.info else c.primary)
            if (onStop != null) Say(line(item.other?.let { if (item.leaving) "To $it" else "From $it" } ?: if (item.leaving) "Leaving" else "Arriving", item.size, item.left, if (item.speed > 0) "${Words.size(item.speed)}/s" else ""), 14.5f, maxLines = 1)
        }
        if (onStop != null && item.canStop) IconBtn(Lucide.X, "Stop ${item.name}", onStop)
    }
}
