package com.pratham.cloudstorage.ui_v2.components.weather

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.pratham.cloudstorage.HostReachability
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicLong

/**
 * What Home shows about the cloud should not flicker. During a transfer the raw signals bounce: the tunnel
 * reconnects for a moment, and "Moving files" drops to "On" between two files. Getting better shows at once;
 * getting worse shows only once it has lasted. Things the person did or must fix (turned it off, folder missing,
 * a failed start) always show at once. The web console follows the same rules (ui/src/app-v2/lib/steadyState.ts).
 */
object SteadyStatus {
    const val DROP_MS = 5_000L
    const val BUSY_MS = 3_000L

    private val softWeatherDrop = setOf(WeatherState.Waiting, WeatherState.Offline, WeatherState.Local)
    private val softReachabilityDrop = setOf(
        HostReachability.CONNECTING, HostReachability.RELAY_ERROR, HostReachability.OFFLINE, HostReachability.LOCAL_ONLY,
    )

    /** How long [to] must last before it replaces [from] on the weather card. */
    fun weatherHoldMs(from: WeatherState, to: WeatherState): Long = when {
        from == WeatherState.Busy && to == WeatherState.On -> BUSY_MS
        (from == WeatherState.On || from == WeatherState.Busy) && to in softWeatherDrop -> DROP_MS
        else -> 0L
    }

    /** How long [to] must last before it replaces [from] in the link caption and the node notification. */
    fun reachabilityHoldMs(from: HostReachability, to: HostReachability): Long =
        if (from == HostReachability.REACHABLE && to in softReachabilityDrop) DROP_MS else 0L
}

/**
 * The shown value: follows [raw] at once when [holdMs] says 0, otherwise only after [raw] has stayed away from the
 * shown value for that long. A raw value that comes back in time is never shown as having left.
 */
@Composable
fun <T> rememberSteady(raw: T, holdMs: (from: T, to: T) -> Long): T {
    var shown by remember { mutableStateOf(raw) }
    // When the raw value first left the shown one (-1: it hasn't); kept while it moves between other values.
    val leftAt = remember { AtomicLong(-1L) }
    val immediate = raw != shown && holdMs(shown, raw) <= 0L

    LaunchedEffect(raw, shown) {
        if (raw == shown) {
            leftAt.set(-1L)
            return@LaunchedEffect
        }
        val wait = holdMs(shown, raw)
        if (wait > 0L) {
            val now = SystemClock.elapsedRealtime()
            leftAt.compareAndSet(-1L, now)
            val remaining = leftAt.get() + wait - now
            if (remaining > 0L) delay(remaining)
        }
        leftAt.set(-1L)
        shown = raw
    }
    return if (immediate) raw else shown
}
