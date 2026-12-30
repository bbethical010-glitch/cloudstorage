package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.ui_v2.components.TabTitle
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.StoppedByPhone
import com.pratham.cloudstorage.Invited
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.DeviceRow
import com.pratham.cloudstorage.DriveInfo
import com.pratham.cloudstorage.FilesPlace
import com.pratham.cloudstorage.HostLifecycleUiState
import com.pratham.cloudstorage.HostReachability
import com.pratham.cloudstorage.NativeFileEntry
import com.pratham.cloudstorage.PhoneFilesActions
import com.pratham.cloudstorage.PhoneLibraryState
import com.pratham.cloudstorage.ui_v2.components.weather.SteadyStatus
import com.pratham.cloudstorage.StorageAccessUiState
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.VaultRole
import com.pratham.cloudstorage.hostStatusText
import com.pratham.cloudstorage.ui_v2.components.weather.rememberSteady
import com.pratham.cloudstorage.storageFolderLabel
import com.pratham.cloudstorage.transferBytes
import com.pratham.cloudstorage.ui_v2.components.ReportProblemLink
import com.pratham.cloudstorage.ui_v2.components.graphite.GBottomSheet
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonSize
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GChoice
import com.pratham.cloudstorage.ui_v2.components.graphite.GChoices
import com.pratham.cloudstorage.ui_v2.components.graphite.GDivider
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconTile
import com.pratham.cloudstorage.ui_v2.components.graphite.GListCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GListRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GMeter
import com.pratham.cloudstorage.ui_v2.components.graphite.GSectionHeader
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextLink
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherNodeControl
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.components.weather.weatherStateOf
import com.pratham.cloudstorage.ui_v2.copy.NoticeKind
import com.pratham.cloudstorage.ui_v2.devices.DevicesOnHome
import com.pratham.cloudstorage.ui_v2.files.FileMenuState
import com.pratham.cloudstorage.ui_v2.files.PhoneFileMenu
import com.pratham.cloudstorage.ui_v2.files.PhoneFileRow
import com.pratham.cloudstorage.ui_v2.files.previewKind
import com.pratham.cloudstorage.ui_v2.files.whenAdded
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.tour.MissionTourController
import com.pratham.cloudstorage.ui_v2.tour.MissionTourSection
import com.pratham.cloudstorage.ui_v2.tour.TourHomeActions
import com.pratham.cloudstorage.ui_v2.tour.TourStatus
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/** Room on a drive, without ".0": people know it as a 128 GB drive. */
private fun room(bytes: Long) = transferBytes(bytes).replace(".0 ", " ")

/** "87 GB free of 128 GB", or what is known. Nothing here says that a drive is plugged in. */
internal fun DriveInfo.line(): String = when {
    !sized -> folder?.takeIf { external || it.isNotEmpty() } ?: "Your files are here"
    low -> "Almost full · ${room(freeBytes)} free"
    external -> "${room(freeBytes)} free of ${room(totalBytes)}"
    else -> listOfNotNull(folder, "${room(freeBytes)} free").joinToString(" · ")
}

/**
 * Home: is my cloud on, is my drive fine, and what is new on it. The weather is the cloud's status and its on/off
 * control; at most one notice sits under it. How things are set up lives in Sharing and More.
 */
