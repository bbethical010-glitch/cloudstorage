package com.pratham.cloudstorage.ui_v2.files

import androidx.compose.ui.text.TextRange
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.BinItem
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.FilesPlace
import com.pratham.cloudstorage.NativeDocument
import com.pratham.cloudstorage.NativeFileEntry
import com.pratham.cloudstorage.PhoneFilesActions
import com.pratham.cloudstorage.PhoneLibraryState
import com.pratham.cloudstorage.transferBytes
import com.pratham.cloudstorage.ui_v2.components.graphite.GBottomSheet
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonSize
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GChoice
import com.pratham.cloudstorage.ui_v2.components.graphite.GChoices
import com.pratham.cloudstorage.ui_v2.components.graphite.GDialog
import com.pratham.cloudstorage.ui_v2.components.graphite.GEmptyState
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorLevel
import com.pratham.cloudstorage.ui_v2.components.graphite.GFileRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GFileTypeIcon
import com.pratham.cloudstorage.ui_v2.components.graphite.GFolderCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.folderTint
import com.pratham.cloudstorage.ui_v2.components.graphite.GListRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GSectionHeader
import com.pratham.cloudstorage.ui_v2.components.graphite.GSegmented
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.components.graphite.listCardSegment
import com.pratham.cloudstorage.ui_v2.devices.MoveSheet
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.screens.CountRow
import com.pratham.cloudstorage.ui_v2.screens.FilesFilter
import com.pratham.cloudstorage.ui_v2.screens.FilesView
import com.pratham.cloudstorage.ui_v2.screens.order
import com.pratham.cloudstorage.ui_v2.screens.accepts
import com.pratham.cloudstorage.ui_v2.screens.friendlyDay
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.fileTypeClassOf

/** "5 min ago" for what is new, else the day. */
internal fun whenAdded(modified: Long?, now: Long = System.currentTimeMillis()): String {
    val minutes = (now - (modified ?: 0L)) / 60_000
    val day = friendlyDay(modified, now)
    return when {
        modified == null || modified <= 0 || minutes < 0 || day != "Today" -> day
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        else -> "${minutes / 60} h ago"
    }
}

/** The folder something is in, or null in the drive's first folder. */
internal val NativeFileEntry.inFolder: String? get() = path.segments.dropLast(1).lastOrNull()

/** Makes a link to one file. Null where there is no cloud behind the screen. */
val LocalShareFile = androidx.compose.runtime.compositionLocalOf<((NativeFileEntry) -> Unit)?> { null }

/** What the menu of a file or folder on this phone is about. One per screen; [PhoneFileMenu] shows it. */
class FileMenuState {
    internal var entry by mutableStateOf<NativeFileEntry?>(null)
    internal var asking by mutableStateOf(Asking.Menu)
    internal enum class Asking { Menu, Rename, Move, Delete }
    fun open(entry: NativeFileEntry) { this.entry = entry; asking = Asking.Menu }
    internal fun close() { entry = null }
}

/**
 * Everything that can be done with one file or folder of this phone's drive: favorites, opening it elsewhere, moving,
 * renaming and the Bin. The same wherever it is shown.
 */
@Composable
fun PhoneFileMenu(
    menu: FileMenuState, favorites: Set<String>, actions: PhoneFilesActions,
    onRename: (NativeFileEntry, String) -> Unit = actions::rename,
    onDelete: (NativeFileEntry) -> Unit = actions::delete,
    onOpenElsewhere: (NativeFileEntry) -> Unit = actions::open,
) {
    val entry = menu.entry ?: return
    val document = entry.document
    when (menu.asking) {
        FileMenuState.Asking.Menu -> {
            val starred = entry.path.relative in favorites
            val share = LocalShareFile.current
            val choices = buildList {
                add(GChoice(Lucide.Star, if (starred) "Remove from favorites" else "Add to favorites") { actions.favorite(entry, !starred); menu.close() })
                if (!document.directory && share != null) add(GChoice(Lucide.Link, "Share a link") { menu.close(); share(entry) })
                if (!document.directory) add(GChoice(Lucide.ExternalLink, "Open in another app") { onOpenElsewhere(entry); menu.close() })
                add(GChoice(Lucide.FolderInput, "Move to another folder") { menu.asking = FileMenuState.Asking.Move })
                add(GChoice(Lucide.Pencil, "Rename") { menu.asking = FileMenuState.Asking.Rename })
                add(GChoice(Lucide.Trash2, "Move to the Bin", danger = true) { menu.asking = FileMenuState.Asking.Delete })
            }
            GBottomSheet(menu::close, document.name) {
                Text(listOfNotNull(if (document.directory) "Folder" else transferBytes(document.size ?: 0L), entry.inFolder?.let { "In $it" }, friendlyDay(document.modified).takeIf { (document.modified ?: 0) > 0 }).joinToString(" · "),
                    style = EnablitTypographyV2.bodyMedium, color = GraphiteTheme.colors.text2)
                GChoices(choices, {}, Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()))
            }
        }
        FileMenuState.Asking.Rename -> RenameDialog(document, { onRename(entry, it) }, menu::close)
        FileMenuState.Asking.Move -> MoveSheet(document, CanonicalStoragePath.parse(entry.path.segments.dropLast(1).joinToString("/")), "Your files", actions::folders, { actions.move(entry, it) }, menu::close)
        FileMenuState.Asking.Delete -> DeleteDialog(document, "the Bin", { onDelete(entry) }, menu::close)
    }
}

