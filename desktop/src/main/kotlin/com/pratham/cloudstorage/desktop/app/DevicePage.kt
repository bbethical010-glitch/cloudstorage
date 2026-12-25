package com.pratham.cloudstorage.desktop.app

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.OtherDevice
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

internal val OtherDevice.Kind.icon get() = if (this == OtherDevice.Kind.PHONE) Lucide.Smartphone else Lucide.Laptop

/** This computer and the other devices, side by side. The one that is open is filled. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Places(view: View, acts: Acts) = FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) {
    val c = GraphiteTheme.colors; val far = view.far
    PlaceCard(Lucide.Monitor, "This computer", view.drive.name, null, far.open == null, c.secondary, c.onSecondary) { acts.openDevice(null) }
    far.devices.forEach { device ->
        PlaceCard(device.kind.icon, device.name, when (device.online) { true -> "On"; false -> "Not online"; null -> "Looking…" }, when (device.online) { true -> c.success; false -> c.errorFill; null -> c.text3 },
            far.open == device.id, c.tintBlue, c.text) { acts.openDevice(device.id) }
    }
    Box(Modifier.heightIn(min = 56.dp), Alignment.Center) { Btn("Add a device", { acts.ask(FarAsk.Add) }, kind = BtnKind.LINK) }
}

@Composable
private fun PlaceCard(icon: ImageVector, name: String, line: String, dot: Color?, on: Boolean, fill: Color, ink: Color, onClick: () -> Unit) {
    val c = GraphiteTheme.colors
    val source = remember { MutableInteractionSource() }; val hover by source.collectIsHoveredAsState()
    val shape = RoundedCornerShape(8.dp); val color = if (on) ink else c.text
    Row(Modifier.heightIn(min = 56.dp).focusLine(source, 8.dp).clip(shape).background(if (on) fill else if (hover) c.surface2 else c.surface).border(outlined(), shape)
        .press(source, role = Role.Tab, onClick = onClick).semantics { selected = on }.padding(12.dp, 7.dp, 15.dp, 7.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
        Ic(icon, 20.dp, color)
        Column(Modifier.widthIn(max = 200.dp)) {
            Head(name, 16f, color = color, maxLines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (dot != null) Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
                Say(line, 14f, color = if (on) ink else quiet, maxLines = 1)
            }
        }
    }
}

/** The files of another device. Its blue head says that this is not the drive in this computer. */
@Composable
internal fun DevicePage(view: View, acts: Acts) {
    val c = GraphiteTheme.colors; val far = view.far
    val device = far.device ?: return
    val inside = far.folder.isNotEmpty(); val name = far.folder.substringAfterLast('/'); val shown = far.files
    val works = shown !is FarFiles.Trouble
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().background(c.tintBlue).padding(28.dp, 24.dp, 28.dp, 18.dp)) {
            PageHead(if (inside) name else device.name, when {
                inside -> "On ${device.name} · in " + LocalCloud.parentOf(far.folder).ifEmpty { "Files" }.replace("/", " / ")
                works -> listOfNotNull(device.drive, "signed in as ${device.user}").joinToString(" · ")
                else -> "Its own drive, not the one in this computer"
            }, if (inside) ({ acts.farFolder(LocalCloud.parentOf(far.folder)) }) else null) {
                if (works && device.may("CREATE_FOLDER")) Btn("New folder", { acts.ask(FarAsk.NewFolder(device, far.folder)) }, icon = Lucide.FolderPlus)
                if (works && device.may("UPLOAD")) Btn("Send files there", acts::pickFiles, kind = BtnKind.PRIMARY, icon = Lucide.Upload)
                if (!inside) IconBtn(Lucide.EllipsisVertical, "More for ${device.name}", { acts.ask(FarAsk.DeviceMenu(device)) })
                else if (works) IconBtn(Lucide.EllipsisVertical, "More for $name", { acts.ask(FarAsk.FileMenu(device, CloudFile(name, far.folder, true, 0, 0), false)) })
            }
        }
        Column(Modifier.weight(1f).padding(28.dp, 18.dp, 28.dp, 24.dp), Arrangement.spacedBy(18.dp)) {
            if (!inside) Places(view, acts)
            when (shown) {
                is FarFiles.Loading -> AMoment()
                is FarFiles.Trouble -> InTheWay(shown, device, acts)
                is FarFiles.Here -> FarList(shown.files, device, view, acts)
            }
        }
    }
}

