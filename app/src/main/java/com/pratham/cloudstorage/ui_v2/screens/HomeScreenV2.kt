package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ui_v2.components.ReportProblemLink
import com.pratham.cloudstorage.ui_v2.components.weather.SteadyStatus
import com.pratham.cloudstorage.ui_v2.components.weather.rememberSteady
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AuditAction
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.HostLifecycleUiState
import com.pratham.cloudstorage.HostReachability
import com.pratham.cloudstorage.JoinLinkContract
import com.pratham.cloudstorage.StorageAccessUiState
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.VaultRole
import com.pratham.cloudstorage.hostStatusText
import com.pratham.cloudstorage.storageFolderLabel
import com.pratham.cloudstorage.ui_v2.components.QrCodeModalV2
import com.pratham.cloudstorage.ui_v2.components.graphite.GBottomSheet
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonSize
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconTile
import com.pratham.cloudstorage.ui_v2.components.graphite.GSectionHeader
import com.pratham.cloudstorage.ui_v2.components.graphite.GSegmented
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherNodeControl
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.components.weather.weatherStateOf
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.tour.MissionTourController
import com.pratham.cloudstorage.ui_v2.tour.MissionTourSection
import com.pratham.cloudstorage.ui_v2.tour.TourHomeActions
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.GraphiteType

/**
 * Home (G3c, approved mockup): the weather is the cloud's status and its on/off control; problems sit right under
 * it; then your link, inviting someone, your folder and recent activity. Phone details (processor, memory, speed)
 * stay folded away. Same parameters and callbacks as before; [onOpenSettings] is new and optional.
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
    cpu: String,
    memory: String,
    speed: String,
    recentEvents: List<AuditEvent>,
    onToggleNode: () -> Unit,
    onSelectFolder: () -> Unit,
    onCopyCode: () -> Unit,
    onShareInvite: (VaultRole, Int) -> Unit,
    onNavigateToFiles: () -> Unit,
    onNavigateToTransfers: () -> Unit,
    onNavigateToShared: () -> Unit,
    onNavigateToVault: () -> Unit,
    modifier: Modifier = Modifier,
    /** The core element's state (G2). Null falls back to what this screen's own parameters show. */
    weather: WeatherState? = null,
    /** Opens More, where the online address can be checked (the "Check the address" fix). */
    onOpenSettings: (() -> Unit)? = null,
    /** G3e: the mission tour (null hides it, e.g. while setup is showing). */
    tour: MissionTourController? = null,
    onConnectPhone: (() -> Unit)? = null,
    onResetPassword: (() -> Unit)? = null,
    /** A newer version on Google Play, or null. */
    updateOffer: UpdateOfferV2? = null,
) {
    val c = GraphiteTheme.colors
    // S09: "works in any browser" only when the cloud is really reachable online.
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
    var showQrModal by remember { mutableStateOf(false) }
    var showInvite by remember { mutableStateOf(false) }
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val largeText = LocalDensity.current.fontScale > 1.3f

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Enablit", style = EnablitTypographyV2.headlineLarge, color = c.text, modifier = Modifier.semantics { heading() })

        WeatherNodeControl(
            weather = shownWeather,
            isNodeRunning = isNodeRunning,
            isNodeStarting = isNodeStarting,
            onToggle = onToggleNode
        )

        // The weather itself says what is wrong here, so it is reported from here. Before a folder is chosen it is no error,
        // and the other states pass by themselves or have a card.
        if (folderUri != null && (shownWeather == WeatherState.NoFolder || shownWeather == WeatherState.Needs)) {
            ReportProblemLink(AppProblem(shownWeather.line, if (shownWeather == WeatherState.NoFolder) "STORAGE_GONE" else "CLOUD_NOT_RUNNING"))
        }

        // Problems right under the weather ("One quick fix below"); each hides itself when not needed.
        ControlNoticeCardV2()
        updateOffer?.let { UpdateAvailableCardV2(it) }
        RelayIssueCardV2(isNodeRunning = isNodeRunning, onOpenSettings = onOpenSettings)
        BackgroundAccessCardV2(isNodeRunning = isNodeRunning)
        AutoLaunchCardV2(isNodeRunning = isNodeRunning)

        if (tour != null) {
            MissionTourSection(
                tour,
                TourHomeActions(
                    onTurnOn = onToggleNode,
                    onCopyLink = onCopyCode,
                    onInvite = { showInvite = true },
                    onConnectPhone = onConnectPhone,
                    onResetPassword = onResetPassword,
                )
            )
        }

        LinkCard(
            cloudOn = isNodeRunning || isNodeStarting,
            reachability = shownReachability,
            consoleUrl = consoleUrl,
            onCopy = onCopyCode,
            onShowCode = { showQrModal = true },
        )

        RowCard(
            icon = Lucide.Users,
            title = "Invite someone",
            line = "Give someone a link to look at or add files",
            onClickLabel = "invite someone",
            onClick = { showInvite = true }
        )

        GCard(onClick = onNavigateToFiles, onClickLabel = "open your files") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GIconTile(Lucide.HardDrive, c.tintMustard)
                Column(Modifier.weight(1f)) {
                    Text("Your folder", style = EnablitTypographyV2.labelMedium, color = c.text2)
                    Text(
                        storageFolderLabel(folderUri?.lastPathSegment),
                        style = EnablitTypographyV2.titleSmall,
                        color = c.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!largeText) GButton("Change", onSelectFolder, style = GButtonStyle.Tertiary, size = GButtonSize.Small)
            }
            if (largeText) GButton("Change folder", onSelectFolder, style = GButtonStyle.Tertiary, fullWidth = true)
        }

        RecentActivity(recentEvents)

        PhoneDetails(
            expanded = showDetails,
            onToggle = { showDetails = !showDetails },
            cpu = cpu,
            memory = memory,
            speed = speed,
            connection = tunnelStatus,
        )

        Spacer(Modifier.height(8.dp))
    }

    if (showQrModal) {
        QrCodeModalV2(
            title = "Your phone's code",
            subtitle = "Scan it from another phone's Enablit (More, then Connect another phone) or with its camera.",
            qrContent = JoinLinkContract.qrPayload(shareCode),
            codeDisplay = shareCode,
            onDismiss = { showQrModal = false }
        )
    }
    if (showInvite) {
        InviteSheet(
            onDismiss = { showInvite = false },
            onCreate = { role, hours ->
                showInvite = false
                onShareInvite(role, hours)
            }
        )
    }
}

