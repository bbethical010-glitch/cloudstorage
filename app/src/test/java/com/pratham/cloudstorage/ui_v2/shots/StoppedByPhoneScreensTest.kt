package com.pratham.cloudstorage.ui_v2.shots

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pratham.cloudstorage.*
import com.pratham.cloudstorage.ui_v2.screens.MainAppContainerV2
import com.pratham.cloudstorage.ui_v2.screens.SetupFlowV2
import com.pratham.cloudstorage.ui_v2.screens.SetupStep
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowBuild

/**
 * From the card on Home to the setting and back, on a vivo. The pictures are to hold against
 * docs/design/redesign/v2/phone-turned-off.html. Opt-in: -PgraphiteShots.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xhdpi")
class StoppedByPhoneScreensTest {
    @get:Rule(order = 0) val still = StillAnimations()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val app = RuntimeEnvironment.getApplication()
    private val prefs = app.getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE)

    @Before fun aVivo() {
        ShadowBuild.setManufacturer("vivo")
        prefs.edit().clear().putBoolean("auto_launch_acknowledged", true).commit()
        shadowOf(app.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).setIgnoringBatteryOptimizations(app.packageName, true)
    }

    private fun online() {
        val connectivity = app.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val internet = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance().also { shadowOf(it).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) }
        shadowOf(connectivity).setNetworkCapabilities(connectivity.activeNetwork, internet)
    }

    private fun stopped(again: Boolean = false) = prefs.edit().putLong("phone_stop_looked_until", 1).putLong("phone_stop_at", System.currentTimeMillis())
        .putBoolean("phone_stop_again", again).apply { if (again) putLong("background_use_set_at", 1) }.commit()

    private fun show(mode: ThemeMode = ThemeMode.LIGHT, fontScale: Float = 1f, content: @Composable () -> Unit) = rule.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            EnablitThemeV2(themeMode = mode) { Box(Modifier.fillMaxSize().background(GraphiteTheme.colors.bg)) { content() } }
        }
    }

    private fun theApp(mode: ThemeMode = ThemeMode.LIGHT, fontScale: Float = 1f, running: Boolean = true, internet: Boolean = true) {
        if (internet) online()
        val root = CanonicalStoragePath.parse("")
        val files = NativeFilesState(folder = NativeFolder(root, NativeDocument("root", "Drive", true), emptyList()))
        val profiles = ProfileManager(app.getSharedPreferences("stopped_auth", 0).asKeyValueStore())
        show(mode, fontScale) {
            MainAppContainerV2(
                profileManager = profiles,
                uiState = AndroidUiStateV2(if (running) HostLifecycleUiState.RUNNING else HostLifecycleUiState.STOPPED, StorageAccessUiState.READY, files, TransferSnapshot()),
                isNodeRunning = running, isNodeStarting = false, tunnelStatus = TunnelStatus.Connected.name,
                selectedUri = Uri.parse("content://test/tree/primary%3ADrive"), shareCode = "A".repeat(64), relayBaseUrl = "https://relay.example",
                cpu = "", memory = "", speed = "", recentEvents = emptyList(), guestAccessEnabled = false, memoryMode = "Balanced",
                filesState = files, transferSnapshot = TransferSnapshot(), hasOwnerAccount = true, hasSeenTutorial = true,
                onToggleNode = {}, onSelectFolder = {}, onCopyCode = {}, onShareInvite = { _, _ -> error("nobody is invited here") }, onScanQr = {}, onUploadFile = {}, onNavigateFiles = {},
                onRefreshFiles = {}, onCreateFolder = {}, onRenameFile = { _, _ -> }, onDeleteFile = {}, onOpenFile = {}, onCancelTransfer = {},
                onClearTransferHistory = {}, onToggleGuestAccess = {},
                onSetMemoryMode = {}, onUpdateRelayBaseUrl = {}, onResetPassword = {}, onOpenBatterySettings = {}, onOpenNotificationSettings = {},
                onSetOwnerPassword = { _, _ -> },
            )
        }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText(if (running) "Files" else "Turn on my cloud")).fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.advanceTimeBy(4_000) // past the start-up screen
        rule.waitForIdle()
    }

    private fun appears(text: String) = rule.waitUntil(10_000) { rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    private fun isGone(text: String) = assertEquals(0, rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().size)
    private fun press(text: String) { rule.onNodeWithText(text).performScrollTo().performClick(); rule.waitForIdle() }
    private fun picture(name: String) { rule.waitForIdle(); captureScreenRoboImage("build/outputs/roborazzi/stopped/$name.png") }

    @Test fun homeSaysItAndTheSettingEndsIt() {
        stopped(); theApp()
        appears("Your phone turned your cloud off"); appears("Your cloud is on again.")
        rule.onNodeWithText("Report this problem").assertExists()
        picture("1_home")

        press("Stop this from happening")
        rule.onNodeWithText("Keep your cloud on").assertIsDisplayed()
        picture("2_how")
        press("Open Battery")
        assertEquals(Intent.ACTION_POWER_USAGE_SUMMARY, shadowOf(app).nextStartedActivity.action)
        press("I've done this")

        rule.onNodeWithText("Send your link").assertExists() // Home again
        isGone("Your phone turned your cloud off")
        assertFalse(BackgroundUse.toDo(app))
    }

    @Test fun backLeavesTheCardAndNotNowTakesItAway() {
        stopped(); theApp()
        appears("Your phone turned your cloud off")
        press("Stop this from happening")
        rule.onNodeWithContentDescription("Back").performClick(); rule.waitForIdle()
        appears("Your phone turned your cloud off")
        rule.onAllNodesWithText("Not now")[0].performClick(); rule.waitForIdle() // The offer of the tour further down has one too.
        isGone("Your phone turned your cloud off")
        rule.onNodeWithText("Files").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Home").performClick(); rule.waitForIdle()
        isGone("Your phone turned your cloud off")
        assertTrue("Not now is no promise", BackgroundUse.toDo(app))
    }

    @Test fun aCloudThatIsNotBackIsNotSaidToBeOn() {
        stopped(); theApp(running = false)
        appears("Nobody could reach your files until you opened Enablit.")
        isGone("Your cloud is on again")
        // With the cloud off the app opens on its opening screen: the card is there, and so is the way to turn it on.
        rule.onNodeWithText("Files").assertDoesNotExist()
        rule.onNodeWithText("Report this problem").assertExists(); rule.onNodeWithText("Turn on my cloud").assertExists()
        picture("6_opening")
        press("Stop this from happening")
        rule.onNodeWithText("Keep your cloud on").assertIsDisplayed()
        press("I've done this")
        isGone("Your phone turned your cloud off")
        assertFalse(BackgroundUse.toDo(app))
    }

    @Test fun notNowOnTheOpeningScreenCountsOnHomeToo() {
        stopped(); theApp(running = false)
        appears("Your phone turned your cloud off")
        press("Not now"); isGone("Your phone turned your cloud off")
        press("Look around first"); rule.mainClock.advanceTimeBy(4_000); rule.waitForIdle()
        rule.onNodeWithText("Files").assertExists(); isGone("Your phone turned your cloud off")
    }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi") fun aSmallPhoneShowsItAll() {
        stopped(); theApp(ThemeMode.DARK, fontScale = 1.3f, running = false)
        appears("Your phone turned your cloud off"); picture("6_opening_small")
        rule.onNodeWithText("Look around first").performScrollTo().assertIsDisplayed()
    }

    @Test fun norWithoutInternet() {
        stopped(); theApp(internet = false)
        appears("Waiting for internet"); appears("Nobody could reach your files until you opened Enablit.")
        isGone("Your cloud is on again")
    }

    @Test fun theSecondTimeItAsksToCheckTheSetting() {
        stopped(again = true); theApp()
        appears("Your phone turned your cloud off again"); appears("although you said background use is set")
        picture("5_again")
        press("Check the setting")
        rule.onNodeWithText("Keep your cloud on").assertIsDisplayed()
    }

    @Test fun keepItRunningLeadsToItAndBackAgain() {
        theApp()
        rule.onNodeWithText("More").performClick(); rule.waitForIdle()
        rule.onNodeWithText("One setting to fix").assertExists()
        press("Keep it running")
        rule.onNodeWithText("Not set. Your phone may turn your cloud off.").assertExists()
        picture("3_keep")
        rule.onNodeWithContentDescription("Set background use").performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Back").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Not set. Your phone may turn your cloud off.").assertExists()
        rule.onNodeWithContentDescription("Set background use").performClick(); rule.waitForIdle()
        press("I've done this")
        rule.onNodeWithText("You said it's set").assertExists()
        picture("3b_keep_set")
        rule.onNodeWithContentDescription("Back").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Battery, notifications, speed").assertExists() // More itself
    }

    @Test fun settingUpAPhoneAsksForItToo() {
        show {
            SetupFlowV2(folderUri = Uri.parse("content://x/tree/primary%3ADocs"), hasPasswordSet = true, onSelectFolder = {}, onSetPassword = { _, _ -> },
                onComplete = {}, consoleUrl = null, initialStep = SetupStep.Awake)
        }
        rule.onNodeWithText("Background use · not set yet").assertExists()
        picture("4_setup")
        rule.onAllNodes(hasText("Show me")).let { it[it.fetchSemanticsNodes().size - 1] }.performScrollTo().performClick(); rule.waitForIdle()
        press("I've done this")
        rule.onNodeWithText("Help your phone keep Enablit awake").assertExists()
        rule.onNodeWithText("Background use · you said it's set").assertExists()
    }

    @Test fun otherPhonesAreNotAsked() {
        ShadowBuild.setManufacturer("Google"); ShadowBuild.setBrand("google")
        theApp()
        rule.onNodeWithText("More").performClick(); rule.waitForIdle()
        press("Keep it running")
        isGone("Background use")
    }

    @Test fun dark() { stopped(); theApp(ThemeMode.DARK); appears("Your phone turned"); picture("1_home_dark"); press("Stop this from happening"); picture("2_how_dark") }
    @Test fun largeText() { stopped(); theApp(fontScale = 2f); appears("Your phone turned"); picture("1_home_2x"); press("Stop this from happening"); picture("2_how_2x") }
}
