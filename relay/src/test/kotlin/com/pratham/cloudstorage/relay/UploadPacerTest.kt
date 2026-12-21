package com.pratham.cloudstorage.relay

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The relay's allowance for one phone's downloads, against a simulated phone whose upload runs at a fixed speed.
 * On 2026-12-21 a fixed 2 MiB window took 20 s to leave a 100 KB/s upload, longer than the 15 s the phone's
 * WebSocket library waits for a ping's answer, and every transfer on the phone was cut.
 */
class UploadPacerTest {
    private var now = 0L
    private fun pacer() = UploadPacer(STREAM_WINDOW_BUDGET_BYTES, STREAM_MAX_PAYLOAD_BYTES.toLong(), STREAM_WINDOW_FRAMES) { now }

    /** [longestWaitMs]: how long the newest byte on the upload waited at worst, which is what a ping sent then would wait too. */
    private class Result(val longestWaitMs: Long, val delivered: List<Long>, val admittedAfterMs: List<Long>)

    /**
     * Download d is asked for at d × [askedEveryMs]. Like the relay, it waits until [UploadPacer.tryAdmit] lets it in.
     * Like `DownloadCredit`, the phone sends a 64 KiB piece whenever it has any allowance; the upload delivers
     * [bytesPerSecond] in order; the browser takes everything at once unless [browserTakes] says no.
     */
    private fun run(
        bytesPerSecond: Long, downloads: Int, seconds: Int,
        maxWindow: Long? = null,
        browserTakes: (Int) -> Boolean = { true },
        askedEveryMs: Long = 0
    ): Result {
        val pacer = pacer()
        val lanes = arrayOfNulls<UploadPacer.Lane>(downloads)
        val available = LongArray(downloads)
        val delivered = LongArray(downloads)
        val upload = ArrayDeque<LongArray>() // [download, bytes]
        val held = ArrayDeque<LongArray>() // arrived, waiting for the browser: [download, bytes]
        var queued = 0L; var longestWait = 0L; var budget = 0.0
        val stepMs = 10L; val begin = now; val admitted = LongArray(downloads) { -1 }; val asked = BooleanArray(downloads)
        repeat((seconds * 1000 / stepMs).toInt()) {
            now += stepMs
            for (d in 0 until downloads) {
                if (lanes[d] != null || now - begin < d * askedEveryMs) continue
                if (!asked[d]) { asked[d] = true; pacer.startWaiting() }
                if (!pacer.tryAdmit()) continue
                pacer.stopWaiting()
                // As registerStream assigns it: the budget over the downloads running, between 64 KiB and 1 MiB.
                val window = maxWindow ?: (STREAM_WINDOW_BUDGET_BYTES / (lanes.count { it != null } + 1)).coerceIn(64L * 1024, 1024L * 1024)
                lanes[d] = pacer.open("d$d", window, wasAdmitted = true).also { pacer.start(it); available[d] = it.allowance }
                admitted[d] = now - begin - d * askedEveryMs
            }
            for (d in 0 until downloads) while (lanes[d] != null && available[d] > 0) {
                upload.addLast(longArrayOf(d.toLong(), CHUNK)); available[d] -= CHUNK; queued += CHUNK
            }
            longestWait = maxOf(longestWait, queued * 1000 / bytesPerSecond)
            budget += bytesPerSecond * stepMs / 1000.0
            while (upload.isNotEmpty() && budget >= upload.first()[1]) {
                val (d, size) = upload.removeFirst().let { it[0].toInt() to it[1] }
                budget -= size; queued -= size
                assertEquals(null, pacer.received(lanes[d]!!, size.toInt()))
                held.addLast(longArrayOf(d.toLong(), size))
            }
            if (upload.isEmpty()) budget = 0.0
            val waiting = ArrayDeque<LongArray>()
            while (held.isNotEmpty()) {
                val (d, size) = held.removeFirst().let { it[0].toInt() to it[1] }
                if (browserTakes(d)) { pacer.consumed(lanes[d]!!, size.toInt()); delivered[d] += size } else waiting.addLast(longArrayOf(d.toLong(), size))
            }
            held.addAll(waiting)
            for ((id, credit) in pacer.grants()) available[id.removePrefix("d").toInt()] += credit
        }
        return Result(longestWait, delivered.toList(), admitted.toList())
    }

    @Test fun `on a 100 KB per s upload, two downloads never keep a ping waiting anywhere near 15 s`() {
        val result = run(100_000, downloads = 2, seconds = 120)
        assertTrue(result.longestWaitMs < 5_000, "a ping would have waited ${result.longestWaitMs} ms")
        assertTrue(result.delivered.sum() > 0.8 * 100_000 * 120, "only ${result.delivered} delivered: the upload must stay busy")
    }

