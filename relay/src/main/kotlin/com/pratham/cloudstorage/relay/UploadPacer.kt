package com.pratham.cloudstorage.relay

/**
 * At most this much of a phone's upload time may be taken by download data the relay has allowed but not yet received.
 * Credit already given cannot be taken back, so this leaves room for the upload to slow to a fifth before a ping waits 15 s.
 */
internal const val PACE_TARGET_MILLIS = 3_000L
/** Always allowed, however slow the phone seems, so that a stalled phone can show how fast it really is. */
internal const val PACE_FLOOR_BYTES = 64L * 1024
/** Smaller credits are held back until they are worth a message, unless the download would otherwise wait. */
internal const val PACE_MIN_GRANT_BYTES = 16L * 1024
/**
 * The phone's upload speed is what arrived from it in this recent stretch, divided by the whole stretch. A phone that
 * was idle for part of it looks slower than it is, which only makes the allowance grow a little later. Dividing by a
 * shorter span instead read one fresh 64 KiB chunk as a fast upload, and the credit given on that could not be undone.
 */
internal const val PACE_RATE_WINDOW_MILLIS = 2_000L
/**
 * The phone reads and sends a download in pieces of up to this size, and sends a whole piece whenever any allowance is
 * left. So a download with any allowance at all can put this much on the upload; counting less let 16 downloads at
 * 16 KiB each queue 10 s of data on a 100 KB/s upload.
 */
internal const val PACE_PHONE_CHUNK_BYTES = 64L * 1024
/** A new download waits at most this long for room on the phone's upload, then starts anyway. */
internal const val PACE_ADMISSION_WAIT_MILLIS = 30_000L

/**
 * Paces every download coming from one phone so that what the phone may still send never takes more than about
 * [PACE_TARGET_MILLIS] of its upload.
 *
 * The tunnel's WebSocket library pings every 15 s and drops the connection when the answer is late. Download data
 * that is allowed but not yet sent sits ahead of that ping on the phone's upload. A fixed window in bytes (2 MiB)
 * took 20 s to drain on a 100 KB/s upload, so on a slow mobile upload the ping timed out and every transfer on
 * the phone was cut (2026-12-21). Sizing the allowance in time keeps the ping's wait short at any speed.
 *
 * Per download, [maxWindow] still bounds what may be on its way plus what waits here for the browser, so a browser that
 * stops reading holds back only its own download.
 *
 * The phone mirrors the allowance exactly: it starts with the grant from [open] and adds each credit from [grants].
 *
 * Every download offers the phone some window when it starts, so each one puts at least a piece on the upload. Many
 * starting together (32 × 64 KiB is about 21 s at 100 KB/s) would delay the ping again. So a new download first
 * [startWaiting], and the relay sends its request to the phone only once [tryAdmit] has set a piece of room aside for it.
 * While any download waits, the running ones are given one piece less, or on a slow upload they would take every piece
 * as it came free and the new one would never get in.
 */
