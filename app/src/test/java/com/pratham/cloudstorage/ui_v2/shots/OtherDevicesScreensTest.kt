package com.pratham.cloudstorage.ui_v2.shots

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pratham.cloudstorage.*
import com.pratham.cloudstorage.ui_v2.devices.ChooseDeviceSheet
import com.pratham.cloudstorage.ui_v2.devices.DeviceItemSheet
import com.pratham.cloudstorage.ui_v2.devices.DeviceSignInScreen
import com.pratham.cloudstorage.ui_v2.devices.MoveSheet
import com.pratham.cloudstorage.ui_v2.devices.OtherDevicesScreen
import com.pratham.cloudstorage.ui_v2.files.FileViewerV2
import com.pratham.cloudstorage.ui_v2.screens.MainAppContainerV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Another device's files in the app: where codes lead, what is offered there, and how it looks. Opt-in: -PgraphiteShots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h900dp-xxhdpi")
class OtherDevicesScreensTest {
    @get:Rule(order = 0) val still = StillAnimations()
    @get:Rule(order = 1) val rule = createComposeRule()

    private val relay = "https://relay.example"
    private val done = mutableListOf<String>()
    private var devices by mutableStateOf(DeviceSamples.state())
    private var waiting by mutableStateOf<String?>(null)
    private val actions = object : OtherDevicesActions by OtherDevicesActions.NONE {
        override fun found(nodeId: String, kind: OtherDevice.Kind, invited: Invitation.Read?) { done += "found ${nodeId.take(1)} $kind" + (invited?.name?.let { " as $it, from ${invited.from}" } ?: "") }
        override fun choose(nodeId: String?) { done += "choose ${nodeId?.take(1)}" }
        override fun save(document: NativeDocument) { done += "save ${document.name}" }
        override fun openElsewhere(document: NativeDocument) { done += "elsewhere ${document.name}" }
        override fun addFiles() { done += "add" }
        override fun signIn(username: String, password: String, name: String) { done += "sign in $username as $name" }
        override fun signInAgain() { done += "again" }
        override fun refresh() { done += "refresh" }
        override fun navigate(path: CanonicalStoragePath) { done += "go ${path.relative}" }
        override fun renameFile(document: NativeDocument, name: String) { done += "rename ${document.name} to $name" }
        override fun delete(document: NativeDocument) { done += "delete ${document.name}" }
        override fun move(document: NativeDocument, destination: CanonicalStoragePath) { done += "move ${document.name} to ${destination.relative}" }
        override suspend fun folders(path: CanonicalStoragePath) = Result.success(if (path.segments.isEmpty()) DeviceSamples.entries.filter { it.document.directory } else emptyList())
    }

    private fun show(mode: ThemeMode = ThemeMode.LIGHT, content: @Composable () -> Unit) = rule.setContent { EnablitThemeV2(themeMode = mode) { content() } }
    private fun button(text: String) = rule.onNode(hasText(text) and hasClickAction())
    private fun picture(name: String) = captureScreenRoboImage("build/outputs/roborazzi/devices/$name.png")

    private fun app(folder: Uri? = Uri.parse("content://test/tree/primary%3ADrive"), storage: StorageAccessUiState = StorageAccessUiState.READY, isComputer: Boolean = false) {
        val own = NativeFilesState(folder = NativeFolder(DeviceSamples.root, NativeDocument("root", "Drive", true), listOf(DeviceSamples.entry("on this phone.txt", mime = "text/plain"))))
        val profiles = ProfileManager(RuntimeEnvironment.getApplication().getSharedPreferences("devices_auth", 0).asKeyValueStore())
        show {
            MainAppContainerV2(
                profileManager = profiles,
                uiState = AndroidUiStateV2(HostLifecycleUiState.RUNNING, storage, own, TransferSnapshot()),
                isNodeRunning = true, isNodeStarting = false, tunnelStatus = TunnelStatus.Connected.name,
                selectedUri = folder, shareCode = "C".repeat(64), relayBaseUrl = relay,
                cpu = "", memory = "", speed = "", recentEvents = emptyList(), guestAccessEnabled = false, memoryMode = "Balanced",
                filesState = own, transferSnapshot = TransferSnapshot(), hasOwnerAccount = true, hasSeenTutorial = true,
                onToggleNode = {}, onSelectFolder = {}, onCopyCode = {}, onShareInvite = { _, _ -> error("nobody is invited here") }, onScanQr = { done += "scan" }, onUploadFile = {}, onNavigateFiles = {},
                onRefreshFiles = {}, onCreateFolder = {}, onRenameFile = { _, _ -> }, onDeleteFile = {}, onOpenFile = {}, onCancelTransfer = {},
                onClearTransferHistory = {}, onToggleGuestAccess = {},
                onSetMemoryMode = {}, onUpdateRelayBaseUrl = {}, onResetPassword = {}, onOpenBatterySettings = {}, onOpenNotificationSettings = {},
                onSetOwnerPassword = { _, _ -> },
                pendingJoinNodeId = waiting, onJoinHandled = { waiting = null }, pendingJoinIsComputer = isComputer, onOpenInBrowser = { done += "browser $it" },
                devices = devices, deviceActions = actions,
            )
        }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Files")).fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.advanceTimeBy(4_000) // past the start-up screen
        rule.waitForIdle()
    }

