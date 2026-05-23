package com.pratham.cloudstorage

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui.theme.*

// ─── Design tokens (matching app theme) ──────────────────────────────────────
private val BgDeep       = Color(0xFF060A14)
private val BgPrimary    = Color(0xFF0B1220)
private val BgSurface    = Color(0xFF111827)
private val BgCard       = Color(0xFF161E2E)
private val BgElevated   = Color(0xFF1C2742)
private val BorderDefault = Color(0xFF1E293B)
private val BorderActive  = Color(0xFF2563EB)
private val AccentBlue    = Color(0xFF3B82F6)
private val AccentGreen   = Color(0xFF22C55E)
private val AccentAmber   = Color(0xFFF59E0B)
private val AccentRed     = Color(0xFFEF4444)
private val AccentPurple  = Color(0xFFA855F7)
private val TextW         = Color(0xFFE5E7EB)
private val TextMuted     = Color(0xFF94A3B8)
private val TextDim       = Color(0xFF64748B)
private val FolderGold    = Color(0xFFFBBF24)

// ─── Root ────────────────────────────────────────────────────────────────────
@Composable
fun RemoteVaultScreen(
    viewModel: RemoteVaultViewModel,
    modifier: Modifier = Modifier
) {
    val status by viewModel.connectionStatus.collectAsState()
    val shareCode by viewModel.shareCode.collectAsState()
    val password by viewModel.password.collectAsState()
    val username by viewModel.username.collectAsState()
    val files by viewModel.remoteFiles.collectAsState()
    val currentPath by viewModel.currentPath.collectAsState()
    val error by viewModel.error.collectAsState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BgDeep)
    ) {
        AnimatedContent(
            targetState = status,
            transitionSpec = {
                fadeIn(tween(300)) + slideInVertically { it / 10 } togetherWith
                    fadeOut(tween(200))
            },
            label = "vault-content"
        ) { currentStatus ->
            when (currentStatus) {
                RemoteConnectionStatus.IDLE,
                RemoteConnectionStatus.CONNECTING,
                RemoteConnectionStatus.AUTHENTICATING,
                RemoteConnectionStatus.ERROR -> {
                    ConnectScreen(
                        shareCode = shareCode,
                        onShareCodeChange = { viewModel.updateShareCode(it) },
                        username = username,
                        onUsernameChange = { viewModel.updateUsername(it) },
                        password = password,
                        onPasswordChange = { viewModel.updatePassword(it) },
                        onConnect = { viewModel.connect() },
                        status = currentStatus,
                        error = error
                    )
                }
                RemoteConnectionStatus.CONNECTED -> {
                    FileExplorerScreen(
                        shareCode = shareCode,
                        path = currentPath,
                        files = files,
                        getFileProgress = { viewModel.getFileProgress(it) },
                        onFileClick = { file ->
                            if (file.isDirectory) viewModel.navigateTo(file.path)
                            else viewModel.downloadFile(file)
                        },
                        onBackClick = {
                            val parent = currentPath.substringBeforeLast("/", "")
                            viewModel.navigateTo(parent)
                        },
                        onRefresh = { viewModel.navigateTo(currentPath) },
                        onDisconnect = { viewModel.disconnect() }
                    )
                }
                RemoteConnectionStatus.DISCONNECTED -> {
                    // Will fall through to IDLE on next recomposition
                }
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// CONNECTION SCREEN
// ═════════════════════════════════════════════════════════════════════════════
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectScreen(
    shareCode: String,
    onShareCodeChange: (String) -> Unit,
    username: String,
    onUsernameChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    onConnect: () -> Unit,
    status: RemoteConnectionStatus,
    error: String?
) {
    val isConnecting = status == RemoteConnectionStatus.CONNECTING ||
            status == RemoteConnectionStatus.AUTHENTICATING
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 24.dp)
            .padding(top = 48.dp, bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // ── Animated radar icon ──
        ConnectionRadar(isConnecting = isConnecting)

        Spacer(modifier = Modifier.height(24.dp))

        // ── Title ──
        Text(
            text = "Remote Vault",
            style = TextStyle(
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = TextW,
                letterSpacing = (-0.5).sp
            )
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Connect securely via peer-to-peer",
            style = TextStyle(
                fontSize = 14.sp,
                color = TextMuted,
                textAlign = TextAlign.Center
            )
        )

        Spacer(modifier = Modifier.height(32.dp))

        // ── Connection status steps (visible during connection) ──
        AnimatedVisibility(
            visible = isConnecting,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            ConnectionSteps(status = status)
        }

        // ── Form fields ──
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = BgSurface),
            shape = RoundedCornerShape(16.dp),
            border = CardDefaults.outlinedCardBorder().takeIf { false }
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // ShareCode
                Text(
                    text = "SHARE CODE",
                    style = TextStyle(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextDim,
                        letterSpacing = 1.sp,
                        fontFamily = FontFamily.Monospace
                    )
                )
                OutlinedTextField(
                    value = shareCode,
                    onValueChange = onShareCodeChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("e.g. A1B2C", color = TextDim) },
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextW,
                        textAlign = TextAlign.Center,
                        letterSpacing = 4.sp
                    ),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentBlue,
                        unfocusedBorderColor = BorderDefault,
                        cursorColor = AccentBlue,
                        focusedContainerColor = BgCard,
                        unfocusedContainerColor = BgCard
                    ),
                    enabled = !isConnecting
                )

                Spacer(modifier = Modifier.height(4.dp))

                // Username
                Text(
                    text = "USERNAME",
                    style = TextStyle(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextDim,
                        letterSpacing = 1.sp,
                        fontFamily = FontFamily.Monospace
                    )
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = onUsernameChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("admin", color = TextDim) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Person, null, tint = TextDim, modifier = Modifier.size(20.dp))
                    },
                    textStyle = TextStyle(fontSize = 15.sp, color = TextW),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentBlue,
                        unfocusedBorderColor = BorderDefault,
                        cursorColor = AccentBlue,
                        focusedContainerColor = BgCard,
                        unfocusedContainerColor = BgCard
                    ),
                    enabled = !isConnecting
                )

                // Password
                Text(
                    text = "PASSKEY",
                    style = TextStyle(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextDim,
                        letterSpacing = 1.sp,
                        fontFamily = FontFamily.Monospace
                    )
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = onPasswordChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("••••••••", color = TextDim) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Lock, null, tint = TextDim, modifier = Modifier.size(20.dp))
                    },
                    textStyle = TextStyle(fontSize = 15.sp, color = TextW),
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentBlue,
                        unfocusedBorderColor = BorderDefault,
                        cursorColor = AccentBlue,
                        focusedContainerColor = BgCard,
                        unfocusedContainerColor = BgCard
                    ),
                    enabled = !isConnecting
                )
            }
        }

        // ── Error message ──
        AnimatedVisibility(
            visible = error != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            error?.let {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    colors = CardDefaults.cardColors(containerColor = AccentRed.copy(alpha = 0.1f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.ErrorOutline, null,
                            tint = AccentRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = it,
                            color = AccentRed,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // ── Connect button ──
        Button(
            onClick = onConnect,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AccentBlue,
                disabledContainerColor = AccentBlue.copy(alpha = 0.3f)
            ),
            enabled = !isConnecting && shareCode.isNotBlank() && password.isNotBlank()
        ) {
            if (isConnecting) {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.5.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    if (status == RemoteConnectionStatus.AUTHENTICATING) "Authenticating…"
                    else "Connecting…",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
            } else {
                Icon(
                    Icons.Rounded.Link, null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text("Establish P2P Link", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }

        // ── Info chip ──
        Spacer(modifier = Modifier.height(20.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(BgSurface)
                .border(1.dp, BorderDefault, RoundedCornerShape(20.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Shield, null,
                tint = AccentGreen,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                "End-to-end encrypted • WebRTC P2P",
                fontSize = 11.sp,
                color = TextDim,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

// ─── Pulsing radar animation ─────────────────────────────────────────────────
@Composable
private fun ConnectionRadar(isConnecting: Boolean) {
    val infiniteTransition = rememberInfiniteTransition(label = "radar")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    Box(contentAlignment = Alignment.Center) {
        // Outer ring (pulsing)
        if (isConnecting) {
            Box(
                modifier = Modifier
                    .size(100.dp)
                    .scale(pulse)
                    .alpha(pulseAlpha)
                    .clip(CircleShape)
                    .background(AccentBlue)
            )
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .scale(pulse * 0.9f)
                    .alpha(pulseAlpha * 2f)
                    .clip(CircleShape)
                    .background(AccentBlue)
            )
        }
        // Core icon
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(AccentBlue.copy(alpha = 0.25f), BgSurface)
                    )
                )
                .border(1.5.dp, AccentBlue.copy(alpha = 0.4f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Dns, null,
                tint = AccentBlue,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

// ─── Connection step indicators ──────────────────────────────────────────────
@Composable
private fun ConnectionSteps(status: RemoteConnectionStatus) {
    val steps = listOf(
        "Signaling" to (status == RemoteConnectionStatus.CONNECTING || status == RemoteConnectionStatus.AUTHENTICATING),
        "ICE Negotiation" to (status == RemoteConnectionStatus.CONNECTING || status == RemoteConnectionStatus.AUTHENTICATING),
        "Authenticating" to (status == RemoteConnectionStatus.AUTHENTICATING)
    )
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 20.dp),
        colors = CardDefaults.cardColors(containerColor = BgSurface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            steps.forEachIndexed { index, (label, active) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) AccentBlue else TextDim.copy(alpha = 0.3f)
                            )
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (active) TextW else TextDim,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                    )
                    if (active && index < steps.size - 1) {
                        Spacer(modifier = Modifier.weight(1f))
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            color = AccentBlue,
                            strokeWidth = 1.5.dp
                        )
                    }
                }
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// FILE EXPLORER SCREEN
// ═════════════════════════════════════════════════════════════════════════════
@Composable
private fun FileExplorerScreen(
    shareCode: String,
    path: String,
    files: List<RemoteFile>,
    getFileProgress: (String) -> Float?,
    onFileClick: (RemoteFile) -> Unit,
    onBackClick: () -> Unit,
    onRefresh: () -> Unit,
    onDisconnect: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDeep)
    ) {
        // ── Top status bar ──
        ExplorerTopBar(
            shareCode = shareCode,
            path = path,
            onBackClick = onBackClick,
            onRefresh = onRefresh,
            onDisconnect = onDisconnect
        )

        // ── Breadcrumb path ──
        BreadcrumbBar(path = path, onBackClick = onBackClick)

        // ── File count chip ──
        if (files.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val folderCount = files.count { it.isDirectory }
                val fileCount = files.count { !it.isDirectory }
                Text(
                    text = buildString {
                        if (folderCount > 0) append("$folderCount folder${if (folderCount > 1) "s" else ""}")
                        if (folderCount > 0 && fileCount > 0) append(" · ")
                        if (fileCount > 0) append("$fileCount file${if (fileCount > 1) "s" else ""}")
                    },
                    fontSize = 11.sp,
                    color = TextDim,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // ── File list / Empty state ──
        if (files.isEmpty()) {
            EmptyFolderState()
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 80.dp)
            ) {
                // Folders first, then files
                val sorted = files.sortedWith(
                    compareByDescending<RemoteFile> { it.isDirectory }
                        .thenBy { it.name.lowercase() }
                )
                items(sorted, key = { it.id.ifBlank { it.path } }) { file ->
                    val progress = getFileProgress(file.path)
                    FileCard(
                        file = file,
                        progress = progress,
                        onClick = { onFileClick(file) }
                    )
                }
            }
        }
    }
}

// ─── Top bar ─────────────────────────────────────────────────────────────────
@Composable
private fun ExplorerTopBar(
    shareCode: String,
    path: String,
    onBackClick: () -> Unit,
    onRefresh: () -> Unit,
    onDisconnect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(BgSurface, BgDeep)
                )
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Back button (if inside a folder)
        if (path.isNotEmpty()) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Rounded.ArrowBack, "Back",
                    tint = TextW,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Connected badge
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(AccentGreen.copy(alpha = 0.1f))
                .border(1.dp, AccentGreen.copy(alpha = 0.2f), RoundedCornerShape(20.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(AccentGreen)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = shareCode,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = AccentGreen
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        // Refresh
        IconButton(
            onClick = onRefresh,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                Icons.Rounded.Refresh, "Refresh",
                tint = TextMuted,
                modifier = Modifier.size(20.dp)
            )
        }

        // Disconnect
        IconButton(
            onClick = onDisconnect,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                Icons.Rounded.LinkOff, "Disconnect",
                tint = AccentRed.copy(alpha = 0.8f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// ─── Breadcrumb bar ──────────────────────────────────────────────────────────
@Composable
private fun BreadcrumbBar(path: String, onBackClick: () -> Unit) {
    val parts = if (path.isEmpty()) listOf("Root") else {
        listOf("Root") + path.split("/").filter { it.isNotBlank() }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Rounded.Home, null,
            tint = AccentBlue,
            modifier = Modifier.size(14.dp)
        )
        parts.forEachIndexed { index, part ->
            if (index > 0) {
                Icon(
                    Icons.Rounded.ChevronRight, null,
                    tint = TextDim.copy(alpha = 0.5f),
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = part,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (index == parts.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                color = if (index == parts.lastIndex) TextW else TextDim,
                modifier = Modifier.padding(horizontal = 2.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    Divider(color = BorderDefault.copy(alpha = 0.5f), thickness = 0.5.dp)
}

// ─── Empty folder state ──────────────────────────────────────────────────────
@Composable
private fun EmptyFolderState() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(BgCard),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.FolderOpen, null,
                    tint = TextDim.copy(alpha = 0.5f),
                    modifier = Modifier.size(36.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "This folder is empty",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = TextMuted
            )
            Text(
                text = "No files or folders here",
                fontSize = 12.sp,
                color = TextDim,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

// ─── File card (mobile-optimized) ────────────────────────────────────────────
@Composable
private fun FileCard(
    file: RemoteFile,
    progress: Float?,
    onClick: () -> Unit
) {
    val isDownloading = progress != null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = rememberRipple(color = AccentBlue.copy(alpha = 0.1f)),
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // ── File type icon with background ──
            FileTypeIcon(file = file, isDownloading = isDownloading, progress = progress)

            Spacer(modifier = Modifier.width(14.dp))

            // ── Name + meta ──
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = TextStyle(
                        fontSize = 14.sp,
                        color = TextW,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (-0.1).sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (file.isDirectory) {
                        Text(
                            text = "Folder",
                            fontSize = 11.sp,
                            color = TextDim,
                            fontFamily = FontFamily.Monospace
                        )
                    } else {
                        // File size
                        Text(
                            text = formatFileSize(file.size),
                            fontSize = 11.sp,
                            color = TextDim,
                            fontFamily = FontFamily.Monospace
                        )
                        // Extension badge
                        val ext = file.name.substringAfterLast(".", "").uppercase()
                        if (ext.isNotBlank() && ext.length <= 5 && ext != file.name.uppercase()) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = ext,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = getExtensionColor(ext),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(getExtensionColor(ext).copy(alpha = 0.1f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    // Last modified
                    if (file.lastModified > 0) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "· ${formatTimestamp(file.lastModified)}",
                            fontSize = 11.sp,
                            color = TextDim.copy(alpha = 0.7f)
                        )
                    }
                }
                // Download progress text
                if (isDownloading && progress != null) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Downloading · ${(progress * 100).toInt()}%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AccentBlue,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // ── Right action ──
            if (!file.isDirectory) {
                if (isDownloading && progress != null) {
                    // Circular progress
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = progress,
                            modifier = Modifier.size(32.dp),
                            color = AccentBlue,
                            trackColor = BorderDefault,
                            strokeWidth = 3.dp
                        )
                        Text(
                            text = "${(progress * 100).toInt()}",
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentBlue,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                } else {
                    Icon(
                        Icons.Rounded.FileDownload, "Download",
                        tint = AccentBlue.copy(alpha = 0.5f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else {
                Icon(
                    Icons.Rounded.ChevronRight, null,
                    tint = TextDim.copy(alpha = 0.4f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // ── Progress bar (spanning full width under the row) ──
        if (isDownloading && progress != null) {
            LinearProgressIndicator(
                progress = progress,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .padding(horizontal = 16.dp),
                color = AccentBlue,
                trackColor = BorderDefault
            )
        }

        // Row divider
        Divider(
            modifier = Modifier.padding(start = 60.dp),
            color = BorderDefault.copy(alpha = 0.3f),
            thickness = 0.5.dp
        )
    }
}

// ─── File type icon with colored background ──────────────────────────────────
@Composable
private fun FileTypeIcon(file: RemoteFile, isDownloading: Boolean, progress: Float?) {
    val iconColor = if (file.isDirectory) FolderGold else getFileIconColor(file)
    val bgColor = iconColor.copy(alpha = 0.12f)

    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = getFileIcon(file),
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(22.dp)
        )
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// HELPERS
// ═════════════════════════════════════════════════════════════════════════════

private fun getFileIcon(file: RemoteFile): ImageVector {
    return if (file.isDirectory) {
        Icons.Rounded.Folder
    } else {
        val ext = file.name.substringAfterLast(".", "").lowercase()
        when (ext) {
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg" -> Icons.Rounded.Image
            "mp4", "mkv", "avi", "mov", "webm" -> Icons.Rounded.VideoFile
            "mp3", "wav", "flac", "aac", "ogg", "m4a" -> Icons.Rounded.MusicNote
            "pdf" -> Icons.Rounded.PictureAsPdf
            "zip", "tar", "gz", "rar", "7z" -> Icons.Rounded.FolderZip
            "doc", "docx", "txt", "md" -> Icons.Rounded.Article
            "xls", "xlsx", "csv" -> Icons.Rounded.TableChart
            "apk" -> Icons.Rounded.Android
            else -> Icons.Rounded.InsertDriveFile
        }
    }
}

private fun getFileIconColor(file: RemoteFile): Color {
    val ext = file.name.substringAfterLast(".", "").lowercase()
    return when (ext) {
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg" -> Color(0xFF22D3EE) // Cyan
        "mp4", "mkv", "avi", "mov", "webm" -> Color(0xFFF472B6)                // Pink
        "mp3", "wav", "flac", "aac", "ogg", "m4a" -> Color(0xFFA78BFA)         // Violet
        "pdf" -> Color(0xFFEF4444)                                               // Red
        "zip", "tar", "gz", "rar", "7z" -> Color(0xFFFBBF24)                   // Amber
        "doc", "docx", "txt", "md" -> Color(0xFF60A5FA)                         // Blue
        "xls", "xlsx", "csv" -> Color(0xFF34D399)                               // Emerald
        "apk" -> Color(0xFF4ADE80)                                               // Green
        else -> Color(0xFF94A3B8)                                                // Slate
    }
}

private fun getExtensionColor(ext: String): Color {
    return when (ext.lowercase()) {
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg" -> Color(0xFF22D3EE)
        "mp4", "mkv", "avi", "mov", "webm" -> Color(0xFFF472B6)
        "mp3", "wav", "flac", "aac", "ogg", "m4a" -> Color(0xFFA78BFA)
        "pdf" -> Color(0xFFEF4444)
        "zip", "tar", "gz", "rar", "7z" -> Color(0xFFFBBF24)
        "doc", "docx", "txt", "md" -> Color(0xFF60A5FA)
        "xls", "xlsx", "csv" -> Color(0xFF34D399)
        "apk" -> Color(0xFF4ADE80)
        else -> Color(0xFF94A3B8)
    }
}

private fun formatFileSize(bytes: Long): String {
    val units = listOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unitIndex = 0
    while (value >= 1024 && unitIndex < units.size - 1) {
        value /= 1024
        unitIndex++
    }
    return String.format("%.1f %s", value, units[unitIndex])
}

private fun formatTimestamp(epochMs: Long): String {
    if (epochMs <= 0) return ""
    val now = System.currentTimeMillis()
    val diff = now - epochMs
    return when {
        diff < 60_000L -> "just now"
        diff < 3_600_000L -> "${diff / 60_000}m ago"
        diff < 86_400_000L -> "${diff / 3_600_000}h ago"
        diff < 604_800_000L -> "${diff / 86_400_000}d ago"
        else -> {
            val sdf = java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault())
            sdf.format(java.util.Date(epochMs))
        }
    }
}
