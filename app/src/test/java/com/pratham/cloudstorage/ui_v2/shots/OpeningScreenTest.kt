package com.pratham.cloudstorage.ui_v2.shots

import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pratham.cloudstorage.NativeFilesState
import com.pratham.cloudstorage.OtherDevicesActions
import com.pratham.cloudstorage.OtherDevicesState
import com.pratham.cloudstorage.ProfileManager
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.TunnelStatus
import com.pratham.cloudstorage.asKeyValueStore
import com.pratham.cloudstorage.ui_v2.screens.MainAppContainerV2
import com.pratham.cloudstorage.AndroidOperationV2
import com.pratham.cloudstorage.AndroidUiStateV2
import com.pratham.cloudstorage.HostLifecycleUiState
import com.pratham.cloudstorage.AndroidOperationErrorV2
import com.pratham.cloudstorage.StorageAccessUiState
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

/** While the cloud is off, the app opens with one thing to do; the tabs come with the cloud, or for whoever looks around first. Opt-in: -PgraphiteShots. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xhdpi")
class OpeningScreenTest {
    @get:Rule(order = 0) val still = StillAnimations()
    @get:Rule(order = 1) val rule = createComposeRule()

    private val app = OpeningApp()
    private fun show(mode: ThemeMode = ThemeMode.LIGHT, large: Boolean = false) { rule.setContent { app.Content(mode, large) }; settle() }
    /** Past the start-up screen, "Your cloud is on!" and every way in and out. */
    private fun settle() { rule.waitForIdle(); rule.mainClock.advanceTimeBy(4_000); rule.waitForIdle() }
    private fun picture(name: String) = captureScreenRoboImage("build/outputs/roborazzi/opening/$name.png")
    private fun tabs() = rule.onAllNodesWithText("Sharing").fetchSemanticsNodes().size
    private fun tap(text: String) = rule.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()

    @Test fun theTabsComeWithTheCloudAndGoWithIt() {
        show(); picture("off"); assertEquals(0, tabs())
        tap("Turn on my cloud"); assertEquals(1, app.toggles)
        app.life = HostLifecycleUiState.STARTING; rule.waitForIdle(); picture("waking"); rule.onNodeWithText("Waking up…").assertIsDisplayed(); assertEquals(0, tabs())
        app.life = HostLifecycleUiState.RUNNING; settle(); assertEquals(1, tabs()); rule.onNodeWithText("Tap to turn it off").assertIsDisplayed(); picture("on")
        app.life = HostLifecycleUiState.STOPPING; settle(); assertEquals(0, tabs()); rule.onNodeWithText("Your cloud is resting").assertIsDisplayed()
        app.life = HostLifecycleUiState.STOPPED; settle(); assertEquals(0, tabs())
    }

    @Test fun lookingAroundLastsUntilTheCloudWasOnAgain() {
        show(); tap("Look around first"); settle(); assertEquals(1, tabs()); picture("inside")
        rule.onNodeWithText("Sharing").performClick(); rule.waitForIdle(); rule.onNodeWithText("Home").performClick(); settle(); assertEquals(1, tabs())
        // Turned on from inside, nothing jumps in front.
        app.life = HostLifecycleUiState.STARTING; settle(); assertEquals(1, tabs()); app.life = HostLifecycleUiState.RUNNING; settle(); assertEquals(1, tabs())
        app.life = HostLifecycleUiState.STOPPED; settle(); assertEquals(0, tabs())
    }

    @Test fun whoeverIsBusyElsewhereStaysThere() {
        app.life = HostLifecycleUiState.RUNNING; show(); rule.onNodeWithText("Sharing").performClick(); rule.waitForIdle()
        app.life = HostLifecycleUiState.STOPPED; settle(); assertEquals(true, tabs() > 0)
        rule.onNodeWithText("Home").performClick(); settle(); rule.onNodeWithText("Home").assertIsSelected()
    }

    /** Another device's files don't need this phone's cloud. */
    @Test fun anotherDeviceOpensWithTheCloudOff() {
        show(); assertEquals(0, tabs())
        app.devices = DeviceSamples.state(DeviceSamples.laptop); settle()
        rule.onNodeWithText("sunset.jpg").assertIsDisplayed(); assertEquals(1, tabs())
    }

    @Test fun turningThePhoneKeepsWhatIsShown() {
        val restore = StateRestorationTester(rule); restore.setContent { app.Content(ThemeMode.LIGHT, false) }; settle()
        restore.emulateSavedInstanceStateRestore(); settle(); assertEquals(0, tabs())
        tap("Look around first"); settle(); restore.emulateSavedInstanceStateRestore(); settle(); assertEquals(1, tabs())
    }

    @Test fun aMissingDriveAndAFailureSayWhatToDoAndCanBeReported() {
        app.storage = StorageAccessUiState.DISCONNECTED; show(); picture("gone")
        rule.onNodeWithText("Can't find your drive").assertIsDisplayed(); rule.onNode(hasText("Look again") and hasClickAction()).assertExists(); rule.onNode(hasText("Report this problem") and hasClickAction()).assertExists()
        app.storage = StorageAccessUiState.READY; app.failed = true; settle(); picture("failed")
        rule.onNodeWithText("Needs your help").assertExists(); rule.onNode(hasText("Open the app anyway") and hasClickAction()).assertExists()
    }

    @Test fun dark() { show(ThemeMode.DARK); picture("off_dark") }
    @Test fun large() { show(large = true); picture("off_2x"); tap("Look around first"); settle(); assertEquals(1, tabs()) }
    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi") fun onItsSide() { show(); picture("off_land"); tap("Look around first"); settle(); assertEquals(1, tabs()) }
}

