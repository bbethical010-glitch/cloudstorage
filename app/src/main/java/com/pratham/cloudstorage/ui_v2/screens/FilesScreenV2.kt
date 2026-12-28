package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.ui.platform.LocalConfiguration
import com.pratham.cloudstorage.ui_v2.components.LightDarkButton
import androidx.compose.ui.text.TextRange
import com.pratham.cloudstorage.PhoneFilesActions
import com.pratham.cloudstorage.PhoneLibraryState
import com.pratham.cloudstorage.ui_v2.components.graphite.GBottomSheet
import com.pratham.cloudstorage.ui_v2.components.graphite.GChoice
import com.pratham.cloudstorage.ui_v2.components.graphite.GChoices
import com.pratham.cloudstorage.ui_v2.devices.DeviceBar
import com.pratham.cloudstorage.ui_v2.devices.PlaceTitle
import com.pratham.cloudstorage.ui_v2.files.BinView
import com.pratham.cloudstorage.ui_v2.files.DeleteDialog
import com.pratham.cloudstorage.ui_v2.files.FavoritesView
import com.pratham.cloudstorage.ui_v2.files.FileMenuState
import com.pratham.cloudstorage.ui_v2.files.PhoneFileMenu
import com.pratham.cloudstorage.ui_v2.files.RecentView
import com.pratham.cloudstorage.ui_v2.files.RenameDialog
import com.pratham.cloudstorage.ui_v2.files.SearchPage
import androidx.compose.foundation.layout.RowScope
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.DeviceRow
import com.pratham.cloudstorage.FilesPlace
import com.pratham.cloudstorage.OtherDevicesActions
import com.pratham.cloudstorage.PhoneFolder
import com.pratham.cloudstorage.ui_v2.devices.DeviceItemSheet
import com.pratham.cloudstorage.ui_v2.devices.MoveSheet
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.IntOffset
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonSize
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.fileTypeIcon
import com.pratham.cloudstorage.ui_v2.files.FILE_PICTURE
import com.pratham.cloudstorage.ui_v2.files.FilePictureTile
import com.pratham.cloudstorage.ui_v2.files.previewKind
import com.pratham.cloudstorage.ui_v2.files.rememberFilePicture
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.fileTypeTintBg
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedContent
import kotlinx.coroutines.delay
import com.pratham.cloudstorage.ui_v2.components.screenFadeThrough
import com.pratham.cloudstorage.ui_v2.components.weather.rememberReduceMotion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AndroidErrorKind
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.NativeDocument
import com.pratham.cloudstorage.NativeFileEntry
import com.pratham.cloudstorage.NativeFilesErrorKind
import com.pratham.cloudstorage.NativeFilesState
import com.pratham.cloudstorage.NativeFolder
import com.pratham.cloudstorage.VaultPathPolicy
import com.pratham.cloudstorage.transferBytes
import com.pratham.cloudstorage.ui_v2.components.graphite.GDialog
import com.pratham.cloudstorage.ui_v2.components.graphite.GEmptyState
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorLevel
import com.pratham.cloudstorage.ui_v2.components.graphite.GFileRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GFolderCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GMenu
import com.pratham.cloudstorage.ui_v2.components.graphite.GMenuItem
import com.pratham.cloudstorage.ui_v2.components.graphite.GSegmented
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.components.graphite.folderTint
import com.pratham.cloudstorage.ui_v2.components.graphite.listCardSegment
import com.pratham.cloudstorage.ui_v2.copy.problem
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.FileTypeClass
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.fileTypeClassOf
import java.util.Calendar
import java.util.Locale

/** What Files shows of this phone's drive: its folders, or one of three lists over the whole of it. */
enum class FilesTab(val label: String) { All("All"), Recent("Recent"), Favorites("Favorites"), Bin("Bin") }

/** The list a file was opened from. The viewer goes through that list, also after the phone was turned. */
enum class FilesSource { Folder, Recent, Favorites, Search }

/** Type filter (approved mockup T4: All, Photos, Documents). Photos holds videos too, like a camera roll. */
enum class FilesFilter(val label: String) { All("All"), Photos("Photos"), Documents("Documents") }

/** Folders always stay visible so people can still move around while filtering. */
internal fun FilesFilter.accepts(doc: NativeDocument): Boolean {
    if (this == FilesFilter.All || doc.directory) return true
    val type = fileTypeClassOf(false, doc.mimeType, doc.name)
    return when (this) {
        FilesFilter.All -> true
        FilesFilter.Photos -> type == FileTypeClass.IMAGE || type == FileTypeClass.VIDEO
        FilesFilter.Documents -> type == FileTypeClass.PDF || type == FileTypeClass.DOCUMENT
    }
}

