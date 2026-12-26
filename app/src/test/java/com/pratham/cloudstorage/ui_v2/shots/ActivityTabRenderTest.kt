package com.pratham.cloudstorage.ui_v2.shots

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.pratham.cloudstorage.AuditAction
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.AuditStatus
import com.pratham.cloudstorage.NativeDocument
import com.pratham.cloudstorage.ui_v2.files.RenameDialog
import org.junit.Assert.assertEquals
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

    /** Phone test 2026-12-24: 24 old entries pushed the history two screens down. */
    @Test
    fun aLongUnfinishedListIsFoldedSoTheHistoryStaysInSight() {
        val events = listOf(AuditEvent(actor = "Sam", action = AuditAction.BIN_EMPTY, path = "", sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS))
        rule.setContent { EnablitThemeV2(themeMode = ThemeMode.LIGHT) { TransfersScreenV2(TransferSnapshot((1..24).map { item("u$it", TransferStatus.INTERRUPTED) }), {}, {}, events = events, owner = "Sam") } }
        rule.onNodeWithText("You emptied the Bin").assertIsDisplayed()
        rule.onNodeWithText("u3.jpg").assertExists(); rule.onNodeWithText("u4.jpg").assertDoesNotExist()
        rule.onNodeWithText("Show all 24").performClick()
        rule.onNodeWithText("u4.jpg").assertExists()
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Show fewer")); rule.onNodeWithText("Show fewer").performClick()
        rule.onNodeWithText("u4.jpg").assertDoesNotExist()
    }

    /** Phone test 2026-12-26: the name and Stop of each new download were above the visible part. */
    @Test
    fun aNewTransferIsInSightUnlessSomeoneReadsFurtherDown() {
        val events = (1..60).map { AuditEvent(actor = "Guest $it", action = AuditAction.FILE_DELETE, path = "/old$it.txt", sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS) }
        var snapshot by mutableStateOf(TransferSnapshot())
        rule.setContent { EnablitThemeV2(themeMode = ThemeMode.LIGHT) { TransfersScreenV2(snapshot, {}, {}, events = events, owner = "Sam") } }
        fun now(vararg items: TransferItem) { snapshot = TransferSnapshot(items.toList()); rule.waitForIdle() }
        now(item("a", TransferStatus.ACTIVE, down = true))
        rule.onNodeWithText("Moving now").assertIsDisplayed(); rule.onNodeWithContentDescription("Stop sending a.jpg").assertIsDisplayed()
        now(item("a", TransferStatus.CANCELLED, down = true))
        rule.onNodeWithText("Didn't finish").assertIsDisplayed()
        now(item("b", TransferStatus.ACTIVE, down = true), item("a", TransferStatus.CANCELLED, down = true))
        rule.onNodeWithContentDescription("Stop sending b.jpg").assertIsDisplayed()
        now(*"bcd".map { item("$it", TransferStatus.ACTIVE, down = true) }.toTypedArray()) // The web page starts three at once.
        for (name in "bcd") rule.onNodeWithContentDescription("Stop sending $name.jpg").assertIsDisplayed()
        now()
        rule.onNode(hasScrollToNodeAction()).performScrollToIndex(40); rule.waitForIdle()
        now(item("e", TransferStatus.ACTIVE, down = true))
        rule.onNodeWithContentDescription("Stop sending e.jpg").assertDoesNotExist()
    }

    /** The file reported after the screen last looked at the clock, as it does almost always while it moves. */
    @Test
    fun aMovingFileSaysHowLongItStillTakes() {
        val film = item("a", TransferStatus.ACTIVE, 30_000_000, 200_000_000, down = true).let { it.copy(steadyBps = 1_000_000, lastUpdateMs = it.lastUpdateMs + 5_000) }
        rule.setContent { EnablitThemeV2(themeMode = ThemeMode.LIGHT) { TransfersScreenV2(TransferSnapshot(listOf(film)), {}, {}) } }
        rule.onNodeWithText("About 3 minutes left", substring = true).assertIsDisplayed()
    }

    @Test
    fun renamingStartsWithTheNameSelectedAndNotItsEnding() {
        var renamed = ""
        rule.setContent { EnablitThemeV2(themeMode = ThemeMode.LIGHT) { RenameDialog(NativeDocument("1", "Trip plan.pdf", false, 1, null, "application/pdf"), { renamed = it }, {}) } }
        rule.waitUntil(5_000) { rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasSetTextAction()).performTextInput("Budget")
        rule.onAllNodesWithText("Rename").filterToOne(hasClickAction()).performClick()
        assertEquals("Budget.pdf", renamed)
    }

    @Test
    fun activityScreenOpensWithHistoryAlreadyThere() {
        val history = (0 until 100).map { item("h$it", TransferStatus.values().filter { s -> s.terminal }[it % 6], bytes = 1000) }
        rule.setContent { EnablitThemeV2(themeMode = ThemeMode.LIGHT) { TransfersScreenV2(TransferSnapshot(history + item("live", TransferStatus.ACTIVE, total = -1)), {}, {}) } }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(2_000)
    }
}
