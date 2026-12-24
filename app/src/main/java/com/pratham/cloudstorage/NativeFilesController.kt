package com.pratham.cloudstorage

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

data class NativeFilesState(
    val path: CanonicalStoragePath = CanonicalStoragePath.parse(""),
    val folder: NativeFolder? = null,
    val loading: Boolean = false,
    val working: Boolean = false,
    /** What is being done while [working], for a message on screen. */
    val doing: String? = null,
    val selected: Set<String> = emptySet(),
    val error: String? = null,
    val errorKind: NativeFilesErrorKind? = null,
    val message: String? = null,
    val notice: FilesNotice? = null
)

/** How the last action ended, for a short message on screen. [id] tells two that read the same apart; [code] is for a report. */
data class FilesNotice(val id: Long, val done: Boolean, val title: String, val detail: String? = null, val code: String? = null)

/** UI state is replaced only by the latest root/navigation request; mutation work is never replayed. */
class NativeFilesController(
    private val scope: CoroutineScope,
    private val repository: () -> FilesRepository,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Numbers the notices. Shared by all controllers whose notices show in the same place, so that each number is used once and grows. */
    private val notices: AtomicLong = AtomicLong()
) {
    private val _state = MutableStateFlow(NativeFilesState())
    val state = _state.asStateFlow()
    private var revision = 0L
    private var loadJob: Job? = null
    private var quietJob: Job? = null
    /** Something changed while a listing was being read, so read once more after it. */
    private var quietAgain = false
    private var currentRepository: FilesRepository? = null
    /** The folders looked at last, so going back to one shows it at once while it is read again. */
    private val visited = object : LinkedHashMap<String, NativeFolder>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, NativeFolder>) = size > 12
    }

    private fun remember(folder: NativeFolder) {
        visited[folder.path.relative] = folder
        // A few huge folders must not fill the memory: the ones looked at longest ago go first.
        while (visited.size > 1 && visited.values.sumOf { it.entries.size } > MAX_REMEMBERED) visited.remove(visited.keys.first())
    }

    private data class Failure(val message: String, val kind: NativeFilesErrorKind, val code: String)

    /** What to say about [error] that ended [action], which also goes in the log: without its message, which can name files. */
    private fun error(action: String, error: Exception): Failure {
        val (message, kind) = describe(error)
        DebugEventLogger.failure("FILES_$action kind=$kind", error)
        return Failure(message, kind, "FILES_$action $kind")
    }

    private fun describe(error: Exception): Pair<String, NativeFilesErrorKind> = when (error) {
        is NativeFileProblem -> Pair(
            error.message ?: "Storage operation failed. Refresh and retry.",
            error.kind
        )
        is SecurityException -> Pair(
            "Storage access was denied or revoked. Choose the folder again.",
            NativeFilesErrorKind.ACCESS_REVOKED
        )
        else -> Pair(
            "Storage provider unavailable or operation unconfirmed. Refresh before retrying.",
            NativeFilesErrorKind.PROVIDER_UNAVAILABLE
        )
    }

    fun reset() {
        val wasWorking = _state.value.working
        revision++
        loadJob?.cancel()
        quietJob?.cancel()
        currentRepository = null
        visited.clear()
        waiting.clear()
        wanted = null
        running = null
        val message = if (wasWorking)
            "Storage or owner changed. A provider operation already sent may have taken effect in the previous folder." else null
        _state.value = NativeFilesState(message = message, notice = message?.let { FilesNotice(notices.incrementAndGet(), false, "Check the previous folder", it, "FILES_ROOT_CHANGED") })
        refresh()
    }

    /** While a change runs, the folder opens after it. */
    fun refresh(path: CanonicalStoragePath = state.value.path) {
        if (state.value.working) { wanted = path; return }
        val request = ++revision
        loadJob?.cancel()
        quietJob?.cancel()
        quietJob = null
        quietAgain = false
        // Going to a folder seen before: its list shows now, and is read again behind it. The Refresh button reads anew.
        val known = if (path != state.value.path && currentRepository != null) visited[path.relative] else null
        if (known != null) {
            _state.value = _state.value.copy(path = path, folder = known, selected = emptySet(), loading = false, error = null, errorKind = null)
            refreshQuietly()
            return
        }
        currentRepository = null
        _state.value = _state.value.copy(
            path = path,
            folder = null,
            selected = emptySet(),
            loading = true,
            error = null,
            errorKind = null
        )
        loadJob = scope.launch {
            try {
                val (repo, folder) = withContext(io) { val repo = repository(); repo to repo.list(path) }
                if (request == revision) {
                    currentRepository = repo
                    remember(folder)
                    _state.value = _state.value.copy(folder = folder, loading = false, error = null, errorKind = null)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                if (request == revision) {
                    val mapped = error("LIST", failure)
                    _state.value = _state.value.copy(
                        loading = false,
                        folder = null,
                        error = mapped.message,
                        errorKind = mapped.kind
                    )
                }
            }
            if (request == revision && quietAgain) refreshQuietly(keepNotice = true)
        }
    }

    /**
     * Reads the open folder again while its current list (or problem) stays on screen, then swaps in the result.
     * For coming back to the app and for files that arrive by themselves: [refresh] empties the list first, which for
     * a folder of thousands of items means seconds of nothing. [keepNotice] leaves a message about something the
     * person just tried in place.
     */
    fun refreshQuietly(keepNotice: Boolean = false) {
        val before = state.value
        if (before.loading || before.working || quietJob?.isActive == true) { quietAgain = true; return }
        if (before.folder == null && before.error == null) { refresh(); return }
        quietAgain = false
        // The same revision, not a new one: opening a file meanwhile stays valid, and any newer request wins over this.
        val request = revision
        quietJob = scope.launch {
            val result = try {
                Result.success(withContext(io) { val repo = repository(); repo to listOrNearest(repo, before.path) })
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { Result.failure(failure) }
            if (request != revision) return@launch
            quietJob = null
            // A rename, delete or new folder started meanwhile reads the folder again itself when it ends.
            if (state.value.working) return@launch
            result.onSuccess { (repo, folder) ->
                currentRepository = repo
                remember(folder)
                val now = state.value
                val present = folder.entries.mapTo(HashSet()) { it.path.relative }
                val notice = keepNotice && now.folder != null && now.error != null
                _state.value = now.copy(
                    path = folder.path,
                    folder = folder,
                    selected = now.selected.filterTo(LinkedHashSet()) { it in present },
                    error = if (notice) now.error else null,
                    errorKind = if (notice) now.errorKind else null
                )
            }.onFailure {
                val mapped = error("LIST", it as Exception)
                currentRepository = null
                _state.value = state.value.copy(folder = null, selected = emptySet(), error = mapped.message, errorKind = mapped.kind)
            }
            if (quietAgain) refreshQuietly(keepNotice = true)
        }
    }

    /**
     * The folder at [path], or the nearest one above it when it was deleted or moved elsewhere (from a browser, say).
     * Only a folder its parent no longer lists counts as gone; any other failure, and a drive that cannot be read
     * at all, is reported as it is.
     */
    private fun listOrNearest(repo: FilesRepository, path: CanonicalStoragePath): NativeFolder = try {
        repo.list(path)
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (failure: Exception) {
        if (path.segments.isEmpty() || (failure as? NativeFileProblem)?.kind?.cutOff == true) throw failure
        val above = listOrNearest(repo, CanonicalStoragePath.parse(path.segments.dropLast(1).joinToString("/")))
        if (above.entries.any { it.path == path }) throw failure
        above
    }

    /**
     * Keeps the open folder current as [changes] counts up (its value at the start is not a change). A batch of files
     * gives one reading once it settles, and a folder that is slow to read is read less often, so a long upload is
     * not slowed by the list it lands in.
     */
    suspend fun followChanges(changes: Flow<Long>, settleMs: Long = 1_000) {
        changes.drop(1).collect {
            delay(settleMs)
            val started = System.nanoTime()
            refreshQuietly(keepNotice = true)
            loadJob?.join()
            quietJob?.join()
            delay((3 * (System.nanoTime() - started) / 1_000_000).coerceAtMost(15_000))
        }
    }

    fun navigate(entry: NativeFileEntry) {
        if (entry.document.directory && entry in state.value.folder?.entries.orEmpty()) refresh(entry.path)
    }
    fun up() {
        if (state.value.selected.isNotEmpty()) clearSelection()
        else if (state.value.path.segments.isNotEmpty()) refresh(CanonicalStoragePath.parse(state.value.path.segments.dropLast(1).joinToString("/")))
    }
    fun select(entry: NativeFileEntry) {
        if (entry !in state.value.folder?.entries.orEmpty()) return
        val selected = state.value.selected
        _state.value = if (entry.path.relative in selected) state.value.copy(selected = selected - entry.path.relative)
        else if (selected.size < NativeFileRepository.MAX_SELECTION) state.value.copy(selected = selected + entry.path.relative)
        else state.value.copy(error = "Select at most 100 items at a time.")
    }
    fun clearSelection() { _state.value = state.value.copy(selected = emptySet()) }
    fun reportFailure(message: String) {
        _state.value = state.value.copy(error = message, errorKind = NativeFilesErrorKind.OPERATION_FAILED)
    }

    /** A short message about something that happened outside a file action (no app opens this kind of file, say). */
    fun tell(done: Boolean, title: String, detail: String? = null, code: String? = null) {
        _state.value = state.value.copy(notice = FilesNotice(notices.incrementAndGet(), done, title, detail, code))
    }

    /**
     * One change to the drive. [doing] shows while it runs. [about] leaves the list as soon as it worked, and what
     * [operation] gives back takes its place; the folder is then read again behind the list.
     */
    private data class Change(val code: String, val doing: String, val success: String, val detail: String, val failed: String, val about: List<NativeFileEntry>,
                              val operation: (FilesRepository, List<NativeFileEntry>) -> NativeFileEntry?) {
        val gone get() = about.mapTo(HashSet()) { it.path.relative }
        /** The same change, now that [old] became [new]: someone may delete an item while it is still being renamed. */
        fun following(old: NativeFileEntry, new: NativeFileEntry) = copy(about = about.map { if (it.path == old.path) new else it })
    }

    /** Changes asked for while another one runs. Each was confirmed by the person, so they run one after the other and none is dropped. */
    private val waiting = ArrayDeque<Change>()
    /** The folder asked for while a change runs. It opens once all changes are done. */
    private var wanted: CanonicalStoragePath? = null
    private var running: Change? = null

    private fun action(change: Change) {
        if (state.value.working) { waiting.addLast(change); return }
        val repo = currentRepository
        if (repo == null || state.value.loading) { notReady(change.code, change.failed); return }
        run(change, repo)
    }

    /** Whatever was asked for did not happen, and the person hears it. */
    private fun notReady(code: String, failed: String) {
        DebugEventLogger.log("FILES_$code NOT_READY")
        val gone = state.value.folder != null && !state.value.loading && currentRepository != null
        tell(false, failed, if (gone) "It isn't in this folder any more." else "Your folder was still being read. Try again in a moment.", "FILES_$code NOT_READY")
    }

    /** True for an item already on its way to the Bin: asking again for it changes nothing. */
    private fun leaving(entry: NativeFileEntry) = (waiting + listOfNotNull(running)).any { it.doing == DELETING && entry.path.relative in it.gone }

    /** Where [path] is after [change], or null when it went to the Bin or elsewhere. */
    private fun after(change: Change, added: NativeFileEntry?, path: CanonicalStoragePath?): CanonicalStoragePath? {
        val old = change.gone.map(CanonicalStoragePath::parse).firstOrNull { path != null && path.isWithin(it) } ?: return path
        return added?.let { CanonicalStoragePath.parse((it.path.segments + path!!.segments.drop(old.segments.size)).joinToString("/")) }
    }

    private fun run(change: Change, repo: FilesRepository) {
        val request = revision
        running = change
        // What is being read now is from before this change, and would bring back what it takes away.
        quietJob?.cancel()
        quietJob = null
        _state.value = state.value.copy(working = true, doing = change.doing, error = null, message = null)
        scope.launch {
            var problem: Failure? = Failure("Operation interrupted. Refresh the original folder before retrying.", NativeFilesErrorKind.OPERATION_FAILED, "FILES_${change.code} INTERRUPTED")
            var added: NativeFileEntry? = null
            try { added = withContext(io) { change.operation(repo, change.about) }; problem = null }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { problem = error(change.code, failure) }
            finally {
                if (request == revision) {
                    val now = state.value
                    running = null
                    if (problem == null) {
                        wanted = after(change, added, wanted)
                        val new = added; val old = change.about.singleOrNull()
                        if (new != null && old != null) waiting.replaceAll { it.following(old, new) }
                    }
                    val folder = if (problem == null) now.folder?.changed(change.gone, added)?.also(::remember) else now.folder
                    _state.value = now.copy(
                        working = false, doing = null, message = problem?.message ?: change.success, selected = now.selected - change.gone, folder = folder,
                        notice = if (problem == null) FilesNotice(notices.incrementAndGet(), true, change.success, change.detail)
                            else FilesNotice(notices.incrementAndGet(), false, change.failed, problem.message, problem.code)
                    )
                    val next = waiting.removeFirstOrNull()
                    val path = wanted
                    when {
                        next != null -> run(next, currentRepository ?: repo)
                        path != null && path != now.path -> { wanted = null; refresh(path) }
                        else -> { wanted = null; refreshQuietly() }
                    }
                }
            }
        }
    }

    fun create(name: String) {
        val path = state.value.path
        if (VaultPathPolicy.isInVault(path)) { reportFailure(VaultPathPolicy.NATIVE_WRITE_MESSAGE); return }
        action(Change("CREATE", "Making the folder…", "Folder created", "“$name”", "Couldn't create the folder", emptyList()) { repo, _ -> repo.createFolder(path, name) })
    }
    fun rename(entry: NativeFileEntry, name: String) {
        if (VaultPathPolicy.isInVault(entry.path)) { reportFailure(VaultPathPolicy.NATIVE_WRITE_MESSAGE); return }
        if (entry !in state.value.folder?.entries.orEmpty()) { notReady("RENAME", RENAME_FAILED); return }
        action(Change("RENAME", "Renaming…", "Renamed", "“${entry.document.name}” is now “$name”.", RENAME_FAILED, listOf(entry)) { repo, about -> repo.rename(about.single(), name) })
    }
    fun rename(document: NativeDocument, name: String) {
        val entry = state.value.folder?.entries.orEmpty().firstOrNull { it.document.id == document.id }
        if (entry == null) notReady("RENAME", RENAME_FAILED) else rename(entry, name)
    }
    fun delete(document: NativeDocument) {
        val entry = state.value.folder?.entries.orEmpty().firstOrNull { it.document.id == document.id } ?: run { notReady("DELETE", "Couldn't delete it"); return }
        if (leaving(entry)) return
        action(Change("DELETE", DELETING, "Moved to the Bin", "“${entry.document.name}”, kept there for 30 days.", "Couldn't delete it", listOf(entry)) { repo, about -> repo.delete(about); null })
    }
    fun deleteSelected() {
        val entries = state.value.folder?.entries.orEmpty().filter { it.path.relative in state.value.selected && !leaving(it) }
        if (entries.isNotEmpty()) action(Change("DELETE", DELETING, "Moved to the Bin", "${entries.size} items, kept there for 30 days.", "Couldn't delete them all", entries) { repo, about -> repo.delete(about); null })
    }
    fun move(document: NativeDocument, destination: CanonicalStoragePath) {
        val entry = state.value.folder?.entries.orEmpty().firstOrNull { it.document.id == document.id } ?: run { notReady("MOVE", MOVE_FAILED); return }
        action(Change("MOVE", "Moving…", "Moved", "“${entry.document.name}” is now in ${into(destination)}.", MOVE_FAILED, listOf(entry)) { repo, about -> repo.move(about.single(), destination); null })
    }
    private fun into(destination: CanonicalStoragePath) = destination.segments.lastOrNull()?.let { "“$it”" } ?: "the first folder"

    // The same for something shown outside its folder: in Recent, a search or the favorites. It is looked up again first.
    fun renameAnywhere(entry: NativeFileEntry, name: String) {
        if (VaultPathPolicy.isInVault(entry.path)) return tell(false, RENAME_FAILED, VaultPathPolicy.NATIVE_WRITE_MESSAGE, "FILES_RENAME VAULT")
        action(Change("RENAME", "Renaming…", "Renamed", "“${entry.document.name}” is now “$name”.", RENAME_FAILED, listOf(entry)) { repo, about -> repo.rename(repo.fresh(about.single()), name) })
    }
    fun deleteAnywhere(entry: NativeFileEntry) {
        if (leaving(entry)) return
        action(Change("DELETE", DELETING, "Moved to the Bin", "“${entry.document.name}”, kept there for 30 days.", "Couldn't delete it", listOf(entry)) { repo, about -> repo.delete(listOf(repo.fresh(about.single()))); null })
    }
    fun moveAnywhere(entry: NativeFileEntry, destination: CanonicalStoragePath) {
        action(Change("MOVE", "Moving…", "Moved", "“${entry.document.name}” is now in ${into(destination)}.", MOVE_FAILED, listOf(entry)) { repo, about -> repo.move(repo.fresh(about.single()), destination); null })
    }
    fun openAnywhere(entry: NativeFileEntry, launch: (String, String) -> Unit) = openIn(entry, { it.fresh(entry) }, launch)
    /** Only for this phone's folder: another device's file has to be fetched first ([OtherDeviceFiles]). */
    fun open(entry: NativeFileEntry, launch: (String, String) -> Unit) {
        if (state.value.loading || entry !in state.value.folder?.entries.orEmpty()) return
        openIn(entry, { entry }, launch)
    }
    private fun openIn(entry: NativeFileEntry, now: (NativeFileRepository) -> NativeFileEntry, launch: (String, String) -> Unit) {
        if (VaultPathPolicy.isEncryptedItem(entry.path, entry.document.name)) { reportFailure(VaultPathPolicy.NATIVE_OPEN_MESSAGE); return }
        val repo = currentRepository as? NativeFileRepository ?: return notReady("OPEN", "Can't open this file")
        val request = revision
        scope.launch {
            try {
                val uri = withContext(io) { repo.open(now(repo)) }
                if (request == revision) { repo.checkCurrent(); launch(uri, entry.document.mimeType) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { if (request == revision) error("OPEN", failure).let { tell(false, "Can't open this file", it.message, it.code) } }
        }
    }

    private companion object {
        const val MAX_REMEMBERED = 15_000
        const val MOVE_FAILED = "Couldn't move it"
        const val RENAME_FAILED = "Couldn't rename it"
        const val DELETING = "Moving to the Bin…"
    }
}