/** The order of files; folders always come first, by name. */
enum class FilesSort(val label: String) { Name("Name"), Newest("Newest first"), Oldest("Oldest first"), Largest("Largest first") }

internal fun FilesSort.order(files: List<NativeFileEntry>): List<NativeFileEntry> = when (this) {
    FilesSort.Name -> files.sortedWith(NativeFolder.ORDER)
    FilesSort.Newest -> files.sortedByDescending { it.document.modified ?: 0 }
    FilesSort.Oldest -> files.sortedBy { it.document.modified ?: Long.MAX_VALUE }
    FilesSort.Largest -> files.sortedByDescending { it.document.size ?: 0 }
}

/** How this person likes the list, kept between visits. */
internal class FilesView(context: Context) {
    private val prefs = context.getSharedPreferences("files_view", Context.MODE_PRIVATE)
    var sort by mutableStateOf(FilesSort.entries.firstOrNull { it.name == prefs.getString("sort", null) } ?: FilesSort.Name)
        private set
    var tiles by mutableStateOf(prefs.getBoolean("tiles", false))
        private set
    fun sortBy(value: FilesSort) { sort = value; prefs.edit().putString("sort", value.name).apply() }
    fun showTiles(value: Boolean) { tiles = value; prefs.edit().putBoolean("tiles", value).apply() }
}

/** "Today", "Yesterday" or a short date: people read days, not timestamps. */
internal fun friendlyDay(modified: Long?, now: Long = System.currentTimeMillis(), locale: Locale = Locale.getDefault()): String {
    if (modified == null || modified <= 0) return "Date unknown"
    val then = Calendar.getInstance().apply { timeInMillis = modified }
    val today = Calendar.getInstance().apply { timeInMillis = now }
    val yesterday = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, -1) }
    fun Calendar.sameDay(other: Calendar) = get(Calendar.YEAR) == other.get(Calendar.YEAR) && get(Calendar.DAY_OF_YEAR) == other.get(Calendar.DAY_OF_YEAR)
    return when {
        then.sameDay(today) -> "Today"
        then.sameDay(yesterday) -> "Yesterday"
        else -> {
            val month = then.getDisplayName(Calendar.MONTH, Calendar.SHORT, locale).orEmpty()
            val day = then.get(Calendar.DAY_OF_MONTH)
            if (then.get(Calendar.YEAR) == today.get(Calendar.YEAR)) "$day $month" else "$day $month ${then.get(Calendar.YEAR)}"
        }
    }
}

/** Plain words for each reason the folder can't be listed (P1/P5). The raw message stays under details. */
internal data class FilesProblem(val title: String, val why: String, val fix: String?)

internal fun filesProblem(kind: NativeFilesErrorKind?): FilesProblem = when (kind) {
    NativeFilesErrorKind.NO_STORAGE_SELECTED -> FilesProblem("No folder chosen yet", "Choose where your files live.", "Choose folder")
    NativeFilesErrorKind.OWNER_NOT_READY -> FilesProblem("Finish setting up first", "Set your name and password, then your files show up here.", null)
    NativeFilesErrorKind.ACCESS_REVOKED -> AndroidErrorKind.STORAGE_ACCESS_LOST.problem().let { FilesProblem(it.title, it.why, "Choose folder again") }
    NativeFilesErrorKind.PROVIDER_UNAVAILABLE -> FilesProblem("Can't open your folder right now", "Your storage isn't answering. That doesn't mean the folder is empty. A USB drive may be busy or unplugged. Try again in a moment.", "Try again")
    NativeFilesErrorKind.STALE_CONTEXT -> FilesProblem("This folder changed", "Something moved while you were looking. Refresh to see the latest.", "Refresh")
    NativeFilesErrorKind.DEVICE_OFFLINE, NativeFilesErrorKind.DEVICE_SIGN_IN, NativeFilesErrorKind.DEVICE_NO_INTERNET, NativeFilesErrorKind.DEVICE_SERVICE_DOWN,
    NativeFilesErrorKind.DEVICE_DRIVE, NativeFilesErrorKind.DEVICE_REFUSED -> deviceFilesProblem(kind, "the other device", null)
    NativeFilesErrorKind.OPERATION_FAILED, null -> FilesProblem("That didn't work", "Try again. If it keeps happening, report it to us.", "Try again")
}