@Composable
internal fun RenameDialog(target: NativeDocument, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember(target.id) { mutableStateOf(target.name) }
    GDialog(
        title = "Rename",
        message = "Pick a new name for “${target.name}”.",
        confirmLabel = "Rename",
        onConfirm = {
            if (name.isNotBlank() && name.trim() != target.name) onRename(name.trim())
            onDismiss()
        },
        onDismiss = onDismiss,
        icon = Lucide.Pencil,
    ) {
        GTextField(value = name, onValueChange = { name = it }, label = "New name",
            // Everything but the ending, which most people want to keep.
            typeAtOnce = TextRange(0, if (target.directory) target.name.length else target.name.lastIndexOf('.').takeIf { it > 0 } ?: target.name.length))
    }
}

@Composable
internal fun DeleteDialog(target: NativeDocument, bin: String, onDelete: () -> Unit, onDismiss: () -> Unit) = GDialog(
    title = "Move “${target.name}” to the Bin?",
    message = if (target.directory) "The folder and everything in it go to $bin. You can put them back for 30 days." else "It goes to $bin. You can put it back for 30 days.",
    confirmLabel = "Move to Bin",
    onConfirm = { onDelete(); onDismiss() },
    onDismiss = onDismiss,
    destructive = true,
    icon = Lucide.Trash2,
)

/** A file of this phone's drive outside its folder, so its folder is said. */
@Composable
internal fun PhoneFileRow(entry: NativeFileEntry, place: FilesPlace?, second: String, onClick: () -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier) {
    val document = entry.document
    GFileRow(
        name = document.name, type = fileTypeClassOf(document.directory, document.mimeType, document.name),
        sizeText = entry.inFolder.orEmpty(), modifiedText = second, modifier = modifier, onClick = onClick, onMore = onMore,
        leading = { if (document.directory) GFileTypeIcon(fileTypeClassOf(true, document.mimeType, document.name)) else FilePictureTile(place, document) }
    )
}

/** While the drive is read for the first time, and when it can't be. */
@Composable
internal fun DriveNotRead(library: PhoneLibraryState, actions: PhoneFilesActions, what: String) {
    if (library.driveUnread) GErrorCard(
        GErrorLevel.Nudge, "Couldn't look through your drive", "$what need all of it read once. Check that it's plugged in, then try again.",
        AppProblem("Couldn't look through the drive", "LIBRARY_INDEX"), fixLabel = "Try again", onFix = actions::readAgain
    ) else Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = "Reading your drive" }, color = GraphiteTheme.colors.text)
        Text("Looking through your drive. A large one takes a minute the first time.", style = EnablitTypographyV2.bodyMedium, color = GraphiteTheme.colors.text2)
    }
}

