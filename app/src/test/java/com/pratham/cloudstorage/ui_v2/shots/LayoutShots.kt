package com.pratham.cloudstorage.ui_v2.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pratham.cloudstorage.PhoneFilesActions
import com.pratham.cloudstorage.SearchResults
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.ui_v2.components.graphite.GNavBar
import com.pratham.cloudstorage.ui_v2.components.graphite.GNavItem
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.screens.AppTabV2
import com.pratham.cloudstorage.ui_v2.screens.FilesTab
import com.pratham.cloudstorage.ui_v2.screens.KeepRunningPage
import com.pratham.cloudstorage.ui_v2.screens.SettingsScreenV2
import com.pratham.cloudstorage.ui_v2.screens.SharedAccessControlScreenV2
import com.pratham.cloudstorage.ui_v2.screens.TransfersScreenV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every screen at the size of a phone, to hold against the mockup of the layout. Opt-in: -PgraphiteShots. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xhdpi")
class LayoutShots {
    @get:Rule(order = 0) val still = StillAnimations()
    @get:Rule(order = 1) val rule = createComposeRule()

    private fun show(tab: AppTabV2, mode: ThemeMode = ThemeMode.LIGHT, content: @Composable () -> Unit) = rule.setContent {
        EnablitThemeV2(themeMode = mode) {
            Column(Modifier.fillMaxSize().background(GraphiteTheme.colors.bg)) {
                Box(Modifier.weight(1f)) { content() }
                GNavBar(AppTabV2.entries.filter { it.inNavBar }.map { GNavItem(it, it.label, it.icon) }, tab, {})
            }
        }
    }
    private fun picture(name: String) { rule.waitForIdle(); captureScreenRoboImage("build/outputs/roborazzi/layout/$name.png") }
    private fun shot(name: String, tab: AppTabV2, mode: ThemeMode = ThemeMode.LIGHT, content: @Composable () -> Unit) { show(tab, mode, content); picture(name) }

    @Test fun homeOn() = shot("home_on", AppTabV2.Host) { PhoneSamples.Home(true, WeatherState.On) }
    @Test fun homeOnDark() = shot("home_on_dark", AppTabV2.Host, ThemeMode.DARK) { PhoneSamples.Home(true, WeatherState.On) }
    @Test fun homeOff() = shot("home_off", AppTabV2.Host) { PhoneSamples.Home(false, WeatherState.Off) }
    @Test fun homeFirstDay() = shot("home_first_day", AppTabV2.Host) { PhoneSamples.Home(false, WeatherState.Off, PhoneSamples.library.copy(recent = emptyList()), PhoneSamples.tour()) }
    @Test fun homeGone() = shot("home_gone", AppTabV2.Host) { PhoneSamples.Home(true, WeatherState.NoFolder) }
    @Test fun homeLow() = shot("home_low", AppTabV2.Host) { PhoneSamples.Home(true, WeatherState.On, PhoneSamples.low) }
    @Test fun homeSheets() {
        show(AppTabV2.Host) { PhoneSamples.Home(true, WeatherState.On) }
        rule.onNodeWithText("Send your link").performClick(); picture("link_sheet")
    }
    @Test fun driveSheet() {
        show(AppTabV2.Host) { PhoneSamples.Home(true, WeatherState.On) }
        rule.onNodeWithText("SanDisk pen drive").performClick(); picture("drive_sheet")
    }

