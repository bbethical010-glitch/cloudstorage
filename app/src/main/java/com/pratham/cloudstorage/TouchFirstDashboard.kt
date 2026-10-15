package com.pratham.cloudstorage

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui.components.*
import com.pratham.cloudstorage.ui.theme.*

private enum class TouchTab(val label: String) {
    Home("Home"),
    Files("Files"),
    Transfers("Transfers"),
    Shared("Shared"),
    Remote("Remote"),
    Settings("Settings")
}

@Composable
fun TouchFirstDashboard(
    isNodeRunning: Boolean,
    isNodeStarting: Boolean,
    selectedUri: Uri?,
    shareCode: String,
    relayBaseUrl: String,
    tunnelStatus: String,
    cpu: String,
    memory: String,
    ping: String,
    io: String,
    recentEvents: List<AuditEvent>,
    guestAccessEnabled: Boolean,
    memoryMode: String,
    onToggleNode: () -> Unit,
    onSelectFolder: () -> Unit,
    onUpdateRelayBaseUrl: (String) -> Unit,
    onToggleGuestAccess: (Boolean) -> Unit,
    onSetMemoryMode: (String) -> Unit,
    onResetPassword: () -> Unit,
    onShareInvite: (VaultRole) -> Unit,
    onScanDocument: () -> Unit,
    onScanQr: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenNotifications: () -> Unit,
    nodeStatus: NodeStatus = if (isNodeStarting) NodeStatus.STARTING else if (isNodeRunning) NodeStatus.ACTIVE else NodeStatus.STOPPED,
    openTransfersRequest: Long = 0L,
    remoteSnapshot: RemoteClientSnapshot = RemoteClientSnapshot(),
    onConnectRemote: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onDisconnectRemote: () -> Unit = {},
    onRefreshRemoteFiles: () -> Unit = {},
) {
    var activeTab by rememberSaveable { mutableStateOf(TouchTab.Home) }
    var showLogs by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(openTransfersRequest) {
        if (openTransfersRequest > 0) {
            activeTab = TouchTab.Transfers
            showLogs = false
        }
    }

    if (showLogs) {
        DiagnosticsScreen(onBack = { showLogs = false })
        return
    }

    Scaffold(
        containerColor = Canvas,
        bottomBar = {
            TouchBottomBar(activeTab = activeTab, onTabChange = { activeTab = it })
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (activeTab) {
                TouchTab.Home -> HomeScreen(
                    isNodeRunning = isNodeRunning,
                    isNodeStarting = isNodeStarting,
                    selectedUri = selectedUri,
                    shareCode = shareCode,
                    tunnelStatus = tunnelStatus,
                    cpu = cpu,
                    memory = memory,
                    ping = ping,
                    io = io,
                    recentEvents = recentEvents,
                    onToggleNode = onToggleNode,
                    onSelectFolder = onSelectFolder,
                    nodeStatus = nodeStatus,
                    onOpenLogs = { showLogs = true },
                    onNavigateToFiles = { activeTab = TouchTab.Files },
                    onNavigateToTransfers = { activeTab = TouchTab.Transfers }
                )
                TouchTab.Files -> NativeFilesScreen(
                    selectedUri = selectedUri,
                    onSelectFolder = onSelectFolder,
                    onScanDocument = onScanDocument,
                    onScanQr = onScanQr,
                    onExit = { activeTab = TouchTab.Home }
                )
                TouchTab.Transfers -> NativeTransfersScreen(
                    onExit = { activeTab = TouchTab.Home }
                )
                TouchTab.Shared -> SharedScreen(
                    shareCode = shareCode,
                    relayBaseUrl = relayBaseUrl,
                    onShareInvite = onShareInvite,
                    onScanQr = onScanQr
                )
                TouchTab.Remote -> RemoteAccessScreen(
                    snapshot = remoteSnapshot,
                    onConnect = onConnectRemote,
                    onDisconnect = onDisconnectRemote,
                    onRefreshFiles = onRefreshRemoteFiles
                )
                TouchTab.Settings -> SettingsScreen(
                    relayBaseUrl = relayBaseUrl,
                    guestAccessEnabled = guestAccessEnabled,
                    memoryMode = memoryMode,
                    onUpdateRelayBaseUrl = onUpdateRelayBaseUrl,
                    onToggleGuestAccess = onToggleGuestAccess,
                    onSetMemoryMode = onSetMemoryMode,
                    onResetPassword = onResetPassword,
                    onOpenBattery = onOpenBattery,
                    onOpenNotifications = onOpenNotifications,
                    onOpenLogs = { showLogs = true }
                )
            }
        }
    }
}

