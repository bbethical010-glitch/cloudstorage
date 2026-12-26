package com.pratham.cloudstorage

import com.google.gson.Gson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

enum class TransferSource {
    LOCAL, WEBRTC, RELAY, HOST_API, HOST_WEBRTC,
    /** Between this device and another one that is open in its Files screen: a download is saved here, an upload goes there. */
    OTHER_DEVICE
}
enum class TransferStatus(val terminal: Boolean, val label: String) {
    ACTIVE(false, "Transferring"), WAITING(false, "Waiting for sender"), VERIFYING(false, "Verifying"),
    CANCEL_REQUESTED(false, "Cancellation requested"), COMPLETED(true, "Completed"),
    FAILED(true, "Failed"), CANCELLED(true, "Cancelled"), INTERRUPTED(true, "Interrupted — check source"),
    NEEDS_REVIEW(true, "Outcome unconfirmed — review required"),
    /** A process restart preserves the observed bytes but has no live producer to resume. */
    PAUSED(true, "Paused — resume from source");

    val state: TransferLifecycleState
        get() = when (this) {
            ACTIVE -> TransferLifecycleState.ACTIVE
            WAITING -> TransferLifecycleState.LOADING
            VERIFYING -> TransferLifecycleState.VERIFYING
            CANCEL_REQUESTED -> TransferLifecycleState.CANCEL_REQUESTED
            COMPLETED -> TransferLifecycleState.COMPLETED
            FAILED -> TransferLifecycleState.FAILED
            CANCELLED -> TransferLifecycleState.CANCELLED
            INTERRUPTED, PAUSED -> TransferLifecycleState.PAUSED
            NEEDS_REVIEW -> TransferLifecycleState.AMBIGUOUS
        }
}

enum class TransferLifecycleState {
    LOADING, ACTIVE, VERIFYING, COMPLETED, FAILED, CANCELLED, AMBIGUOUS, PAUSED, CANCEL_REQUESTED
}

/** Non-secret scope metadata used to prevent UI history from conflating jobs. */
data class TransferScope(
    val hostId: String? = null,
    val sessionScope: String? = null,
    val destination: String? = null,
    /** What the other device is called here, for a file that comes from it or goes to it. */
    val device: String? = null
) {
    init {
        require(hostId == null || hostId.length <= 256)
        require(sessionScope == null || sessionScope.length <= 256)
        require(destination == null || destination.length <= 512)
        require(device == null || device.length <= 256)
    }
}

data class TransferItem(
    val id: String, val filename: String, val bytesTransferred: Long, val totalBytes: Long,
    val isDownload: Boolean, val lastUpdateMs: Long, val source: TransferSource = TransferSource.LOCAL,
    val status: TransferStatus = TransferStatus.ACTIVE, val speedBps: Long = 0,
    val canCancel: Boolean = false, val expectedSha256: String? = null,
    val actualSha256: String? = null, val responseStatus: Int? = null,
    val scope: TransferScope = TransferScope(),
    /** Bytes per second over the last while, waits between the parts of an upload included. The time left goes by it. */
    val steadyBps: Long = 0
) {
    val percent: Int? get() = if (totalBytes > 0) (bytesTransferred.toDouble() / totalBytes * 100).toInt().coerceIn(0, 100) else null
    /** [now] may be a little older than the last update: a screen looks at the clock once a second, a file moves more often. */
    fun recentSpeed(now: Long): Long = if (status == TransferStatus.ACTIVE && now - lastUpdateMs <= 3000) speedBps else 0
    /** What the time left is worked out from. Through the relay the parts of an upload arrive at once, many seconds apart, and it waits in between. */
    fun steadySpeed(now: Long): Long =
        if ((status == TransferStatus.ACTIVE || status == TransferStatus.WAITING) && now - lastUpdateMs <= Trend.STALE_MS) steadyBps else 0
}