@Composable
fun HomeScreenV2(
    isNodeRunning: Boolean,
    isNodeStarting: Boolean,
    tunnelStatus: String,
    shareCode: String,
    /** S17: the console link the browser accepts (null until the node has a valid id and relay). */
    consoleUrl: String? = null,
    folderUri: Uri?,
    onToggleNode: () -> Unit,
    onSelectFolder: () -> Unit,
    onCopyCode: () -> Unit,
    onShareInvite: suspend (String, VaultRole) -> Invited,
    onOpenFiles: (FilesTab) -> Unit,
    modifier: Modifier = Modifier,
    /** What is on the drive, and what can be done with it. */
    library: PhoneLibraryState = PhoneLibraryState(),
    actions: PhoneFilesActions = PhoneFilesActions.NONE,
    place: FilesPlace? = null,
    /** Shows a file inside the app; the list is what to go through from there. */
    onView: ((List<NativeFileEntry>, Int) -> Unit)? = null,
    /** Looks for the drive again. */
    onLookAgain: () -> Unit = {},
    devices: List<DeviceRow> = emptyList(),
    onOpenDevice: (String) -> Unit = {},
    /** Opens the ways to another device. */
    onConnect: () -> Unit = {},
    onAllDevices: () -> Unit = {},
    /** The row that leads to others on the same Wi-Fi. */
    sameWifi: (@Composable () -> Unit)? = null,
    /** Whether they can reach this phone now, also without internet; null when that isn't known here. */
    onWifi: Boolean? = null,
    /** The core element's state (G2). Null falls back to what this screen's own parameters show. */
    weather: WeatherState? = null,
    /** Opens the page where the online address can be checked (the "Check the address" fix). */
    onOpenSettings: (() -> Unit)? = null,
    onKeepRunning: () -> Unit = {},
    /** Opens how to make the phone leave the cloud on. */
    onKeepCloudOn: () -> Unit = {},
    /** G3e: the mission tour (null hides it, e.g. while setup is showing). */
    tour: MissionTourController? = null,
    onConnectPhone: (() -> Unit)? = null,
    onResetPassword: (() -> Unit)? = null,
    /** A newer version on Google Play, or null. */
    updateOffer: UpdateOfferV2? = null,
) {
    val c = GraphiteTheme.colors
    val hostStatus = hostStatusText(isNodeRunning, isNodeStarting, tunnelStatus)
    val rawWeather = weather ?: weatherStateOf(
        lifecycle = when {
            isNodeStarting -> HostLifecycleUiState.STARTING
            isNodeRunning -> HostLifecycleUiState.RUNNING
            else -> HostLifecycleUiState.STOPPED
        },
        reachability = hostStatus.reachability,
        storage = if (folderUri == null) StorageAccessUiState.NOT_CONFIGURED else StorageAccessUiState.READY,
        deviceOnline = true,
        transfers = TransferSnapshot(),
        hostStartFailed = false,
    )
    // Steady: a tunnel blip or the gap between two files does not flip the card (SteadyStatus).
    val shownWeather = rememberSteady(rawWeather, SteadyStatus::weatherHoldMs)
    val shownReachability = rememberSteady(hostStatus.reachability, SteadyStatus::reachabilityHoldMs)
    var showLink by remember { mutableStateOf(false) }
    var showInvite by remember { mutableStateOf(false) }
    var showDrive by remember { mutableStateOf(false) }
    val menu = remember { FileMenuState() }
    val drive = library.drive ?: folderUri?.let { DriveInfo(storageFolderLabel(it.lastPathSegment), false, null, 0, 0) }
    val gone = folderUri != null && shownWeather == WeatherState.NoFolder
    val cloudOn = isNodeRunning || isNodeStarting

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TabTitle("Enablit")

        WeatherNodeControl(
            weather = shownWeather,
            isNodeRunning = isNodeRunning,
            isNodeStarting = isNodeStarting,
            onToggle = onToggleNode,
            // A folder on the phone itself can't be plugged back in.
            hint = when {
                gone -> if (drive?.external != true) "Choose it again below" else null
                onWifi == true && shownWeather == WeatherState.Waiting -> "Still works on the same Wi-Fi"
                else -> null
            },
            modifier = Modifier.padding(end = 4.dp, bottom = 2.dp)
        )

        if (gone) {
            DriveGone(drive, onLookAgain, onSelectFolder)
            DevicesOnHome(devices, onOpenDevice, onConnect, onAllDevices, sameWifi)
        } else {
            // The weather itself says what is wrong here, so it is reported from here. The other states pass by themselves or have a card.
            if (folderUri != null && shownWeather == WeatherState.Needs) ReportProblemLink(AppProblem(shownWeather.line, "CLOUD_NOT_RUNNING"))
            OneNotice(isNodeRunning, shownWeather == WeatherState.On || shownWeather == WeatherState.Busy, onOpenSettings, onKeepRunning, onKeepCloudOn, updateOffer, onWifi)
            if (drive != null) DriveCard(drive) { showDrive = true }
            if (cloudOn) GButton("Send your link", { showLink = true }, Modifier.padding(end = 3.dp, bottom = 3.dp), style = GButtonStyle.Primary, icon = Lucide.Share2, enabled = consoleUrl != null, fullWidth = true)
            else if (folderUri != null) Text("Your files open on this phone only. Turn it on to reach them from anywhere.", style = EnablitTypographyV2.bodyMedium, color = c.text2)

            DevicesOnHome(devices, onOpenDevice, onConnect, onAllDevices, sameWifi)

            if (tour != null) MissionTourSection(
                tour,
                TourHomeActions(
                    onTurnOn = onToggleNode,
                    onCopyLink = onCopyCode,
                    onInvite = { showInvite = true },
                    onConnectPhone = onConnectPhone,
                    onResetPassword = onResetPassword,
                )
            )
            if (folderUri != null) RecentFiles(library, place, actions, menu, tour?.state?.status == TourStatus.Active, onOpenFiles) { files, entry ->
                if (onView == null || previewKind(entry.document) == null) actions.open(entry)
                else files.filter { previewKind(it.document) != null }.let { onView(it, it.indexOf(entry)) }
            }
        }
        Spacer(Modifier.height(4.dp))
    }

    PhoneFileMenu(menu, library.favoritePaths, actions)
    if (showLink && consoleUrl != null) LinkSheet(consoleUrl, shareCode, shownReachability, onCopyCode) { showLink = false }
    if (showDrive && drive != null) GBottomSheet({ showDrive = false }, drive.name) {
        Text(if (drive.sized) listOfNotNull(drive.folder, "${room(drive.freeBytes)} free of ${room(drive.totalBytes)}").joinToString(" · ") else drive.line(),
            style = EnablitTypographyV2.bodyMedium, color = c.text2)
        if (drive.low) Text("New files stop arriving when it's full. Move some away, or choose another drive.", style = EnablitTypographyV2.bodyMedium, color = c.text)
        GChoices(listOf(GChoice(Lucide.FolderOpen, "Choose another drive or folder", "A pen drive, SSD, SD card or phone folder", act = onSelectFolder)), { showDrive = false })
    }
    if (showInvite) {
        InviteSheet({ showInvite = false }, onShareInvite)
    }
}

