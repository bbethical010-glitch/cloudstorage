package com.pratham.cloudstorage

import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.HeartBroken
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.ui.text.style.TextOverflow
import com.pratham.cloudstorage.ui.theme.ESCColors
import kotlin.math.cos
import kotlin.math.sin

private enum class TouchTab(val label: String) {
    Home("Home"),
    Files("Files"),
    Transfers("Transfers"),
    Remote("Remote"),
    Shared("Shared"),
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
    androidx.compose.runtime.LaunchedEffect(openTransfersRequest) {
        if (openTransfersRequest > 0) { activeTab = TouchTab.Transfers; showLogs = false }
    }
    if (showLogs) {
        DiagnosticsScreen(onBack = { showLogs = false })
        return
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = ESCColors.Canvas
    ) {
        androidx.compose.material3.Scaffold(
            containerColor = ESCColors.Canvas,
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
                        tunnelStatus = tunnelStatus,
                        cpu = cpu,
                        memory = memory,
                        ping = ping,
                        io = io,
                        recentEvents = recentEvents,
                        onToggleNode = onToggleNode,
                        onSelectFolder = onSelectFolder,
                        nodeStatus = nodeStatus,
                        onOpenLogs = { showLogs = true }
                    )
                    TouchTab.Files -> NativeFilesScreen(
                        selectedUri = selectedUri,
                        onSelectFolder = onSelectFolder,
                        onScanDocument = onScanDocument,
                        onScanQr = onScanQr,
                        onExit = { activeTab = TouchTab.Home }
                    )
                    TouchTab.Transfers -> NativeTransfersScreen(onExit = { activeTab = TouchTab.Home })
                    TouchTab.Remote -> RemoteAccessScreen(
                        snapshot = remoteSnapshot,
                        onConnect = onConnectRemote,
                        onDisconnect = onDisconnectRemote,
                        onRefreshFiles = onRefreshRemoteFiles
                    )
                    TouchTab.Shared -> SharedScreen(
                        shareCode = shareCode,
                        relayBaseUrl = relayBaseUrl,
                        onShareInvite = onShareInvite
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
}

@Composable
private fun TouchBottomBar(
    activeTab: TouchTab,
    onTabChange: (TouchTab) -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(BorderStroke(0.75.dp, ESCColors.AppleGlassBorder)),
        color = ESCColors.AppleGlassSurface.copy(alpha = 0.94f),
        tonalElevation = 8.dp
    ) {
        NavigationBar(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            modifier = Modifier.fillMaxWidth(),
            tonalElevation = 0.dp
        ) {
            val items = listOf(
                TouchTab.Home to Icons.Filled.Home,
                TouchTab.Files to Icons.Filled.Folder,
                TouchTab.Transfers to Icons.Filled.Send,
                TouchTab.Remote to Icons.Filled.Cloud,
                TouchTab.Shared to Icons.Filled.Share,
                TouchTab.Settings to Icons.Filled.Settings
            )

            items.forEach { (tab, icon) ->
                val selected = activeTab == tab
                NavigationBarItem(
                    selected = selected,
                    onClick = { onTabChange(tab) },
                    alwaysShowLabel = true,
                    icon = { androidx.compose.material3.Icon(icon, contentDescription = tab.label) },
                    label = {
                        Text(
                            tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.White,
                        selectedTextColor = Color.White,
                        unselectedIconColor = ESCColors.AppleTextSecondary,
                        unselectedTextColor = ESCColors.AppleTextSecondary,
                        indicatorColor = ESCColors.AppleSystemBlue
                    )
                )
            }
        }
    }
}

@Composable
private fun HomeScreen(
    isNodeRunning: Boolean,
    isNodeStarting: Boolean,
    selectedUri: Uri?,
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
) {
    val scrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TouchCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Easy Storage Cloud", style = MaterialTheme.typography.headlineSmall)
                Text(
                    if (nodeStatus == NodeStatus.STOPPING) "Stopping local services and transfers…"
                    else if (nodeStatus == NodeStatus.ERROR) "Node stopped after an error or platform timeout. Check View logs before restarting."
                    else if (isNodeStarting) "Starting the node and validating its local services…"
                    else if (isNodeRunning) "Local service running. Relay connectivity is shown separately below."
                    else if (selectedUri != null) "Storage ready. Launch the node when you are."
                    else "Pick a storage folder before starting the node.",
                    style = MaterialTheme.typography.bodyMedium
                )
                StatePill(
                    label = when {
                        nodeStatus == NodeStatus.STOPPING -> "Stopping"
                        nodeStatus == NodeStatus.ERROR -> "Error"
                        isNodeStarting -> "Starting"
                        isNodeRunning -> "Running"
                        else -> "Idle"
                    },
                    accent = if (isNodeRunning) ESCColors.Success else ESCColors.Warning
                )
                BonfireStartButton(
                    isRunning = isNodeRunning || isNodeStarting,
                    enabled = selectedUri != null && !isNodeStarting,
                    onClick = onToggleNode
                )
                if (selectedUri == null) {
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("No storage folder selected.", style = MaterialTheme.typography.bodyMedium)
                            Button(onClick = onSelectFolder) { Text("Choose Folder") }
                        }
                    }
                }
            }
        }

        TouchCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Node health", style = MaterialTheme.typography.titleLarge)
                OutlinedButton(onClick = onOpenLogs, modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)) {
                    Text("View logs")
                }
                AnimatedVisibility(
                    visible = tunnelStatus == TunnelStatus.Connecting.name || tunnelStatus == TunnelStatus.Reconnecting.name,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Banner(text = "Connecting to relay…")
                }
                AnimatedVisibility(
                    visible = tunnelStatus == TunnelStatus.Error.name,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Banner(text = "Relay error. Check network or endpoint.", accent = ESCColors.Warning)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricChip(label = "App CPU", value = cpu, modifier = Modifier.weight(1f))
                    MetricChip(label = "App RAM", value = memory, modifier = Modifier.weight(1f))
                    MetricChip(label = "Health HTTP", value = ping, modifier = Modifier.weight(1f))
                }
                MetricChip(label = "App network", value = io, modifier = Modifier.fillMaxWidth())
                Text("CPU is sampled process usage (100% = one core). RAM is process PSS; network is app UID traffic, not disk I/O. Health HTTP is the last relay health-check duration.", style = MaterialTheme.typography.bodySmall)
            }
        }

        TouchCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Recent activity", style = MaterialTheme.typography.titleLarge)
                AnimatedVisibility(
                    visible = recentEvents.isEmpty(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Banner(text = "No recent activity yet.")
                }
                AnimatedVisibility(
                    visible = recentEvents.isNotEmpty(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        recentEvents.take(4).forEach { event ->
                            TouchCard(
                                background = ESCColors.AppleGlassCard,
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(event.action.name.replace("_", " "), style = MaterialTheme.typography.titleMedium, color = Color.White)
                                    Text(event.path.takeLast(36), maxLines = 1, overflow = TextOverflow.Ellipsis, color = ESCColors.AppleTextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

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
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TouchCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Remote access", style = MaterialTheme.typography.headlineSmall)
                Text("Connect this Android app to another Easy Storage Cloud node. The node ID is a public address; authentication still happens on the remote node.")
                StatePill(
                    label = snapshot.status.name,
                    accent = when (snapshot.status) {
                        RemoteConnectionStatus.CONNECTED -> ESCColors.AppleSystemGreen
                        RemoteConnectionStatus.ERROR -> ESCColors.AppleSystemRed
                        else -> ESCColors.AppleSystemIndigo
                    }
                )
                if (!snapshot.error.isNullOrBlank()) {
                    Banner(snapshot.error, MaterialTheme.colorScheme.errorContainer)
                }
                OutlinedTextField(
                    value = nodeId,
                    onValueChange = { nodeId = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Remote node ID (64 hex characters)") },
                    singleLine = true,
                    enabled = !busy && !connected
                )
                OutlinedTextField(
                    value = relayUrl,
                    onValueChange = { relayUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Relay endpoint (HTTPS)") },
                    singleLine = true,
                    enabled = !busy && !connected
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Remote username") },
                    singleLine = true,
                    enabled = !busy && !connected
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Remote password") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !busy && !connected
                )
                if (connected) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = onRefreshFiles, modifier = Modifier.weight(1f)) { Text("Refresh files") }
                        OutlinedButton(onClick = onDisconnect, modifier = Modifier.weight(1f)) { Text("Disconnect") }
                    }
                } else {
                    Button(
                        onClick = { onConnect(nodeId, relayUrl, username, password) },
                        enabled = !busy && nodeId.isNotBlank() && relayUrl.isNotBlank() && username.isNotBlank() && password.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (busy) "Connecting…" else "Connect remote node") }
                }
            }
        }

        if (connected) {
            TouchCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Remote root", style = MaterialTheme.typography.titleLarge)
                    if (snapshot.files.isEmpty()) {
                        Text("No files returned yet. Select Refresh files to query the authenticated remote root.")
                    } else {
                        snapshot.files.forEach { file ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(file.path, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(if (file.isDirectory) "Folder" else transferBytes(file.size), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedScreen(
    shareCode: String,
    relayBaseUrl: String,
    onShareInvite: (VaultRole) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TouchCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Shared", style = MaterialTheme.typography.headlineSmall)
                Banner(text = "Share code: $shareCode")
                Banner(text = "Relay: ${relayBaseUrl.ifBlank { "Not configured" }}")
            }
        }

        TouchCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Invite roles", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { onShareInvite(VaultRole.Viewer) }, modifier = Modifier.weight(1f)) { Text("Viewer") }
                    Button(onClick = { onShareInvite(VaultRole.Editor) }, modifier = Modifier.weight(1f)) { Text("Editor") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { onShareInvite(VaultRole.Manager) }, modifier = Modifier.weight(1f)) { Text("Manager") }
                    Button(onClick = { onShareInvite(VaultRole.Owner) }, modifier = Modifier.weight(1f)) { Text("Owner") }
                }
            }
        }
    }
}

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
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TouchCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Settings", style = MaterialTheme.typography.headlineSmall)
                OutlinedButton(onClick = onOpenLogs, modifier = Modifier.fillMaxWidth()) {
                    Text("Logs & diagnostics")
                }
                OutlinedTextField(
                    value = relayDraft,
                    onValueChange = { relayDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Relay endpoint") },
                    singleLine = true
                )
                Button(onClick = { onUpdateRelayBaseUrl(relayDraft) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Update relay")
                }
            }
        }

        TouchCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Node controls", style = MaterialTheme.typography.titleLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Guest access")
                    androidx.compose.material3.Switch(
                        checked = guestAccessEnabled,
                        onCheckedChange = onToggleGuestAccess
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onSetMemoryMode("Low") },
                        modifier = Modifier.weight(1f)
                    ) { Text("Low") }
                    OutlinedButton(
                        onClick = { onSetMemoryMode("Balanced") },
                        modifier = Modifier.weight(1f)
                    ) { Text("Balanced") }
                    OutlinedButton(
                        onClick = { onSetMemoryMode("High") },
                        modifier = Modifier.weight(1f)
                    ) { Text("High") }
                }
                Text("Current memory mode: $memoryMode")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onOpenBattery, modifier = Modifier.weight(1f)) { Text("Battery") }
                    Button(onClick = onOpenNotifications, modifier = Modifier.weight(1f)) { Text("Notifications") }
                }
                Button(onClick = onResetPassword, modifier = Modifier.fillMaxWidth()) {
                    Text("Reset password")
                }
            }
        }
    }
}