// ── Neo-Bauhaus Bottom Navigation Bar ──
@Composable
private fun TouchBottomBar(
    activeTab: TouchTab,
    onTabChange: (TouchTab) -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(BorderStroke(1.dp, BorderDefault)),
        color = Surface,
        tonalElevation = 0.dp
    ) {
        NavigationBar(
            containerColor = Surface,
            contentColor = Ink,
            modifier = Modifier.fillMaxWidth(),
            tonalElevation = 0.dp
        ) {
            val items = listOf(
                TouchTab.Home to Icons.Filled.Home,
                TouchTab.Files to Icons.Filled.Folder,
                TouchTab.Transfers to Icons.Filled.Send,
                TouchTab.Shared to Icons.Filled.Share,
                TouchTab.Remote to Icons.Filled.Cloud,
                TouchTab.Settings to Icons.Filled.Settings
            )

            items.forEach { (tab, icon) ->
                val selected = activeTab == tab
                NavigationBarItem(
                    selected = selected,
                    onClick = { onTabChange(tab) },
                    alwaysShowLabel = true,
                    icon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = tab.label,
                            modifier = Modifier.size(22.dp)
                        )
                    },
                    label = {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Midnight,
                        selectedTextColor = Midnight,
                        unselectedIconColor = InkSecondary,
                        unselectedTextColor = InkSecondary,
                        indicatorColor = IceBlue
                    )
                )
            }
        }
    }
}