@Composable
private fun LinkCard(
    cloudOn: Boolean,
    reachability: HostReachability,
    consoleUrl: String?,
    onCopy: () -> Unit,
    onShowCode: () -> Unit,
) {
    val c = GraphiteTheme.colors
    val context = LocalContext.current
    if (!cloudOn) {
        GCard {
            Text(
                "When it's on, you'll get a link to open your files from any browser.",
                style = EnablitTypographyV2.bodyMedium,
                color = c.text2,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        return
    }
    val caption = when (reachability) {
        HostReachability.REACHABLE -> "Works in any browser"
        HostReachability.STARTING -> "Getting it ready…"
        else -> "Works once you're back online"
    }
    val largeText = LocalDensity.current.fontScale > 1.3f
    GCard {
        if (largeText) {
            Text("Your link", style = EnablitTypographyV2.titleSmall, color = c.text, modifier = Modifier.semantics { heading() })
            Text(caption, style = EnablitTypographyV2.labelMedium, color = c.text2)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Your link", style = EnablitTypographyV2.titleSmall, color = c.text, modifier = Modifier.weight(1f).semantics { heading() })
                Text(caption, style = EnablitTypographyV2.labelMedium, color = c.text2)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(GraphiteRadius.Input))
                .background(c.surface2)
                .padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Lucide.Link, contentDescription = null, tint = c.text2, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                consoleUrl ?: "Your link appears once your cloud is online.",
                style = if (consoleUrl != null) GraphiteType.technical else EnablitTypographyV2.bodySmall,
                color = if (consoleUrl != null) c.text else c.text2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(vertical = 12.dp)
            )
            if (consoleUrl != null) GIconButton(Lucide.Copy, "Copy link", onCopy)
        }
        Spacer(Modifier.height(10.dp))
        val sendLink = {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, consoleUrl)
            try { context.startActivity(Intent.createChooser(send, "Send your link").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (_: ActivityNotFoundException) { onCopy() }
        }
        if (LocalDensity.current.fontScale > 1.1f) {
            // Big text: side-by-side buttons would cut their labels, so stack them.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GButton("Show code", onShowCode, icon = Lucide.QrCode, fullWidth = true)
                GButton("Send link", sendLink, style = GButtonStyle.Primary, icon = Lucide.Share2, enabled = consoleUrl != null, fullWidth = true)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GButton("Show code", onShowCode, Modifier.weight(1f), icon = Lucide.QrCode, fullWidth = true)
                GButton("Send link", sendLink, Modifier.weight(1f), style = GButtonStyle.Primary, icon = Lucide.Share2, enabled = consoleUrl != null, fullWidth = true)
            }
        }
    }
}

@Composable
private fun RowCard(icon: ImageVector, title: String, line: String, onClickLabel: String, onClick: () -> Unit) {
    val c = GraphiteTheme.colors
    GCard(onClick = onClick, onClickLabel = onClickLabel) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GIconTile(icon, c.tintBlue)
            Column(Modifier.weight(1f)) {
                Text(title, style = EnablitTypographyV2.titleSmall, color = c.text)
                Text(line, style = EnablitTypographyV2.bodySmall, color = c.text2)
            }
            Icon(Lucide.ChevronRight, contentDescription = null, tint = c.text)
        }
    }
}

