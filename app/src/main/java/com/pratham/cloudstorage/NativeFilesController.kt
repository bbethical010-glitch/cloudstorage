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
    val message: String? = null
)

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

    private data class Failure(val message: String, val kind: NativeFilesErrorKind)

    private fun error(error: Exception) = when (error) {
        is NativeFileProblem -> Failure(
            error.message ?: "Storage operation failed. Refresh and retry.",
            error.kind
        )
        is SecurityException -> Failure(
            "Storage access was denied or revoked. Choose the folder again.",
            NativeFilesErrorKind.ACCESS_REVOKED
        )
        else -> Failure(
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
        _state.value = NativeFilesState(message = if (wasWorking)
            "Storage or owner changed. A provider operation already sent may have taken effect in the previous folder." else null)
        refresh()
    }

    fun refresh(path: CanonicalStoragePath = state.value.path) {
        if (state.value.working) return
        val request = ++revision
        loadJob?.cancel()
        quietJob?.cancel()
        quietJob = null
        quietAgain = false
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
                    _state.value = _state.value.copy(folder = folder, loading = false, error = null, errorKind = null)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                if (request == revision) {
                    val mapped = error(failure)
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
                val mapped = error(it as Exception)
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

    private fun action(success: String, operation: (NativeFileRepository) -> Unit) {
        val repo = currentRepository ?: return
        if (state.value.loading || state.value.working) return
        val request = revision
        val path = state.value.path
        _state.value = state.value.copy(working = true, error = null, message = null)
        scope.launch {
            var notice = "Operation interrupted. Refresh the original folder before retrying."
            try { withContext(io) { operation(repo) }; notice = success }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { notice = error(failure).message }
            finally {
                if (request == revision) {
                    _state.value = state.value.copy(working = false, message = notice, selected = emptySet())
                    refresh(path)
                }
            }
        }
    }

    fun create(name: String) {
        val path = state.value.path
        if (VaultPathPolicy.isInVault(path)) { reportFailure(VaultPathPolicy.NATIVE_WRITE_MESSAGE); return }
        action("Folder created.") { it.createFolder(path, name) }
    }
    fun rename(entry: NativeFileEntry, name: String) {
        if (VaultPathPolicy.isInVault(entry.path)) { reportFailure(VaultPathPolicy.NATIVE_WRITE_MESSAGE); return }
        if (entry in state.value.folder?.entries.orEmpty()) action("Item renamed.") { it.rename(entry, name) }
    }
    fun rename(document: NativeDocument, name: String) {
        val entry = state.value.folder?.entries.orEmpty().firstOrNull { it.document.id == document.id } ?: return
        rename(entry, name)
    }
    fun delete(document: NativeDocument) {
        val entry = state.value.folder?.entries.orEmpty().firstOrNull { it.document.id == document.id } ?: return
        action("Item deleted.") { it.delete(listOf(entry)) }
    }
    fun deleteSelected() {
        val entries = state.value.folder?.entries.orEmpty().filter { it.path.relative in state.value.selected }
        if (entries.isNotEmpty()) action("Selected items deleted.") { it.delete(entries) }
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
            catch (failure: Exception) { if (request == revision) reportFailure(error(failure).message) }
        }
    }
}