/** Files › Recent: the newest files of the whole drive, by day. */
@Composable
internal fun RecentView(library: PhoneLibraryState, place: FilesPlace?, actions: PhoneFilesActions, menu: FileMenuState, onOpen: (List<NativeFileEntry>, NativeFileEntry) -> Unit, modifier: Modifier = Modifier) {
    val c = GraphiteTheme.colors
    val files = library.recent
    when {
        files == null -> DriveNotRead(library, actions, "Your newest files")
        files.isEmpty() -> GEmptyState(Lucide.Clock, "Nothing here yet", "The files you add last show up here.")
        else -> {
            val now = remember(files) { System.currentTimeMillis() }
            val days = remember(files) { files.groupBy { friendlyDay(it.document.modified, now) }.toList() }
            LazyColumn(modifier.fillMaxSize()) {
                days.forEach { (day, inside) ->
                    item(key = "day:$day") { GSectionHeader(day, Modifier.padding(top = 4.dp, bottom = 6.dp)) }
                    itemsIndexed(inside, key = { _, entry -> entry.path.relative }) { index, entry ->
                        PhoneFileRow(entry, place, whenAdded(entry.document.modified, now).takeIf { it != day } ?: transferBytes(entry.document.size ?: 0L), { onOpen(files, entry) }, { menu.open(entry) },
                            Modifier.listCardSegment(c, index == 0, index == inside.lastIndex))
                    }
                    item(key = "end:$day") { Box(Modifier.size(8.dp)) }
                }
            }
        }
    }
}

/** Files › Favorites. One whose file is gone stays in the list, so that it is back when the file is. */
@Composable
internal fun FavoritesView(library: PhoneLibraryState, place: FilesPlace?, actions: PhoneFilesActions, menu: FileMenuState, look: FilesView, onFolder: (NativeFileEntry) -> Unit,
                           onOpen: (List<NativeFileEntry>, NativeFileEntry) -> Unit, modifier: Modifier = Modifier) {
    val c = GraphiteTheme.colors
    val favorites = library.favorites
    when {
        favorites == null -> DriveNotRead(library, actions, "Your favorites")
        favorites.isEmpty() -> GEmptyState(Lucide.Star, "No favorites yet", "Open the menu of a file or folder and choose Add to favorites. It's then always one tap away.")
        else -> {
            val folders = remember(favorites) { favorites.mapNotNull { it.entry }.filter { it.document.directory } }
            val files = remember(favorites, look.sort) { look.sort.order(favorites.mapNotNull { it.entry }.filterNot { it.document.directory }) }
            val gone = remember(favorites) { favorites.filter { it.entry == null } }
            val columns = if (LocalDensity.current.fontScale > 1.3f) 1 else 2
            CountRow("${favorites.size} ${if (favorites.size == 1) "item" else "items"}", look, actions::readAgain)
            LazyColumn(modifier.fillMaxSize()) {
                items(folders.chunked(columns), key = { row -> "folder:" + row.first().path.relative }) { row ->
                    Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { entry ->
                            GFolderCard(entry.document.name, entry.inFolder?.let { "In $it" } ?: if ((entry.document.modified ?: 0L) > 0L) friendlyDay(entry.document.modified) else "Folder",
                                Modifier.weight(1f), c.folderTint(folders.indexOf(entry)), { menu.open(entry) }) { onFolder(entry) }
                        }
                        if (row.size < columns) Box(Modifier.weight(1f))
                    }
                }
                itemsIndexed(files, key = { _, entry -> entry.path.relative }) { index, entry ->
                    PhoneFileRow(entry, place, transferBytes(entry.document.size ?: 0L), { onOpen(files, entry) }, { menu.open(entry) },
                        Modifier.listCardSegment(c, index == 0, index == files.lastIndex && gone.isEmpty()))
                }
                itemsIndexed(gone, key = { _, item -> item.path }) { index, item ->
                    GListRow(item.path.substringAfterLast('/'), "Not on your drive now", Modifier.listCardSegment(c, index == 0 && files.isEmpty(), index == gone.lastIndex), icon = Lucide.FileWarning,
                        trailing = { GButton("Remove", { actions.forgetFavorite(item.path) }, size = GButtonSize.Small, modifier = Modifier.padding(end = 12.dp).semantics { contentDescription = "Remove ${item.path.substringAfterLast('/')} from favorites" }) })
                }
            }
        }
    }
}