/** What needs the person most, and only that. What keeps the link from working comes before advice. */
@Composable
internal fun OneNotice(isNodeRunning: Boolean, withinReach: Boolean, onOpenSettings: (() -> Unit)?, onKeepRunning: () -> Unit, onKeepCloudOn: () -> Unit, updateOffer: UpdateOfferV2?, onWifi: Boolean? = null) {
    val context = LocalContext.current
    val control = rememberControlNotice()
    val issue = rememberConnectionIssue(isNodeRunning)
    val mayBePaused = rememberMayBePaused()
    var stop by rememberPhoneStop()
    val stopped = stop
    when {
        control != null && control.kind != NoticeKind.MAINTENANCE -> ControlNoticeCardV2(control)
        issue != null -> RelayIssueCardV2(issue, onWifi = onWifi, onOpenSettings = onOpenSettings)
        stopped != null -> StoppedByPhoneCardV2(stopped, withinReach, onKeepCloudOn, { StoppedByPhone.answered(context); stop = null })
        control != null -> ControlNoticeCardV2(control)
        isNodeRunning && mayBePaused -> NoticeRow("Enablit may get paused", onKeepRunning)
        isNodeRunning && autoLaunchToDo(context) -> NoticeRow("It won't start after a restart", onKeepRunning)
        updateOffer != null -> UpdateAvailableCardV2(updateOffer)
    }
}

/**
 * The same on the opening screen, once the cloud was seen resting there. While the cloud turns on, nothing new may come
 * in between: the first tries to connect would flash up as a fault, and Home says everything a moment later.
 */
@Composable
internal fun OpeningNotice(resting: Boolean, onOpenSettings: () -> Unit, onKeepRunning: () -> Unit, onKeepCloudOn: () -> Unit, updateOffer: UpdateOfferV2?) {
    var rested by remember { mutableStateOf(resting) }
    if (resting && !rested) SideEffect { rested = true }
    if (rested) OneNotice(isNodeRunning = false, withinReach = false, onOpenSettings, onKeepRunning, onKeepCloudOn, updateOffer)
}

