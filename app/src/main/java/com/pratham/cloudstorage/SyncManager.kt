package com.pratham.cloudstorage

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.work.*
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.documentfile.provider.DocumentFile
import android.util.Log
import java.util.concurrent.TimeUnit

enum class SyncStatus { IDLE, SYNCING, SYNCED, ERROR }

data class SyncEntry(
    val path: String,
    var status: SyncStatus = SyncStatus.IDLE,
    var lastSyncTimestamp: Long = 0L,
    var nextSyncTimestamp: Long = 0L,
    var intervalHours: Int = 24,
    var errorMessage: String? = null
)

class SyncManager(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val ENTRIES_KEY = "sync_entries"
    private val SNAPSHOT_PREFIX = "snapshot_"
    private val ROOT_URI_KEY = "sync_root_uri"

    private fun loadEntriesMap(): MutableMap<String, SyncEntry> {
        val json = prefs.getString(ENTRIES_KEY, null) ?: return mutableMapOf()
        return try {
            val type = object : TypeToken<MutableMap<String, SyncEntry>>() {}.type
            gson.fromJson(json, type) ?: mutableMapOf()
        } catch (e: Exception) {
            Log.w("SyncManager", "Failed to parse entries JSON", e)
            mutableMapOf()
        }
    }

    private fun saveEntriesMap(map: MutableMap<String, SyncEntry>) {
        prefs.edit().putString(ENTRIES_KEY, gson.toJson(map)).apply()
    }

    fun listEntries(): List<SyncEntry> {
        return loadEntriesMap().values.toList()
    }

    fun addEntry(path: String, intervalHours: Int = 24, rootUri: String?) : SyncEntry {
        val map = loadEntriesMap()
        val entry = SyncEntry(path = path, intervalHours = intervalHours)
        map[path] = entry
        saveEntriesMap(map)
        if (!rootUri.isNullOrBlank()) prefs.edit().putString(ROOT_URI_KEY, rootUri).apply()
        scheduleWorkForEntry(entry)
        return entry
    }

    fun removeEntry(path: String) {
        val map = loadEntriesMap()
        map.remove(path)
        saveEntriesMap(map)
        cancelWorkForPath(path)
        // remove snapshot
        prefs.edit().remove(snapshotKeyFor(path)).apply()
    }

    fun updateEntry(entry: SyncEntry) {
        val map = loadEntriesMap()
        map[entry.path] = entry
        saveEntriesMap(map)
    }

    private fun snapshotKeyFor(path: String) = SNAPSHOT_PREFIX + path.replace("/", "__")

    suspend fun triggerSync(path: String) {
        withContext(Dispatchers.IO) {
            try {
                val map = loadEntriesMap()
                val entry = map[path] ?: run { Log.w("SyncManager", "No entry for $path"); return@withContext }
                entry.status = SyncStatus.SYNCING
                entry.errorMessage = null
                entry.lastSyncTimestamp = System.currentTimeMillis()
                updateEntry(entry)

                val rootUriStr = prefs.getString(ROOT_URI_KEY, null)
                if (rootUriStr.isNullOrBlank()) {
                    entry.status = SyncStatus.ERROR
                    entry.errorMessage = "Root URI not set"
                    updateEntry(entry)
                    return@withContext
                }

                val rootUri = Uri.parse(rootUriStr)
                val root = DocumentFile.fromTreeUri(context, rootUri)
                if (root == null) {
                    entry.status = SyncStatus.ERROR
                    entry.errorMessage = "Storage unavailable"
                    updateEntry(entry)
                    return@withContext
                }

                val target = resolvePath(root, path)
                if (target == null || !target.isDirectory) {
                    entry.status = SyncStatus.ERROR
                    entry.errorMessage = "Target folder not found"
                    updateEntry(entry)
                    return@withContext
                }

                // Build current snapshot: map relativePath -> lastModified
                val snapshot = mutableMapOf<String, Long>()
                scanFolder(target, "", snapshot)

                // Load previous snapshot
                val prevJson = prefs.getString(snapshotKeyFor(path), null)
                val prevMap: MutableMap<String, Long> = if (prevJson != null) {
                    try {
                        val type = object : TypeToken<MutableMap<String, Long>>() {}.type
                        gson.fromJson(prevJson, type) ?: mutableMapOf()
                    } catch (e: Exception) {
                        mutableMapOf()
                    }
                } else mutableMapOf()

                // Compare
                val changed = mutableListOf<String>()
                snapshot.forEach { (p, lm) ->
                    val prev = prevMap[p]
                    if (prev == null || prev != lm) changed.add(p)
                }

                // For now, use existing upload pipeline by emitting an activity and leaving transfer to existing components
                if (changed.isNotEmpty()) {
                    changed.forEach { relPath ->
                        emitActivity("sync_detected", "${entry.path}/$relPath", "System", "File changed detected during sync")
                    }
                }

                // Persist new snapshot
                prefs.edit().putString(snapshotKeyFor(path), gson.toJson(snapshot)).apply()

                entry.status = SyncStatus.SYNCED
                entry.lastSyncTimestamp = System.currentTimeMillis()
                entry.nextSyncTimestamp = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(entry.intervalHours.toLong())
                entry.errorMessage = null
                updateEntry(entry)

            } catch (e: Exception) {
                Log.e("SyncManager", "triggerSync error", e)
                val map = loadEntriesMap()
                val entry = map[path]
                if (entry != null) {
                    entry.status = SyncStatus.ERROR
                    entry.errorMessage = e.message
                    updateEntry(entry)
                }
            }
        }
    }

    // WorkManager scheduling
    private fun scheduleWorkForEntry(entry: SyncEntry) {
        try {
            val name = workNameForPath(entry.path)
            val periodic = PeriodicWorkRequestBuilder<SyncWorker>(entry.intervalHours.toLong(), TimeUnit.HOURS)
                .setInputData(workDataOf("path" to entry.path, "rootUri" to (prefs.getString(ROOT_URI_KEY, "") ?: "")))
                .addTag(name)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.REPLACE, periodic)
        } catch (e: Exception) {
            Log.w("SyncManager", "Failed to schedule work for ${entry.path}", e)
        }
    }

    private fun cancelWorkForPath(path: String) {
        val name = workNameForPath(path)
        try {
            WorkManager.getInstance(context).cancelUniqueWork(name)
        } catch (e: Exception) {
            Log.w("SyncManager", "Failed to cancel work $name", e)
        }
    }

    private fun workNameForPath(path: String) = "sync_${path.hashCode()}"

    // Helpers to scan folder
    private fun resolvePath(root: DocumentFile, path: String): DocumentFile? {
        if (path.isBlank() || path == "/") return root
        val segments = path.trim('/').split('/').filter { it.isNotBlank() }
        var current = root
        for (seg in segments) {
            val found = current.listFiles().firstOrNull { it.name == seg }
            if (found == null) return null
            current = found
        }
        return current
    }

    private fun scanFolder(dir: DocumentFile, prefix: String, out: MutableMap<String, Long>) {
        dir.listFiles().forEach { f ->
            val rel = if (prefix.isBlank()) f.name ?: "" else "$prefix/${f.name}"
            if (f.isDirectory) {
                scanFolder(f, rel, out)
            } else {
                out[rel] = f.lastModified()
            }
        }
    }
}

// Worker implementation
class SyncWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val path = inputData.getString("path") ?: return Result.failure()
        val rootUri = inputData.getString("rootUri")
        val mgr = SyncManager(applicationContext)
        try {
            // Ensure rootUri persisted
            if (!rootUri.isNullOrBlank()) applicationContext.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE).edit().putString("sync_root_uri", rootUri).apply()
            mgr.triggerSync(path)
            return Result.success()
        } catch (e: Exception) {
            Log.e("SyncWorker", "Work failed for $path", e)
            return Result.retry()
        }
    }
}