    @Test fun aComputersCodeLeadsToSigningInHereWithTheBrowserAsTheOtherWay() {
        devices = OtherDevicesState()
        app(isComputer = true)
        waiting = DeviceSamples.laptop.nodeId; rule.waitForIdle()
        assertEquals(listOf("found A COMPUTER"), done); assertNull(waiting)
        devices = devices.copy(signIn = DeviceSamples.found); rule.waitForIdle()
        rule.onNodeWithText("Found a computer").assertIsDisplayed()
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("owner"); rule.onAllNodes(hasSetTextAction())[1].performTextInput("a password")
        button("Sign in").performScrollTo().performClick()
        assertEquals("sign in owner as Laptop", done.last())
        button("Open it in the browser instead").performScrollTo().performClick()
        assertEquals("browser $relay/node/${"A".repeat(64)}", done.last())
        // Signed in: Files opens with the laptop's files.
        devices = DeviceSamples.state(DeviceSamples.laptop); rule.waitForIdle()
        rule.onNodeWithText("sunset.jpg").assertIsDisplayed(); rule.onNodeWithText("External SSD · On").assertIsDisplayed()
        rule.onNodeWithText("on this phone.txt").assertDoesNotExist()
        devices = DeviceSamples.state(); rule.waitForIdle()
        rule.onNodeWithText("on this phone.txt").assertIsDisplayed()
    }

    @Test fun homeLeadsToAnotherDeviceWithOnePaste() {
        devices = DeviceSamples.state(); app()
        rule.onNodeWithText("Connect to a device").performScrollTo(); rule.waitForIdle(); picture("home_light")
        rule.onNodeWithText("Connect to a device").performClick(); rule.waitForIdle(); picture("connect_light")
        rule.onNode(hasSetTextAction()).performTextInput(Invitation.write("Maya", "$relay/node/${"D".repeat(64)}", "Sara")); rule.waitForIdle()
        assertEquals("found D UNKNOWN as Sara, from Maya", done.last())
        // A device that is known opens with one tap.
        rule.onNodeWithText("Laptop").performScrollTo().performClick(); rule.waitForIdle(); assertEquals("choose A", done.last())
    }

    @Test fun aPhonesCodeSaysItIsAPhone() {
        app()
        waiting = DeviceSamples.oldPhone.nodeId; rule.waitForIdle()
        assertEquals(listOf("found B PHONE"), done)
    }

    @Test fun anotherDevicesFilesNeedNoFolderOrDriveOnThisPhone() {
        devices = DeviceSamples.state(DeviceSamples.laptop)
        app(folder = null, storage = StorageAccessUiState.DISCONNECTED)
        rule.onNodeWithText("sunset.jpg").assertIsDisplayed()
    }

