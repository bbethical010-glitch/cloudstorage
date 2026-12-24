package com.pratham.cloudstorage.ui_v2.shots

import android.net.Uri
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureRoboImage
import com.pratham.cloudstorage.*
import com.pratham.cloudstorage.ui_v2.screens.MainAppContainerV2
import com.pratham.cloudstorage.ui_v2.screens.OpenCloudDialogV2
import com.pratham.cloudstorage.ui_v2.screens.RemoteScreenV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What a scanned code leads to: a computer's opens in the browser, a phone's fills in "Another phone". Opt-in: -PgraphiteShots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h900dp-xxhdpi")
class ScannedCloudTest {
    @get:Rule(order = 0) val still = StillAnimations()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val relay = "https://relay.example"
    private val theirs = "B".repeat(64)
    private val waiting = mutableStateOf<String?>(null)
    private val opened = mutableListOf<String>()

    private fun app(inBrowser: Boolean) {
        val files = NativeFilesState(folder = NativeFolder(CanonicalStoragePath.parse(""), NativeDocument("root", "Drive", true), emptyList()))
        val profiles = ProfileManager(RuntimeEnvironment.getApplication().getSharedPreferences("scanned_auth", 0).asKeyValueStore())
        rule.setContent {
            EnablitThemeV2(themeMode = ThemeMode.LIGHT) {
                MainAppContainerV2(
                    profileManager = profiles,
                    uiState = AndroidUiStateV2(HostLifecycleUiState.RUNNING, StorageAccessUiState.READY, files, RemoteClientSnapshot(), TransferSnapshot()),
                    isNodeRunning = true, isNodeStarting = false, tunnelStatus = TunnelStatus.Connected.name,
                    selectedUri = Uri.parse("content://test/tree/primary%3ADrive"), shareCode = "A".repeat(64), relayBaseUrl = relay,
                    cpu = "", memory = "", speed = "", recentEvents = emptyList(), guestAccessEnabled = false, memoryMode = "Balanced",
                    remoteSnapshot = RemoteClientSnapshot(), filesState = files, transferSnapshot = TransferSnapshot(), hasOwnerAccount = true, hasSeenTutorial = true,
                    onToggleNode = {}, onSelectFolder = {}, onCopyCode = {}, onShareInvite = { _, _ -> }, onScanQr = {}, onUploadFile = {}, onNavigateFiles = {},
                    onRefreshFiles = {}, onCreateFolder = {}, onRenameFile = { _, _ -> }, onDeleteFile = {}, onOpenFile = {}, onCancelTransfer = {},
                    onClearTransferHistory = {}, onConnectRemote = { _, _, _, _ -> }, onDisconnectRemote = {}, onRefreshRemoteFiles = {}, onToggleGuestAccess = {},
                    onSetMemoryMode = {}, onUpdateRelayBaseUrl = {}, onResetPassword = {}, onOpenBatterySettings = {}, onOpenNotificationSettings = {},
                    onSetOwnerPassword = { _, _ -> },
                    pendingJoinNodeId = waiting.value, onJoinHandled = { waiting.value = null }, pendingJoinInBrowser = inBrowser, onOpenInBrowser = { opened += it },
                )
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Files")).fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.advanceTimeBy(4_000) // past the start-up screen
        waiting.value = theirs
        rule.waitForIdle()
    }

    @Test fun aComputersCodeOpensItsCloudInTheBrowserOnceThePersonSaysSo() {
        app(inBrowser = true)
        rule.onNodeWithText("Open this cloud?").assertExists()
        assertEquals(emptyList<String>(), opened)
        rule.onNodeWithText("Open").performClick()
        rule.waitForIdle()
        assertEquals(listOf("$relay/node/$theirs"), opened)
        rule.onNodeWithText("Open this cloud?").assertDoesNotExist()
        assertNull(waiting.value)
    }

    @Test fun aPhonesCodeStillFillsInAnotherPhone() {
        app(inBrowser = false)
        rule.onNodeWithText("Open this cloud?").assertDoesNotExist()
        rule.onNodeWithText(theirs).assertExists()
        rule.onNodeWithText("Open in the browser").assertDoesNotExist()
    }

    @Test fun aPastedLinkOffersTheBrowser() {
        rule.setContent { EnablitThemeV2(themeMode = ThemeMode.LIGHT) {
            RemoteScreenV2(RemoteClientSnapshot(), relayBaseUrl = relay, onConnectRemote = { _, _, _, _ -> }, onDisconnectRemote = {}, onRefreshFiles = {}, onBack = {}, onOpenInBrowser = { opened += it })
        } }
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("$relay/node/$theirs")
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/scanned/pasted.png")
        rule.onNodeWithText("Open in the browser").performClick()
        assertEquals(listOf("$relay/node/$theirs"), opened)
    }

    @Test fun theQuestion() {
        rule.setContent { EnablitThemeV2(themeMode = ThemeMode.DARK) { OpenCloudDialogV2({}, {}) } }
        rule.onNodeWithText("Open").assertExists()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/outputs/roborazzi/scanned/question.png")
    }
}
