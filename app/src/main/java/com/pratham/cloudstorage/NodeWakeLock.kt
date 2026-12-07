package com.pratham.cloudstorage

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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

/** Owns the host's partial wake lock and applies [NodeWakePolicy]. */
class NodeWakeLockController(
    private val context: Context,
    private val tunnelStatus: StateFlow<TunnelStatus>,
    private val serviceRunning: () -> Boolean,
    private val activity: NodeActivityTracker = NodeActivity.tracker,
) {
    private val lock: PowerManager.WakeLock =
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "EasyStorage::NodeHostWakeLock")
            .apply { setReferenceCounted(false) }
    private val charging = MutableStateFlow(false)
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            charging.value = NodeWakePolicy.isPlugged(intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0)
        }
    }
    private var job: Job? = null
    private var registered = false
    private var lastReason: String? = null

    @Synchronized
    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        if (!registered) {
            val sticky = ContextCompat.registerReceiver(
                context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED
            )
            registered = true
            charging.value = NodeWakePolicy.isPlugged(sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0)
        }
        job = scope.launch {
            launch { while (isActive) { evaluate(); delay(REFRESH_MS) } }
            launch { tunnelStatus.collect { evaluate() } }
            launch { charging.collect { evaluate() } }
            launch { activity.active.collect { evaluate() } }
        }
    }

    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
        if (registered) {
            runCatching { context.unregisterReceiver(receiver) }
            registered = false
        }
        release()
    }

    @Synchronized
    private fun evaluate() {
        val work = activity.activeCount()
        val idleMs = activity.msSinceActivity()
        val tunnel = tunnelStatus.value
        if (NodeWakePolicy.shouldHold(serviceRunning(), charging.value, tunnel, work, idleMs)) {
            val reason = NodeWakePolicy.reason(charging.value, tunnel, work, idleMs)
            // Non-reference-counted: re-acquiring refreshes the timeout, so the lock expires
            // on its own if this loop ever stops running.
            lock.acquire(HOLD_TIMEOUT_MS)
            // Log transitions only: browser polling makes `work` flicker every second.
            if (lastReason == null) DebugEventLogger.log("NODE_WAKE_LOCK held reason=$reason backgroundExempt=${BackgroundAccess.isExempt(context)}")
            lastReason = reason
        } else {
            release()
        }
    }

    private fun release() {
        if (lock.isHeld) {
            runCatching { lock.release() }
            DebugEventLogger.log("NODE_WAKE_LOCK released")
        }
        lastReason = null
    }

    private companion object {
        const val REFRESH_MS = 15_000L
        const val HOLD_TIMEOUT_MS = 10 * 60_000L
    }
}

/** Whether Android may pause this app in the background (battery optimization). */
object BackgroundAccess {
    fun isExempt(context: Context): Boolean = runCatching {
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)
    }.getOrDefault(true)

    /**
     * Opens the system list where the owner can stop battery optimization for this app.
     * Uses the list screen (no REQUEST_IGNORE_BATTERY_OPTIMIZATIONS permission, which Play restricts).
     */
    fun openSettings(context: Context) {
        val list = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val details = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(list) }.recoverCatching { context.startActivity(details) }
    }
}
