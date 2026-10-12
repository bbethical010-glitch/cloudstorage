package com.pratham.cloudstorage

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.*
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

enum class SyncStatus { IDLE, SYNCING, SYNCED, CONFLICT, ERROR, NEEDS_REVIEW }

data class SyncEntry(
    val path: String,
    val destinationPath: String = "",
    var status: SyncStatus = SyncStatus.IDLE,
    var lastSyncTimestamp: Long = 0L,
    var nextSyncTimestamp: Long = 0L,
    var intervalHours: Int = 24,
    var errorMessage: String? = null,
    var copiedFiles: Int = 0,
    var deletedFiles: Int = 0,
    var conflictCount: Int = 0
)

data class SyncRunResult(val status: SyncStatus, val retryable: Boolean = false, val message: String? = null)

class SyncManager(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val entriesKey = "sync_entries_v2"
    private val legacyEntriesKey = "sync_entries"
    private val snapshotPrefix = "snapshot_v2_"
    private val rootUriKey = "sync_root_uri"

    companion object {
        private const val TAG = "SyncManager"
        private const val MAX_FILES = 10_000
        private const val MAX_DEPTH = 64
        private const val BUFFER_SIZE = 64 * 1024
        private val globalSyncLock = Mutex()
    }

    private fun loadEntriesMap(): MutableMap<String, SyncEntry> {
        val json = prefs.getString(entriesKey, null) ?: prefs.getString(legacyEntriesKey, null) ?: return mutableMapOf()
        return runCatching {
            val type = object : TypeToken<MutableMap<String, SyncEntry>>() {}.type
            gson.fromJson<MutableMap<String, SyncEntry>>(json, type) ?: mutableMapOf()
        }.getOrElse { throw IOException("Sync journal is corrupt") }
    }

    private fun saveEntriesMap(map: MutableMap<String, SyncEntry>) {
        val committed = prefs.edit().remove(legacyEntriesKey).putString(entriesKey, gson.toJson(map)).commit()
        check(committed) { "Sync journal could not be saved" }
    }

    fun listEntries(): List<SyncEntry> = synchronized(this) {
        loadEntriesMap().values.sortedBy { it.path }
    }

    fun addEntry(path: String, destinationPath: String, intervalHours: Int = 24, rootUri: String?): SyncEntry = synchronized(this) {
        val source = CanonicalStoragePath.parse(path).relative
        val destination = CanonicalStoragePath.parse(destinationPath).relative
        require(source.isNotBlank() && destination.isNotBlank()) { "Sync source and destination are required" }
        require(source != destination && !destination.startsWith("$source/")) { "Sync destination cannot be inside source" }
        val interval = intervalHours.coerceIn(1, 168)
        val map = loadEntriesMap()
        val entry = map[source]?.copy(destinationPath = destination, intervalHours = interval, status = SyncStatus.IDLE, errorMessage = null)
            ?: SyncEntry(source, destination, intervalHours = interval)
        map[source] = entry
        saveEntriesMap(map)
        if (!rootUri.isNullOrBlank()) check(prefs.edit().putString(rootUriKey, rootUri).commit()) { "Sync root could not be saved" }
        scheduleWorkForEntry(entry)
        entry
    }

    /** Compatibility boundary: old entries cannot silently invent a destination. */
    fun addEntry(path: String, intervalHours: Int = 24, rootUri: String?): SyncEntry = synchronized(this) {
        val source = CanonicalStoragePath.parse(path).relative
        val map = loadEntriesMap()
        val existing = map[source]
        val entry = existing ?: SyncEntry(source, intervalHours = intervalHours.coerceIn(1, 168), status = SyncStatus.ERROR,
            errorMessage = "Destination folder required; sync was not run")
        map[source] = entry
        saveEntriesMap(map)
        if (!rootUri.isNullOrBlank()) check(prefs.edit().putString(rootUriKey, rootUri).commit()) { "Sync root could not be saved" }
        entry
    }

    fun removeEntry(path: String) = synchronized(this) {
        val source = CanonicalStoragePath.parse(path).relative
        val map = loadEntriesMap()
        map.remove(source)
        saveEntriesMap(map)
        cancelWorkForPath(source)
        check(prefs.edit().remove(snapshotKeyFor(source)).commit()) { "Sync snapshot could not be removed" }
    }

    fun updateEntry(entry: SyncEntry) = synchronized(this) {
        val map = loadEntriesMap(); map[entry.path] = entry; saveEntriesMap(map)
    }

    private fun snapshotKeyFor(path: String) = snapshotPrefix + path.replace("/", "__")

    private fun loadSnapshot(path: String): MutableMap<String, SyncSnapshotRecord> {
        val raw = prefs.getString(snapshotKeyFor(path), null) ?: return mutableMapOf()
        val type = object : TypeToken<MutableMap<String, SyncSnapshotRecord>>() {}.type
        return runCatching { gson.fromJson<MutableMap<String, SyncSnapshotRecord>>(raw, type) ?: mutableMapOf() }
            .getOrElse { throw IOException("Sync snapshot is corrupt") }
    }

    private fun saveSnapshot(path: String, snapshot: Map<String, SyncSnapshotRecord>) {
        check(prefs.edit().putString(snapshotKeyFor(path), gson.toJson(snapshot)).commit()) { "Sync snapshot could not be saved" }
    }

    suspend fun triggerSync(path: String): SyncRunResult = withContext(Dispatchers.IO) {
        globalSyncLock.withLock { runSyncLocked(path) }
    }

    private suspend fun runSyncLocked(path: String): SyncRunResult {
        val entry = loadEntriesMap()[CanonicalStoragePath.parse(path).relative]
            ?: return SyncRunResult(SyncStatus.ERROR, false, "Sync folder is not configured")
        if (entry.destinationPath.isBlank()) return fail(entry, "Destination folder required; sync was not run", false)
        val map = loadEntriesMap()
        entry.status = SyncStatus.SYNCING; entry.errorMessage = null; entry.conflictCount = 0
        saveEntriesMap(map.apply { put(entry.path, entry) })
        return try {
            val rootUri = prefs.getString(rootUriKey, null)?.let(Uri::parse) ?: return fail(entry, "Storage root is not configured", true)
            val root = DocumentFile.fromTreeUri(context, rootUri) ?: return fail(entry, "Storage unavailable", true)
            val sourceDir = resolvePath(root, entry.path) ?: return fail(entry, "Source folder not found", false)
            require(sourceDir.isDirectory) { "Source folder is not a directory" }
            val destinationDir = ensureDirectory(root, entry.destinationPath)
            val source = scanFolder(sourceDir)
            val destination = scanFolder(destinationDir)
            val previous = loadSnapshot(entry.path)
            val plan = SyncPlanner.plan(source, destination, previous)
            if (plan.isConflict) {
                entry.conflictCount = plan.conflicts.size
                return fail(entry, "Conflict requires review: ${plan.conflicts.take(5).joinToString(", ")}", false, SyncStatus.CONFLICT)
            }
            var copied = 0; var deleted = 0
            for (operation in plan.operations) {
                coroutineContext.ensureActive()
                when (operation.type) {
                    SyncOperationType.COPY -> {
                        copyVerified(sourceDir, destinationDir, operation.path)
                        copied++
                    }
                    SyncOperationType.DELETE -> {
                        deleteDestination(destinationDir, operation.path)
                        deleted++
                    }
                }
            }
            val verifiedDestination = scanFolder(destinationDir)
            val verifiedSource = scanFolder(sourceDir)
            require(verifiedSource.all { (relative, fingerprint) -> verifiedDestination[relative] == fingerprint }) { "Destination verification failed" }
            val nextSnapshot = verifiedSource.mapValues { (relative, fingerprint) ->
                SyncSnapshotRecord(fingerprint, verifiedDestination.getValue(relative))
            }
            saveSnapshot(entry.path, nextSnapshot)
            entry.status = SyncStatus.SYNCED; entry.lastSyncTimestamp = System.currentTimeMillis()
            entry.nextSyncTimestamp = entry.lastSyncTimestamp + TimeUnit.HOURS.toMillis(entry.intervalHours.toLong())
            entry.errorMessage = null; entry.copiedFiles = copied; entry.deletedFiles = deleted; entry.conflictCount = 0
            saveEntriesMap(loadEntriesMap().apply { put(entry.path, entry) })
            SyncRunResult(SyncStatus.SYNCED)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            entry.status = SyncStatus.NEEDS_REVIEW; entry.errorMessage = "Sync interrupted; inspect destination before retrying"
            saveEntriesMap(loadEntriesMap().apply { put(entry.path, entry) }); throw cancelled
        } catch (failure: Exception) {
            fail(entry, failure.message ?: "Synchronization failed", true)
        }
    }

    private fun fail(entry: SyncEntry, message: String, retryable: Boolean, status: SyncStatus = SyncStatus.ERROR): SyncRunResult {
        entry.status = status; entry.errorMessage = message
        saveEntriesMap(loadEntriesMap().apply { put(entry.path, entry) })
        return SyncRunResult(status, retryable, message)
    }

    private fun fingerprint(file: DocumentFile): SyncFingerprint {
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        context.contentResolver.openInputStream(file.uri)?.use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count == 0) continue
                digest.update(buffer, 0, count); size += count
            }
        } ?: throw IOException("File unreadable: ${file.name}")
        return SyncFingerprint(digest.digest().joinToString("") { "%02x".format(it) }, size)
    }

    private fun scanFolder(dir: DocumentFile, prefix: String = "", out: MutableMap<String, SyncFingerprint> = mutableMapOf(), depth: Int = 0): MutableMap<String, SyncFingerprint> {
        require(depth <= MAX_DEPTH) { "Sync folder is too deep" }
        for (file in dir.listFiles()) {
            val name = file.name ?: throw IOException("Unnamed sync entry")
            val relative = if (prefix.isBlank()) name else "$prefix/$name"
            if (file.isDirectory) scanFolder(file, relative, out, depth + 1)
            else {
                require(out.size < MAX_FILES) { "Sync file limit exceeded" }
                out[relative] = fingerprint(file)
            }
        }
        return out
    }

    private fun resolvePath(root: DocumentFile, path: String): DocumentFile? {
        var current = root
        for (segment in CanonicalStoragePath.parse(path).segments) {
            current = current.listFiles().firstOrNull { it.name == segment } ?: return null
        }
        return current
    }

    private fun ensureDirectory(root: DocumentFile, path: String): DocumentFile {
        var current = root
        for (segment in CanonicalStoragePath.parse(path).segments) {
            current = current.listFiles().firstOrNull { it.name == segment } ?:
                current.createDirectory(segment) ?: throw IOException("Cannot create sync destination: $segment")
            require(current.isDirectory) { "Sync destination is not a directory" }
        }
        return current
    }

    private fun resolveChild(root: DocumentFile, relative: String): DocumentFile? {
        val segments = CanonicalStoragePath.parse(relative).segments
        if (segments.isEmpty()) return root
        var current = root
        segments.forEachIndexed { index, segment ->
            current = current.listFiles().firstOrNull { it.name == segment } ?: return null
            if (index < segments.lastIndex) require(current.isDirectory) { "Sync path parent is not a directory" }
        }
        return current
    }

    private fun copyVerified(sourceRoot: DocumentFile, destinationRoot: DocumentFile, relative: String) {
        val source = resolveChild(sourceRoot, relative) ?: throw IOException("Source disappeared: $relative")
        val segments = CanonicalStoragePath.parse(relative).segments
        val name = segments.last()
        val parent = ensureDirectory(destinationRoot, segments.dropLast(1).joinToString("/"))
        val temporaryName = ".sync_tmp_${UUID.randomUUID()}"
        val temporary = parent.createFile("application/octet-stream", temporaryName) ?: throw IOException("Cannot stage sync file")
        try {
            context.contentResolver.openInputStream(source.uri)?.use { input ->
                context.contentResolver.openOutputStream(temporary.uri, "w")?.use { output -> input.copyTo(output, BUFFER_SIZE) }
                    ?: throw IOException("Cannot write sync file")
            } ?: throw IOException("Source unreadable: $relative")
            val expected = fingerprint(source)
            require(fingerprint(temporary) == expected) { "Staged sync hash mismatch: $relative" }
            val existing = parent.listFiles().firstOrNull { it.name == name }
            val backupName = ".sync_backup_${UUID.randomUUID()}"
            val backup = existing?.let { existingFile ->
                require(existingFile.renameTo(backupName)) { "Cannot stage destination replacement: $relative" }
                parent.listFiles().firstOrNull { it.name == backupName }
            }
            try {
                require(temporary.renameTo(name)) { "Cannot publish sync file: $relative" }
                if (backup != null) backup.delete()
            } catch (failure: Exception) {
                temporary.delete()
                if (backup != null) backup.renameTo(name)
                throw IOException("Sync publication requires review: $relative", failure)
            }
        } catch (failure: Exception) {
            temporary.delete()
            throw failure
        }
    }

    private fun deleteDestination(destinationRoot: DocumentFile, relative: String) {
        val file = resolveChild(destinationRoot, relative) ?: return
        require(file.delete()) { "Cannot delete synchronized destination: $relative" }
    }

    private fun scheduleWorkForEntry(entry: SyncEntry) {
        try {
            val name = workNameForPath(entry.path)
            val periodic = PeriodicWorkRequestBuilder<SyncWorker>(entry.intervalHours.toLong(), TimeUnit.HOURS)
                .setInputData(workDataOf("path" to entry.path, "rootUri" to (prefs.getString(rootUriKey, "") ?: "")))
                .addTag(name).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.REPLACE, periodic)
        } catch (failure: Exception) { android.util.Log.w(TAG, "Failed to schedule sync", failure) }
    }

    private fun cancelWorkForPath(path: String) {
        runCatching { WorkManager.getInstance(context).cancelUniqueWork(workNameForPath(path)) }
    }

    private fun workNameForPath(path: String) = "sync_${MessageDigest.getInstance("SHA-256").digest(path.toByteArray()).joinToString("") { "%02x".format(it) }}"
}

class SyncWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val path = inputData.getString("path") ?: return Result.failure()
        val rootUri = inputData.getString("rootUri")
        if (!rootUri.isNullOrBlank()) applicationContext.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE).edit().putString("sync_root_uri", rootUri).commit()
        val result = SyncManager(applicationContext).triggerSync(path)
        return when {
            result.status == SyncStatus.SYNCED -> Result.success()
            result.status == SyncStatus.CONFLICT || result.status == SyncStatus.NEEDS_REVIEW -> Result.failure(workDataOf("error" to (result.message ?: "Sync requires review")))
            result.retryable -> Result.retry()
            else -> Result.failure(workDataOf("error" to (result.message ?: "Sync failed")))
        }
    }
}
