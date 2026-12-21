package com.pratham.cloudstorage

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * How much of one download may still be sent before the relay says the browser has taken some. Without it the node
 * fills every buffer on the way, and a browser that pauses loses the rest of the file.
 * One sender calls [take]; [give] may come from any thread.
 */
internal class DownloadCredit(windowBytes: Long, private val stallTimeoutMs: Long = STALL_TIMEOUT_MS) {
    private val available = AtomicLong(windowBytes)
    private val topUp = Channel<Unit>(Channel.CONFLATED)

    /** Waits until something may be sent. The last chunk may go over by its own size; the relay allows for that. */
    suspend fun take(bytes: Int) {
        while (available.get() <= 0) {
            withTimeoutOrNull(stallTimeoutMs) { topUp.receive() } ?: throw IOException("Download reader stalled")
        }
        available.addAndGet(-bytes.toLong())
    }

    fun give(bytes: Long) {
        if (bytes <= 0) return
        available.addAndGet(bytes)
        topUp.trySend(Unit)
    }

    companion object {
        /** Longer than the relay's own limit (120 s), so normally the relay decides and says so. */
        const val STALL_TIMEOUT_MS = 180_000L
        private const val MAX_WINDOW_BYTES = 64L * 1024 * 1024

        /** Null for a relay that does not pace downloads: it never sends credit, so waiting for it would hang. */
        fun offered(windowBytes: Long?): DownloadCredit? =
            windowBytes?.takeIf { it > 0 }?.let { DownloadCredit(it.coerceAtMost(MAX_WINDOW_BYTES)) }
    }
}

/** The downloads running through one relay connection, so that the relay can pace and stop each of them. */
internal class RelayDownloads {
    private class Running(val job: Job, val credit: DownloadCredit?)

    private val running = ConcurrentHashMap<UUID, Running>()

    fun launch(scope: CoroutineScope, requestId: String?, windowBytes: Long?, send: suspend (DownloadCredit?) -> Unit) {
        val id = runCatching { UUID.fromString(requestId) }.getOrNull()
        val credit = DownloadCredit.offered(windowBytes).takeIf { id != null }
        val job = scope.launch(start = CoroutineStart.LAZY) { send(credit) }
        if (id != null) {
            val entry = Running(job, credit)
            running.put(id, entry)?.job?.cancel()
            job.invokeOnCompletion { running.remove(id, entry) }
        }
        job.start()
    }

    fun credit(id: UUID, bytes: Long) { running[id]?.credit?.give(bytes) }

    fun cancel(id: UUID) { running.remove(id)?.job?.cancel() }

    fun cancelAll() { running.keys.toList().forEach(::cancel) }
}