/** The same for the files of the device called [name]; [why] is what is known about it. */
internal fun deviceFilesProblem(kind: NativeFilesErrorKind?, name: String, why: String?): FilesProblem = FilesProblem(
    when (kind) {
        NativeFilesErrorKind.DEVICE_OFFLINE -> "Can't reach $name"
        NativeFilesErrorKind.DEVICE_SIGN_IN -> "Sign in to $name again"
        NativeFilesErrorKind.DEVICE_NO_INTERNET -> "No internet connection"
        NativeFilesErrorKind.DEVICE_SERVICE_DOWN -> "Enablit's online service isn't answering"
        NativeFilesErrorKind.DEVICE_DRIVE -> "The drive in $name isn't answering"
        else -> "Can't open this folder"
    },
    why ?: "Try again in a moment.",
    if (kind == NativeFilesErrorKind.DEVICE_SIGN_IN) "Sign in" else "Try again"
)

/**
 * Files. A file tap opens the file, a folder tap opens the folder, everything else is in each row's "More" menu, and the
 * system back button goes up. The path above the list goes to any folder on the way, and each folder comes back where it
 * was scrolled to. This phone's drive also has its newest files, favorites, Bin and a search over all of it ([library]).
 * With [onView], a file the app can show itself opens in the viewer, which gets every such file in the order on screen.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreenV2(
    state: NativeFilesState,
    folderUri: Uri?,
    onNavigate: (CanonicalStoragePath) -> Unit,
    onRefresh: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onRename: (NativeDocument, String) -> Unit,
    onDelete: (NativeDocument) -> Unit,
    onOpen: (NativeFileEntry) -> Unit,
    onSelectStorageFolder: () -> Unit,
    onUploadFile: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onView: ((List<NativeFileEntry>, Int, FilesSource) -> Unit)? = null,
    /** Something lies over this screen: the back button belongs to that. */
    covered: Boolean = false,
    /** Where the files are looked into. */
    place: FilesPlace? = remember(folderUri) { folderUri?.let(::PhoneFolder) },
    /** What this phone's drive is called, under the title. */
    drive: String? = null,
    onChooseDevice: () -> Unit = {},
    library: PhoneLibraryState = PhoneLibraryState(),
    phoneActions: PhoneFilesActions = PhoneFilesActions.NONE,
    tab: FilesTab = FilesTab.All,
    onTab: (FilesTab) -> Unit = {},
    /** Set when these are another device's files; then [actions] and what the sign-in there may do say what is offered. */
    device: DeviceRow? = null,
    actions: OtherDevicesActions = OtherDevicesActions.NONE,
    onThisPhone: () -> Unit = {},
) {
    val c = GraphiteTheme.colors
    val context = LocalContext.current
    val look = remember { FilesView(context) }
    // On another device this is a field over the open folder; here it is a page over the whole drive.
    var searching by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(FilesFilter.All) }
    var adding by remember { mutableStateOf(false) }
    var showCreateFolder by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<NativeDocument?>(null) }
    var deleteTarget by remember { mutableStateOf<NativeDocument?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var moveTarget by remember { mutableStateOf<Pair<NativeDocument, CanonicalStoragePath>?>(null) }
    val menu = remember { FileMenuState() }
    val mayCreate = device == null || device.may("CREATE_FOLDER")
    val mayAdd = device == null || device.may("UPLOAD")
    val reduceMotion = rememberReduceMotion()
    val atRoot = state.path.relative.isBlank()
    val parent = CanonicalStoragePath.parse(state.path.relative.substringBeforeLast('/', ""))
    val shownTab = if (device == null) tab else FilesTab.All
    val inFolder = !atRoot && shownTab == FilesTab.All
    val hasPlace = folderUri != null || device != null

    BackHandler(enabled = !covered && (inFolder || shownTab != FilesTab.All || (searching && device != null))) {
        when {
            searching && device != null -> { searching = false; searchQuery = ""; filter = FilesFilter.All }
            shownTab != FilesTab.All -> onTab(FilesTab.All)
            else -> onNavigate(parent)
        }
    }

    // Files outside the open folder, from one of the lists over the whole drive.
    fun openFrom(source: FilesSource): (List<NativeFileEntry>, NativeFileEntry) -> Unit = { files, entry ->
        if (onView == null || previewKind(entry.document) == null) phoneActions.open(entry)
        else files.filter { previewKind(it.document) != null }.let { onView(it, it.indexOf(entry), source) }
    }
    val openFolder: (NativeFileEntry) -> Unit = { searching = false; onTab(FilesTab.All); onNavigate(it.path) }

    if (device == null) PhoneFileMenu(menu, library.favoritePaths, phoneActions,
        onRename = { entry, name -> if (state.lists(entry)) onRename(entry.document, name) else phoneActions.rename(entry, name) },
        onDelete = { entry -> if (state.lists(entry)) onDelete(entry.document) else phoneActions.delete(entry) },
        onOpenElsewhere = { entry -> if (state.lists(entry)) onOpen(entry) else phoneActions.open(entry) })

    // Where each folder on the way here was scrolled to, as index and offset. Going up returns to that place; a folder
    // beside them starts at its top.
    val places = rememberSaveable { HashMap<String, IntArray>() }
    LaunchedEffect(state.path) { places.keys.retainAll { it.isEmpty() || state.path.relative == it || state.path.relative.startsWith("$it/") } }

    if (searching && device == null) SearchPage(library, place, phoneActions, menu, look, openFolder, openFrom(FilesSource.Search), { searching = false; phoneActions.search("") }, covered)
    else Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val folderTitle: @Composable RowScope.() -> Unit = {
            GIconButton(Lucide.ArrowLeft, "Go up a folder", { onNavigate(parent) })
            Text(state.path.segments.lastOrNull().orEmpty(), style = EnablitTypographyV2.headlineMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() })
        }
        // At large text the name needs the whole width, so it stands above the buttons.
        val titleAbove = device == null && !inFolder && LocalDensity.current.fontScale > 1.3f
        if (titleAbove) Row(verticalAlignment = Alignment.CenterVertically) { PlaceTitle(drive, onChooseDevice, Modifier.weight(1f)); LightDarkButton() }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                titleAbove -> Unit
                device != null -> DeviceBar(device, onChooseDevice, Modifier.weight(1f))
                inFolder -> folderTitle()
                else -> PlaceTitle(drive, onChooseDevice, Modifier.weight(1f))
            }
            if (!titleAbove && !inFolder) LightDarkButton()
            if (hasPlace) GIconButton(Lucide.Search, if (device == null) "Search the whole drive" else "Search this folder", {
                searching = !searching
                if (!searching) { searchQuery = ""; filter = FilesFilter.All }
            }, outlined = true)
            if (hasPlace && (mayAdd || mayCreate)) GButton("Add", { adding = true }, style = GButtonStyle.Primary, icon = Lucide.Plus,
                iconOnly = !titleAbove && !inFolder && LocalConfiguration.current.screenWidthDp < 400)
        }
        if (device != null && inFolder) Row(verticalAlignment = Alignment.CenterVertically, content = folderTitle)
        if (inFolder) FolderPath(state.path, onNavigate)
        else if (device == null && hasPlace) GSegmented(FilesTab.entries.map { it to it.label }, shownTab, onTab)
        if (searching) {
            GTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = "Search this folder",
                showLabel = false,
                leadingIcon = Lucide.Search,
                trailing = if (searchQuery.isNotEmpty()) ({ GIconButton(Lucide.X, "Clear search", { searchQuery = "" }) }) else null
            )
            GSegmented(FilesFilter.entries.map { it to it.label }, filter, { filter = it })
        }

        when (shownTab) {
            FilesTab.Recent -> RecentView(library, place, phoneActions, menu, openFrom(FilesSource.Recent))
            FilesTab.Favorites -> FavoritesView(library, place, phoneActions, menu, look, openFolder, openFrom(FilesSource.Favorites))
            FilesTab.Bin -> BinView(library, phoneActions)
            FilesTab.All -> {
        // Opening a folder fades through to it (ScreenMotion), as moving between screens does. Each side of the
        // fade draws its own snapshot, so the folder being left never redraws with the next one's half-loaded state;
        // and a quick load shows no loading frame, so the old folder stays until the new one is ready.
        val phase = when { folderUri == null && device == null -> 0; state.error != null -> 1; state.loading -> 2; else -> 3 }
        var slowLoad by remember { mutableStateOf(false) }
        LaunchedEffect(state.loading, state.path) {
            slowLoad = false
            if (state.loading) { delay(SLOW_FOLDER_LOAD_MS); slowLoad = true }
        }
        // The last view worth showing: a plain cache (not state); recomposition comes from the file state and slowLoad.
        val settled = remember { arrayOfNulls<FolderView>(1) }
        if (settled[0] == null || phase != 2 || slowLoad) {
            settled[0] = FolderView(state.path.relative, phase, state.folder, state.error, state.errorKind)
        }
        AnimatedContent(
            targetState = settled[0]!!,
            transitionSpec = { screenFadeThrough(reduceMotion) },
            contentKey = { it.path to it.phase },
            modifier = Modifier.fillMaxSize(),
            label = "folder",
        ) { view ->
            val shown = view.phase
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    shown == 0 -> GEmptyState(
                        icon = Lucide.FolderOpen,
                        title = "No folder chosen yet",
                        message = "Choose your drive, or a folder on it or on this phone. That's what you'll see from your laptop.",
                        actionLabel = "Choose a folder",
                        onAction = onSelectStorageFolder
                    )
                    shown == 1 && device != null -> {
                        val problem = deviceFilesProblem(view.errorKind, device.name, view.error)
                        GErrorCard(
                            level = GErrorLevel.Nudge, title = problem.title, why = problem.why,
                            problem = AppProblem(problem.title, "OTHER_DEVICE_FILES ${view.errorKind ?: "OTHER"}"),
                            fixLabel = problem.fix, onFix = if (view.errorKind == NativeFilesErrorKind.DEVICE_SIGN_IN) actions::signInAgain else onRefresh,
                            secondaryLabel = "See this phone's files", onSecondary = onThisPhone
                        )
                    }
                    shown == 1 -> {
                        val vault = view.error == VaultPathPolicy.NATIVE_WRITE_MESSAGE
                        val problem = filesProblem(view.errorKind)
                        val fixAction: (() -> Unit)? = when {
                            vault -> null
                            view.errorKind == NativeFilesErrorKind.NO_STORAGE_SELECTED || view.errorKind == NativeFilesErrorKind.ACCESS_REVOKED -> onSelectStorageFolder
                            view.errorKind == NativeFilesErrorKind.OWNER_NOT_READY -> null
                            else -> onRefresh
                        }
                        GErrorCard(
                            level = GErrorLevel.Nudge,
                            title = if (vault) "SecureVault opens in your browser" else problem.title,
                            why = if (vault) view.error ?: problem.why else problem.why,
                            problem = AppProblem(problem.title, "FILES ${view.errorKind ?: "OTHER"}").takeIf { !vault },
                            fixLabel = problem.fix?.takeIf { fixAction != null },
                            onFix = fixAction,
                            supportDetails = view.error.takeIf { !vault }
                        )
                    }
                    shown == 2 -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(5) {
                            Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(GraphiteRadius.Card)).background(c.surface2))
                        }
                    }
                    else -> {
                        val entries = remember(view.folder, searchQuery, filter) {
                            view.folder?.entries.orEmpty().filter {
                                (searchQuery.isBlank() || it.document.name.contains(searchQuery, ignoreCase = true)) && filter.accepts(it.document)
                            }
                        }
                        if (entries.isEmpty()) {
                            val filtering = searchQuery.isNotBlank() || filter != FilesFilter.All
                            GEmptyState(
                                icon = if (filtering) Lucide.Search else Lucide.FolderOpen,
                                title = if (filtering) "Nothing matches" else "This folder is empty",
                                message = when {
                                    filtering -> "Try another word or show all files."
                                    device == null -> "Drag files into Enablit on your laptop and they land here."
                                    mayAdd -> "Add files from this phone and they land here."
                                    else -> "Nothing to show here yet."
                                },
                                actionLabel = when { filtering -> "Show all files"; device != null && mayAdd -> "Add files"; mayCreate -> "New folder"; else -> null },
                                onAction = when { filtering -> ({ searchQuery = ""; filter = FilesFilter.All }); device != null && mayAdd -> actions::addFiles; else -> ({ showCreateFolder = true }) },
                                secondaryLabel = if (filtering) null else "Refresh", onSecondary = onRefresh
                            )
                        } else {
                            CountRow("%,d ${if (entries.size == 1) "item" else "items"}".format(entries.size), look, onRefresh = onRefresh, tiles = true)
                            val folders = remember(entries) { entries.filter { it.document.directory } }
                            val files = remember(entries, look.sort) { look.sort.order(entries.filterNot { it.document.directory }) }
                            val openFile: (NativeFileEntry) -> Unit = { entry ->
                                if (onView == null || previewKind(entry.document) == null) onOpen(entry)
                                else files.filter { previewKind(it.document) != null }.let { onView(it, it.indexOf(entry), FilesSource.Folder) }
                            }
                            val columns = if (LocalDensity.current.fontScale > 1.3f) 1 else 2
                            val more: (NativeFileEntry) -> Unit = { if (device == null) menu.open(it) else menuFor = it.document.id }
                            if (device != null) entries.firstOrNull { it.document.id == menuFor }?.let { entry ->
                                DeviceItemSheet(entry.document, device, { menuFor = null },
                                    onOpen = { if (entry.document.directory) onNavigate(entry.path) else openFile(entry) },
                                    onSave = { actions.save(entry.document) }, onRename = { renameTarget = entry.document },
                                    onMove = { moveTarget = entry.document to state.path }, onDelete = { deleteTarget = entry.document })
                            }
                            // Files can arrive while the list is open. The list holds on to its first visible row, which
                            // would leave a new first file hidden above the top; someone further down is not moved.
                            val listState = remember(view.path) { places[view.path].let { LazyGridState(it?.get(0) ?: 0, it?.get(1) ?: 0) } }
                            LaunchedEffect(listState) {
                                snapshotFlow { intArrayOf(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) }.collect { places[view.path] = it }
                            }
                            val wasAtTop = remember(entries, look.sort) {
                                Snapshot.withoutReadObservation { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 }
                            }
                            LaunchedEffect(entries, look.sort) { if (wasAtTop) listState.scrollToItem(0) }
                            Box(Modifier.fillMaxSize()) {
                                LazyVerticalGrid(GridCells.Fixed(CELLS), Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 8.dp)) {
                                    itemsIndexed(folders, key = { _, entry -> entry.document.id }, span = { _, _ -> GridItemSpan(CELLS / columns) }, contentType = { _, _ -> "folder" }) { i, entry ->
                                        val doc = entry.document
                                        val start = i % columns == 0
                                        Box(Modifier.padding(start = if (start) 0.dp else 6.dp, end = if (start && columns > 1) 6.dp else 0.dp, bottom = 12.dp)) {
                                            GFolderCard(
                                                name = doc.name,
                                                meta = if ((doc.modified ?: 0L) > 0L) friendlyDay(doc.modified) else "Folder",
                                                tint = c.folderTint(i),
                                                onMore = { more(entry) },
                                                onClick = { onNavigate(entry.path) },
                                            )
                                        }
                                    }
                                    if (look.tiles) itemsIndexed(files, key = { _, entry -> entry.document.id }, span = { _, _ -> GridItemSpan(CELLS / (columns + 1)) }, contentType = { _, _ -> "tile" }) { _, entry ->
                                        Box(Modifier.padding(4.dp)) {
                                            FileTile(entry.document, place, onClick = { openFile(entry) }, onMore = { more(entry) })
                                        }
                                    } else itemsIndexed(files, key = { _, entry -> entry.document.id }, span = { _, _ -> GridItemSpan(CELLS) }, contentType = { _, _ -> "row" }) { index, entry ->
                                        val doc = entry.document
                                        Box(Modifier.listCardSegment(c, first = index == 0, last = index == files.lastIndex)) {
                                            GFileRow(
                                                name = doc.name,
                                                type = fileTypeClassOf(false, doc.mimeType, doc.name),
                                                sizeText = transferBytes(doc.size ?: 0L),
                                                modifiedText = friendlyDay(doc.modified),
                                                // S11: a file tap opens the file; a folder tap (above) opens the folder.
                                                onClick = { openFile(entry) },
                                                onMore = { more(entry) },
                                                leading = { FilePictureTile(place, doc) }
                                            )
                                        }
                                    }
                                }
                                FastScroller(listState, Modifier.align(Alignment.TopEnd)) { index ->
                                    val entry = folders.getOrNull(index) ?: files.getOrNull(index - folders.size)
                                    if (index < folders.size || look.sort == FilesSort.Name) entry?.document?.name?.takeIf { it.isNotEmpty() }?.let { String(Character.toChars(Character.toTitleCase(it.codePointAt(0)))) }
                                    else if (look.sort == FilesSort.Largest) entry?.document?.size?.let(::transferBytes)
                                    else friendlyDay(entry?.document?.modified)
                                }
                            }
                        }
                    }
                }
            }
        }
            }
        }
    }

    if (adding) GBottomSheet({ adding = false }, if (device == null) "Add to your drive" else "Add to ${device.name}") {
        GChoices(buildList {
            if (device == null) add(GChoice(Lucide.Camera, "Scan a page", "Papers and receipts, saved as a picture") { onTab(FilesTab.All); onUploadFile() })
            else if (mayAdd) add(GChoice(Lucide.Upload, "Files or photos", "From this phone", act = actions::addFiles))
            if (mayCreate) add(GChoice(Lucide.FolderPlus, "New folder") { onTab(FilesTab.All); showCreateFolder = true })
        }, { adding = false })
    }

    if (showCreateFolder) {
        var name by remember { mutableStateOf("") }
        GDialog(
            title = "New folder",
            message = "Give it a short name you'll recognise.",
            confirmLabel = "Create",
            onConfirm = {
                if (name.isNotBlank()) {
                    onCreateFolder(name.trim())
                    showCreateFolder = false
                }
            },
            onDismiss = { showCreateFolder = false },
            icon = Lucide.FolderPlus,
        ) {
            GTextField(value = name, onValueChange = { name = it }, label = "Folder name", placeholder = "For example, Invoices", typeAtOnce = TextRange.Zero)
        }
    }

    renameTarget?.let { target -> RenameDialog(target, { onRename(target, it) }, { renameTarget = null }) }
    if (device != null) {
        moveTarget?.let { (target, from) -> MoveSheet(target, from, "Files on ${device.name}", actions::folders, { actions.move(target, it) }, { moveTarget = null }) }
        deleteTarget?.let { target -> DeleteDialog(target, "the Bin on ${device.name}", { onDelete(target) }, { deleteTarget = null }) }
    }
}