// ── Neo-Bauhaus Home / Dashboard Screen ──
@Composable
private fun HomeScreen(
    isNodeRunning: Boolean,
    isNodeStarting: Boolean,
    selectedUri: Uri?,
    shareCode: String,
    tunnelStatus: String,
    cpu: String,
    memory: String,
    ping: String,
    io: String,
    recentEvents: List<AuditEvent>,
    onToggleNode: () -> Unit,
    onSelectFolder: () -> Unit,
    onOpenLogs: () -> Unit,
    nodeStatus: NodeStatus,
    onNavigateToFiles: () -> Unit,
    onNavigateToTransfers: () -> Unit
) {
    val scrollState = rememberScrollState()
    val clipboard = LocalClipboardManager.current
    var copiedConnectCode by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // App Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Easy Storage Cloud",
                    style = MaterialTheme.typography.headlineLarge,
                    color = Ink,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Your files, your phone",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSecondary
                )
            }

            // Connection Status Dot + Badge
            val statusLabel = when {
                isNodeStarting -> "Starting…"
                !isNodeRunning -> "Cloud is Off"
                tunnelStatus == "Connected" -> "Direct Connection (fast)"
                tunnelStatus == "Connecting" || tunnelStatus == "Reconnecting" -> "Connecting…"
                else -> "Backup Connection"
            }
            val statusColor = when {
                !isNodeRunning -> InkSubtle
                tunnelStatus == "Connected" -> FreshMint
                isNodeStarting || tunnelStatus == "Connecting" -> Amber
                else -> FreshMint
            }
            ESCStatusBadge(label = statusLabel, color = statusColor)
        }

        // Hero Cloud Toggle Card
        ESCHeroCloudToggle(
            isRunning = isNodeRunning,
            isStarting = isNodeStarting,
            enabled = selectedUri != null,
            onClick = onToggleNode
        )

        // Storage Folder Banner (if not selected)
        if (selectedUri == null) {
            ESCCard(
                backgroundColor = IceBlue.copy(alpha = 0.4f),
                borderColor = IceBlueDark
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Choose your folder",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Midnight
                        )
                        Text(
                            text = "Pick the folder on your phone to store files.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    ESCButton(
                        text = "Pick Folder",
                        onClick = onSelectFolder
                    )
                }
            }
        }

        // Connect Code Card (Clean Bauhaus Geometric Container)
        if (shareCode.isNotBlank()) {
            ESCCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Connect Code",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink
                        )
                        Text(
                            text = "Use this code to connect from your laptop or another phone",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = shareCode.chunked(4).take(4).joinToString("-") + "…",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = Midnight
                        )
                    }
                    ESCSecondaryButton(
                        text = if (copiedConnectCode) "Copied!" else "Copy Code",
                        onClick = {
                            clipboard.setText(AnnotatedString(shareCode))
                            copiedConnectCode = true
                        }
                    )
                }
            }
        }

        // Quick Stats Grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ESCCard(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                onClick = onNavigateToFiles
            ) {
                Icon(
                    imageVector = Icons.Filled.Folder,
                    contentDescription = null,
                    tint = Midnight,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Your Files",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink
                )
                Text(
                    text = if (selectedUri != null) "Ready to browse" else "Select a folder",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }

            ESCCard(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                onClick = onNavigateToTransfers
            ) {
                Icon(
                    imageVector = Icons.Filled.Send,
                    contentDescription = null,
                    tint = FreshMint,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Transfers",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink
                )
                Text(
                    text = "View live progress",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
        }

        // System Health Section
        ESCCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "System Health",
                    style = MaterialTheme.typography.titleLarge,
                    color = Ink,
                    fontWeight = FontWeight.SemiBold
                )
                ESCGhostButton(
                    text = "View Logs",
                    onClick = onOpenLogs
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricItem(label = "CPU Usage", value = cpu, modifier = Modifier.weight(1f))
                MetricItem(label = "Memory", value = memory, modifier = Modifier.weight(1f))
                MetricItem(label = "Speed", value = io, modifier = Modifier.weight(1f))
            }
        }

        // Recent Activity Feed
        ESCCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent Activity",
                    style = MaterialTheme.typography.titleLarge,
                    color = Ink,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(Modifier.height(12.dp))

            if (recentEvents.isEmpty()) {
                Text(
                    text = "No recent activity yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSecondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    recentEvents.take(4).forEach { event ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = event.action.name.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Ink
                                )
                                Text(
                                    text = event.path.takeLast(32),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Divider(color = BorderLight, thickness = 1.dp)
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun MetricItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(ESCRadius.Medium))
            .background(Canvas)
            .padding(12.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = InkSecondary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ── Shared Screen (Invites & Roles in Plain Language) ──
@Composable
private fun SharedScreen(
    shareCode: String,
    relayBaseUrl: String,
    onShareInvite: (VaultRole) -> Unit,
    onScanQr: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var copiedCode by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(
            text = "Share Your Cloud",
            style = MaterialTheme.typography.headlineLarge,
            color = Ink,
            fontWeight = FontWeight.Bold
        )

        Text(
            text = "Invite friends or family to browse and download your files. You decide what they can do.",
            style = MaterialTheme.typography.bodyMedium,
            color = InkSecondary
        )

        // Your Connect Code Card
        ESCCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Your Connect Code",
                    style = MaterialTheme.typography.titleLarge,
                    color = Ink,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Share this address with someone who wants to connect to your phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(ESCRadius.Medium))
                        .background(Canvas)
                        .padding(16.dp)
                ) {
                    Text(
                        text = shareCode.ifBlank { "Not generated yet" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = Midnight
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ESCButton(
                        text = if (copiedCode) "Copied!" else "Copy Connect Code",
                        onClick = {
                            clipboard.setText(AnnotatedString(shareCode))
                            copiedCode = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                    ESCSecondaryButton(
                        text = "Scan QR",
                        onClick = onScanQr,
                        modifier = Modifier.weight(0.8f)
                    )
                }
            }
        }

        // Plain-Language Share Roles
        ESCCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = "Create an Invite Link",
                    style = MaterialTheme.typography.titleLarge,
                    color = Ink,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Pick the permission level for the person you're inviting:",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )

                RoleInviteRow(
                    role = VaultRole.Viewer,
                    title = "Can view & download",
                    description = "They can see your files and download them, but cannot change anything.",
                    onShare = { onShareInvite(VaultRole.Viewer) }
                )

                Divider(color = BorderLight, thickness = 1.dp)

                RoleInviteRow(
                    role = VaultRole.Editor,
                    title = "Can add files",
                    description = "They can upload new files and view existing ones.",
                    onShare = { onShareInvite(VaultRole.Editor) }
                )

                Divider(color = BorderLight, thickness = 1.dp)

                RoleInviteRow(
                    role = VaultRole.Manager,
                    title = "Can organize files",
                    description = "They can rename, move, and organize files in addition to adding them.",
                    onShare = { onShareInvite(VaultRole.Manager) }
                )

                Divider(color = BorderLight, thickness = 1.dp)

                RoleInviteRow(
                    role = VaultRole.Owner,
                    title = "Full control",
                    description = "They have complete access, including deleting files and managing settings.",
                    onShare = { onShareInvite(VaultRole.Owner) }
                )
            }
        }
    }
}

