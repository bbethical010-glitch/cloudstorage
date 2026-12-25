package com.pratham.cloudstorage

import com.google.gson.Gson
import java.io.File
import java.io.IOException
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AuditAction {
    FILE_UPLOAD,
    /** Looked at or saved: a browser asks for the file in the same way for both. */
    FILE_DOWNLOAD,
    FILE_DELETE,
    FILE_RENAME,
    FOLDER_CREATE,
    FOLDER_DELETE,
    LOGIN_SUCCESS,
    LOGIN_FAILURE,
    SHARE_CREATED,
    SHARE_REVOKED,
    FILE_MOVE,
    FILE_RESTORE,
    /** Everything in the Bin was erased; it is about no single file, so its path is empty. */
    BIN_EMPTY
}

enum class AuditStatus {
    SUCCESS,
    FAILURE
}

data class AuditEvent(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val actor: String,
    val action: AuditAction,
    val path: String,
    val sizeBytes: Long?,
    val durationMs: Long?,
    val status: AuditStatus
)

/** Where the history is kept between runs of the app. Every call is made from one thread. */
interface AuditJournal {
    /** Oldest first. */
    fun load(): List<AuditEvent>
    fun append(event: AuditEvent)
    fun clear()
}

/** One event per line in a private file of this device. It names files and people, so it never leaves the device with a report. */
class FileAuditJournal(directory: File, private val keep: Int = AuditLogger.MAX_EVENTS) : AuditJournal {
    private val file = File(directory, "history-v1.jsonl")
    private val gson = Gson()
    private var lines = 0

    override fun load(): List<AuditEvent> {
        if (!file.exists()) return emptyList()
        // A line cut short when the phone switched off, or written by a newer version, is left out; the rest stays.
        val events = file.readLines().mapNotNull { line -> runCatching { gson.fromJson(line, AuditEvent::class.java)?.takeIf(::whole) }.getOrNull() }.takeLast(keep)
        rewrite(events)
        return events
    }

    /** Gson leaves out what is missing without asking whether it may be null. */
    @Suppress("SENSELESS_COMPARISON")
    private fun whole(event: AuditEvent) = event.id != null && event.actor != null && event.action != null && event.path != null && event.status != null

    override fun append(event: AuditEvent) {
        file.parentFile?.mkdirs()
        file.appendText(gson.toJson(event) + "\n")
        if (++lines > 2 * keep) load()
    }

    override fun clear() { if (!file.delete() && file.exists()) throw IOException("The history could not be deleted"); lines = 0 }

    private fun rewrite(events: List<AuditEvent>) {
        val next = File(file.parentFile, file.name + ".tmp")
        next.writeText(events.joinToString("") { gson.toJson(it) + "\n" })
        if (!next.renameTo(file)) { file.delete(); if (!next.renameTo(file)) throw IOException("The history could not be saved") }
        lines = events.size
    }
}

/** Who did what with the files on this device, newest last, at most [MAX_EVENTS]. */
object AuditLogger {
    const val MAX_EVENTS = 1000
    /** Whoever used a share link; they have no name here. */
    const val LINK_VISITOR = "Someone with a link"
    private val ringBuffer = ArrayDeque<AuditEvent>(MAX_EVENTS)
    private val lock = Any()
    private var journal: AuditJournal? = null
    /** Keeps the saving in order and off the threads that serve files. */
    private val saving = Executors.newSingleThreadExecutor { work -> Thread(work, "history").apply { isDaemon = true } }

    private val _eventsFlow = MutableSharedFlow<AuditEvent>(extraBufferCapacity = 50)
    val eventsFlow = _eventsFlow.asSharedFlow()
    private val _history = MutableStateFlow<List<AuditEvent>>(emptyList())
    /** Everything known, newest first. */
    val history = _history.asStateFlow()

    /** Brings back what [store] kept and saves there from now on. Only the first one counts: the app and its service both ask. */
    fun attachJournal(store: AuditJournal) {
        synchronized(lock) { if (journal != null) return; journal = store }
        saving.execute {
            try {
                val kept = store.load()
                synchronized(lock) {
                    val now = ringBuffer.toList()
                    val known = now.mapTo(HashSet()) { it.id }
                    ringBuffer.clear()
                    ringBuffer.addAll((kept.filterNot { it.id in known } + now).takeLast(MAX_EVENTS))
                    publish()
                }
            } catch (error: Exception) { NodeLog.w("History", "The saved history can't be read (${error::class.simpleName})") }
        }
    }

    fun emit(event: AuditEvent) {
        synchronized(lock) {
            if (ringBuffer.size >= MAX_EVENTS) {
                ringBuffer.removeFirst()
            }
            ringBuffer.addLast(event)
            publish()
            // In the lock, so that what comes first is saved first.
            journal?.let { store ->
                saving.execute {
                    try { store.append(event) }
                    catch (error: Exception) { NodeLog.w("History", "The history can't be saved (${error::class.simpleName})") }
                }
            }
        }
        _eventsFlow.tryEmit(event)
    }

    /** [action] on [path] by [actor], which worked. */
    fun done(action: AuditAction, path: String, actor: String, sizeBytes: Long? = null) =
        emit(AuditEvent(actor = actor, action = action, path = path, sizeBytes = sizeBytes, durationMs = null, status = AuditStatus.SUCCESS))

    /** [path] is being played or read in parts. A player asks for the beginning several times; within ten minutes that is one opening. */
    fun played(path: String, actor: String, sizeBytes: Long) {
        val since = System.currentTimeMillis() - 600_000
        synchronized(lock) {
            if (ringBuffer.any { it.timestamp >= since && it.action == AuditAction.FILE_DOWNLOAD && it.path == path && it.actor == actor }) return
            done(AuditAction.FILE_DOWNLOAD, path, actor, sizeBytes)
        }
    }

    private fun publish() { _history.value = ringBuffer.toList().asReversed() }

    /** Everything, for good: this device's cloud is being removed. */
    fun erase() {
        val store = synchronized(lock) { ringBuffer.clear(); publish(); journal } ?: return
        saving.submit { store.clear() }.get(10, TimeUnit.SECONDS)
    }

    fun query(from: Long?, to: Long?, action: String?, limit: Int?): List<AuditEvent> {
        synchronized(lock) {
            return ringBuffer.filter { event ->
                (from == null || event.timestamp >= from) &&
                (to == null || event.timestamp <= to) &&
                (action == null || event.action.name.equals(action, ignoreCase = true))
            }.takeLast(limit ?: MAX_EVENTS).reversed() // Return newest first
        }
    }

    fun exportCsv(): String {
        synchronized(lock) {
            val sb = java.lang.StringBuilder()
            sb.append("id,timestamp,actor,action,path,sizeBytes,durationMs,status\n")
            ringBuffer.forEach { event ->
                val escapedPath = event.path.replace("\"", "\"\"")
                sb.append("${event.id},${event.timestamp},${event.actor},${event.action.name},\"$escapedPath\",${event.sizeBytes ?: ""},${event.durationMs ?: ""},${event.status.name}\n")
            }
            return sb.toString()
        }
    }

    /** For tests: as if the app had just started, once everything asked for so far is saved. */
    fun forget() {
        saving.submit {}.get(10, TimeUnit.SECONDS)
        synchronized(lock) { ringBuffer.clear(); journal = null; publish() }
    }
}