private fun NativeFilesState.lists(entry: NativeFileEntry) = folder?.entries.orEmpty().any { it.document.id == entry.document.id }

/** How many there are and in which order, with a way to read them again. */
@Composable
internal fun CountRow(text: String, look: FilesView, onRefresh: () -> Unit, tiles: Boolean = false) {
    var sortMenu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = EnablitTypographyV2.labelMedium, color = GraphiteTheme.colors.text2, modifier = Modifier.weight(1f))
        Box {
            GButton(look.sort.label, { sortMenu = true }, style = GButtonStyle.Tertiary, size = GButtonSize.Small, icon = Lucide.ArrowUpDown,
                modifier = Modifier.semantics { contentDescription = "Sort files: ${look.sort.label}" })
            GMenu(sortMenu, { sortMenu = false }, FilesSort.entries.map { sort -> GMenuItem(sort.label, if (sort == look.sort) Lucide.Check else null, onClick = { look.sortBy(sort) }) } +
                GMenuItem("Refresh", Lucide.RefreshCw, onClick = onRefresh))
        }
        if (tiles) GIconButton(if (look.tiles) Lucide.List else Lucide.LayoutGrid, if (look.tiles) "Show as a list" else "Show as pictures", { look.showTiles(!look.tiles) })
    }
}