    @Test fun files() = shot("files_all", AppTabV2.Files) { PhoneSamples.Files(FilesTab.All) }
    @Test fun filesDark() = shot("files_all_dark", AppTabV2.Files, ThemeMode.DARK) { PhoneSamples.Files(FilesTab.All) }
    @Test fun filesFolder() = shot("files_folder", AppTabV2.Files) { PhoneSamples.Files(FilesTab.All, "Holiday/Day 1") }
    @Test fun filesRecent() = shot("files_recent", AppTabV2.Files) { PhoneSamples.Files(FilesTab.Recent) }
    @Test fun filesFavorites() = shot("files_favorites", AppTabV2.Files) { PhoneSamples.Files(FilesTab.Favorites) }
    @Test fun filesBin() = shot("files_bin", AppTabV2.Files) { PhoneSamples.Files(FilesTab.Bin) }
    @Test fun filesOtherDevice() = shot("files_other", AppTabV2.Files) { DeviceSamples.Files(DeviceSamples.state(DeviceSamples.laptop)) }
    @Test fun fileMenu() {
        var shared = ""
        show(AppTabV2.Files) { CompositionLocalProvider(com.pratham.cloudstorage.ui_v2.files.LocalShareFile provides { shared = it.document.name }) { PhoneSamples.Files(FilesTab.All) } }
        rule.onNodeWithContentDescription("More for Resume.pdf").performClick(); picture("file_menu")
        rule.onNodeWithText("Share a link").performClick(); org.junit.Assert.assertEquals("Resume.pdf", shared)
        // A folder has no such line: the phone shares single files.
        rule.onNodeWithContentDescription("More for Work").performClick(); rule.waitForIdle(); rule.onNodeWithText("Share a link").assertDoesNotExist()
    }
    @Test fun add() {
        show(AppTabV2.Files) { PhoneSamples.Files(FilesTab.All) }
        rule.onNodeWithText("Add").performClick(); picture("add_sheet")
    }
    @Test fun search() {
        val found = PhoneSamples.library.copy(results = SearchResults("trip", listOf(PhoneSamples.entry("Trip", 0, dir = true)) + PhoneSamples.recent))
        show(AppTabV2.Files) { PhoneSamples.Files(FilesTab.All, library = found, actions = PhoneFilesActions.NONE) }
        rule.onNodeWithContentDescription("Search the whole drive").performClick(); rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput("trip"); picture("search")
    }