@Composable
private fun ColumnScope.InTheWay(it: FarFiles.Trouble, device: DeviceCard, acts: Acts) {
    val c = GraphiteTheme.colors; val signIn = it.way == FarFiles.Way.SIGN_IN
    Column(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Tile(if (signIn) device.kind.icon else if (it.way == FarFiles.Way.UNREACHABLE) Lucide.CloudOff else Lucide.TriangleAlert, if (signIn) c.tintMustard else c.tintRed, 64.dp)
        Head(it.title, 24f, weight = FontWeight.Bold, align = TextAlign.Center); Say(it.why, 16f, Modifier.widthIn(max = 480.dp), align = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (signIn) Btn("Sign in", acts::signInAgain, kind = BtnKind.PRIMARY) else Btn("Try again", acts::farReload, kind = BtnKind.PRIMARY)
            if (it.way != FarFiles.Way.OTHER) Btn("Remove it from here", { acts.ask(FarAsk.Remove(device)) })
        }
        ReportLink(acts, it.problem)
    }
}

@Composable
private fun ColumnScope.FarList(all: List<CloudFile>, device: DeviceCard, view: View, acts: Acts) {
    val c = GraphiteTheme.colors; val far = view.far
    if (all.isEmpty()) { Nothing(Lucide.Folder, "Nothing in here yet", if (device.may("UPLOAD")) "Drop files here to send them to ${device.name}." else "Files show up here once someone adds them on ${device.name}."); return }
    Field(null, far.words, { far.words = it }, Modifier.fillMaxWidth(), hint = "Search this folder", size = 15.5f, icon = Lucide.Search, pad = PaddingValues(14.dp, 11.dp)) {
        if (far.words.isNotEmpty()) Btn("Clear", { far.words = "" }, kind = BtnKind.LINK, size = 14.5f, pad = PaddingValues(4.dp, 0.dp))
    }
    val words = far.words.trim()
    val (folders, files) = remember(all, words) { all.filter { words.isEmpty() || it.name.contains(words, ignoreCase = true) }.partition { it.isFolder } }
    if (folders.isEmpty() && files.isEmpty()) { Nothing(Lucide.Search, "Nothing found", "This looks through this folder only. Try fewer letters, or another folder."); return }
    key(device.id, far.folder) {
        val state = rememberLazyGridState()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize(), state, horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                itemsIndexed(folders, { _, folder -> folder.path }) { n, folder ->
                    FolderCard(folder.name, "Folder", c.tint(n), Modifier.padding(top = 2.dp, bottom = if (n / 4 == (folders.size - 1) / 4) 18.dp else 9.dp)) { acts.farFolder(folder.path) }
                }
                files.forEachIndexed { n, file -> wide(file.path) { Slice(n == 0, n == files.lastIndex) { FarRow(file, device, file.path in far.saved, acts) } } }
            }
            VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight().offset(16.dp))
        }
    }
}

@Composable
private fun FarRow(file: CloudFile, device: DeviceCard, saved: Boolean, acts: Acts) {
    val c = GraphiteTheme.colors
    val menu = { acts.ask(FarAsk.FileMenu(device, file, saved)) }
    ListRow(57.dp, onClick = menu) {
        FileTile(file.name, false); TwoLines(file.name, listOfNotNull(Words.size(file.size), file.changedAt.takeIf { it > 0 }?.let { Words.day(it) }).joinToString(" · "))
        if (saved) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Ic(Lucide.Check, 17.dp, c.success); Say("Saved here", 14.5f, color = c.success) }
        if (device.may("DOWNLOAD")) Btn("Save", { acts.save(device, file) }, icon = Lucide.Download)
        IconBtn(Lucide.EllipsisVertical, "More for ${file.name}", menu)
    }
}