    @Test fun onlyWhatThatSignInMayDoIsOffered() {
        devices = DeviceSamples.state(DeviceSamples.laptop)
        show { DeviceSamples.Files(devices, actions, { done += "this phone" }) }
        button("Add").performClick(); rule.waitForIdle(); button("Files or photos").performClick(); rule.waitForIdle(); assertEquals("add", done.last())
        rule.onNodeWithText("budget.xlsx").performClick(); assertEquals("elsewhere budget.xlsx", done.last())
        rule.onNodeWithText("Work").performClick(); assertEquals("go Work", done.last())
        devices = DeviceSamples.state(DeviceSamples.oldPhone.copy(online = true)); rule.waitForIdle()
        button("Add").assertDoesNotExist()
        devices = DeviceSamples.away; rule.waitForIdle()
        rule.onNodeWithText("Can't reach Laptop").assertIsDisplayed(); rule.onNodeWithText("Report this problem").assertExists()
        button("Try again").performClick(); assertEquals("refresh", done.last())
        button("See this phone's files").performClick(); assertEquals("this phone", done.last())
        devices = devices.copy(files = devices.files!!.copy(errorKind = NativeFilesErrorKind.DEVICE_SIGN_IN)); rule.waitForIdle()
        button("Sign in").performClick(); assertEquals("again", done.last())
    }

    @Test fun theDotsLeadToEveryChange() {
        devices = DeviceSamples.state(DeviceSamples.laptop)
        show { DeviceSamples.Files(devices, actions) }
        fun dots(choice: String) {
            rule.onNodeWithContentDescription("More for sunset.jpg").performClick(); rule.waitForIdle()
            button(choice).performClick(); rule.waitForIdle()
        }
        dots("Save to this phone"); assertEquals("save sunset.jpg", done.last())
        dots("Rename"); rule.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("dawn.jpg"); button("Rename").performClick()
        assertEquals("rename sunset.jpg to dawn.jpg", done.last())
        dots("Move to another folder"); rule.onAllNodesWithText("Photos").onLast().performClick(); rule.waitForIdle(); button("Move here").performClick(); rule.waitForIdle()
        assertEquals("move sunset.jpg to Photos", done.last())
        dots("Move to the Bin"); rule.onNodeWithText("the Bin on Laptop", substring = true).assertIsDisplayed(); button("Move to Bin").performClick()
        assertEquals("delete sunset.jpg", done.last())
    }

    @Test fun activitySaysWhichWayAFileGoes() {
        fun item(id: String, saving: Boolean, status: TransferStatus) = TransferItem(id, "$id.jpg", 5, 10, saving, System.currentTimeMillis(), status = status, source = TransferSource.OTHER_DEVICE)
        show { com.pratham.cloudstorage.ui_v2.screens.TransfersScreenV2(TransferSnapshot(listOf(item("in", true, TransferStatus.ACTIVE), item("out", false, TransferStatus.ACTIVE),
            item("old", true, TransferStatus.INTERRUPTED))), {}, {}) }
        for (text in listOf("Downloading ·", "Uploading ·", "Interrupted. Save it again.")) rule.onNodeWithText(text, substring = true, useUnmergedTree = true).assertExists()
        rule.onNodeWithContentDescription("Stop sending out.jpg").assertExists()
        rule.onNodeWithContentDescription("Stop saving in.jpg").performClick(); rule.onNodeWithText("Stop saving “in.jpg”?").assertIsDisplayed()
        picture("activity_light")
    }

    @Test fun aPastedLinkIsRecognised() {
        show {
            OtherDevicesScreen(DeviceSamples.phone, OtherDevicesState(), actions, "C".repeat(64), { JoinLinkContract.parseWebLink(it, relay) ?: JoinLinkContract.parseQr(it, "") },
                { to, _ -> done += "target ${to.nodeId.take(1)} ${to.source}" }, {}, { done += "scan" }, {})
        }
        button("Scan its code").performClick(); assertEquals("scan", done.last())
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("$relay/node/${"A".repeat(64)}"); rule.waitForIdle()
        assertEquals("target A WEB_LINK", done.last()); done.clear()
        // Typed by hand, it waits for the button.
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("$relay/node/${"B".repeat(50)}"); rule.waitForIdle()
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("B".repeat(14)); rule.waitForIdle(); assertTrue(done.isEmpty())
        button("Continue").performScrollTo().performClick(); assertEquals("target B WEB_LINK", done.last())
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("hello"); rule.waitForIdle()
        button("Continue").performScrollTo().assertIsNotEnabled()
        rule.onNodeWithText("That doesn't look like an Enablit link yet.").assertExists()
    }

