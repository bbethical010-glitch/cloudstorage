package com.pratham.cloudstorage

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
        viewModelScope.launch(Dispatchers.Main.immediate) { controller.reset() }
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
        }) { write ->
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

    override fun onCleared() {
        rootRevision.incrementAndGet()
        prefs.unregisterOnSharedPreferenceChangeListener(rootListener)
        authPrefs.unregisterOnSharedPreferenceChangeListener(ownerListener)
        super.onCleared()
    }
}
