package com.pratham.cloudstorage

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * When the host node keeps the CPU awake (2026-12-07 device evidence: with the screen off and
 * no wake lock, the CPU suspended, the relay tunnel went silent and dropped with
 * SocketException, and in-flight relay uploads returned 502).
 *
 * Policy agreed with the owner: hold while charging and the tunnel is up (a plugged-in home
 * server stays reachable), and on battery only while node work is in flight. This keeps
 * battery use and Play "excessive wake lock" exposure bounded.
 */
object NodeWakePolicy {
    fun isPlugged(pluggedExtra: Int): Boolean = pluggedExtra != 0

    fun tunnelWantsAwake(status: TunnelStatus): Boolean =
        status == TunnelStatus.Connected || status == TunnelStatus.Connecting || status == TunnelStatus.Reconnecting

    /** Keep holding this long after the last work ends, so bursts of requests do not churn the lock. */
    const val WORK_GRACE_MS = 30_000L

    fun working(activeWork: Int, msSinceWork: Long): Boolean = activeWork > 0 || msSinceWork < WORK_GRACE_MS

    fun shouldHold(
        serviceRunning: Boolean, charging: Boolean, tunnel: TunnelStatus, activeWork: Int,
        msSinceWork: Long = Long.MAX_VALUE,
    ): Boolean = serviceRunning && ((charging && tunnelWantsAwake(tunnel)) || working(activeWork, msSinceWork))

    fun reason(charging: Boolean, tunnel: TunnelStatus, activeWork: Int, msSinceWork: Long = Long.MAX_VALUE): String = when {
        charging && tunnelWantsAwake(tunnel) -> "charging"
        working(activeWork, msSinceWork) -> "work"
        else -> "none"
    }
}

/**
 * Counts node work in flight (relay upload streams, local HTTP calls). Tokens older than
 * [maxAgeMs] stop counting, so a leaked session cannot keep the CPU awake indefinitely.
 */
class NodeActivityTracker(
    private val maxAgeMs: Long = 30 * 60 * 1000L,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val started = ConcurrentHashMap<Long, Long>()
    @Volatile private var lastActivityAt = Long.MIN_VALUE / 2
    private val ids = AtomicLong()
    private val _active = MutableStateFlow(0)
    val active: StateFlow<Int> = _active

    inner class Token internal constructor(private val id: Long) : AutoCloseable {
        override fun close() {
            if (started.remove(id) != null) { lastActivityAt = clock(); refresh() }
        }
    }

    fun begin(): Token {
        val id = ids.incrementAndGet()
        started[id] = clock()
        lastActivityAt = clock()
        refresh()
        return Token(id)
    }

    /** Active, non-expired work. Expired tokens are dropped. */
    fun activeCount(): Int {
        val cutoff = clock() - maxAgeMs
        started.entries.removeIf { it.value < cutoff }
        return started.size.also { _active.value = it }
    }

    /** Milliseconds since work last started or ended (0 while work is running). */
    fun msSinceActivity(): Long = if (activeCount() > 0) 0 else (clock() - lastActivityAt).coerceAtLeast(0)

    private fun refresh() {
        _active.value = activeCount()
    }
}

object NodeActivity {
    val tracker = NodeActivityTracker()
    fun begin(): NodeActivityTracker.Token = tracker.begin()
}
