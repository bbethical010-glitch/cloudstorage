package com.pratham.cloudstorage

import android.content.Context
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The drive or folder this phone puts online. [totalBytes] is 0 when its size isn't known, which says nothing about whether it is plugged in. */
data class DriveInfo(val name: String, val external: Boolean, val folder: String?, val totalBytes: Long, val freeBytes: Long) {
    val sized: Boolean get() = totalBytes > 0
    /** Less than a tenth is left. */
    val low: Boolean get() = sized && freeBytes < totalBytes / 10
}

/** [entry] is null while nothing is at [path] on the drive. */
data class FavoriteItem(val path: String, val entry: NativeFileEntry?)

data class BinItem(val id: String, val name: String, val folder: String, val directory: Boolean, val size: Long, val daysLeft: Int)

data class SearchResults(val words: String, val entries: List<NativeFileEntry>)

/** What the screens show about this phone's drive besides the open folder. A null list isn't known yet. */
data class PhoneLibraryState(
    val drive: DriveInfo? = null,
    val recent: List<NativeFileEntry>? = null,
    val favorites: List<FavoriteItem>? = null,
    val bin: List<BinItem>? = null,
    val results: SearchResults? = null,
    /** The whole drive couldn't be read, so there are no newest files, favorites or search results to show. */
    val driveUnread: Boolean = false,
    val binUnread: Boolean = false,
    /** What the owner is called in the history. */
    val owner: String? = null,
    /** Items on their way out of the Bin; [EMPTYING] for all of them. */
    val leavingBin: Set<String> = emptySet(),
) {
    val favoritePaths: Set<String> get() = favorites.orEmpty().mapTo(HashSet()) { it.path }
    companion object { const val EMPTYING = "*" }
}

/** What the screens can do with this phone's files, wherever they are shown. */
interface PhoneFilesActions {
    fun look()
    /** Reads the whole drive again. */
    fun readAgain()
    fun search(words: String)
    fun favorite(entry: NativeFileEntry, on: Boolean)
    fun forgetFavorite(path: String)
    fun open(entry: NativeFileEntry)
    fun rename(entry: NativeFileEntry, name: String)
    fun delete(entry: NativeFileEntry)
    fun move(entry: NativeFileEntry, destination: CanonicalStoragePath)
    suspend fun folders(path: CanonicalStoragePath): Result<List<NativeFileEntry>>
    /** The folders and files in [path], folders first. */
    suspend fun inside(path: CanonicalStoragePath): Result<List<NativeFileEntry>> = folders(path)
    fun putBack(item: BinItem)
    fun emptyBin()

    companion object {
        /** For screens shown without a drive behind them. */
        val NONE = object : PhoneFilesActions {
            override fun look() = Unit
            override fun readAgain() = Unit
            override fun search(words: String) = Unit
            override fun favorite(entry: NativeFileEntry, on: Boolean) = Unit
            override fun forgetFavorite(path: String) = Unit
            override fun open(entry: NativeFileEntry) = Unit
            override fun rename(entry: NativeFileEntry, name: String) = Unit
            override fun delete(entry: NativeFileEntry) = Unit
            override fun move(entry: NativeFileEntry, destination: CanonicalStoragePath) = Unit
            override suspend fun folders(path: CanonicalStoragePath): Result<List<NativeFileEntry>> = Result.success(emptyList())
            override fun putBack(item: BinItem) = Unit
            override fun emptyBin() = Unit
        }
    }
}

/**
 * The newest files, favorites, search and Bin of the drive this phone puts online, for its own screens. It works with
 * the cloud off: everything is read here, from the same index, favorites and Bin the browsers see.
 */