@Composable
private fun NoticeRow(title: String, onFix: () -> Unit) {
    val c = GraphiteTheme.colors
    GListCard(tint = c.tintMustard) {
        GListRow(title, "One setting fixes it", icon = Lucide.BatteryWarning, lineColor = c.text,
            trailing = { GButton("Fix", onFix, Modifier.padding(end = 12.dp).semantics { contentDescription = "Fix: $title" }, size = GButtonSize.Small) })
    }
}

@Composable
private fun DriveCard(drive: DriveInfo, onClick: () -> Unit) {
    val c = GraphiteTheme.colors
    GCard(onClick = onClick, onClickLabel = "see this drive", contentPadding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GIconTile(if (drive.external) Lucide.HardDrive else Lucide.Smartphone, c.tintMustard)
            Column(Modifier.weight(1f)) {
                Text(drive.name, style = EnablitTypographyV2.titleMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(drive.line(), style = EnablitTypographyV2.bodySmall, color = if (drive.low) c.primaryText else c.text2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Lucide.ChevronRight, contentDescription = null, tint = c.text, modifier = Modifier.size(22.dp))
        }
        if (drive.sized) {
            val used = 1f - drive.freeBytes.toFloat() / drive.totalBytes
            GMeter(used, "${(used * 100).toInt()}% full", Modifier.padding(top = 12.dp), if (drive.low) c.primary else c.text)
        }
    }
}

@Composable
private fun DriveGone(drive: DriveInfo?, onLookAgain: () -> Unit, onSelectFolder: () -> Unit) {
    val c = GraphiteTheme.colors
    val external = drive?.external == true
    GCard(contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GIconTile(if (external) Lucide.Unplug else Lucide.FolderX, c.tintMustard)
            Column(Modifier.weight(1f)) {
                Text(drive?.name ?: "Your drive", style = EnablitTypographyV2.titleMedium, color = c.text)
                // Android takes back access as well as losing a drive; it doesn't say which one happened.
                Text(if (external) "Not plugged in, or Android closed it" else "Moved, or Android closed it", style = EnablitTypographyV2.bodySmall, color = c.primaryText)
            }
        }
        Text("Your files can't be opened, here or from anywhere else, until it's back.", style = EnablitTypographyV2.bodyMedium, color = c.text2, modifier = Modifier.padding(vertical = 12.dp))
        GButton("Look again", onLookAgain, Modifier.padding(end = 3.dp, bottom = 3.dp), style = GButtonStyle.Primary, icon = Lucide.RefreshCw, fullWidth = true)
        GButton("Choose another drive or folder", onSelectFolder, Modifier.padding(top = 8.dp), icon = Lucide.FolderOpen, fullWidth = true)
        ReportProblemLink(AppProblem(WeatherState.NoFolder.line, "STORAGE_GONE"), Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun RecentFiles(library: PhoneLibraryState, place: FilesPlace?, actions: PhoneFilesActions, menu: FileMenuState, newHere: Boolean, onOpenFiles: (FilesTab) -> Unit, onOpen: (List<NativeFileEntry>, NativeFileEntry) -> Unit) {
    val files = library.recent
    // Someone new sees what to do first; an empty section would only be in the way.
    if (!(newHere && files.isNullOrEmpty())) GSectionHeader("Recent files", trailing = if (files.isNullOrEmpty()) null else ({ GTextLink("See all", { onOpenFiles(FilesTab.Recent) }) }))
    when {
        files.isNullOrEmpty() -> Text(
            when { files != null -> "Your newest files show up here once you add some."; library.driveUnread -> "Your drive isn't answering right now."; else -> "Looking through your drive…" },
            style = EnablitTypographyV2.bodyMedium, color = GraphiteTheme.colors.text2
        )
        else -> {
            val now = remember(files) { System.currentTimeMillis() }
            GListCard {
                files.take(HOME_FILES).forEachIndexed { index, entry ->
                    if (index > 0) GDivider()
                    PhoneFileRow(entry, place, whenAdded(entry.document.modified, now), { onOpen(files, entry) }, { menu.open(entry) })
                }
            }
        }
    }
    if (files == null && library.driveUnread) ReportProblemLink(AppProblem("Couldn't look through the drive", "LIBRARY_INDEX"))
}

private const val HOME_FILES = 4