@Composable
private fun BonfireStartButton(
    isRunning: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse_loop")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    val shape = RoundedCornerShape(22.dp)
    val containerBrush = when {
        isRunning -> Brush.horizontalGradient(
            colors = listOf(
                Color(0xFF0F5B38),
                Color(0xFF137A4B),
                Color(0xFF0D6E5A)
            )
        )
        enabled -> Brush.horizontalGradient(
            colors = listOf(
                ESCColors.AppleSystemBlue,
                Color(0xFF0066CC),
                ESCColors.AppleSystemIndigo
            )
        )
        else -> Brush.horizontalGradient(
            colors = listOf(
                Color(0x22FFFFFF),
                Color(0x14FFFFFF)
            )
        )
    }

    val borderColor = when {
        isRunning -> ESCColors.AppleSystemGreen.copy(alpha = 0.6f * pulseAlpha + 0.2f)
        enabled -> ESCColors.AppleSystemBlue.copy(alpha = 0.5f)
        else -> ESCColors.AppleGlassBorder
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(116.dp)
            .clip(shape)
            .background(containerBrush)
            .border(BorderStroke(1.5.dp, borderColor), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = if (enabled) 0.18f else 0.08f))
                    .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (isRunning) {
                    Canvas(modifier = Modifier.size(24.dp)) {
                        drawCircle(
                            color = Color(0xFF30D158).copy(alpha = pulseAlpha),
                            radius = size.minDimension / 2f * pulseScale
                        )
                        drawCircle(
                            color = Color.White,
                            radius = size.minDimension / 4f
                        )
                    }
                } else {
                    androidx.compose.material3.Icon(
                        imageVector = if (enabled) Icons.Filled.Bolt else Icons.Filled.Storage,
                        contentDescription = null,
                        tint = if (enabled) Color.White else ESCColors.AppleTextSecondary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = if (isRunning) "Node Running" else "Start Node",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (enabled || isRunning) Color.White else ESCColors.AppleTextSecondary
                )
                Text(
                    text = when {
                        !enabled -> "Select storage folder first"
                        isRunning -> "Local server active • Serving files & relay"
                        else -> "Tap to launch server & relay network"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled || isRunning) Color.White.copy(alpha = 0.84f) else ESCColors.AppleTextTertiary
                )
            }
        }
    }
}

@Composable
private fun TouchCard(
    modifier: Modifier = Modifier,
    background: Color = ESCColors.AppleGlassSurface,
    shape: RoundedCornerShape = RoundedCornerShape(22.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = background),
        border = BorderStroke(1.dp, ESCColors.AppleGlassBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp), content = content)
    }
}

@Composable
private fun Banner(
    text: String,
    accent: Color = ESCColors.AppleSystemBlue,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(BorderStroke(1.dp, accent.copy(alpha = 0.32f)), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(9999.dp))
                .background(accent)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White
        )
    }
}

@Composable
private fun StatePill(label: String, accent: Color) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(9999.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(BorderStroke(1.dp, accent.copy(alpha = 0.32f)), RoundedCornerShape(9999.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(9999.dp))
                .background(accent)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
    }
}

@Composable
private fun MetricChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = ESCColors.AppleGlassCard),
        border = BorderStroke(1.dp, ESCColors.AppleGlassBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = ESCColors.AppleTextSecondary
            )
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = ESCColors.AppleTextPrimary
            )
        }
    }
}