class PhoneLibrary(
    private val context: Context,
    private val scope: CoroutineScope,
    private val tell: (done: Boolean, title: String, detail: String?, code: String?) -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val prefs = context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
    private val auth = context.nodeAuthStore()
    private val favorites = FavoritesStore(auth)
    private val _state = MutableStateFlow(PhoneLibraryState())
    val state = _state.asStateFlow()

    private data class Root(val uri: Uri, val index: SearchIndexManager)
    @Volatile private var root: Root? = null
    private val wanted = Channel<Unit>(Channel.CONFLATED)
    private var indexJob: Job? = null
    private var readingJob: Job? = null
    private var searchJob: Job? = null
    @Volatile private var words = ""

    init {
        scope.launch { for (signal in wanted) publish() }
        reset()
    }

    /** Another drive was chosen, or another owner. */
    fun reset() {
        val uri = prefs.getString(MainActivity.PREF_SELECTED_URI, null)?.let(Uri::parse)
        val fresh = uri?.let { Root(it, SearchIndexManager.shared(context, it)) }
        root = fresh
        words = ""
        indexJob?.cancel(); readingJob?.cancel(); searchJob?.cancel()
        _state.value = PhoneLibraryState()
        if (fresh == null) return
        indexJob = scope.launch { fresh.index.version.collectLatest { wanted.trySend(Unit); if (words.isNotEmpty()) search(words) } }
        look()
    }

    /** The app came to the front, or a screen wants to be current. Reads the drive only when the last time was a while ago. */
    fun look() = read(maxAgeMs = 30_000)
    fun readAgain() = read(maxAgeMs = 0)

    private fun read(maxAgeMs: Long) {
        val now = root ?: return
        wanted.trySend(Unit)
        if (readingJob?.isActive == true) return
        readingJob = scope.launch {
            withContext(io) { now.index.refreshIfOlderThan(maxAgeMs, READING_MS) }
            if (root !== now) return@launch
            // A large drive may take longer; only an index that gave up is a problem.
            if (!now.index.ready && !now.index.reading) {
                DebugEventLogger.log("LIBRARY_INDEX unavailable")
                _state.update { it.copy(driveUnread = true) }
            }
        }
    }

    /** Files came or went through the running cloud. A long upload changes them every second, so a slow drive is read less often. */
    suspend fun followChanges(changes: Flow<Long>, settleMs: Long = 1_500) {
        changes.drop(1).collect {
            delay(settleMs)
            val started = System.nanoTime()
            root?.let { now -> withContext(io) { now.index.refreshIfOlderThan(0, READING_MS) } }
            wanted.trySend(Unit)
            delay((3 * (System.nanoTime() - started) / 1_000_000).coerceIn(0, 60_000))
        }
    }

    private fun ownerProfile(): SecurityProfile? = try { NodeSecurity.listProfiles(auth).firstOrNull { it.isOwner } }
        catch (error: IllegalStateException) { DebugEventLogger.failure("LIBRARY_OWNER", error); null }

    /** The owner at this phone, for the Bin. Only used here: it opens nothing over the network. */
    private fun owner(): StoragePrincipal {
        val profile = ownerProfile() ?: throw NativeFileProblem("Finish setting up Enablit first.", NativeFilesErrorKind.OWNER_NOT_READY)
        val generation = NodeSecurity.ownerGeneration(auth) ?: throw NativeFileProblem("Finish setting up Enablit first.", NativeFilesErrorKind.OWNER_NOT_READY)
        val now = clock()
        return StoragePrincipal(SecuritySession("this-phone", "OWNER", now, now, profile.displayName, generation, profile.profileId))
    }

    private fun allowed(path: String) = StorageAccessPolicy.canAccess("OWNER", "", path) &&
        path != VaultPathPolicy.VAULT_FOLDER && !path.startsWith("${VaultPathPolicy.VAULT_FOLDER}/")

    private suspend fun publish() {
        val now = root ?: return
        val profile = withContext(io) { ownerProfile() }
        val drive = withContext(io) { try { driveInfo(context, now.uri) } catch (error: RuntimeException) { DebugEventLogger.failure("LIBRARY_DRIVE", error); null } }
        val recent = withContext(io) { ifRead { now.index.recentEntries(RECENT, ::allowed) } }
        val starred = withContext(io) {
            val paths = profile?.let { favorites.list(it.profileId) }.orEmpty().map { it.path }.filter(::allowed)
            if (paths.isEmpty()) emptyList() else ifRead { now.index.at(paths) }?.let { found -> paths.map { FavoriteItem(it, found[it]) } }
        }
        val bin = withContext(io) { try { Result.success(binItems(now.uri)) } catch (error: java.io.IOException) { DebugEventLogger.failure("LIBRARY_BIN", error); Result.failure(error) } }
        if (root !== now) return
        _state.update {
            it.copy(drive = drive, recent = recent ?: it.recent.takeIf { _ -> now.index.reading }, favorites = starred ?: it.favorites, bin = bin.getOrNull(), binUnread = bin.isFailure,
                owner = profile?.displayName, driveUnread = it.driveUnread && recent == null)
        }
    }

    private fun <T> ifRead(block: () -> T): T? = try { block() } catch (_: SearchIndexUnavailableException) { null }

    private fun binItems(uri: Uri): List<BinItem> {
        val store = NodeBin.store(context, uri)
        return store.entries().map { entry ->
            val left = store.expiresAt(entry) - clock()
            BinItem(entry.id, entry.name, entry.originalPath.substringBeforeLast('/', ""), entry.isDirectory, entry.size, ((left + DAY - 1) / DAY).toInt().coerceIn(0, 30))
        }
    }

    fun search(value: String) {
        words = value.trim()
        searchJob?.cancel()
        val asked = words
        if (asked.isEmpty()) { _state.update { it.copy(results = null) }; return }
        val now = root ?: return
        searchJob = scope.launch {
            val found = withContext(io) { ifRead { now.index.named(asked, ::allowed) } } ?: return@launch
            if (root === now && words == asked) _state.update { it.copy(results = SearchResults(asked, found)) }
        }
    }

    fun favorite(path: String, name: String, on: Boolean) {
        scope.launch {
            try {
                withContext(io) {
                    val profile = ownerProfile() ?: throw NativeFileProblem("Finish setting up Enablit first.")
                    if (on) favorites.add(profile.profileId, path) else favorites.remove(profile.profileId, path)
                }
                tell(true, if (on) "Added to favorites" else "Removed from favorites", "“$name”", null)
            } catch (_: FavoritesStore.FavoritesFullException) {
                DebugEventLogger.log("LIBRARY_FAVORITE full")
                tell(false, "Your favorites are full", "Remove one first. There is room for ${FavoritesStore.MAX_PER_PERSON}.", "LIBRARY_FAVORITE FULL")
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                DebugEventLogger.failure("LIBRARY_FAVORITE", error)
                tell(false, "Couldn't change your favorites", "Try again in a moment.", "LIBRARY_FAVORITE ${error::class.simpleName}")
            }
            wanted.trySend(Unit)
        }
    }

    fun putBack(item: BinItem) = fromBin(item.id, "Couldn't put it back") { store, owner ->
        val path = store.restore(item.id, owner)
        AuditLogger.done(AuditAction.FILE_RESTORE, path, owner.session.displayName)
        "Put back" to "“${path.substringAfterLast('/')}” is ${path.substringBeforeLast('/', "").substringAfterLast('/').ifEmpty { null }?.let { "in “$it”" } ?: "on your drive"} again."
    }

    fun emptyBin() = fromBin(PhoneLibraryState.EMPTYING, "Couldn't empty the Bin") { store, owner ->
        val erased = store.empty(owner)
        val left = store.entries().size
        if (erased > 0 && left == 0) AuditLogger.done(AuditAction.BIN_EMPTY, "", owner.session.displayName)
        if (left > 0) throw NativeFileProblem("$erased erased, $left still there. Try again in a moment.")
        "The Bin is empty" to (if (erased == 1) "1 item erased." else "$erased items erased.")
    }

    private fun fromBin(id: String, failed: String, work: (BinStore, StoragePrincipal) -> Pair<String, String>) {
        val now = root ?: return
        if (state.value.leavingBin.isNotEmpty() && (id in state.value.leavingBin || PhoneLibraryState.EMPTYING in state.value.leavingBin || id == PhoneLibraryState.EMPTYING)) return
        _state.update { it.copy(leavingBin = it.leavingBin + id) }
        scope.launch {
            try {
                val (title, detail) = withContext(io) { work(NodeBin.store(context, now.uri), owner()) }
                tell(true, title, detail, null)
                // The open folder and the newest files may have it again.
                ServerService.filesChangedFlow.update { it + 1 }
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                DebugEventLogger.failure("LIBRARY_BIN_CHANGE", error)
                val detail = when (error) {
                    is NativeFileProblem -> error.message
                    is BinItemNotFoundException -> "It isn't in the Bin any more."
                    else -> "Your drive didn't answer. Check that it's plugged in, then try again."
                }
                tell(false, failed, detail, "LIBRARY_BIN ${error::class.simpleName}")
            } finally {
                _state.update { it.copy(leavingBin = it.leavingBin - id) }
                wanted.trySend(Unit)
            }
        }
    }

    /** A change made in the app's own Files worked: it goes in the history, favorites follow it, and the lists show it. */
    fun changed(action: AuditAction, old: NativeFileEntry?, new: NativeFileEntry?) {
        val profile = ownerProfile()
        AuditLogger.done(action, (new ?: old)?.path?.relative.orEmpty(), profile?.displayName ?: "Owner")
        val now = root
        now?.index?.changed(old?.path?.relative, new)
        try { if (profile != null && old != null && new != null) favorites.moved(profile.profileId, old.path.relative, new.path.relative) }
        catch (error: IllegalStateException) { DebugEventLogger.failure("LIBRARY_FAVORITE_MOVED", error) }
        wanted.trySend(Unit)
        // What is inside a folder under its new name is only known once it is read again.
        if ((new ?: old)?.document?.directory == true) scope.launch { readAgain() }
    }

    private companion object {
        const val RECENT = 100
        const val DAY = 86_400_000L
        const val READING_MS = 60_000L
    }
}