    @Test fun `on a 55 KB per s upload, one download stays well inside the limit`() {
        val result = run(55_000, downloads = 1, seconds = 120)
        assertTrue(result.longestWaitMs < 5_000, "a ping would have waited ${result.longestWaitMs} ms")
        assertTrue(result.delivered.sum() > 0.8 * 55_000 * 120, "only ${result.delivered} delivered")
    }

    @Test fun `32 downloads asked for at once on a slow upload start in turn and stay inside the limit`() {
        // Each download puts at least one 64 KiB piece on the upload; all 32 at once would be 21 s at 100 KB/s.
        for (rate in listOf(100_000L, 55_000L)) {
            val result = run(rate, downloads = 32, seconds = 120)
            assertTrue(result.longestWaitMs < 5_000, "at $rate B/s a ping would have waited ${result.longestWaitMs} ms")
            assertTrue(result.delivered.sum() > 0.8 * rate * 120, "at $rate B/s only ${result.delivered.sum()} delivered")
        }
    }

    @Test fun `on a fast upload the allowance grows to the full budget`() {
        val result = run(20_000_000, downloads = 2, seconds = 10)
        assertTrue(result.delivered.sum() > 0.8 * 20_000_000 * 10, "only ${result.delivered} delivered: the allowance must grow")
    }

    @Test fun `downloads share the upload fairly`() {
        val result = run(200_000, downloads = 4, seconds = 60)
        val (least, most) = result.delivered.minOrNull()!! to result.delivered.maxOrNull()!!
        assertTrue(least > most / 2, "uneven: ${result.delivered}")
    }

    @Test fun `a browser that stops reading holds back only its own download`() {
        val result = run(500_000, downloads = 2, seconds = 30, maxWindow = 1024L * 1024, browserTakes = { it == 1 })
        assertEquals(0L, result.delivered[0])
        assertTrue(result.delivered[1] > 0.8 * 500_000 * 30, "the reading download got only ${result.delivered[1]}")
    }

    @Test fun `what a stalled download may hold stays within its window`() {
        val maxWindow = 1024L * 1024
        val pacer = pacer()
        val stalled = pacer.open("a", maxWindow).also(pacer::start)
        repeat(500) {
            now += 10
            while (stalled.allowance > 0) assertEquals(null, pacer.received(stalled, CHUNK.toInt()))
            pacer.grants()
            assertTrue(stalled.unconsumed + maxOf(0, stalled.allowance) <= maxWindow + CHUNK, "stalled download holds ${stalled.unconsumed}")
        }
    }

    @Test fun `a phone that sends more than it was allowed is stopped`() {
        val pacer = pacer()
        val lane = pacer.open("a", 1024L * 1024).also(pacer::start)
        var error: String? = null
        while (error == null && lane.unconsumed < 8L * 1024 * 1024) error = pacer.received(lane, CHUNK.toInt())
        assertEquals("STREAM_WINDOW_EXCEEDED", error)
    }

    @Test fun `no credit goes to a download the phone has not started yet`() {
        val pacer = pacer()
        val running = pacer.open("running", 1024L * 1024).also(pacer::start)
        val waiting = pacer.open("waiting", 1024L * 1024)
        repeat(200) {
            now += 10
            while (running.allowance > 0) { pacer.received(running, CHUNK.toInt()); pacer.consumed(running, CHUNK.toInt()) }
            assertTrue(pacer.grants().none { it.first == "waiting" }, "the phone would drop that credit, or count it twice")
        }
        assertEquals(waiting.initialWindow, waiting.allowance)
    }

    @Test fun `a new download waits while the upload is full, and every download starts with a window above zero`() {
        val pacer = pacer()
        assertTrue(pacer.tryAdmit())
        assertFalse(pacer.tryAdmit(), "the first one's room is set aside, even before it opens")
        val first = pacer.open("first", 1024L * 1024, wasAdmitted = true)
        assertEquals(PACE_FLOOR_BYTES, first.allowance)
        assertFalse(pacer.tryAdmit(), "an unmeasured phone's 64 KiB is already promised")
        // Past the wait the relay starts it anyway; it still gets a usable window.
        repeat(31) { assertTrue(pacer.open("d$it", 64L * 1024).allowance >= PACE_MIN_GRANT_BYTES) }
    }

    @Test fun `a download asked for while another runs on a slow upload gets in within seconds`() {
        // Before running downloads held back a piece for it, the second never got in at 30 or 55 KB/s: each freed piece went back to the first.
        for (rate in listOf(30_000L, 55_000L, 100_000L)) {
            val result = run(rate, downloads = 2, seconds = 60, askedEveryMs = 5_000)
            assertTrue(result.admittedAfterMs[1] in 0..3_000, "at $rate B/s the second waited ${result.admittedAfterMs[1]} ms")
            assertTrue(result.longestWaitMs < 5_000, "at $rate B/s a ping would have waited ${result.longestWaitMs} ms")
        }
    }

    private companion object { const val CHUNK = 64L * 1024 }
}
