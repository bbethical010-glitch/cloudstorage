package com.pratham.cloudstorage.ui_v2.shots

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.HostReachability
import com.pratham.cloudstorage.NativeDocument
import com.pratham.cloudstorage.NativeFileEntry
import com.pratham.cloudstorage.NativeFilesState
import com.pratham.cloudstorage.NativeFolder
import com.pratham.cloudstorage.OtherDevicesActions
import com.pratham.cloudstorage.ui_v2.devices.DeviceSignInScreen
import com.pratham.cloudstorage.ui_v2.devices.OtherDevicesScreen
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.screens.FilesScreenV2
import com.pratham.cloudstorage.ui_v2.screens.HomeScreenV2
import com.pratham.cloudstorage.ui_v2.screens.SettingsScreenV2
import com.pratham.cloudstorage.ui_v2.screens.AdvancedPage
import com.pratham.cloudstorage.ui_v2.screens.FilesTab
import com.pratham.cloudstorage.ui_v2.screens.HelpPage
import com.pratham.cloudstorage.ui_v2.screens.KeepRunningPage
import com.pratham.cloudstorage.ui_v2.screens.PasswordPage
import com.pratham.cloudstorage.ui_v2.screens.PrivacyPage
import com.pratham.cloudstorage.ui_v2.screens.SetupFlowV2
import com.pratham.cloudstorage.ui_v2.screens.SetupStep
import com.pratham.cloudstorage.ui_v2.screens.SharedAccessControlScreenV2
import com.pratham.cloudstorage.ui_v2.screens.TransfersScreenV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * G6 accessibility audit (opt-in with the review shots: -PgraphiteShots, because Compose text needs the app's font
 * resources). Renders the main screens in both themes at 1x and 2x text and checks every tappable element:
 * it has a spoken label, and it is at least 48 x 48 dp. Text that is clipped or cut short at 2x is written to
 * build/outputs/roborazzi/g6/a11y-audit.txt for review (long file names are cut on purpose).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h2400dp-xxhdpi")
class GraphiteA11yAudit {
    @get:Rule val compose = createComposeRule()

    /** The phone with the most to set up. */
    @org.junit.Before fun aVivo() = org.robolectric.shadows.ShadowBuild.setManufacturer("vivo")

    private val now = System.currentTimeMillis()
    private val root = CanonicalStoragePath.parse("")
    private fun doc(id: String, name: String, dir: Boolean = false, size: Long = 0, mime: String = "application/octet-stream") =
        NativeFileEntry(root.child(name), NativeDocument(id, name, dir, size, now, mime, canRename = true, canDelete = true))

