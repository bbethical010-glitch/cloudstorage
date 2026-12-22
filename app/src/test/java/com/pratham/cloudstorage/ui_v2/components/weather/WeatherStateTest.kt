package com.pratham.cloudstorage.ui_v2.components.weather

import com.pratham.cloudstorage.HostLifecycleUiState
import com.pratham.cloudstorage.HostLifecycleUiState.*
import com.pratham.cloudstorage.HostReachability
import com.pratham.cloudstorage.StorageAccessUiState
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.TransferStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** G2: each weather state comes from a real app signal, most urgent first. */
class WeatherStateTest {
    private fun w(
        lifecycle: HostLifecycleUiState = RUNNING,
        reach: HostReachability = HostReachability.REACHABLE,
        storage: StorageAccessUiState = StorageAccessUiState.READY,
        online: Boolean = true,
        transfers: List<TransferStatus> = emptyList(),
        startFailed: Boolean = false,
    ) = weatherStateOf(
        lifecycle, reach, storage, online,
        TransferSnapshot(transfers.mapIndexed { i, s -> TransferItem("t$i", "f$i", 1, 2, false, 0, status = s) }),
        startFailed,
    )

    @Test fun everyStateHasASource() {
        assertEquals(WeatherState.Off, w(lifecycle = STOPPED, reach = HostReachability.OFFLINE))
        assertEquals(WeatherState.Off, w(lifecycle = STOPPING))
        assertEquals(WeatherState.Starting, w(lifecycle = STARTING, reach = HostReachability.STARTING))
        assertEquals(WeatherState.Starting, w(lifecycle = INITIALIZING))
        assertEquals(WeatherState.On, w())
        assertEquals(WeatherState.Busy, w(transfers = listOf(TransferStatus.ACTIVE)))
        assertEquals(WeatherState.Busy, w(transfers = listOf(TransferStatus.VERIFYING)))
        assertEquals(WeatherState.Waiting, w(reach = HostReachability.CONNECTING))
        assertEquals(WeatherState.Waiting, w(reach = HostReachability.RELAY_ERROR))
        assertEquals(WeatherState.Local, w(reach = HostReachability.LOCAL_ONLY))
        assertEquals(WeatherState.NoFolder, w(storage = StorageAccessUiState.NOT_CONFIGURED))
        assertEquals(WeatherState.NoFolder, w(storage = StorageAccessUiState.DISCONNECTED))
        assertEquals(WeatherState.Offline, w(online = false))
        assertEquals(WeatherState.Needs, w(lifecycle = ERROR))
        assertEquals(WeatherState.Needs, w(lifecycle = STOPPED, startFailed = true))
        // Every enum value is reachable from the cases above.
        assertTrue(WeatherState.entries.all { it.title.isNotBlank() && it.line.isNotBlank() && it.hint.isNotBlank() })
        // P1: enum text is on screen but outside the wording guard's regex, so check it here.
        val banned = Regex("\\b(node|host|server|relay|tunnel|endpoint|peer|console)\\b", RegexOption.IGNORE_CASE)
        assertTrue(WeatherState.entries.none { w -> listOf(w.title, w.line, w.hint).any { banned.containsMatchIn(it) } })
    }

    @Test fun aFileBetweenChunksIsStillMoving() {
        // Owner request 2026-12-22: the card no longer flips to "on" and back while a file waits for its next chunk.
        assertEquals(WeatherState.Busy, w(transfers = listOf(TransferStatus.WAITING)))
    }

    @Test fun finishedOrStoppingTransfersAreNotMovingFiles() {
        val moving = setOf(TransferStatus.ACTIVE, TransferStatus.WAITING, TransferStatus.VERIFYING)
        for (status in TransferStatus.entries.filter { it !in moving }) {
            assertEquals("$status", WeatherState.On, w(transfers = listOf(status)))
        }
    }

    @Test fun urgentStatesWin() {
        // Needs you beats everything, folder missing beats stopped/no internet, no internet beats reachability.
        assertEquals(WeatherState.Needs, w(lifecycle = ERROR, storage = StorageAccessUiState.DISCONNECTED, online = false))
        assertEquals(WeatherState.NoFolder, w(lifecycle = STOPPED, storage = StorageAccessUiState.NOT_CONFIGURED))
        assertEquals(WeatherState.NoFolder, w(storage = StorageAccessUiState.DISCONNECTED, online = false))
        assertEquals(WeatherState.Offline, w(online = false, transfers = listOf(TransferStatus.ACTIVE)))
        // Stopped is "off" even without internet: nothing is waiting to reconnect.
        assertEquals(WeatherState.Off, w(lifecycle = STOPPED, reach = HostReachability.OFFLINE, online = false))
        // Checking storage is not "folder missing".
        assertEquals(WeatherState.On, w(storage = StorageAccessUiState.CHECKING))
    }

    @Test fun notificationGlyphFollowsReachability() {
        val glyphs = HostReachability.entries.associateWith { notificationGlyph(it) }
        assertEquals(com.pratham.cloudstorage.R.drawable.ic_stat_weather_on, glyphs[HostReachability.REACHABLE])
        assertEquals(com.pratham.cloudstorage.R.drawable.ic_stat_weather_local, glyphs[HostReachability.LOCAL_ONLY])
        assertEquals(com.pratham.cloudstorage.R.drawable.ic_stat_weather_waiting, glyphs[HostReachability.RELAY_ERROR])
        assertEquals(com.pratham.cloudstorage.R.drawable.ic_stat_weather_starting, glyphs[HostReachability.STARTING])
    }

    @Test fun transferGlyphShowsRainUnlessATransferNeedsAttention() {
        val glyphs = TransferStatus.entries.associateWith { transferGlyph(it) }
        assertEquals(com.pratham.cloudstorage.R.drawable.ic_stat_weather_needs, glyphs[TransferStatus.FAILED])
        assertEquals(com.pratham.cloudstorage.R.drawable.ic_stat_weather_needs, glyphs[TransferStatus.NEEDS_REVIEW])
        TransferStatus.entries.filterNot { it == TransferStatus.FAILED || it == TransferStatus.NEEDS_REVIEW }.forEach {
            assertEquals("$it", com.pratham.cloudstorage.R.drawable.ic_stat_weather_busy, glyphs[it])
        }
    }

    @Test fun noNotificationUsesAStockAndroidIcon() {
        val src = java.io.File("src/main/java/com/pratham/cloudstorage")
        val offenders = src.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, l -> if (l.contains("setSmallIcon(android.R.")) "${f.name}:${i + 1}" else null }
        }.toList()
        assertEquals(emptyList<String>(), offenders)
        val manifest = java.io.File("src/main/AndroidManifest.xml").readText()
        assertTrue(Regex("default_notification_icon\"\\s+android:resource=\"@drawable/ic_stat_weather_").containsMatchIn(manifest))
    }
}