@Composable
private fun RoleInviteRow(
    role: VaultRole,
    title: String,
    description: String,
    onShare: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Ink
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )
        }
        Spacer(Modifier.width(12.dp))
        ESCSecondaryButton(
            text = "Share Link",
            onClick = onShare
        )
    }
}

// ── Remote Access Screen (Connect to Friend's Cloud in Plain Language) ──
@Composable
private fun RemoteAccessScreen(
    snapshot: RemoteClientSnapshot,
    onConnect: (String, String, String, String) -> Unit,
    onDisconnect: () -> Unit,
    onRefreshFiles: () -> Unit,
) {
    var nodeId by rememberSaveable { mutableStateOf("") }
    var relayUrl by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    val connected = snapshot.status == RemoteConnectionStatus.CONNECTED
    val busy = snapshot.status == RemoteConnectionStatus.CONNECTING || snapshot.status == RemoteConnectionStatus.AUTHENTICATING

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(
            text = "Connect to a Friend's Cloud",
            style = MaterialTheme.typography.headlineLarge,
            color = Ink,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Access files shared from another phone running Easy Storage Cloud.",
            style = MaterialTheme.typography.bodyMedium,
            color = InkSecondary
        )

        ESCCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val statusText = when (snapshot.status) {
                    RemoteConnectionStatus.CONNECTED -> "Connected"
                    RemoteConnectionStatus.CONNECTING -> "Connecting…"
                    RemoteConnectionStatus.AUTHENTICATING -> "Signing in…"
                    RemoteConnectionStatus.ERROR -> "Connection Failed"
                    else -> "Not Connected"
                }
                val statusColor = when (snapshot.status) {
                    RemoteConnectionStatus.CONNECTED -> FreshMint
                    RemoteConnectionStatus.ERROR -> AlertRed
                    else -> InkSecondary
                }
                ESCStatusBadge(label = statusText, color = statusColor)

                if (!snapshot.error.isNullOrBlank()) {
                    Text(
                        text = snapshot.error ?: "Unable to connect. Check the details and try again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AlertRed
                    )
                }

                OutlinedTextField(
                    value = nodeId,
                    onValueChange = { nodeId = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Friend's Connect Code") },
                    singleLine = true,
                    enabled = !busy && !connected,
                    shape = RoundedCornerShape(ESCRadius.Medium)
                )

                OutlinedTextField(
                    value = relayUrl,
                    onValueChange = { relayUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Relay Address (optional, uses default)") },
                    singleLine = true,
                    enabled = !busy && !connected,
                    shape = RoundedCornerShape(ESCRadius.Medium)
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Username") },
                    singleLine = true,
                    enabled = !busy && !connected,
                    shape = RoundedCornerShape(ESCRadius.Medium)
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Password") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !busy && !connected,
                    shape = RoundedCornerShape(ESCRadius.Medium)
                )

                if (connected) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ESCButton(
                            text = "Refresh Files",
                            onClick = onRefreshFiles,
                            modifier = Modifier.weight(1f)
                        )
                        ESCSecondaryButton(
                            text = "Disconnect",
                            onClick = onDisconnect,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    ESCButton(
                        text = if (busy) "Connecting…" else "Connect to Cloud",
                        onClick = { onConnect(nodeId, relayUrl, username, password) },
                        enabled = !busy && nodeId.isNotBlank() && username.isNotBlank() && password.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (connected) {
            ESCCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Shared Files",
                        style = MaterialTheme.typography.titleLarge,
                        color = Ink,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (snapshot.files.isEmpty()) {
                        Text(
                            text = "No files found in their shared folder yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary
                        )
                    } else {
                        snapshot.files.forEach { file ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = file.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = Ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (file.isDirectory) "Folder" else transferBytes(file.size),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkSecondary
                                    )
                                }
                            }
                            Divider(color = BorderLight, thickness = 1.dp)
                        }
                    }
                }
            }
        }
    }
}