data class TransferState(
    val totalFiles: Int, val activeFiles: Int, val completedFiles: Int, val totalBytesTransferred: Long,
    val totalBytes: Long, val speedBps: Long, val primaryFileName: String, val isDownload: Boolean,
    val isComplete: Boolean
)
data class TransferSnapshot(val items: List<TransferItem> = emptyList(), val warning: String? = null) {
    val active get() = items.filter { !it.status.terminal }
    val history get() = items.filter { it.status.terminal }
}

interface TransferJournal {
    fun load(): List<TransferItem>
    fun save(items: List<TransferItem>)
}

/** Private metadata only. No credentials, full paths or file bytes; never replays an operation. */
class FileTransferJournal(private val directory: File) : TransferJournal {
    private val file = File(directory, "native-transfers-v1.json")
    private val gson = Gson()
    override fun load(): List<TransferItem> {
        if (!file.exists()) return emptyList()
        require(file.length() <= 512 * 1024) { "Transfer history too large" }
        val items = gson.fromJson(file.readText(), Array<TransferItem>::class.java).toList()
        require(items.size <= 228 && items.all {
            it.id.length in 1..200 && it.filename.length <= 160 && it.bytesTransferred >= 0 &&
                it.totalBytes >= -1 && it.status in TransferStatus.values() && it.source in TransferSource.values()
        }) { "Invalid transfer history" }
        return items
    }
    override fun save(items: List<TransferItem>) {
        if (!directory.isDirectory && !directory.mkdirs()) throw java.io.IOException("Transfer journal unavailable")
        val temp = File.createTempFile("transfer-", ".tmp", directory)
        try {
            FileOutputStream(temp).use { it.write(gson.toJson(items).toByteArray()); it.fd.sync() }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { temp.delete() }
    }
}

/**
 * The rest of one file for one person, from byte [from] to its end. [file] stands for the person, the file and its
 * version; it is only compared, and only kept in memory. [total] is -1 for a zip that is made on the way.
 */
data class FilePart(val file: String, val from: Long, val total: Long) {
    companion object {
        /** What [file] begins with, whatever the version: the person, by their session, and the file's [path]. */
        fun of(session: String, path: String) = "$session\n$path\n"
    }
}

private val settling by lazy { Executors.newSingleThreadScheduledExecutor { work -> Thread(work, "transfers").apply { isDaemon = true } } }

/**
 * How fast something moves, steady enough to say how long it still takes. The last step alone jumps between nothing and
 * several times the real speed. One second is measured at a time, and each second changes the answer by a third.
 */
class Pace(private var since: Long, private var from: Long) {
    var perSecond = 0L; private set
    fun at(now: Long, bytes: Long): Long {
        val elapsed = now - since
        if (elapsed < MEASURE_MS) return perSecond
        val measured = (bytes - from).coerceAtLeast(0) * 1000 / elapsed
        // After a long silence what was before says nothing.
        perSecond = if (perSecond == 0L || elapsed > 10 * MEASURE_MS) measured else (perSecond * 2 + measured) / 3
        since = now; from = bytes
        return perSecond
    }
    private companion object { const val MEASURE_MS = 1000L }
}

/**
 * How much moved over the last 20 seconds or so, so that parts that land together, seconds apart, still make one steady speed.
 * The time left goes by it, so it is kept until what is measured differs clearly: at one speed the time left only goes
 * down, while at one that follows every step the minutes jumped up and down (phone test 2026-12-26). The console does the
 * same (`TimeLeft` in transferSpeed.ts).
 */
class Trend(since: Long, from: Long) {
    private class Mark(val at: Long, var bytes: Long)
    private val marks = ArrayDeque<Mark>().apply { add(Mark(since, from)) }
    private var firstNews = 0L
    private var said = 0L
    fun at(now: Long, bytes: Long): Long {
        // Said right at the start: what was already there when an upload goes on.
        if (marks.size == 1 && now - marks.first().at < 100) { marks.first().bytes = bytes; return 0 }
        // What lands within a second is one part. The very first mark stays as it is: everything is counted from it.
        if (marks.size > 1 && now - marks.last().at < 1000) marks.last().bytes = bytes else marks.add(Mark(now, bytes))
        while (marks.size > 2 && now - marks[1].at >= WINDOW_MS) marks.removeFirst()
        val from = marks.first(); val elapsed = now - from.at
        val moved = bytes - from.bytes
        if (moved <= 0) return said
        if (firstNews == 0L) firstNews = now
        // The first few bytes say how long it took to begin, not how fast it goes. A whole part of an upload does say something.
        if (elapsed < 3000 || (said == 0L && moved < ENOUGH && now - firstNews < 3000)) return said
        val measured = moved * 1000 / elapsed
        if (said == 0L || measured > said * CLEARLY || measured < said / CLEARLY) said = measured
        return said
    }
    companion object {
        private const val WINDOW_MS = 20_000L
        private const val CLEARLY = 1.35
        private const val ENOUGH = 5_000_000L
        /** After this long without news the time left isn't said any more. */
        const val STALE_MS = 30_000L
        /** A slow connection may need this long for one part, and that counts. After more, the sender was away. */
        const val AWAY_MS = 120_000L
    }
}

/** One synchronized state machine for producers, native UI and notification projections. */
open class TransferTracker(
    private val later: (delayMs: Long, work: () -> Unit) -> Unit = { delayMs, work -> settling.schedule(work, delayMs, TimeUnit.MILLISECONDS) },
    private val now: () -> Long = System::currentTimeMillis
) {
    private val records = linkedMapOf<String, TransferItem>()
    private val cancellation = mutableMapOf<String, () -> Unit>()
    /**
     * A browser that changes the route of a download asks for the rest of the file in a new request, sometimes before
     * the old one ended. All of them are one entry here, under the id of the first: [parts] are the requests under way,
     * [files] says which file an entry is about.
     */
    private class Part(val entry: String, val from: Long, val cancel: (() -> Unit)?)
    private val parts = HashMap<String, Part>()
    private val files = HashMap<String, FilePart>()
    /** Announced by the server's route, and taken when whoever sends the answer starts the transfer under the same id. */
    private val announced = object : LinkedHashMap<String, FilePart>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FilePart>?) = size > 128
    }
    /** When someone here stopped sending a file, by [FilePart.file]. The browser may take that for a broken link and ask for the rest. */
    private val stops = HashMap<String, Long>()
    /** A browser said that it cancelled one of these entries, before its connection was seen to end. */
    private class Word(val entries: Set<String>, val at: Long)
    private val words = ArrayList<Word>()
    private val paces = HashMap<String, Pace>()
    private val trends = HashMap<String, Trend>()
    private var journal: TransferJournal? = null
    private var lastPersisted = 0L
    private var warning: String? = null
    private val _snapshot = MutableStateFlow(TransferSnapshot())
    val snapshot = _snapshot.asStateFlow()
    private val _history = MutableStateFlow<List<TransferItem>>(emptyList())
    val transferHistory = _history.asStateFlow()
    private val _aggregate = MutableStateFlow<TransferState?>(null)
    val transferState = _aggregate.asStateFlow()

    @Synchronized fun attachJournal(store: TransferJournal) {
        if (journal != null) return
        journal = store
        try {
            store.load().forEach { item ->
                if (item.id !in records) records[item.id] = item.copy(
                    status = if (item.status.terminal) item.status else TransferStatus.INTERRUPTED,
                    speedBps = 0, steadyBps = 0, canCancel = false, scope = item.scope ?: TransferScope())
            }
        } catch (_: Exception) { warning = "Saved transfer history is unavailable. Check original files before retrying." }
        publish(true)
    }

    @Synchronized fun startTransfer(id: String, filename: String, totalBytes: Long, isDownload: Boolean,
        source: TransferSource = TransferSource.LOCAL, cancel: (() -> Unit)? = null, restart: Boolean = false,
        initialStatus: TransferStatus = TransferStatus.ACTIVE, expectedSha256: String? = null,
        scope: TransferScope = TransferScope()) {
        require(id.length in 1..200 && totalBytes >= -1)
        require(!initialStatus.terminal && initialStatus != TransferStatus.CANCEL_REQUESTED)
        require(TransferIntegrity.normalizeHash(expectedSha256) == expectedSha256?.lowercase() || expectedSha256 == null)
        val part = announced.remove(id)
        if (part != null && totalBytes == part.total - part.from) { startPart(id, part, filename, source, cancel); return }
        if (id in records && (records[id]?.status?.terminal == false || !restart)) return
        if (records.values.count { !it.status.terminal } >= 128) {
            warning = "Transfer display limit reached. Additional operations may be running; check their originating client."
            publish(false); return
        }
        val name = filename.substringAfterLast('/').substringAfterLast('\\').filterNot { it.isISOControl() }.take(160).ifBlank { "File" }
        records[id] = TransferItem(id, name, 0, totalBytes, isDownload, now(), source,
            status = initialStatus, canCancel = cancel != null, expectedSha256 = expectedSha256?.lowercase(), scope = scope)
        trends[id] = Trend(now(), 0) // From here on, not from the first part that lands.
        if (cancel != null) cancellation[id] = cancel
        publish(true)
    }

    /** The request [id] is about to be answered with [part]. */
    @Synchronized fun announce(id: String, part: FilePart) { announced[id] = part }

    /** The entry [part] is the rest of. Someone who stopped a download, or asks much later, begins a new one. */
    private fun entryOf(part: FilePart): TransferItem? = if (part.from <= 0) null else records.values.filter { item ->
        files[item.id]?.let { it.file == part.file && it.total == part.total } == true && part.from <= item.bytesTransferred + AHEAD_BYTES &&
            (parts.values.any { it.entry == item.id } || now() - item.lastUpdateMs <= RESUME_MS) &&
            item.status !in setOf(TransferStatus.COMPLETED, TransferStatus.CANCELLED, TransferStatus.CANCEL_REQUESTED)
    }.maxByOrNull { it.lastUpdateMs }

    @Synchronized fun continues(part: FilePart): Boolean = entryOf(part) != null

    /** The rest of a download that was stopped here is refused. Asking from the beginning is a new download. */
    @Synchronized fun wasStopped(part: FilePart): Boolean {
        stops.values.removeAll { now() - it > RESUME_MS }
        if (part.from <= 0) stops.remove(part.file)
        return part.file in stops
    }

    /** [cancel] stops this one request. */
    @Synchronized fun startPart(id: String, part: FilePart, filename: String, source: TransferSource, cancel: (() -> Unit)?) {
        if (id in parts || id in records) return
        val known = entryOf(part)
        val entry = known?.id ?: id
        if (known == null) {
            startTransfer(id, filename, part.total, true, source)
            val item = records[id] ?: return // The list is full.
            records[id] = item.copy(bytesTransferred = part.from)
            trends[id] = Trend(now(), part.from)
            files[id] = part
        } else { paces.remove(entry); trends.remove(entry); records[entry] = known.copy(status = TransferStatus.ACTIVE, speedBps = 0, steadyBps = 0, lastUpdateMs = now(), responseStatus = null) }
        parts[id] = Part(entry, part.from, cancel)
        cancellation[entry] = { synchronized(this) { parts.values.filter { it.entry == entry } }.forEach { it.cancel?.invoke() } }
        records[entry] = records.getValue(entry).copy(canCancel = true)
        publish(true)
    }

    /** The announced answer [id] was so small that it was sent at once. It counts only as the rest of a download. */
    @Synchronized fun finishRest(id: String, bytes: Long) {
        val part = announced.remove(id) ?: return
        val entry = entryOf(part) ?: return
        startPart(id, part, entry.filename, entry.source, null)
        completeTransferVerified(id, 206, bytes, null)
    }

    /** True when [id] was one of several requests for a file and its end is not the end of the entry. */
    private fun partEnded(id: String, part: Part, status: TransferStatus): Boolean {
        parts.remove(id)
        val item = records[part.entry]?.takeUnless { it.status.terminal } ?: return true
        if (item.status == TransferStatus.CANCEL_REQUESTED) return parts.values.any { it.entry == item.id }
        if (status != TransferStatus.FAILED && status != TransferStatus.INTERRUPTED) return false
        if (parts.values.any { it.entry == item.id }) return true
        words.removeAll { now() - it.at > SETTLE_MS }
        words.firstOrNull { item.id in it.entries }?.let { word ->
            words.remove(word); end(item.id, TransferStatus.CANCELLED, null, null, null, true)
            return true
        }
        // The browser usually asks for the rest within seconds. Until then this is a pause, not the end.
        val pause = item.copy(status = TransferStatus.WAITING, speedBps = 0, steadyBps = 0, lastUpdateMs = now())
        records[item.id] = pause; paces.remove(item.id); trends.remove(item.id)
        cancellation[item.id] = { finish(item.id, TransferStatus.CANCELLED) }
        publish(true)
        later(SETTLE_MS) {
            synchronized(this) { if (records[item.id] === pause) finish(item.id, status) } // Not if it went on, or paused again since.
        }
        return true
    }

    @Synchronized fun updateProgress(id: String, bytesTransferred: Long) {
        val part = parts[id]
        // A request that has ended may still report once more; its entry is paused by then, or another request's.
        if (part != null) progress(part.entry, part.from + bytesTransferred) else if (id !in files) progress(id, bytesTransferred)
    }

    private fun progress(id: String, bytesTransferred: Long) {
        val item = records[id]?.takeUnless { it.status.terminal } ?: return
        if (bytesTransferred < item.bytesTransferred || bytesTransferred < 0) return
        val bytes = if (item.totalBytes >= 0) bytesTransferred.coerceAtMost(item.totalBytes) else bytesTransferred
        val pace = paces.getOrPut(id) { Pace(item.lastUpdateMs, item.bytesTransferred) }
        val trend = trends.getOrPut(id) { Trend(item.lastUpdateMs, item.bytesTransferred) }
        records[id] = item.copy(bytesTransferred = bytes, lastUpdateMs = now(), speedBps = pace.at(now(), bytes), steadyBps = trend.at(now(), bytes))
        publish(false) // Reaching total bytes is NOT a completion signal.
    }

    @Synchronized fun setExpectedHash(id: String, expectedSha256: String?) {
        val item = records[id]?.takeUnless { it.status.terminal } ?: return
        val normalized = TransferIntegrity.normalizeHash(expectedSha256)
            ?: if (expectedSha256 == null) null else return
        if (item.expectedSha256 == normalized) return
        records[id] = item.copy(expectedSha256 = normalized)
        publish(true)
    }

    @Synchronized fun phase(id: String, status: TransferStatus) {
        require(!status.terminal)
        val item = records[id]?.takeUnless { it.status.terminal || it.status == TransferStatus.CANCEL_REQUESTED } ?: return
        if (item.status == status) return
        // An upload waits for a moment after each of its parts. Only a real wait makes the speed from before it untrue.
        val between = status == TransferStatus.WAITING || item.status == TransferStatus.WAITING && now() - item.lastUpdateMs <= BETWEEN_PARTS_MS
        if (!between) paces.remove(id)
        val speed = if (status == TransferStatus.ACTIVE) paces[id]?.perSecond ?: 0 else 0
        val going = (status == TransferStatus.WAITING || status == TransferStatus.ACTIVE) && now() - item.lastUpdateMs <= Trend.AWAY_MS
        if (!going) trends.remove(id)
        records[id] = item.copy(status = status, speedBps = speed, steadyBps = if (going) item.steadyBps else 0, lastUpdateMs = now())
        publish(false)
    }

    @Synchronized fun finish(id: String, status: TransferStatus) {
        finish(id, status, responseStatus = null, actualBytes = null, actualSha256 = null)
    }

    @Synchronized fun finish(
        id: String,
        status: TransferStatus,
        responseStatus: Int?,
        actualBytes: Long?,
        actualSha256: String?,
        validateCompletion: Boolean = true
    ) {
        require(status.terminal)
        val part = parts[id]
        if (part != null) {
            if (partEnded(id, part, status)) return
            // A part's own hash says nothing about the whole file.
            val stopped = records[part.entry]?.status == TransferStatus.CANCEL_REQUESTED && status != TransferStatus.COMPLETED
            end(part.entry, if (stopped) TransferStatus.CANCELLED else status, responseStatus, actualBytes?.plus(part.from), actualSha256.takeIf { part.from == 0L }, validateCompletion)
        } else end(id, status, responseStatus, actualBytes, actualSha256, validateCompletion)
    }

    private fun end(id: String, status: TransferStatus, responseStatus: Int?, actualBytes: Long?, actualSha256: String?, validateCompletion: Boolean) {
        val item = records[id]?.takeUnless { it.status.terminal } ?: return
        val observedBytes = actualBytes ?: item.bytesTransferred
        val observedHash = actualSha256?.lowercase() ?: item.actualSha256
        val validation = if (status == TransferStatus.COMPLETED && validateCompletion) TransferIntegrity.validate(
            expectedBytes = item.totalBytes,
            actualBytes = observedBytes,
            expectedHash = item.expectedSha256,
            actualHash = observedHash,
            responseStatus = responseStatus
        ) else null
        val finalStatus = when {
            validation == null -> status
            validation == "HTTP_STATUS_REJECTED" -> TransferStatus.FAILED
            else -> TransferStatus.FAILED
        }
        records[id] = item.copy(status = finalStatus, speedBps = 0, steadyBps = 0, lastUpdateMs = now(), canCancel = false,
            bytesTransferred = observedBytes, actualSha256 = observedHash, responseStatus = responseStatus)
        if (finalStatus != TransferStatus.COMPLETED && finalStatus != TransferStatus.CANCELLED) DebugEventLogger.log(
            "TRANSFER_ENDED status=$finalStatus source=${item.source} direction=${if (item.isDownload) "download" else "upload"} " +
                "bytes=$observedBytes/${item.totalBytes} http=${responseStatus ?: "none"} check=${validation ?: "none"}"
        )
        // Known here only from its middle on, so it began over the relay and may well be finished there: nothing to claim.
        if ((files[id]?.from ?: 0) > 0 && (finalStatus == TransferStatus.INTERRUPTED || finalStatus == TransferStatus.FAILED)) records.remove(id)
        cancellation.remove(id)
        parts.values.removeAll { it.entry == id }
        publish(true)
    }
    fun completeTransfer(transferId: String, isSuccess: Boolean = true) =
        finish(
            transferId,
            if (isSuccess) TransferStatus.COMPLETED else TransferStatus.FAILED,
            responseStatus = if (isSuccess) 200 else null,
            actualBytes = null,
            actualSha256 = null,
            validateCompletion = !isSuccess
        )

    fun completeTransferVerified(
        transferId: String,
        responseStatus: Int,
        actualBytes: Long,
        actualSha256: String?,
        expectedSha256: String? = null
    ) {
        synchronized(this) {
            val entry = parts[transferId]?.entry ?: transferId
            val item = records[entry]?.takeUnless { it.status.terminal } ?: return
            if (expectedSha256 != null && item.expectedSha256 == null) {
                records[entry] = item.copy(expectedSha256 = expectedSha256.lowercase())
            }
        }
        finish(transferId, if (responseStatus in 200..299) TransferStatus.COMPLETED else TransferStatus.FAILED,
            responseStatus, actualBytes, actualSha256)
    }
    fun cancelTransfer(id: String) = finish(id, TransferStatus.CANCELLED)

    /** A resumed transport keeps its byte count but replaces the job which cancellation targets. */
    @Synchronized fun bindCancellation(id: String, cancel: () -> Unit) {
        val item = records[id]?.takeUnless { it.status.terminal } ?: return
        cancellation[id] = cancel
        records[id] = item.copy(canCancel = true)
        publish(false)
    }

    /**
     * The person who was downloading it cancelled that in their browser. Without a word it looks like a lost connection.
     * [file] is from [FilePart.of]. Nothing is stopped for it: the same file may be under way twice, and only the
     * connection that ends is the cancelled one. It ended already, or it is the next to end.
     */
    @Synchronized fun cancelledThere(file: String): Boolean {
        val asked = records.values.filter { !it.status.terminal && files[it.id]?.file?.startsWith(file) == true }
        val waiting = asked.firstOrNull { it.status == TransferStatus.WAITING }
        if (waiting != null) end(waiting.id, TransferStatus.CANCELLED, null, null, null, true)
        else if (asked.isNotEmpty()) words += Word(asked.mapTo(HashSet()) { it.id }, now())
        return asked.isNotEmpty()
    }

    fun requestCancellation(id: String) {
        val callback = synchronized(this) {
            val item = records[id]?.takeUnless { it.status.terminal || it.status == TransferStatus.CANCEL_REQUESTED } ?: return
            val action = cancellation[id] ?: return
            records[id] = item.copy(status = TransferStatus.CANCEL_REQUESTED, speedBps = 0, steadyBps = 0)
            files[id]?.let { stops[it.file] = now() }
            publish(true); action
        }
        try { callback() } catch (_: Exception) { finish(id, TransferStatus.NEEDS_REVIEW) }
    }
    @Synchronized fun interrupt(source: TransferSource? = null) {
        records.values.filter { !it.status.terminal && (source == null || it.source == source) }.toList()
            .forEach { end(it.id, TransferStatus.INTERRUPTED, null, null, null, true) }
    }
    @Synchronized fun getActiveTransfers() = records.values.filter { !it.status.terminal }
    @Synchronized fun clearHistory() { records.entries.removeAll { it.value.status.terminal }; publish(true) }
    /** Only reset test/session metadata after producers have stopped. Never a user cancellation action. */
    @Synchronized fun clear() { records.clear(); cancellation.clear(); parts.clear(); announced.clear(); stops.clear(); words.clear(); paces.clear(); trends.clear(); publish(true) }

    private fun publish(forceSave: Boolean) {
        records.values.filter { it.status.terminal }.sortedByDescending { it.lastUpdateMs }.drop(100).forEach { records.remove(it.id) }
        files.keys.retainAll(records.keys)
        paces.keys.retainAll(records.keys); trends.keys.retainAll(records.keys)
        val items = records.values.sortedByDescending { it.lastUpdateMs }
        if (forceSave || now() - lastPersisted >= 1000) {
            lastPersisted = now()
            try { journal?.save(items.map { it.copy(canCancel = false, speedBps = 0, steadyBps = 0) }) }
            catch (_: Exception) { warning = "Transfer history could not be saved. Some progress may be missing after a restart." }
        }
        _snapshot.value = TransferSnapshot(items, warning)
        _history.value = items.filter { it.status.terminal }
        val active = items.filter { !it.status.terminal }
        _aggregate.value = if (items.isEmpty()) null else TransferState(items.size, active.size,
            items.count { it.status == TransferStatus.COMPLETED }, items.sumOf { it.bytesTransferred },
            if (items.any { it.totalBytes < 0 }) -1 else items.sumOf { it.totalBytes }, active.sumOf { it.recentSpeed(now()) },
            active.firstOrNull()?.filename.orEmpty(), active.any { it.isDownload }, items.all { it.status == TransferStatus.COMPLETED })
    }

    companion object {
        /** How long an interrupted download still counts as under way: a browser asks for the rest after 8 s of silence at the latest. */
        const val SETTLE_MS = 15_000L
        private const val BETWEEN_PARTS_MS = 3_000L
        /** How long after its last sign a download can still go on. The browser gives up after two minutes (`fileDownload.ts`). */
        const val RESUME_MS = 150_000L
        /** The browser asks the direct link for a part 2 MiB ahead of what it has; a little more for what is on its way. */
        const val AHEAD_BYTES = 4L * 1024 * 1024
        /** What a browser is told, on either route, when a download was stopped here (`directStream.ts`). */
        const val STOPPED = "DOWNLOAD_STOPPED"
    }
}

object TransferManager : TransferTracker()