/** A folder load quicker than this shows no loading frame: the old folder stays until the new one is ready. */
private const val SLOW_FOLDER_LOAD_MS = 250L

/** What the Files list is showing, frozen per side of a fade (see the folder AnimatedContent). */
private data class FolderView(
    val path: String,
    val phase: Int,
    val folder: com.pratham.cloudstorage.NativeFolder?,
    val error: String?,
    val errorKind: NativeFilesErrorKind?,
)

/** Divides by one, two, three and four, for the folder cards and picture tiles that share one list. */
private const val CELLS = 12

/** The way here, one step per folder; each goes to its folder. The last step, this folder, is the title above. */
@Composable
private fun FolderPath(path: CanonicalStoragePath, onNavigate: (CanonicalStoragePath) -> Unit) {
    val c = GraphiteTheme.colors
    val scroll = rememberScrollState()
    // A deep path starts with its nearest folders in view.
    LaunchedEffect(path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll).semantics { contentDescription = "Folder path" }, verticalAlignment = Alignment.CenterVertically) {
        (listOf("Files") + path.segments.dropLast(1)).forEachIndexed { i, name ->
            if (i > 0) Icon(Lucide.ChevronRight, contentDescription = null, tint = c.text2, modifier = Modifier.size(16.dp))
            GButton(name, { onNavigate(CanonicalStoragePath.parse(path.segments.take(i).joinToString("/"))) }, style = GButtonStyle.Tertiary, size = GButtonSize.Small,
                icon = if (i == 0) Lucide.House else null, modifier = Modifier.widthIn(max = 200.dp))
        }
    }
}

