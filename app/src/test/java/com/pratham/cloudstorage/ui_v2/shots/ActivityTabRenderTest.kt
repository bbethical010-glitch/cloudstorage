package com.pratham.cloudstorage.ui_v2.shots

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.ui_v2.screens.TransfersScreenV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Regression for the Activity tab crash (an empty list crashed the app). Drives the Activity screen through what testers did: empty, a transfer starts, every status, it finishes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h900dp-xxhdpi")
class ActivityTabRenderTest {
    @get:Rule val rule = createComposeRule()

    private fun item(id: String, status: TransferStatus, bytes: Long = 400, total: Long = 1000, down: Boolean = false) =
        TransferItem(id, "$id.jpg", bytes, total, down, System.currentTimeMillis(), status = status, speedBps = 1200)

    @Test
    fun activityScreenSurvivesEveryTransition() {
        var snapshot by mutableStateOf(TransferSnapshot())
        rule.setContent { EnablitThemeV2(themeMode = ThemeMode.DARK) { TransfersScreenV2(snapshot, {}, {}) } }
        rule.waitForIdle()
        snapshot = TransferSnapshot(listOf(item("a", TransferStatus.ACTIVE)))
        rule.waitForIdle()
        snapshot = TransferSnapshot(TransferStatus.values().mapIndexed { i, s -> item("x$i", s, total = if (i % 3 == 0) -1 else 1000, down = i % 2 == 0) })
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(3_000)
        snapshot = TransferSnapshot(listOf(item("a", TransferStatus.COMPLETED)))
        rule.waitForIdle()
        snapshot = TransferSnapshot()
        rule.waitForIdle()
    }

    @Test
    fun activityScreenOpensWithHistoryAlreadyThere() {
        val history = (0 until 100).map { item("h$it", TransferStatus.values().filter { s -> s.terminal }[it % 6], bytes = 1000) }
        rule.setContent { EnablitThemeV2(themeMode = ThemeMode.LIGHT) { TransfersScreenV2(TransferSnapshot(history + item("live", TransferStatus.ACTIVE, total = -1)), {}, {}) } }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(2_000)
    }
}