    private val screens: List<Pair<String, @Composable () -> Unit>> = listOf(
        "home" to {
            HomeScreenV2(
                isNodeRunning = true, isNodeStarting = false, tunnelStatus = "Connected", shareCode = "7KQ29F4M",
                consoleUrl = "https://enablit.onrender.com/#/c/7KQ29F4M", folderUri = Uri.parse("content://x/tree/primary%3ADocs%2FEnablit"),
                onToggleNode = {}, onSelectFolder = {}, onCopyCode = {}, onShareInvite = { _, _ -> error("nobody is invited here") },
                onOpenFiles = {}, library = PhoneSamples.library, weather = WeatherState.On,
            )
        },
        "setup_account" to {
            SetupFlowV2(folderUri = Uri.parse("content://x/tree/primary%3ADocs"), hasPasswordSet = false, onSelectFolder = {}, onSetPassword = { _, _ -> },
                onComplete = {}, isNodeRunning = false, isNodeStarting = false, reachability = HostReachability.STARTING,
                consoleUrl = null, initialStep = SetupStep.Account)
        },
        "setup_awake" to {
            SetupFlowV2(folderUri = Uri.parse("content://x/tree/primary%3ADocs"), hasPasswordSet = true, onSelectFolder = {}, onSetPassword = { _, _ -> },
                onComplete = {}, isNodeRunning = false, isNodeStarting = false, reachability = HostReachability.STARTING,
                consoleUrl = null, initialStep = SetupStep.Awake)
        },
        "files" to {
            FilesScreenV2(
                state = NativeFilesState(path = root, folder = NativeFolder(root, NativeDocument("root", "Storage", true), listOf(
                    doc("1", "Photos", dir = true), doc("3", "Resume.pdf", size = 188_000, mime = "application/pdf"),
                    doc("4", "beach.jpg", size = 2_400_000, mime = "image/jpeg")))),
                folderUri = Uri.parse("content://x/tree/primary%3ADocs"),
                onNavigate = {}, onRefresh = {}, onCreateFolder = {}, onRename = { _, _ -> }, onDelete = {}, onOpen = {},
                onSelectStorageFolder = {}, onUploadFile = {}, onBack = {})
        },
        "activity" to {
            TransfersScreenV2(TransferSnapshot(listOf(
                TransferItem("a", "holiday.mov", 62_000_000, 140_000_000, false, now, status = TransferStatus.ACTIVE, speedBps = 1_800_000),
                TransferItem("c", "big.zip", 10_000_000, 90_000_000, true, now, status = TransferStatus.INTERRUPTED))),
                onCancelTransfer = {}, onClearHistory = {}, events = PhoneSamples.events, owner = "Sam")
        },
        "sharing" to {
            SharedAccessControlScreenV2(shareCode = "7KQ29F4M", onCopyCode = {}, consoleUrl = "https://enablit.onrender.com/#/c/7KQ29F4M",
                onShareInvite = { _, _ -> error("nobody is invited here") }, onManageUsers = {}, people = PhoneSamples.people)
        },
        "more" to {
            SettingsScreenV2(onOpen = {}, onOpenDevices = {}, devices = DeviceSamples.state().devices, owner = "Sam")
        },
        "home_resting" to { PhoneSamples.Home(on = false, WeatherState.Off) },
        "home_drive_gone" to { PhoneSamples.Home(on = true, WeatherState.NoFolder) },
        "home_first_day" to { PhoneSamples.Home(on = false, WeatherState.Off, PhoneSamples.library.copy(recent = emptyList()), PhoneSamples.tour()) },
        "files_recent" to { PhoneSamples.Files(FilesTab.Recent) },
        "files_favorites" to { PhoneSamples.Files(FilesTab.Favorites) },
        "files_bin" to { PhoneSamples.Files(FilesTab.Bin) },
        "files_folder" to { PhoneSamples.Files(FilesTab.All, "Holiday/Day 1") },
        "keep_running" to { KeepRunningPage("Balanced", {}, {}, {}, {}) },
        "background_use" to { com.pratham.cloudstorage.ui_v2.screens.BackgroundUsePage({}, {}) },
        "stopped_by_phone" to { com.pratham.cloudstorage.ui_v2.screens.StoppedByPhoneCardV2(com.pratham.cloudstorage.StoppedByPhone.Stop(now, again = false), true, {}, {}) },
        "password" to { PasswordPage("Sam", com.pratham.cloudstorage.ui_v2.screens.PasswordActions(), {}, {}) },
        "password_unlocked" to { PasswordPage("Sam", com.pratham.cloudstorage.ui_v2.screens.PasswordActions(unlocked = true), {}, {}) },
        "same_wifi" to { com.pratham.cloudstorage.ui_v2.devices.SameWifiPage(DeviceSamples.around, OtherDevicesActions.NONE, PhoneSamples.CODE, true, {}, {}) },
        "device_sign_in_wifi" to { DeviceSignInScreen(DeviceSamples.fromWifi, { _, _, _ -> }, {}, {}) },
        "sharing_links" to { com.pratham.cloudstorage.ui_v2.screens.SharedAccessControlScreenV2(PhoneSamples.CODE, {}, PhoneSamples.LINK, { _, _ -> error("nobody is invited here") }, {}, people = PhoneSamples.people, links = PhoneSamples.links) },
        "privacy" to { PrivacyPage({}) },
        "help" to { HelpPage({}, {}) },
        "advanced" to { AdvancedPage("https://enablit.onrender.com", {}, "12%", "184 MB", "2.4 MB/s", "Connected", {}) },
        "other_devices" to { OtherDevicesScreen(DeviceSamples.phone, DeviceSamples.state(), OtherDevicesActions.NONE, "7KQ29F4M", { null }, { _, _ -> }, {}, {}, {}) },
        "other_device_files" to { DeviceSamples.Files(DeviceSamples.state(DeviceSamples.laptop)) },
        "other_device_away" to { DeviceSamples.Files(DeviceSamples.away) },
        "device_sign_in" to { DeviceSignInScreen(DeviceSamples.refused, { _, _, _ -> }, {}, {}) },
        "problem_report" to {
            androidx.compose.foundation.layout.Column {
                com.pratham.cloudstorage.ui_v2.components.ProblemReportSheet(com.pratham.cloudstorage.ProblemReporter.Stage.Writing(com.pratham.cloudstorage.AppProblem("Couldn't delete it", "TEST"), "0".repeat(32)))
            }
        },
        "report_page" to { com.pratham.cloudstorage.ui_v2.screens.ReportPage({}, {}, ReportSamples.all) },
        "your_reports" to { com.pratham.cloudstorage.ui_v2.screens.YourReportsPage({}, {}, ReportSamples.all, ReportSamples.NOW) },
        "storage_gone" to { com.pratham.cloudstorage.ui_v2.screens.StorageDisconnectedScreenV2({}, {}) },
    )