    /** With the phone's text twice as large, nothing may be cut off. */
    private fun large(name: String, tab: AppTabV2, content: @Composable () -> Unit) = shot(name, tab) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) { content() }
    }
    @Test fun homeLarge() = large("home_2x", AppTabV2.Host) { PhoneSamples.Home(true, WeatherState.On) }
    @Test fun firstDayLarge() = large("home_first_day_2x", AppTabV2.Host) { PhoneSamples.Home(false, WeatherState.Off, PhoneSamples.library.copy(recent = emptyList()), PhoneSamples.tour()) }
    @Test fun filesLarge() = large("files_2x", AppTabV2.Files) { PhoneSamples.Files(FilesTab.Favorites) }
    @Test fun binLarge() = large("files_bin_2x", AppTabV2.Files) { PhoneSamples.Files(FilesTab.Bin) }
    @Test fun sharingLarge() = large("sharing_2x", AppTabV2.Shared) { SharedAccessControlScreenV2(PhoneSamples.CODE, {}, PhoneSamples.LINK, { _, _ -> error("nobody is invited here") }, {}, people = PhoneSamples.people) }
    @Test fun activityLarge() = large("activity_2x", AppTabV2.Transfers) { TransfersScreenV2(moving, {}, {}, events = PhoneSamples.events, owner = "Sam") }

    private val now = System.currentTimeMillis()
    private val moving = TransferSnapshot(listOf(
        TransferItem("a", "Holiday.mov", 744_000_000, 1_200_000_000, false, now, status = TransferStatus.ACTIVE, speedBps = 2_600_000),
        TransferItem("b", "Old video.mp4", 10_000_000, 90_000_000, false, now, status = TransferStatus.INTERRUPTED)))
    @Test fun activity() = shot("activity", AppTabV2.Transfers) { TransfersScreenV2(moving, {}, {}, events = PhoneSamples.events, owner = "Sam") }
    @Test fun activityDark() = shot("activity_dark", AppTabV2.Transfers, ThemeMode.DARK) { TransfersScreenV2(moving, {}, {}, events = PhoneSamples.events, owner = "Sam") }
    @Test fun sharing() = shot("sharing", AppTabV2.Shared) {
        SharedAccessControlScreenV2(PhoneSamples.CODE, {}, PhoneSamples.LINK, { _, _ -> error("nobody is invited here") }, {}, people = PhoneSamples.people)
    }
    private val ways: @Composable (List<com.pratham.cloudstorage.ui_v2.screens.SharedWith>, com.pratham.cloudstorage.FileLinksState) -> Unit = { people, links ->
        SharedAccessControlScreenV2(PhoneSamples.CODE, {}, PhoneSamples.LINK, { _, _ -> error("nobody is invited here") }, {}, people = people, links = links)
    }
    @Test fun sharingInUse() = shot("sharing_links", AppTabV2.Shared) { ways(PhoneSamples.people, PhoneSamples.links) }
    @Test fun sharingInUseDark() = shot("sharing_links_dark", AppTabV2.Shared, ThemeMode.DARK) { ways(PhoneSamples.people, PhoneSamples.links) }
    @Test fun sharingFirstDay() = shot("sharing_first_day", AppTabV2.Shared) { ways(emptyList(), com.pratham.cloudstorage.FileLinksState(emptyList())) }
    @Test fun sharingLinksLarge() = large("sharing_links_2x", AppTabV2.Shared) { ways(PhoneSamples.people, PhoneSamples.links) }
    @Test fun aLink() {
        show(AppTabV2.Shared) { ways(PhoneSamples.people, PhoneSamples.links) }
        rule.onNodeWithText("beach.jpg").performClick(); picture("link_open")
    }
    @Test fun pickAFile() = shot("share_pick", AppTabV2.Shared) { com.pratham.cloudstorage.ui_v2.screens.PickFileSheet(PhoneSamples.library, PhoneFilesActions.NONE, {}, {}) }
    @Test fun howLong() = shot("share_file", AppTabV2.Shared) { com.pratham.cloudstorage.ui_v2.screens.ShareFileSheet(PhoneSamples.recent[1], true, false, {}, { _, _ -> error("nothing is shared here") }, {}) }
    @Test fun howLongWithTheCloudOff() = shot("share_file_off", AppTabV2.Shared) { com.pratham.cloudstorage.ui_v2.screens.ShareFileSheet(PhoneSamples.recent[1], false, false, {}, { _, _ -> error("nothing is shared here") }, {}) }

    private val wifi: @Composable (com.pratham.cloudstorage.OtherDevicesState) -> Unit = { com.pratham.cloudstorage.ui_v2.devices.SameWifiPage(it, com.pratham.cloudstorage.OtherDevicesActions.NONE, PhoneSamples.CODE, true, {}, {}) }
    @Test fun sameWifi() = shot("wifi", AppTabV2.Shared) { wifi(DeviceSamples.around) }
    @Test fun sameWifiDark() = shot("wifi_dark", AppTabV2.Shared, ThemeMode.DARK) { wifi(DeviceSamples.around) }
    @Test fun sameWifiOff() = shot("wifi_off", AppTabV2.Shared) { wifi(DeviceSamples.state()) }
    @Test fun sameWifiLarge() = large("wifi_2x", AppTabV2.Shared) { wifi(DeviceSamples.around) }
    @Test fun signInFromWifi() = shot("wifi_sign_in", AppTabV2.Files) { com.pratham.cloudstorage.ui_v2.devices.DeviceSignInScreen(DeviceSamples.fromWifi, { _, _, _ -> }, {}, {}) }
    @Test fun someUnsure() = shot("devices_unsure", AppTabV2.Host) { com.pratham.cloudstorage.ui_v2.devices.OtherDevicesScreen(DeviceSamples.phone, DeviceSamples.around, com.pratham.cloudstorage.OtherDevicesActions.NONE, "7KQ29F4M", { null }, { _, _ -> }, {}, {}, {}) }

    private val password: @Composable (Boolean) -> Unit = { com.pratham.cloudstorage.ui_v2.screens.PasswordPage("Maya", com.pratham.cloudstorage.ui_v2.screens.PasswordActions(it), {}, {}) }
    @Test fun passwordPage() = shot("password", AppTabV2.Settings) { password(false) }
    @Test fun passwordDark() = shot("password_dark", AppTabV2.Settings, ThemeMode.DARK) { password(false) }
    @Test fun passwordForgotten() = shot("password_unlocked", AppTabV2.Settings) { password(true) }
    @Test fun passwordLarge() = large("password_2x", AppTabV2.Settings) { password(false) }
    @Test fun more() = shot("more", AppTabV2.Settings) { SettingsScreenV2({}, {}, devices = DeviceSamples.state().devices, owner = "Sam") }
    @Test fun moreDark() = shot("more_dark", AppTabV2.Settings, ThemeMode.DARK) { SettingsScreenV2({}, {}, devices = DeviceSamples.state().devices, owner = "Sam") }
    @Test fun keep() = shot("keep", AppTabV2.Settings) { KeepRunningPage("Balanced", {}, {}, {}, {}) }
}
