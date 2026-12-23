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

data class NativeFilesState(
    val path: CanonicalStoragePath = CanonicalStoragePath.parse(""),
    val folder: NativeFolder? = null,
    val loading: Boolean = false,
    val working: Boolean = false,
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
    private val repository: () -> NativeFileRepository,
    private val io: CoroutineDispatcher = Dispatchers.IO
) {
    private val _state = MutableStateFlow(NativeFilesState())
    val state = _state.asStateFlow()
    private var revision = 0L
    private var loadJob: Job? = null
    private var quietJob: Job? = null
    /** Something changed while a listing was being read, so read once more after it. */
    private var quietAgain = false
    private var currentRepository: NativeFileRepository? = null
    private var notices = 0L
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
        val message = if (wasWorking)
            "Storage or owner changed. A provider operation already sent may have taken effect in the previous folder." else null
        _state.value = NativeFilesState(message = message, notice = message?.let { FilesNotice(++notices, false, "Check the previous folder", it, "FILES_ROOT_CHANGED") })
        refresh()
    }

    fun refresh(path: CanonicalStoragePath = state.value.path) {
        if (state.value.working) return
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
    private fun listOrNearest(repo: NativeFileRepository, path: CanonicalStoragePath): NativeFolder = try {
        repo.list(path)
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (failure: Exception) {
        if (path.segments.isEmpty()) throw failure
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
        if (!state.value.working && entry.document.directory && entry in state.value.folder?.entries.orEmpty()) refresh(entry.path)
    }
    fun up() {
        if (state.value.selected.isNotEmpty()) clearSelection()
        else if (state.value.path.segments.isNotEmpty()) refresh(CanonicalStoragePath.parse(state.value.path.segments.dropLast(1).joinToString("/")))
    }
    fun select(entry: NativeFileEntry) {
        if (state.value.working || entry !in state.value.folder?.entries.orEmpty()) return
        val selected = state.value.selected
        _state.value = if (entry.path.relative in selected) state.value.copy(selected = selected - entry.path.relative)
        else if (selected.size < NativeFileRepository.MAX_SELECTION) state.value.copy(selected = selected + entry.path.relative)
        else state.value.copy(error = "Select at most 100 items at a time.")
    }
    fun clearSelection() { if (!state.value.working) _state.value = state.value.copy(selected = emptySet()) }
    fun reportFailure(message: String) {
        _state.value = state.value.copy(error = message, errorKind = NativeFilesErrorKind.OPERATION_FAILED)
    }

    /** A short message about something that happened outside a file action (no app opens this kind of file, say). */
    fun tell(done: Boolean, title: String, detail: String? = null, code: String? = null) {
        _state.value = state.value.copy(notice = FilesNotice(++notices, done, title, detail, code))
    }

    /** [gone] leaves the list as soon as the action worked; the folder is then read again behind the list. */
    private fun action(code: String, success: String, detail: String, failed: String, gone: Set<String> = emptySet(), operation: (NativeFileRepository) -> Unit) {
        val repo = currentRepository ?: return
        if (state.value.loading || state.value.working) return
        val request = revision
        _state.value = state.value.copy(working = true, error = null, message = null)
        scope.launch {
            var problem: Failure? = Failure("Operation interrupted. Refresh the original folder before retrying.", NativeFilesErrorKind.OPERATION_FAILED, "FILES_$code INTERRUPTED")
            try { withContext(io) { operation(repo) }; problem = null }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { problem = error(code, failure) }
            finally {
                if (request == revision) {
                    val now = state.value
                    _state.value = now.copy(
                        working = false, message = problem?.message ?: success, selected = emptySet(),
                        folder = if (problem == null && gone.isNotEmpty()) now.folder?.let { folder ->
                            folder.copy(entries = folder.entries.filterNot { it.path.relative in gone })
                        } else now.folder,
                        notice = if (problem == null) FilesNotice(++notices, true, success, detail) else FilesNotice(++notices, false, failed, problem.message, problem.code)
                    )
                    refreshQuietly()
                }
            }
        }
    }

    fun create(name: String) {
        val path = state.value.path
        if (VaultPathPolicy.isInVault(path)) { reportFailure(VaultPathPolicy.NATIVE_WRITE_MESSAGE); return }
        action("CREATE", "Folder created", "“$name”", "Couldn't create the folder") { it.createFolder(path, name) }
    }
    fun rename(entry: NativeFileEntry, name: String) {
        if (VaultPathPolicy.isInVault(entry.path)) { reportFailure(VaultPathPolicy.NATIVE_WRITE_MESSAGE); return }
        if (entry in state.value.folder?.entries.orEmpty()) action("RENAME", "Renamed", "“${entry.document.name}” is now “$name”.", "Couldn't rename it") { it.rename(entry, name) }
    }
    fun rename(document: NativeDocument, name: String) {
        val entry = state.value.folder?.entries.orEmpty().firstOrNull { it.document.id == document.id } ?: return
        rename(entry, name)
    }
    fun delete(document: NativeDocument) {
        val entry = state.value.folder?.entries.orEmpty().firstOrNull { it.document.id == document.id } ?: return
        action("DELETE", "Moved to the Bin", "“${entry.document.name}”, kept there for 30 days.", "Couldn't delete it", setOf(entry.path.relative)) { it.delete(listOf(entry)) }
    }
    fun deleteSelected() {
        val entries = state.value.folder?.entries.orEmpty().filter { it.path.relative in state.value.selected }
        if (entries.isNotEmpty()) action("DELETE", "Moved to the Bin", "${entries.size} items, kept there for 30 days.", "Couldn't delete them all", entries.mapTo(HashSet()) { it.path.relative }) { it.delete(entries) }
    }
    fun open(entry: NativeFileEntry, launch: (String, String) -> Unit) {
        if (VaultPathPolicy.isEncryptedItem(entry.path, entry.document.name)) { reportFailure(VaultPathPolicy.NATIVE_OPEN_MESSAGE); return }
        val repo = currentRepository ?: return
        if (state.value.working || state.value.loading || entry !in state.value.folder?.entries.orEmpty()) return
        val request = revision
        scope.launch {
            try {
                val uri = withContext(io) { repo.open(entry) }
                if (request == revision) { repo.checkCurrent(); launch(uri, entry.document.mimeType) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { if (request == revision) error("OPEN", failure).let { tell(false, "Can't open this file", it.message, it.code) } }
        }
    }

    private companion object { const val MAX_REMEMBERED = 15_000 }
}