internal class UploadPacer(
    private val budgetBytes: Long,
    private val maxOvershootBytes: Long,
    private val maxQueuedFrames: Int,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 }
) {
    /** [initialWindow] is what the phone is offered when the download starts; [allowance] is what it may still send. */
    class Lane internal constructor(val requestId: String, val maxWindow: Long, val initialWindow: Long) {
        var allowance = initialWindow
        var unconsumed = 0L
        var frames = 0
        /** The phone has said it paces this download. Credit sent earlier would be dropped, or counted twice. */
        var started = false
    }

    private val lanes = LinkedHashMap<String, Lane>()
    private val arrivals = ArrayDeque<LongArray>() // [timeMs, bytes]
    private var nextFirst = 0
    /** Downloads waiting for room, and downloads let in whose lane is not open yet (each holds one piece of room). */
    private var waiting = 0
    private var admitted = 0

    /**
     * A download starts; the returned lane's allowance is the window to offer the phone. Always above zero.
     * [wasAdmitted]: [tryAdmit] set room aside for it, which this lane now takes over.
     */
    @Synchronized
    fun open(requestId: String, maxWindow: Long, wasAdmitted: Boolean = false): Lane {
        if (wasAdmitted && admitted > 0) admitted--
        val share = shareFor(lanes.size + 1)
        val grant = minOf(target() - inFlight(), share).coerceIn(PACE_MIN_GRANT_BYTES, maxOf(PACE_MIN_GRANT_BYTES, maxWindow))
        return Lane(requestId, maxWindow, grant).also { lanes[requestId] = it }
    }

    /** A new download is waiting to start; until [stopWaiting], the running ones leave a piece of room free. */
    @Synchronized
    fun startWaiting() { waiting++ }

    @Synchronized
    fun stopWaiting() { if (waiting > 0) waiting-- }

    /**
     * Lets one more download start if the phone's upload has a piece of room, and keeps that room for it until its [open].
     * Call [cancelAdmission] if it then does not open.
     */
    @Synchronized
    fun tryAdmit(): Boolean {
        val free = (lanes.isEmpty() && admitted == 0) || target() - inFlight() >= PACE_PHONE_CHUNK_BYTES
        if (free) admitted++
        return free
    }

    @Synchronized
    fun cancelAdmission() { if (admitted > 0) admitted-- }

    /** The phone started the download and paces it: from now on it can take credit. */
    @Synchronized
    fun start(lane: Lane) {
        lane.started = true
    }

    /** The download ended, failed, or comes from an app that does not pace itself. */
    @Synchronized
    fun close(lane: Lane) {
        lanes.remove(lane.requestId, lane)
    }

    /** Download bytes arrived from the phone. Returns an error code when the phone sent more than it was allowed. */
    @Synchronized
    fun received(lane: Lane, bytes: Int): String? {
        val now = clock()
        arrivals.addLast(longArrayOf(now, bytes.toLong()))
        prune(now)
        lane.allowance -= bytes
        lane.unconsumed += bytes
        lane.frames++
        // The phone sends while it has any allowance left, so its last chunk may go over by that chunk's size.
        if (lane.allowance < -maxOvershootBytes || lane.frames > maxQueuedFrames) return "STREAM_WINDOW_EXCEEDED"
        return null
    }

    /** The browser side has taken [bytes] of this download. */
    @Synchronized
    fun consumed(lane: Lane, bytes: Int) {
        lane.unconsumed -= bytes
        lane.frames--
    }

    /** The credits to send now, by request id. Each is already counted as allowed. */
    @Synchronized
    fun grants(): List<Pair<String, Long>> {
        if (lanes.isEmpty()) return emptyList()
        val target = target()
        val share = shareFor(lanes.size + waiting)
        // A piece stays free for a waiting download, or freed pieces would all go straight back to the running ones.
        var room = target - inFlight() - if (waiting > 0) PACE_PHONE_CHUNK_BYTES else 0
        val ordered = lanes.values.toList().let { all -> val first = nextFirst % all.size; all.drop(first) + all.take(first) }
        val out = ArrayList<Pair<String, Long>>()
        for (lane in ordered) {
            if (!lane.started) continue
            val laneRoom = lane.maxWindow - lane.unconsumed - lane.allowance
            // Whole pieces only: the part of a piece already counted is free, a new piece needs a piece of room.
            val upTo = onUpload(lane.allowance) + room / PACE_PHONE_CHUNK_BYTES * PACE_PHONE_CHUNK_BYTES
            val credit = minOf(upTo - lane.allowance, laneRoom, share - lane.allowance)
            val worthSending = maxOf(PACE_MIN_GRANT_BYTES, minOf(lane.maxWindow, share) / 4)
            if (credit >= worthSending || (lane.allowance <= 0 && credit >= PACE_MIN_GRANT_BYTES)) {
                room -= onUpload(lane.allowance + credit) - onUpload(lane.allowance)
                lane.allowance += credit
                out += lane.requestId to credit
            }
        }
        nextFirst = (nextFirst + 1) % lanes.size
        return out
    }

    /** What may be on its way from the phone at once, all downloads together. */
    @Synchronized
    fun target(): Long {
        val rate = rateBytesPerSecond()
        return (rate * PACE_TARGET_MILLIS / 1_000).coerceIn(PACE_FLOOR_BYTES, maxOf(PACE_FLOOR_BYTES, budgetBytes))
    }

    @Synchronized
    fun inFlight(): Long = lanes.values.sumOf { onUpload(it.allowance) } + admitted * PACE_PHONE_CHUNK_BYTES

    /** What the phone may put on its upload for a download with this [allowance]: whole pieces. */
    private fun onUpload(allowance: Long): Long =
        if (allowance <= 0) 0 else (allowance + PACE_PHONE_CHUNK_BYTES - 1) / PACE_PHONE_CHUNK_BYTES * PACE_PHONE_CHUNK_BYTES

    /** Bytes per second that arrived from this phone over the last [PACE_RATE_WINDOW_MILLIS]. */
    @Synchronized
    fun rateBytesPerSecond(): Long {
        prune(clock())
        return arrivals.sumOf { it[1] } * 1_000 / PACE_RATE_WINDOW_MILLIS
    }

    private fun shareFor(count: Int): Long = maxOf(PACE_MIN_GRANT_BYTES, target() / maxOf(1, count))

    private fun prune(now: Long) {
        while (arrivals.isNotEmpty() && now - arrivals.first()[0] > PACE_RATE_WINDOW_MILLIS) arrivals.removeFirst()
    }
}