/** The app with a cloud that a test turns on and off. */
private class OpeningApp {
    var life by mutableStateOf(HostLifecycleUiState.STOPPED)
    var storage by mutableStateOf(StorageAccessUiState.READY)
    var failed by mutableStateOf(false)
    var devices by mutableStateOf(OtherDevicesState())
    var toggles = 0

    @androidx.compose.runtime.Composable
    fun Content(mode: ThemeMode, large: Boolean) {
        val files = NativeFilesState()
        val density = LocalDensity.current
        EnablitThemeV2(themeMode = mode) { CompositionLocalProvider(LocalDensity provides Density(density.density, if (large) 2f else 1f)) {
            MainAppContainerV2(
                profileManager = ProfileManager(RuntimeEnvironment.getApplication().getSharedPreferences("opening_auth", 0).asKeyValueStore()),
                uiState = AndroidUiStateV2(life, storage, files, TransferSnapshot(), operationError = if (failed) AndroidOperationErrorV2(AndroidOperationV2.HOST_START, "Try again.") else null),
                isNodeRunning = life == HostLifecycleUiState.RUNNING, isNodeStarting = life == HostLifecycleUiState.STARTING || life == HostLifecycleUiState.STOPPING,
                tunnelStatus = TunnelStatus.Connected.name,
                selectedUri = Uri.parse("content://test/tree/primary%3ADrive"), shareCode = "C".repeat(64), relayBaseUrl = "https://relay.example",
                cpu = "", memory = "", speed = "", recentEvents = emptyList(), guestAccessEnabled = false, memoryMode = "Balanced",
                filesState = files, transferSnapshot = TransferSnapshot(), hasOwnerAccount = true, hasSeenTutorial = true,
                onToggleNode = { toggles++ }, onSelectFolder = {}, onCopyCode = {}, onShareInvite = { _, _ -> error("nobody is invited here") }, onScanQr = {}, onUploadFile = {}, onNavigateFiles = {},
                onRefreshFiles = {}, onCreateFolder = {}, onRenameFile = { _, _ -> }, onDeleteFile = {}, onOpenFile = {}, onCancelTransfer = {},
                onClearTransferHistory = {}, onToggleGuestAccess = {},
                onSetMemoryMode = {}, onUpdateRelayBaseUrl = {}, onResetPassword = {}, onOpenBatterySettings = {}, onOpenNotificationSettings = {},
                onSetOwnerPassword = { _, _ -> }, devices = devices, deviceActions = OtherDevicesActions.NONE, library = PhoneSamples.library,
            )
        } }
    }
}

/** The way in and out, part-way: the weather flies to its card, the page comes from the top down, the tabs one after the other. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xhdpi")
class OpeningMotionTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theAppArrivesAndLeaves() {
        rule.mainClock.autoAdvance = false
        val app = OpeningApp(); rule.setContent { app.Content(ThemeMode.LIGHT, false) }
        fun later(ms: Long, name: String? = null) { rule.mainClock.advanceTimeBy(ms); if (name != null) captureScreenRoboImage("build/outputs/roborazzi/opening/$name.png") }
        later(4_000); app.life = HostLifecycleUiState.RUNNING; later(500, "move_1_awake")
        assertEquals(0, rule.onAllNodesWithText("Sharing").fetchSemanticsNodes().size)
        later(700, "move_2_flying"); later(300, "move_3_page"); later(350, "move_4_tabs"); later(1_500, "move_5_there")
        assertEquals(1, rule.onAllNodesWithText("Sharing").fetchSemanticsNodes().size)
        app.life = HostLifecycleUiState.STOPPED; later(300, "move_6_leaving"); later(300, "move_7_leaving"); later(1_500, "move_8_off")
        assertEquals(0, rule.onAllNodesWithText("Sharing").fetchSemanticsNodes().size)
    }
}
