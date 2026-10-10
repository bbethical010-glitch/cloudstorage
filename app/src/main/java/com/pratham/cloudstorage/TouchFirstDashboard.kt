package com.pratham.cloudstorage

import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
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
) {
    var activeTab by rememberSaveable { mutableStateOf(TouchTab.Home) }
    var showLogs by rememberSaveable { mutableStateOf(false) }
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
                        onOpenLogs = { showLogs = true }
                    )
                    TouchTab.Files -> FilesScreen(
                        selectedUri = selectedUri,
                        onSelectFolder = onSelectFolder,
                        onScanDocument = onScanDocument,
                        onScanQr = onScanQr
                    )
                    TouchTab.Transfers -> TransfersScreen(
                        tunnelStatus = tunnelStatus,
                        cpu = cpu,
                        memory = memory,
                        ping = ping,
                        io = io,
                        recentEvents = recentEvents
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
    NavigationBar(
        containerColor = ESCColors.Canvas,
        contentColor = ESCColors.DarkChambers,
        modifier = Modifier
            .fillMaxWidth()
            .border(BorderStroke(2.dp, ESCColors.DarkChambers))
    ) {
        val items = listOf(
            TouchTab.Home to Icons.Filled.Home,
            TouchTab.Files to Icons.Filled.Folder,
            TouchTab.Transfers to Icons.Filled.Send,
            TouchTab.Shared to Icons.Filled.Share,
            TouchTab.Settings to Icons.Filled.Settings
        )

        items.forEach { (tab, icon) ->
            NavigationBarItem(
                selected = activeTab == tab,
                onClick = { onTabChange(tab) },
                alwaysShowLabel = true,
                icon = { androidx.compose.material3.Icon(icon, contentDescription = tab.label) },
                label = { Text(tab.label) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = ESCColors.DarkChambers,
                    selectedTextColor = ESCColors.DarkChambers,
                    unselectedIconColor = ESCColors.DarkChambers.copy(alpha = 0.72f),
                    unselectedTextColor = ESCColors.DarkChambers.copy(alpha = 0.72f),
                    indicatorColor = ESCColors.PrimaryCTA
                )
            )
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
                    if (isNodeStarting) "Starting the node and validating its local services…"
                    else if (selectedUri != null) "Storage ready. Launch the node when you are."
                    else "Pick a storage folder before starting the node.",
                    style = MaterialTheme.typography.bodyMedium
                )
                StatePill(
                    label = when {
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
                OutlinedButton(onClick = onOpenLogs, modifier = Modifier.fillMaxWidth()) {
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
                    MetricChip(label = "CPU", value = cpu, modifier = Modifier.weight(1f))
                    MetricChip(label = "RAM", value = memory, modifier = Modifier.weight(1f))
                    MetricChip(label = "Ping", value = ping, modifier = Modifier.weight(1f))
                }
                MetricChip(label = "I/O", value = io, modifier = Modifier.fillMaxWidth())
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
                                background = ESCColors.PrimaryCTA.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(24.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(event.action.name.replace("_", " "), style = MaterialTheme.typography.titleMedium)
                                    Text(event.path.takeLast(36), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
private fun FilesScreen(
    selectedUri: Uri?,
    onSelectFolder: () -> Unit,
    onScanDocument: () -> Unit,
    onScanQr: () -> Unit,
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
                Text("Files", style = MaterialTheme.typography.headlineSmall)
                AnimatedVisibility(
                    visible = selectedUri == null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Banner(text = "No folder selected for browsing.")
                }
                AnimatedVisibility(
                    visible = selectedUri != null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Banner(text = "Browsing ${selectedUri?.lastPathSegment ?: "storage"}")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onSelectFolder, modifier = Modifier.weight(1f)) { Text("Folder") }
                    Button(onClick = onScanDocument, modifier = Modifier.weight(1f)) { Text("Scan Doc") }
                }
                Button(onClick = onScanQr, modifier = Modifier.fillMaxWidth()) { Text("Scan QR") }
            }
        }
    }
}

@Composable
private fun TransfersScreen(
    tunnelStatus: String,
    cpu: String,
    memory: String,
    ping: String,
    io: String,
    recentEvents: List<AuditEvent>,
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
                Text("Transfers", style = MaterialTheme.typography.headlineSmall)
                AnimatedVisibility(
                    visible = tunnelStatus == TunnelStatus.Connecting.name || tunnelStatus == TunnelStatus.Reconnecting.name,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Banner(text = "Transfer stack is syncing…")
                }
                MetricChip(label = "CPU", value = cpu, modifier = Modifier.fillMaxWidth())
                MetricChip(label = "RAM", value = memory, modifier = Modifier.fillMaxWidth())
                MetricChip(label = "Ping", value = ping, modifier = Modifier.fillMaxWidth())
                MetricChip(label = "I/O", value = io, modifier = Modifier.fillMaxWidth())
            }
        }

        TouchCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Queue", style = MaterialTheme.typography.titleLarge)
                AnimatedVisibility(
                    visible = recentEvents.isEmpty(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Banner(text = "No queued transfers right now.")
                }
                AnimatedVisibility(
                    visible = recentEvents.isNotEmpty(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        recentEvents.take(5).forEach { event ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(BorderStroke(2.dp, ESCColors.DarkChambers), RoundedCornerShape(20.dp))
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(event.action.name.replace("_", " "), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(event.status.name)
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
    val transition = androidx.compose.animation.core.updateTransition(targetState = isRunning, label = "bonfire_state")
    val borderGlow by transition.animateFloat(label = "borderGlow") { if (it) 1f else 0f }
    val fillLift by animateFloatAsState(targetValue = if (isRunning) 1f else 0f, label = "fillLift")
    val infinite = rememberInfiniteTransition(label = "ember_loop")
    val emberPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(tween(2600)),
        label = "emberPhase"
    )

    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(shape)
            .pointerInput(enabled, isRunning) {
                detectTapGestures(onTap = { if (enabled) onClick() })
            }
            .border(BorderStroke(2.dp, ESCColors.DarkChambers), shape)
    ) {
        Canvas(
            modifier = Modifier.fillMaxSize()
        ) {
            val inset = 12.dp.toPx()
            val buttonHeight = 112.dp.toPx()
            val top = (size.height - buttonHeight) / 2f
            val left = inset
            val right = size.width - inset
            val bottom = top + buttonHeight
            val radius = 12.dp.toPx()
            val ember = Color(0xFFFFA946)
            val emberBright = Color(0xFFFFD89B)
            val smoke = Color(0xFFF0D7FF)
            val buttonFill = if (isRunning) {
                Brush.linearGradient(
                    listOf(
                        ESCColors.PrimaryCTA.copy(alpha = 0.96f),
                        ESCColors.Canvas,
                        Color(0xFFFFE0B8)
                    )
                )
            } else {
                Brush.linearGradient(listOf(ESCColors.PrimaryCTA, ESCColors.PrimaryCTA))
            }

            if (isRunning) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(ember.copy(alpha = 0.34f * borderGlow), ember.copy(alpha = 0.0f)),
                        center = Offset(size.width / 2f, top + buttonHeight / 2f),
                        radius = size.width * 0.58f
                    ),
                    radius = size.width * 0.58f,
                    center = Offset(size.width / 2f, top + buttonHeight / 2f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(smoke.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(size.width / 2f, top + 6.dp.toPx()),
                        radius = size.width * 0.42f
                    ),
                    radius = size.width * 0.42f,
                    center = Offset(size.width / 2f, top + 6.dp.toPx())
                )
            }

            drawRoundRect(
                brush = buttonFill,
                topLeft = Offset(left, top),
                size = Size(right - left, buttonHeight),
                cornerRadius = CornerRadius(radius, radius)
            )

            val borderColor = if (isRunning) emberBright.copy(alpha = 0.95f) else ESCColors.DarkChambers
            val borderStroke = 2.dp.toPx()
            drawRoundRect(
                color = borderColor,
                topLeft = Offset(left, top),
                size = Size(right - left, buttonHeight),
                cornerRadius = CornerRadius(radius, radius),
                style = Stroke(width = borderStroke)
            )

            if (isRunning) {
                val center = Offset(size.width / 2f, top + buttonHeight / 2f)
                repeat(8) { index ->
                    val step = index / 8f
                    val angle = emberPhase + step * (Math.PI * 2).toFloat()
                    val orbitX = center.x + cos(angle.toDouble()).toFloat() * (52.dp.toPx() + (index % 3) * 9.dp.toPx())
                    val orbitY = center.y + sin((angle * 1.2f).toDouble()).toFloat() * (18.dp.toPx() + (index % 4) * 4.dp.toPx())
                    val sparkRadius = 5.dp.toPx() + (index % 4) * 1.8f.dp.toPx()
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                emberBright.copy(alpha = 0.9f),
                                ember.copy(alpha = 0.3f),
                                Color.Transparent
                            ),
                            center = Offset(orbitX, orbitY),
                            radius = sparkRadius * 3f
                        ),
                        radius = sparkRadius * 3f,
                        center = Offset(orbitX, orbitY)
                    )
                    drawArc(
                        color = ember.copy(alpha = 0.45f),
                        startAngle = (index * 34f + emberPhase * 20f) % 360f,
                        sweepAngle = 52f,
                        useCenter = false,
                        topLeft = Offset(center.x - 42.dp.toPx(), center.y - 24.dp.toPx() + index * 1.5f),
                        size = Size(84.dp.toPx(), 48.dp.toPx()),
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            val title = if (isRunning) "Node Running" else "Start Node"
            val subtitle = if (enabled) {
                if (isRunning) "Bonfire active" else "Tap to launch the node"
            } else {
                "Select storage first"
            }
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ESCColors.DarkChambers.toArgb()
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                textSize = 24.sp.toPx()
            }
            val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ESCColors.DarkChambers.copy(alpha = 0.78f).toArgb()
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                textSize = 14.sp.toPx()
            }
            val titleMetrics = titlePaint.fontMetrics
            val subtitleMetrics = subtitlePaint.fontMetrics
            val titleBaseline = top + 36.dp.toPx() - titleMetrics.ascent
            val subtitleBaseline = titleBaseline + (titleMetrics.descent - titleMetrics.ascent) + 10.dp.toPx() - subtitleMetrics.ascent
            drawContext.canvas.nativeCanvas.drawText(title, size.width / 2f, titleBaseline, titlePaint)
            drawContext.canvas.nativeCanvas.drawText(subtitle, size.width / 2f, subtitleBaseline, subtitlePaint)
        }
    }
}

@Composable
private fun TouchCard(
    modifier: Modifier = Modifier,
    background: Color = ESCColors.Canvas,
    shape: RoundedCornerShape = RoundedCornerShape(32.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = background),
        border = BorderStroke(2.dp, ESCColors.DarkChambers),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
private fun Banner(
    text: String,
    accent: Color = ESCColors.PrimaryCTA,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(BorderStroke(2.dp, ESCColors.DarkChambers), RoundedCornerShape(24.dp))
            .background(accent.copy(alpha = 0.42f), RoundedCornerShape(24.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = text)
    }
}

@Composable
private fun StatePill(label: String, accent: Color) {
    Row(
        modifier = Modifier
            .border(BorderStroke(2.dp, ESCColors.DarkChambers), RoundedCornerShape(9999.dp))
            .background(accent.copy(alpha = 0.36f), RoundedCornerShape(9999.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge)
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
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = ESCColors.PrimaryCTA.copy(alpha = 0.42f)),
        border = BorderStroke(2.dp, ESCColors.DarkChambers),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}
