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

/** Owns the host's partial wake lock and applies [NodeWakePolicy]. */
class NodeWakeLockController(
    private val context: Context,
    private val tunnelStatus: StateFlow<TunnelStatus>,
    private val serviceRunning: () -> Boolean,
    private val activity: NodeActivityTracker = NodeActivity.tracker,
) {
    private val lock: PowerManager.WakeLock =
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Enablit::NodeHostWakeLock")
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