    @Test fun movingGoesFolderByFolder() {
        val sunset = DeviceSamples.entries.first { it.document.name == "sunset.jpg" }.document
        show { MoveSheet(sunset, DeviceSamples.root, "Files on Laptop", actions::folders, { actions.move(sunset, it) }, {}) }
        rule.waitForIdle()
        button("It's already here").assertIsNotEnabled()
        picture("move_light")
        rule.onNodeWithText("Photos").performClick(); rule.waitForIdle()
        rule.onNodeWithText("No folders in here").assertIsDisplayed()
        button("Move here").performClick()
        assertEquals("move sunset.jpg to Photos", done.last())
    }

    @Test fun theViewerSavesInsteadOfLeaving() {
        val gone = object : FilesPlace {
            override val key = "device:A"; override val device = "Laptop"
            override suspend fun picture(context: android.content.Context, document: NativeDocument, pixels: Int): ByteArray? = null
            override suspend fun file(context: android.content.Context, document: NativeDocument): Uri = throw if (document.name.endsWith("pdf")) TooLargeToShow() else OtherCloudProblem(OtherCloudProblem.Kind.OFF, "TEST")
            override suspend fun beginning(context: android.content.Context, document: NativeDocument, bytes: Int) = "Hello from the laptop".toByteArray()
            override fun media(document: NativeDocument) = Uri.EMPTY to emptyMap<String, String>()
        }
        val files = listOf(DeviceSamples.entry("read me.txt", mime = "text/plain"), DeviceSamples.entry("sunset.jpg"), DeviceSamples.entry("book.pdf", mime = "application/pdf"))
        show { FileViewerV2(files, 0, gone, {}, { done += "elsewhere" }, {}, onSave = { done += "save ${it.document.name}" }) }
        fun waitFor(text: String) = rule.waitUntil(5_000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
        waitFor("Hello from the laptop")
        assertTrue(rule.onAllNodes(hasText("On Laptop · ", substring = true)).fetchSemanticsNodes().isNotEmpty())
        button("Save to this phone").performClick(); assertEquals("save read me.txt", done.last())
        rule.onNodeWithContentDescription("Next file").performClick(); waitFor("Can't reach Laptop")
        rule.onNodeWithContentDescription("Next file").performClick(); waitFor("Too large to show from here")
    }

    // ── Pictures ─────────────────────────────────────────

    private fun filesIn(mode: ThemeMode, name: String) { show(mode) { DeviceSamples.Files(DeviceSamples.state(DeviceSamples.laptop), actions) }; picture(name) }
    @Test fun filesLight() = filesIn(ThemeMode.LIGHT, "files_light")
    @Test fun filesDark() = filesIn(ThemeMode.DARK, "files_dark")
    @Test fun away() { show { DeviceSamples.Files(DeviceSamples.away, actions) }; picture("away_light") }
    @Test fun choose() { show { ChooseDeviceSheet(DeviceSamples.phone, DeviceSamples.state(DeviceSamples.laptop), actions, {}, {}) }; picture("choose_light") }
    @Test fun chooseDark() { show(ThemeMode.DARK) { ChooseDeviceSheet(DeviceSamples.phone, DeviceSamples.state(), actions, {}, {}) }; picture("choose_dark") }
    @Test fun signIn() { show { DeviceSignInScreen(DeviceSamples.found, { _, _, _ -> }, {}, {}) }; picture("sign_in_light") }
    @Test fun signInInvited() { show { DeviceSignInScreen(DeviceSamples.found.copy(name = "Maya's device", username = "Sara", from = "Maya"), { _, _, _ -> }, {}, {}) }; rule.onNodeWithText("Type the password Maya told you.").assertExists(); picture("sign_in_invited_light") }
    @Test fun signInRefused() { show(ThemeMode.DARK) { DeviceSignInScreen(DeviceSamples.refused, { _, _, _ -> }, {}, {}) }; picture("sign_in_refused_dark") }
    @Test fun item() { show { DeviceItemSheet(DeviceSamples.entries[2].document, DeviceSamples.laptop, {}, {}, {}, {}, {}, {}) }; picture("item_light") }
    @Test fun list() { show { OtherDevicesScreen(DeviceSamples.phone, DeviceSamples.state(), actions, "C".repeat(64), { null }, { _, _ -> }, {}, {}, {}) }; picture("list_light") }
    @Test fun wholeApp() { devices = DeviceSamples.state(DeviceSamples.laptop); app(); picture("app_light") }
}