/** Plain words for each audit event (P1). Exhaustive, so a new event needs words before it compiles. */
internal fun AuditEvent.homeLabel(): Pair<ImageVector, String> {
    val name = path.substringAfterLast('/')
    return when (action) {
        AuditAction.FILE_UPLOAD -> Lucide.Upload to "Added $name"
        AuditAction.FILE_DOWNLOAD -> Lucide.Download to "Downloaded $name"
        AuditAction.FILE_DELETE -> Lucide.Trash2 to "Deleted $name"
        AuditAction.FILE_RENAME -> Lucide.Pencil to "Renamed $name"
        AuditAction.FOLDER_CREATE -> Lucide.FolderPlus to "Made the folder $name"
        AuditAction.FOLDER_DELETE -> Lucide.FolderX to "Deleted the folder $name"
        AuditAction.LOGIN_SUCCESS -> Lucide.User to "Signed in from a browser"
        AuditAction.LOGIN_FAILURE -> Lucide.Lock to "A sign-in didn't work"
        AuditAction.SHARE_CREATED -> Lucide.Link to "Made a share link"
        AuditAction.SHARE_REVOKED -> Lucide.Link2Off to "Stopped a share link"
    }
}

@Composable
private fun RecentActivity(events: List<AuditEvent>) {
    val c = GraphiteTheme.colors
    GCard {
        GSectionHeader("Recent activity")
        if (events.isEmpty()) {
            Text("Nothing yet. Files you add or open will show up here.", style = EnablitTypographyV2.bodySmall, color = c.text2)
        } else {
            events.take(6).forEach { event ->
                val (icon, label) = event.homeLabel()
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(icon, contentDescription = null, tint = c.text2, modifier = Modifier.size(18.dp))
                    Text(label, style = EnablitTypographyV2.bodyMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun PhoneDetails(expanded: Boolean, onToggle: () -> Unit, cpu: String, memory: String, speed: String, connection: String) {
    val c = GraphiteTheme.colors
    GCard {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClickLabel = if (expanded) "hide phone details" else "show phone details", onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Lucide.Gauge, contentDescription = null, tint = c.text2)
            Text("Phone details", style = EnablitTypographyV2.titleSmall, color = c.text, modifier = Modifier.weight(1f))
            Icon(if (expanded) Lucide.ChevronUp else Lucide.ChevronDown, contentDescription = null, tint = c.text2)
        }
        if (expanded) {
            listOf("Processor" to cpu, "Memory" to memory, "Speed" to speed, "Connection" to connection).forEach { (label, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(label, style = EnablitTypographyV2.bodySmall, color = c.text2, modifier = Modifier.weight(1f))
                    Text(value, style = GraphiteType.technical, color = c.text)
                }
            }
        }
    }
}

private val inviteRoles = listOf(VaultRole.Viewer to "Viewer", VaultRole.Editor to "Contributor", VaultRole.Manager to "Manager")
private const val CUSTOM = -1

internal fun inviteDuration(hours: Int): String = when {
    hours < 24 -> "$hours ${if (hours == 1) "hour" else "hours"}"
    hours % 24 == 0 -> "${hours / 24} ${if (hours / 24 == 1) "day" else "days"}"
    else -> "$hours hours"
}

/** Who can do what, and for how long. Same choices as before: three roles, five lengths or a custom one. */
@Composable
internal fun InviteSheet(onDismiss: () -> Unit, onCreate: (VaultRole, Int) -> Unit) {
    val c = GraphiteTheme.colors
    var role by remember { mutableStateOf<VaultRole>(VaultRole.Editor) }
    var preset by remember { mutableIntStateOf(24) }
    var customAmount by remember { mutableStateOf("3") }
    var customDays by remember { mutableStateOf(false) }
    val hours = if (preset != CUSTOM) preset else {
        val amount = customAmount.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
        if (customDays) amount * 24 else amount
    }
    GBottomSheet(onDismiss = onDismiss, title = "Invite someone") {
        Text("What can they do?", style = EnablitTypographyV2.titleSmall, color = c.text)
        GSegmented(inviteRoles, role, { role = it })
        Text(
            when (role) {
                VaultRole.Viewer -> "They can look at and download files."
                VaultRole.Editor -> "They can look at, download and add files."
                VaultRole.Manager -> "They can do everything: add, rename and delete."
                VaultRole.Owner -> "Everything, like you."
            },
            style = EnablitTypographyV2.bodySmall,
            color = c.text2
        )
        Text("How long does the link work?", style = EnablitTypographyV2.titleSmall, color = c.text)
        GSegmented(listOf(1 to "1 hour", 6 to "6 hours", 24 to "1 day"), preset, { preset = it })
        GSegmented(listOf(168 to "7 days", 720 to "30 days", CUSTOM to "Other"), preset, { preset = it })
        if (preset == CUSTOM) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                GTextField(
                    value = customAmount,
                    onValueChange = { v -> customAmount = v.filter(Char::isDigit).take(4) },
                    label = "How many",
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                GSegmented(listOf(false to "Hours", true to "Days"), customDays, { customDays = it }, Modifier.weight(1f))
            }
        }
        Text("The link works for ${inviteDuration(hours)}.", style = EnablitTypographyV2.bodySmall, color = c.text2)
        GButton("Make invite link", { onCreate(role, hours) }, style = GButtonStyle.Primary, icon = Lucide.Share2, fullWidth = true)
    }
}
