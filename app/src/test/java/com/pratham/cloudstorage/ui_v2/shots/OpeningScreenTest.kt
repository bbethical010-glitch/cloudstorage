package com.pratham.cloudstorage.ui_v2.shots

import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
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
import com.pratham.cloudstorage.ui_v2.theme.GraphiteLightColors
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

    /** Turned off, the cloud needs a moment. The button is itself from the first frame, and a tap counts. */
    @Test fun turningItOnAgainBeforeItIsQuiteOff() {
        app.life = HostLifecycleUiState.RUNNING; show(); app.life = HostLifecycleUiState.STOPPING; settle()
        rule.onNode(hasText("Turn on my cloud") and hasClickAction()).assertIsEnabled(); picture("still_stopping")
        tap("Turn on my cloud"); rule.waitForIdle(); rule.onNodeWithText("Waking up…").assertIsDisplayed(); assertEquals(0, app.toggles)
        app.life = HostLifecycleUiState.STOPPED; settle(); assertEquals(1, app.toggles)
    }

    /** Two quick taps turn the cloud on once, also when the first came while it was still stopping. */
    @Test fun aSecondTapDoesNotTurnItOffAgain() {
        for (first in listOf(HostLifecycleUiState.STOPPED, HostLifecycleUiState.STOPPING)) {
            app.life = HostLifecycleUiState.RUNNING; if (first == HostLifecycleUiState.STOPPED) show(); settle(); app.life = first; settle(); app.toggles = 0
            val again = rule.onNode(hasText("Turn on my cloud") and hasClickAction()).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!
            rule.runOnIdle { again(); if (app.toggles == 1) app.life = HostLifecycleUiState.STARTING; again() }; settle()
            if (first == HostLifecycleUiState.STOPPING) { app.life = HostLifecycleUiState.STOPPED; settle(); app.life = HostLifecycleUiState.STARTING; settle() }
            app.life = HostLifecycleUiState.RUNNING; settle(); assertEquals("$first", 1, app.toggles)
        }
    }

    @Test fun theStripBehindTheClockHasTheColourOfTheSky() {
        show(); assertEquals(GraphiteLightColors.tintViolet.toArgb(), app.strip())
        app.storage = StorageAccessUiState.DISCONNECTED; settle(); assertEquals(GraphiteLightColors.tintRed.toArgb(), app.strip())
        app.storage = StorageAccessUiState.READY; app.life = HostLifecycleUiState.RUNNING; settle(); assertEquals(GraphiteLightColors.bg.toArgb(), app.strip())
        app.life = HostLifecycleUiState.STOPPED; settle(); assertEquals(GraphiteLightColors.tintViolet.toArgb(), app.strip())
        tap("Look around first"); settle(); assertEquals(GraphiteLightColors.bg.toArgb(), app.strip())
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
    lateinit var window: android.view.Window
    /** Android 14: the strip behind the clock. */
    @Suppress("DEPRECATION") fun strip() = window.statusBarColor

    @androidx.compose.runtime.Composable
    fun Content(mode: ThemeMode, large: Boolean) {
        val files = NativeFilesState()
        window = (androidx.compose.ui.platform.LocalContext.current as android.app.Activity).window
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
                onToggleNode = { if (life != HostLifecycleUiState.STARTING && life != HostLifecycleUiState.STOPPING) toggles++ }, onSelectFolder = {}, onCopyCode = {}, onShareInvite = { _, _ -> error("nobody is invited here") }, onScanQr = {}, onUploadFile = {}, onNavigateFiles = {},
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

    /** The start-up screen has the usual background, and so has the strip above it. */
    @Test fun theStripWaitsForTheStartUpScreen() {
        rule.mainClock.autoAdvance = false
        val app = OpeningApp(); rule.setContent { app.Content(ThemeMode.LIGHT, false) }
        rule.mainClock.advanceTimeBy(900); captureScreenRoboImage("build/outputs/roborazzi/opening/boot_half.png")
        rule.mainClock.advanceTimeBy(1_100); assertEquals(GraphiteLightColors.bg.toArgb(), app.strip())
        captureScreenRoboImage("build/outputs/roborazzi/opening/boot_whole.png")
        rule.mainClock.advanceTimeBy(1_500); assertEquals(GraphiteLightColors.tintViolet.toArgb(), app.strip())
    }

    /** A cloud that comes back while the start-up screen is up: the way in is seen, not played under it. */
    @Test fun theWayInWaitsForTheStartUpScreen() {
        rule.mainClock.autoAdvance = false
        val app = OpeningApp().apply { life = HostLifecycleUiState.STARTING }; rule.setContent { app.Content(ThemeMode.LIGHT, false) }
        rule.mainClock.advanceTimeBy(500); app.life = HostLifecycleUiState.RUNNING; rule.mainClock.advanceTimeBy(2_500)
        assertEquals(1, rule.onAllNodesWithText("Your cloud is on!").fetchSemanticsNodes().size)
        rule.mainClock.advanceTimeBy(3_000); assertEquals(1, rule.onAllNodesWithText("Sharing").fetchSemanticsNodes().size)
    }

    /** On the V2025 a tap meant for the opening screen opened "Connect to a device" on Home, which was still coming. */
    @Test fun aLateTapOpensNothingThatIsNotSeenYet() {
        rule.mainClock.autoAdvance = false
        val app = OpeningApp(); rule.setContent { app.Content(ThemeMode.LIGHT, false) }; rule.mainClock.advanceTimeBy(4_000)
        app.life = HostLifecycleUiState.STARTING; rule.mainClock.advanceTimeBy(1_000); app.life = HostLifecycleUiState.RUNNING; rule.mainClock.advanceTimeBy(1_300)
        fun opened() = rule.onAllNodesWithText("Scan its code").fetchSemanticsNodes().size
        val card = rule.onAllNodesWithText("Connect to a device")[0]
        card.performClick(); rule.mainClock.advanceTimeBy(3_000); assertEquals(0, opened())
        card.performClick(); rule.mainClock.advanceTimeBy(3_000); assertEquals(1, opened())
    }

    /** On the V2025 the first try to connect flashed up as a fault for 0.2 s and pushed everything down (2026-12-27). */
    @Test fun nothingFlashesUpWhileTheCloudTurnsOn() {
        rule.mainClock.autoAdvance = false
        val app = OpeningApp(); rule.setContent { app.Content(ThemeMode.LIGHT, false) }; rule.mainClock.advanceTimeBy(4_000)
        try {
            app.life = HostLifecycleUiState.STARTING; rule.mainClock.advanceTimeBy(300)
            com.pratham.cloudstorage.ServerService.tunnelStatusFlow.value = TunnelStatus.Error
            app.life = HostLifecycleUiState.RUNNING
            repeat(50) { rule.mainClock.advanceTimeByFrame(); assertEquals("frame $it", 0, rule.onAllNodesWithText("Details for support").fetchSemanticsNodes().size) }
        } finally { com.pratham.cloudstorage.ServerService.tunnelStatusFlow.value = TunnelStatus.Offline }
    }
}