/** Files › Bin: what was deleted, here or from a browser, for 30 days. */
@Composable
internal fun BinView(library: PhoneLibraryState, actions: PhoneFilesActions, modifier: Modifier = Modifier) {
    val c = GraphiteTheme.colors
    var emptying by remember { mutableStateOf(false) }
    val items = library.bin
    when {
        library.binUnread -> GErrorCard(GErrorLevel.Nudge, "Couldn't open the Bin", "Nothing in it is lost. Try again in a moment.", AppProblem("Couldn't open the Bin", "LIBRARY_BIN"), fixLabel = "Try again", onFix = actions::look)
        items == null -> Unit // A moment, right after the app starts.
        items.isEmpty() -> GEmptyState(Lucide.Trash2, "The Bin is empty", "Files you delete stay here for 30 days, so you can put them back.")
        else -> Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val busy = PhoneLibraryState.EMPTYING in library.leavingBin
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Deleted files stay here for 30 days.", style = EnablitTypographyV2.bodyMedium, color = c.text2, modifier = Modifier.weight(1f))
                GButton("Empty", { emptying = true }, style = GButtonStyle.Tertiary, size = GButtonSize.Small, enabled = library.leavingBin.isEmpty(), loading = busy)
            }
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(items, key = { _, item -> item.id }) { index, item -> BinRow(item, item.id in library.leavingBin, !busy, { actions.putBack(item) }, Modifier.listCardSegment(c, index == 0, index == items.lastIndex)) }
            }
        }
    }
    if (emptying) GDialog(
        title = "Empty the Bin?",
        message = "${if (items?.size == 1) "1 item is" else "${items.orEmpty().size} items are"} erased for good. This can't be undone.",
        confirmLabel = "Empty the Bin",
        onConfirm = { emptying = false; actions.emptyBin() },
        onDismiss = { emptying = false },
        destructive = true, icon = Lucide.Trash2,
    )
}

@Composable
private fun BinRow(item: BinItem, leaving: Boolean, enabled: Boolean, onPutBack: () -> Unit, modifier: Modifier) = GListRow(
    title = item.name,
    line = when (item.daysLeft) { 0 -> "Goes today"; 1 -> "1 day left"; else -> "${item.daysLeft} days left" },
    modifier = modifier,
    leading = { GFileTypeIcon(fileTypeClassOf(item.directory, "", item.name), size = 40.dp) },
    trailing = { GButton("Put back", onPutBack, size = GButtonSize.Small, enabled = enabled && !leaving, loading = leaving, modifier = Modifier.padding(end = 12.dp).semantics { contentDescription = "Put back ${item.name}" }) }
)

/** Finds a file or folder anywhere on the drive by its name. */
@Composable
internal fun SearchPage(library: PhoneLibraryState, place: FilesPlace?, actions: PhoneFilesActions, menu: FileMenuState, look: FilesView, onFolder: (NativeFileEntry) -> Unit,
                        onOpen: (List<NativeFileEntry>, NativeFileEntry) -> Unit, onBack: () -> Unit, covered: Boolean = false) {
    val c = GraphiteTheme.colors
    var words by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(FilesFilter.All) }
    val focus = remember { FocusRequester() }
    BackHandler(enabled = !covered, onBack = onBack)
    LaunchedEffect(words) { actions.search(words) }
    LaunchedEffect(Unit) { if (words.isEmpty()) focus.requestFocus() }
    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            GIconButton(Lucide.ArrowLeft, "Back to Files", onBack)
            GTextField(words, { words = it.take(200) }, "Search the whole drive", Modifier.weight(1f).focusRequester(focus), placeholder = "Search the whole drive", showLabel = false, leadingIcon = Lucide.Search,
                trailing = if (words.isNotEmpty()) ({ GIconButton(Lucide.X, "Clear search", { words = "" }) }) else null)
        }
        GSegmented(FilesFilter.entries.map { it to it.label }, filter, { filter = it })
        val results = library.results
        val found = remember(results, filter) { results?.entries.orEmpty().filter { filter == FilesFilter.All || (!it.document.directory && filter.accepts(it.document)) } }
        when {
            library.recent == null -> DriveNotRead(library, actions, "Searches")
            words.isBlank() -> Text("Type part of a name. Every folder on your drive is searched.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
            results == null || results.words != words.trim() -> Unit // A moment.
            found.isEmpty() -> GEmptyState(Lucide.Search, "Nothing found", if (filter == FilesFilter.All) "Try a shorter word." else "Try a shorter word, or look in All.")
            else -> {
                CountRow("%,d found on the whole drive".format(found.size), look, actions::readAgain)
                val files = remember(found, look.sort) { look.sort.order(found.filterNot { it.document.directory }) }
                val shown = remember(found, files) { found.filter { it.document.directory } + files }
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(shown, key = { _, entry -> entry.path.relative }) { index, entry ->
                        PhoneFileRow(entry, place, if (entry.document.directory) "Folder" else transferBytes(entry.document.size ?: 0L),
                            { if (entry.document.directory) onFolder(entry) else onOpen(files, entry) }, { menu.open(entry) }, Modifier.listCardSegment(c, index == 0, index == shown.lastIndex))
                    }
                }
            }
        }
    }
}
