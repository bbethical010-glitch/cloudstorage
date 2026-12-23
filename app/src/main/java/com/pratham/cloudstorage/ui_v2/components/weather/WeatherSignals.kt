package com.pratham.cloudstorage.ui_v2.components.weather

import com.pratham.cloudstorage.AndroidOperationV2
import com.pratham.cloudstorage.AndroidUiStateV2
import com.pratham.cloudstorage.HostLifecycleUiState
import com.pratham.cloudstorage.HostReachability
import com.pratham.cloudstorage.StorageAccessUiState
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.TransferStatus

/**
 * Picks the weather from real state, most urgent first:
 * needs you (host error or a failed start) → folder missing → stopped/starting → no internet → reachability.
 * "Moving files" only while a transfer is actually moving bytes (not waiting or finished).
 */
fun weatherStateOf(
    lifecycle: HostLifecycleUiState,
    reachability: HostReachability,
    storage: StorageAccessUiState,
    deviceOnline: Boolean,
    transfers: TransferSnapshot,
    hostStartFailed: Boolean,
): WeatherState {
    if (lifecycle == HostLifecycleUiState.ERROR || hostStartFailed) return WeatherState.Needs
    if (storage.isUnavailable) return WeatherState.NoFolder
    when (lifecycle) {
        HostLifecycleUiState.INITIALIZING, HostLifecycleUiState.STARTING -> return WeatherState.Starting
        HostLifecycleUiState.STOPPED, HostLifecycleUiState.STOPPING -> return WeatherState.Off
        else -> Unit
    }
    if (!deviceOnline) return WeatherState.Offline
    // A file is moving through the waits between its chunks too; otherwise the card flips to "on" and back each chunk.
    val moving = transfers.items.any { it.status == TransferStatus.ACTIVE || it.status == TransferStatus.WAITING || it.status == TransferStatus.VERIFYING }
    return when (reachability) {
        HostReachability.REACHABLE -> if (moving) WeatherState.Busy else WeatherState.On
        HostReachability.LOCAL_ONLY -> WeatherState.Local
        HostReachability.CONNECTING, HostReachability.RELAY_ERROR -> WeatherState.Waiting
        HostReachability.STARTING -> WeatherState.Starting
        HostReachability.OFFLINE -> WeatherState.Waiting
    }
}

/** Convenience for screens that hold the full UI state. */
fun AndroidUiStateV2.weatherState(reachability: HostReachability, deviceOnline: Boolean): WeatherState = weatherStateOf(
    lifecycle = hostLifecycle,
    reachability = reachability,
    storage = storage,
    deviceOnline = deviceOnline,
    transfers = transfers,
    hostStartFailed = operationError?.operation == AndroidOperationV2.HOST_START,
)

/** Status-bar glyph for the running node's ongoing notification; matches what Home shows for the same state. */
fun notificationGlyph(reachability: HostReachability): Int = when (reachability) {
    HostReachability.REACHABLE -> com.pratham.cloudstorage.R.drawable.ic_stat_weather_on
    HostReachability.LOCAL_ONLY -> com.pratham.cloudstorage.R.drawable.ic_stat_weather_local
    HostReachability.STARTING -> com.pratham.cloudstorage.R.drawable.ic_stat_weather_starting
    HostReachability.CONNECTING, HostReachability.RELAY_ERROR, HostReachability.OFFLINE -> com.pratham.cloudstorage.R.drawable.ic_stat_weather_waiting
}

/** Status-bar glyph for a transfer notification: rain while files move or after they finish, the warning badge when one needs attention. */
fun transferGlyph(status: com.pratham.cloudstorage.TransferStatus): Int = when (status) {
    com.pratham.cloudstorage.TransferStatus.FAILED, com.pratham.cloudstorage.TransferStatus.NEEDS_REVIEW -> com.pratham.cloudstorage.R.drawable.ic_stat_weather_needs
    else -> com.pratham.cloudstorage.R.drawable.ic_stat_weather_busy
}
