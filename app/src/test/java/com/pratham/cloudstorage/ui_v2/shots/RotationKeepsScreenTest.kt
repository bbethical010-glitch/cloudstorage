package com.pratham.cloudstorage.ui_v2.shots

import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.pratham.cloudstorage.*
import com.pratham.cloudstorage.ui_v2.screens.MainAppContainerV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Turning the phone rebuilds the screen: it used to land back on Home (found on a vivo, 2026-12-22). Opt-in: -PgraphiteShots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h900dp-xxhdpi")
class RotationKeepsScreenTest {
    @get:Rule(order = 0) val still = StillAnimations()
    @get:Rule(order = 1) val rule = createComposeRule()

    @Test
    fun theOpenTabSurvivesTurningThePhone() {
        val app = RuntimeEnvironment.getApplication()
        val root = CanonicalStoragePath.parse("")
        val files = NativeFilesState(folder = NativeFolder(root, NativeDocument("root", "Drive", true), listOf(
            NativeFileEntry(root.child("Holiday"), NativeDocument("h", "Holiday", true)))))
        val profiles = ProfileManager(app.getSharedPreferences("rotation_auth", 0).asKeyValueStore())
        val restore = StateRestorationTester(rule)
        restore.setContent {
            EnablitThemeV2(themeMode = ThemeMode.LIGHT) {
                MainAppContainerV2(
                    profileManager = profiles,
                    uiState = AndroidUiStateV2(HostLifecycleUiState.RUNNING, StorageAccessUiState.READY, files, RemoteClientSnapshot(), TransferSnapshot()),
                    isNodeRunning = true, isNodeStarting = false, tunnelStatus = TunnelStatus.Connected.name,
                    selectedUri = Uri.parse("content://test/tree/primary%3ADrive"), shareCode = "A".repeat(64), relayBaseUrl = "https://relay.example",
                    cpu = "", memory = "", speed = "", recentEvents = emptyList(), guestAccessEnabled = false, memoryMode = "Balanced",
                    remoteSnapshot = RemoteClientSnapshot(), filesState = files, transferSnapshot = TransferSnapshot(), hasOwnerAccount = true, hasSeenTutorial = true,
                    onToggleNode = {}, onSelectFolder = {}, onCopyCode = {}, onShareInvite = { _, _ -> }, onScanQr = {}, onUploadFile = {}, onNavigateFiles = {},
                    onRefreshFiles = {}, onCreateFolder = {}, onRenameFile = { _, _ -> }, onDeleteFile = {}, onOpenFile = {}, onCancelTransfer = {},
                    onClearTransferHistory = {}, onConnectRemote = { _, _, _, _ -> }, onDisconnectRemote = {}, onRefreshRemoteFiles = {}, onToggleGuestAccess = {},
                    onSetMemoryMode = {}, onUpdateRelayBaseUrl = {}, onResetPassword = {}, onOpenBatterySettings = {}, onOpenNotificationSettings = {},
                    onSetOwnerPassword = { _, _ -> },
                )
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Files")).fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.advanceTimeBy(4_000) // past the start-up screen
        rule.onNodeWithText("Files").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Holiday").assertIsDisplayed()

        restore.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onNodeWithText("Holiday").assertIsDisplayed()
        rule.onNodeWithContentDescription("Refresh").assertIsDisplayed()
    }

    @Test
    fun aFileBeingLookedAtSurvivesTooAndBackClosesItWithoutLeavingTheFolder() {
        val app = RuntimeEnvironment.getApplication()
        val folder = CanonicalStoragePath.parse("Trip")
        fun file(name: String, mime: String) = NativeFileEntry(folder.child(name), NativeDocument("id/$name", name, false, 5, 1_000, mime))
        val files = NativeFilesState(path = folder, folder = NativeFolder(folder, NativeDocument("t", "Trip", true),
            listOf(file("a.txt", "text/plain"), file("b.zip", "application/zip"), file("c.txt", "text/plain"))))
        val profiles = ProfileManager(app.getSharedPreferences("rotation_auth", 0).asKeyValueStore())
        val went = mutableListOf<String>()
        lateinit var back: androidx.activity.OnBackPressedDispatcher
        val restore = StateRestorationTester(rule)
        restore.setContent {
            back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            EnablitThemeV2(themeMode = ThemeMode.LIGHT) {
                MainAppContainerV2(
                    profileManager = profiles,
                    uiState = AndroidUiStateV2(HostLifecycleUiState.RUNNING, StorageAccessUiState.READY, files, RemoteClientSnapshot(), TransferSnapshot()),
                    isNodeRunning = true, isNodeStarting = false, tunnelStatus = TunnelStatus.Connected.name,
                    selectedUri = Uri.parse("content://test/tree/primary%3ADrive"), shareCode = "A".repeat(64), relayBaseUrl = "https://relay.example",
                    cpu = "", memory = "", speed = "", recentEvents = emptyList(), guestAccessEnabled = false, memoryMode = "Balanced",
                    remoteSnapshot = RemoteClientSnapshot(), filesState = files, transferSnapshot = TransferSnapshot(), hasOwnerAccount = true, hasSeenTutorial = true,
                    onToggleNode = {}, onSelectFolder = {}, onCopyCode = {}, onShareInvite = { _, _ -> }, onScanQr = {}, onUploadFile = {}, onNavigateFiles = { went += it.relative },
                    onRefreshFiles = {}, onCreateFolder = {}, onRenameFile = { _, _ -> }, onDeleteFile = {}, onOpenFile = {}, onCancelTransfer = {},
                    onClearTransferHistory = {}, onConnectRemote = { _, _, _, _ -> }, onDisconnectRemote = {}, onRefreshRemoteFiles = {}, onToggleGuestAccess = {},
                    onSetMemoryMode = {}, onUpdateRelayBaseUrl = {}, onResetPassword = {}, onOpenBatterySettings = {}, onOpenNotificationSettings = {},
                    onSetOwnerPassword = { _, _ -> },
                )
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Files")).fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.advanceTimeBy(4_000)
        rule.onNodeWithText("Files").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("a.txt").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("1 of 2").assertIsDisplayed() // The zip has no preview, so it isn't one of them.
        rule.onNodeWithContentDescription("Next file").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("2 of 2").assertIsDisplayed()

        restore.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onNodeWithText("2 of 2").assertIsDisplayed()

        rule.runOnUiThread { back.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithText("2 of 2").assertDoesNotExist()
        assertEquals("the folder stays open", emptyList<String>(), went)
        rule.onNodeWithText("b.zip").assertIsDisplayed()
        rule.runOnUiThread { back.onBackPressed() }
        assertEquals(listOf(""), went)
    }
}