/** A file as a picture. Holding it opens the same menu as the row's "More" button. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileTile(document: NativeDocument, place: FilesPlace?, onClick: () -> Unit, onMore: () -> Unit) {
    val c = GraphiteTheme.colors
    val type = fileTypeClassOf(false, document.mimeType, document.name)
    val picture = rememberFilePicture(place, document, 320)
    val shape = RoundedCornerShape(GraphiteRadius.Card)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(c.surface).border(GraphiteStroke.Emphasis, c.outline, shape)
            .combinedClickable(role = Role.Button, onClickLabel = "Open", onLongClickLabel = "More for ${document.name}", onLongClick = onMore, onClick = onClick)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(c.fileTypeTintBg(type)), contentAlignment = Alignment.Center) {
            if (picture != null) Image(picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.testTag(FILE_PICTURE).fillMaxSize())
            else Icon(fileTypeIcon(type), contentDescription = null, tint = c.text, modifier = Modifier.size(32.dp))
            if (picture != null && type == FileTypeClass.VIDEO) Icon(
                Lucide.Play, contentDescription = null, tint = c.text,
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(4.dp)).background(c.surface).padding(4.dp).size(14.dp)
            )
        }
        Text(document.name, style = EnablitTypographyV2.bodySmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
    }
}

/**
 * A handle at the edge for folders of hundreds of files: drag it to any part of the list, with [label] saying where that
 * is. It shows while the list moves and leaves shortly after.
 */