/** The name of the chosen drive as Android gives it, remembered for when it is unplugged. Blocks. */
internal fun driveInfo(context: Context, tree: Uri): DriveInfo {
    val id = DocumentsContract.getTreeDocumentId(tree).orEmpty()
    val volume = id.substringBefore(':')
    val folder = id.substringAfter(':', "").ifBlank { null }
    val capacity = SafHostStorage(context, tree).capacity()
    // Built-in storage, or a folder another app gives access to (its ids can be anything).
    if (volume.equals("primary", ignoreCase = true) || tree.authority == "com.android.providers.downloads.documents")
        return DriveInfo("Phone storage", false, folder, capacity.totalBytes, capacity.freeBytes)
    val prefs = context.getSharedPreferences("drive_name", Context.MODE_PRIVATE)
    val name = context.getSystemService(StorageManager::class.java)?.storageVolumes?.firstOrNull { it.uuid.equals(volume, ignoreCase = true) }
        ?.getDescription(context)?.takeIf { it.isNotBlank() }
        ?.also { if (prefs.getString(volume, null) != it) prefs.edit().clear().putString(volume, it).apply() }
        ?: prefs.getString(volume, null) ?: "Your drive"
    return DriveInfo(name, true, folder, capacity.totalBytes, capacity.freeBytes)
}
