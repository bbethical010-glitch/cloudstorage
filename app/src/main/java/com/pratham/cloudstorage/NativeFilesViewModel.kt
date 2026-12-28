package com.pratham.cloudstorage

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/** The numbers of all notices about files. They start at the time, so they also grow from one run of the app to the next. */
internal val fileNoticeNumbers = AtomicLong(System.currentTimeMillis())

class NativeFilesViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val prefs = app.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
    private val authPrefs = app.getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
    private val auth = authPrefs.asKeyValueStore()
    private val rootRevision = AtomicLong()
    val controller = NativeFilesController(viewModelScope, ::repository, notices = fileNoticeNumbers)
    val library = PhoneLibrary(app, viewModelScope, controller::tell)
    val links = FileLinks(viewModelScope, auth, controller::tell)
    private val rootListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == MainActivity.PREF_SELECTED_URI) invalidate()
    }
    private val ownerListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        // Remote session churn does not invalidate a local owner file listing.
        val generation = NodeSecurity.ownerGeneration(auth)
        if (generation != ownerGeneration) { ownerGeneration = generation; invalidate() }
    }
    private var ownerGeneration = NodeSecurity.ownerGeneration(auth)

    init { prefs.registerOnSharedPreferenceChangeListener(rootListener); authPrefs.registerOnSharedPreferenceChangeListener(ownerListener) }

    private fun invalidate() {
        rootRevision.incrementAndGet()
        viewModelScope.launch(Dispatchers.Main.immediate) { controller.reset(); library.reset() }
    }

    private fun repository(): NativeFileRepository {
        val revision = rootRevision.get()
        val raw = prefs.getString(MainActivity.PREF_SELECTED_URI, null)
            ?: throw NativeFileProblem(
                "No storage folder selected. Tap Choose folder.",
                NativeFilesErrorKind.NO_STORAGE_SELECTED
            )
        val generation = NodeSecurity.ownerGeneration(auth)
            ?: throw NativeFileProblem(
                "Establish the local owner before browsing files.",
                NativeFilesErrorKind.OWNER_NOT_READY
            )
        val tree = Uri.parse(raw)
        // Deletes on the phone go to the same Bin as browser deletes, recorded as the owner's.
        val owner = NodeSecurity.listProfiles(auth).firstOrNull { it.isOwner }
        val bin = NodeBin.store(app, tree)
        return NativeFileRepository(SafNativeDocuments(app, tree), moveToBin = { path ->
            bin.moveToBin(path.relative, owner?.profileId, owner?.displayName)
        }, done = library::changed) { write ->
            if (rootRevision.get() != revision || prefs.getString(MainActivity.PREF_SELECTED_URI, null) != raw ||
                NodeSecurity.ownerGeneration(auth) != generation)
                throw NativeFileProblem(
                    "Storage or owner changed. Refresh the current folder before continuing.",
                    NativeFilesErrorKind.STALE_CONTEXT
                )
            val grant = app.contentResolver.persistedUriPermissions.any {
                it.uri == tree && it.isReadPermission && (!write || it.isWritePermission)
            }
            if (!grant) throw SecurityException("Storage grant unavailable")
        }
    }

    /** What the screens do with this phone's files; [launch] opens one in another app. */
    fun actions(launch: (uri: String, type: String) -> Unit) = object : PhoneFilesActions {
        override fun look() = library.look()
        override fun readAgain() = library.readAgain()
        override fun search(words: String) = library.search(words)
        override fun favorite(entry: NativeFileEntry, on: Boolean) = library.favorite(entry.path.relative, entry.document.name, on)
        override fun forgetFavorite(path: String) = library.favorite(path, path.substringAfterLast('/'), false)
        override fun open(entry: NativeFileEntry) = controller.openAnywhere(entry, launch)
        override fun rename(entry: NativeFileEntry, name: String) = controller.renameAnywhere(entry, name)
        override fun delete(entry: NativeFileEntry) = controller.deleteAnywhere(entry)
        override fun move(entry: NativeFileEntry, destination: CanonicalStoragePath) = controller.moveAnywhere(entry, destination)
        override suspend fun folders(path: CanonicalStoragePath) = this@NativeFilesViewModel.inside(path).map { all -> all.filter { it.document.directory } }
        override suspend fun inside(path: CanonicalStoragePath) = this@NativeFilesViewModel.inside(path).map { all -> all.sortedWith(compareBy({ !it.document.directory }, { it.document.name.lowercase() })) }
        override fun putBack(item: BinItem) = library.putBack(item)
        override fun emptyBin() = library.emptyBin()
    }

    /** A page photographed with the camera, into the open folder. [copy] writes it to the address it is given; [finished] runs once, saved or not. */
    fun addScan(finished: () -> Unit, copy: (Uri) -> Unit) {
        val open = controller.state.value.folder?.takeIf { it.document.canCreate && !VaultPathPolicy.isInVault(it.path) }
        val tree = prefs.getString(MainActivity.PREF_SELECTED_URI, null)?.let(Uri::parse) ?: return finished()
        viewModelScope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    val documents = SafNativeDocuments(app, tree)
                    val folder = open?.document ?: documents.root()
                    val name = "Scan_${java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", java.util.Locale.US).format(java.util.Date())}.jpg"
                    val made = DocumentsContract.createDocument(app.contentResolver, Uri.parse(documents.readUri(folder)), "image/jpeg", name) ?: throw java.io.IOException("Not created")
                    try { copy(made) } catch (error: Exception) {
                        // Half a page is of no use to anyone.
                        try { DocumentsContract.deleteDocument(app.contentResolver, made) } catch (left: Exception) { DebugEventLogger.failure("SCAN_LEFTOVER", left) }
                        throw error
                    }
                    val document = documents.reread(NativeDocument(DocumentsContract.getDocumentId(made), name, false))
                    NativeFileEntry((open?.path ?: CanonicalStoragePath.parse("")).child(document.name), document)
                }
                withContext(Dispatchers.IO) { library.changed(AuditAction.FILE_UPLOAD, null, saved) }
                controller.tell(true, "Page saved", "“${saved.document.name}” is ${open?.path?.segments?.lastOrNull()?.let { "in “$it”" } ?: "on your drive"}.")
                controller.refreshQuietly(keepNotice = true)
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                DebugEventLogger.failure("SCAN_SAVE", error)
                controller.tell(false, "Couldn't save the page", "Check that your drive is plugged in and has space, then try again.", "SCAN_SAVE ${error::class.simpleName}")
            }
        }.invokeOnCompletion { finished() } // Also when the screen went away before it was saved.
    }

    /** What is in [path], for choosing where to move something, or what to share. */
    private suspend fun inside(path: CanonicalStoragePath): Result<List<NativeFileEntry>> = try {
        Result.success(withContext(Dispatchers.IO) { repository().list(path).entries.filterNot { VaultPathPolicy.isInVault(it.path) } })
    } catch (error: CancellationException) { throw error }
    catch (error: Exception) { DebugEventLogger.failure("FILES_FOLDERS", error); Result.failure(error) }

    override fun onCleared() {
        rootRevision.incrementAndGet()
        prefs.unregisterOnSharedPreferenceChangeListener(rootListener)
        authPrefs.unregisterOnSharedPreferenceChangeListener(ownerListener)
        super.onCleared()
    }
}