@Composable
private fun FastScroller(state: LazyGridState, modifier: Modifier = Modifier, label: (Int) -> String?) {
    val c = GraphiteTheme.colors
    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    val long by remember(state) { derivedStateOf { state.layoutInfo.totalItemsCount > 4 * state.layoutInfo.visibleItemsInfo.size.coerceAtLeast(8) } }
    LaunchedEffect(state.isScrollInProgress, dragging) {
        if (state.isScrollInProgress || dragging) shown = true else { delay(1_500); shown = false }
    }
    if (!long || !shown) return
    BoxWithConstraints(modifier.fillMaxHeight()) {
        val track = constraints.maxHeight - with(LocalDensity.current) { HANDLE.toPx() }
        var held by remember { mutableFloatStateOf(0f) }
        val last = (state.layoutInfo.totalItemsCount - state.layoutInfo.visibleItemsInfo.size).coerceAtLeast(1)
        val y = if (dragging) held else (state.firstVisibleItemIndex.toFloat() / last).coerceIn(0f, 1f) * track
        Row(Modifier.align(Alignment.TopEnd).offset { IntOffset(14.dp.roundToPx(), y.roundToInt()) }, verticalAlignment = Alignment.CenterVertically) {
            if (dragging) label(state.firstVisibleItemIndex)?.let {
                Text(it, style = EnablitTypographyV2.titleMedium, color = c.onSecondary, maxLines = 1, modifier = Modifier.padding(end = 12.dp)
                    .clip(RoundedCornerShape(GraphiteRadius.Button)).background(c.secondary)
                    .border(GraphiteStroke.Emphasis, c.outline, RoundedCornerShape(GraphiteRadius.Button)).padding(horizontal = 14.dp, vertical = 8.dp))
            }
            Box(
                Modifier.size(width = 28.dp, height = HANDLE).systemGestureExclusion().clearAndSetSemantics {} // TalkBack scrolls the list itself.
                    .pointerInput(state, track) {
                        detectVerticalDragGestures(
                            onDragStart = { held = (state.firstVisibleItemIndex.toFloat() / last).coerceIn(0f, 1f) * track; dragging = true },
                            onDragEnd = { dragging = false }, onDragCancel = { dragging = false }
                        ) { change, by ->
                            change.consume()
                            held = (held + by).coerceIn(0f, track)
                            val total = state.layoutInfo.totalItemsCount
                            scope.launch { state.scrollToItem((held / track * (total - 1)).roundToInt().coerceIn(0, total - 1)) }
                        }
                    },
                contentAlignment = Alignment.CenterEnd
            ) { Box(Modifier.size(width = 14.dp, height = HANDLE).clip(RoundedCornerShape(4.dp)).background(c.secondary).border(GraphiteStroke.Emphasis, c.outline, RoundedCornerShape(4.dp))) }
        }
    }
}

private val HANDLE = 56.dp