    private class Case(val screen: String, val mode: ThemeMode, val fontScale: Float, val content: @Composable () -> Unit)

    private fun label(n: SemanticsNode): String = listOfNotNull(
        n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" "),
        n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text },
        n.config.getOrNull(SemanticsProperties.EditableText)?.text,
    ).joinToString(" ").trim()

    @Test fun tappableElementsAreLabelledAndLargeEnough() {
        var current by mutableStateOf<Case?>(null)
        compose.setContent {
            val case = current ?: return@setContent
            EnablitThemeV2(themeMode = case.mode) {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, case.fontScale)) {
                    Box(Modifier.fillMaxSize().background(GraphiteTheme.colors.bg)) { case.content() }
                }
            }
        }
        val problems = mutableListOf<String>()
        val clipped = sortedSetOf<String>()
        var checked = 0
        for ((name, content) in screens) for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) for (scale in listOf(1f, 2f)) {
            current = Case(name, mode, scale, content)
            compose.waitForIdle()
            val where = "$name ${mode.name.lowercase()} ${scale}x"
            val density = compose.density.density
            compose.onAllNodes(hasClickAction() or isSelectable() or isToggleable()).fetchSemanticsNodes().forEach { n ->
                checked++
                val text = label(n)
                if (text.isEmpty()) problems += "$where: tappable element with no label at ${n.boundsInRoot}"
                val w = n.size.width / density
                val h = n.size.height / density
                if (w < 47.5f || h < 47.5f) problems += "$where: \"$text\" is ${w.toInt()} x ${h.toInt()} dp (needs 48 x 48)"
            }
            if (scale > 1f) compose.onAllNodes(androidx.compose.ui.test.hasText("", substring = true), useUnmergedTree = true)
                .fetchSemanticsNodes().forEach { n ->
                    val results = mutableListOf<TextLayoutResult>()
                    n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
                    val r = results.firstOrNull() ?: return@forEach
                    if (r.hasVisualOverflow) clipped += "$name: \"${r.layoutInput.text.text.take(60)}\""
                }
        }
        val report = File("build/outputs/roborazzi/g6/a11y-audit.txt")
        report.parentFile.mkdirs()
        report.writeText(buildString {
            appendLine("G6 accessibility audit: ${screens.size} screens x 2 themes x 2 text sizes, $checked tappable elements checked.")
            appendLine("Problems (${problems.size}):"); problems.distinct().forEach { appendLine("  $it") }
            appendLine("Text cut short at 2x (${clipped.size}):"); clipped.forEach { appendLine("  $it") }
        })
        assertEquals(problems.distinct().joinToString("\n"), emptyList<String>(), problems.distinct())
    }
}