// ── Settings Screen ──
@Composable
private fun SettingsScreen(
    relayBaseUrl: String,
    guestAccessEnabled: Boolean,
    memoryMode: String,
    onUpdateRelayBaseUrl: (String) -> Unit,
    onToggleGuestAccess: (Boolean) -> Unit,
    onSetMemoryMode: (String) -> Unit,
    onResetPassword: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenLogs: () -> Unit,
) {
    var relayDraft by rememberSaveable(relayBaseUrl) { mutableStateOf(relayBaseUrl) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineLarge,
            color = Ink,
            fontWeight = FontWeight.Bold
        )

        // Connection & Relay Card
        ESCCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Connection & Network",
                    style = MaterialTheme.typography.titleLarge,
                    color = Ink,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Your backup relay server allows connections when devices are on different Wi-Fi networks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
                OutlinedTextField(
                    value = relayDraft,
                    onValueChange = { relayDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Backup Relay Address") },
                    singleLine = true,
                    shape = RoundedCornerShape(ESCRadius.Medium)
                )
                ESCButton(
                    text = "Save Address",
                    onClick = { onUpdateRelayBaseUrl(relayDraft) }
                )
            }
        }

        // Permissions & Security Card
        ESCCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = "Security & Access",
                    style = MaterialTheme.typography.titleLarge,
                    color = Ink,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Guest Access",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink
                        )
                        Text(
                            text = "Allow view-only access without creating an individual account",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary
                        )
                    }
                    Switch(
                        checked = guestAccessEnabled,
                        onCheckedChange = onToggleGuestAccess,
                        colors = SwitchDefaults.colors(checkedThumbColor = FreshMint, checkedTrackColor = IceBlue)
                    )
                }

                Divider(color = BorderLight, thickness = 1.dp)

                Text(
                    text = "Phone Performance Mode",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Low", "Balanced", "High").forEach { mode ->
                        val selected = memoryMode.equals(mode, ignoreCase = true)
                        OutlinedButton(
                            onClick = { onSetMemoryMode(mode) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(ESCRadius.Medium),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selected) IceBlue else Surface,
                                contentColor = if (selected) Midnight else InkSecondary
                            ),
                            border = BorderStroke(1.dp, if (selected) Midnight else BorderDefault)
                        ) {
                            Text(mode, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }

                Divider(color = BorderLight, thickness = 1.dp)

                ESCSecondaryButton(
                    text = "Reset Cloud Password",
                    onClick = onResetPassword,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // System Permissions & Diagnostics Card
        ESCCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Device Optimizations",
                    style = MaterialTheme.typography.titleLarge,
                    color = Ink,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Keep your cloud running smoothly even when the screen is locked.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ESCSecondaryButton(
                        text = "Battery Settings",
                        onClick = onOpenBattery,
                        modifier = Modifier.weight(1f)
                    )
                    ESCSecondaryButton(
                        text = "Notifications",
                        onClick = onOpenNotifications,
                        modifier = Modifier.weight(1f)
                    )
                }

                Divider(color = BorderLight, thickness = 1.dp)

                ESCButton(
                    text = "View Logs & Diagnostics",
                    onClick = onOpenLogs,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
