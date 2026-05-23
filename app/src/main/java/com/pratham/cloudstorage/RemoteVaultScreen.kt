package com.pratham.cloudstorage

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.ripple.rememberRipple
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ─── Design tokens ───────────────────────────────────────────────────────────
private val BgDeep       = Color(0xFF060A14)
private val BgPrimary    = Color(0xFF0B1220)
private val BgSurface    = Color(0xFF111827)
private val BgCard       = Color(0xFF161E2E)
private val BorderDefault = Color(0xFF1E293B)
private val AccentBlue    = Color(0xFF3B82F6)
private val AccentGreen   = Color(0xFF22C55E)
private val AccentRed     = Color(0xFFEF4444)
private val TextW         = Color(0xFFE5E7EB)
private val TextMuted     = Color(0xFF94A3B8)
private val TextDim       = Color(0xFF64748B)
private val FolderGold    = Color(0xFFFBBF24)

// ═════════════════════════════════════════════════════════════════════════════
// ROOT
// ═════════════════════════════════════════════════════════════════════════════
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
    val searchQuery by viewModel.searchQuery.collectAsState()
    val sortMode by viewModel.sortMode.collectAsState()
    val storageStats by viewModel.storageStats.collectAsState()
    val selectedFiles by viewModel.selectedFiles.collectAsState()
    val isSelectionMode by viewModel.isSelectionMode.collectAsState()
    val completedDownloads by viewModel.completedDownloads.collectAsState()

    Box(modifier = modifier.fillMaxSize().background(BgDeep)) {
        AnimatedContent(
            targetState = status,
            transitionSpec = {
                fadeIn(tween(300)) + slideInVertically { it / 10 } togetherWith fadeOut(tween(200))
            },
            label = "vault"
        ) { s ->
            when (s) {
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
                        status = s,
                        error = error
                    )
                }
                RemoteConnectionStatus.CONNECTED -> {
                    FileExplorerScreen(
                        viewModel = viewModel,
                        shareCode = shareCode,
                        path = currentPath,
                        files = files,
                        searchQuery = searchQuery,
                        sortMode = sortMode,
                        storageStats = storageStats,
                        selectedFiles = selectedFiles,
                        isSelectionMode = isSelectionMode,
                        completedDownloads = completedDownloads
                    )
                }
                RemoteConnectionStatus.DISCONNECTED -> {}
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
    shareCode: String, onShareCodeChange: (String) -> Unit,
    username: String, onUsernameChange: (String) -> Unit,
    password: String, onPasswordChange: (String) -> Unit,
    onConnect: () -> Unit,
    status: RemoteConnectionStatus, error: String?
) {
    val isConnecting = status == RemoteConnectionStatus.CONNECTING || status == RemoteConnectionStatus.AUTHENTICATING

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp).padding(top = 48.dp, bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ConnectionRadar(isConnecting)
        Spacer(Modifier.height(24.dp))
        Text("Remote Vault", style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = TextW, letterSpacing = (-0.5).sp))
        Spacer(Modifier.height(6.dp))
        Text("Connect securely via peer-to-peer", style = TextStyle(fontSize = 14.sp, color = TextMuted, textAlign = TextAlign.Center))
        Spacer(Modifier.height(32.dp))

        AnimatedVisibility(isConnecting, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            ConnectionSteps(status)
        }

        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = BgSurface), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                FieldLabel("SHARE CODE")
                OutlinedTextField(shareCode, onShareCodeChange, Modifier.fillMaxWidth(), placeholder = { Text("e.g. A1B2C", color = TextDim) },
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextW, textAlign = TextAlign.Center, letterSpacing = 4.sp),
                    singleLine = true, shape = RoundedCornerShape(12.dp), enabled = !isConnecting,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentBlue, unfocusedBorderColor = BorderDefault, cursorColor = AccentBlue, focusedContainerColor = BgCard, unfocusedContainerColor = BgCard))
                Spacer(Modifier.height(4.dp))
                FieldLabel("USERNAME")
                OutlinedTextField(username, onUsernameChange, Modifier.fillMaxWidth(), placeholder = { Text("admin", color = TextDim) },
                    leadingIcon = { Icon(Icons.Rounded.Person, null, tint = TextDim, modifier = Modifier.size(20.dp)) },
                    textStyle = TextStyle(fontSize = 15.sp, color = TextW), singleLine = true, shape = RoundedCornerShape(12.dp), enabled = !isConnecting,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentBlue, unfocusedBorderColor = BorderDefault, cursorColor = AccentBlue, focusedContainerColor = BgCard, unfocusedContainerColor = BgCard))
                FieldLabel("PASSKEY")
                OutlinedTextField(password, onPasswordChange, Modifier.fillMaxWidth(), placeholder = { Text("••••••••", color = TextDim) },
                    leadingIcon = { Icon(Icons.Rounded.Lock, null, tint = TextDim, modifier = Modifier.size(20.dp)) },
                    textStyle = TextStyle(fontSize = 15.sp, color = TextW), singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(12.dp), enabled = !isConnecting,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentBlue, unfocusedBorderColor = BorderDefault, cursorColor = AccentBlue, focusedContainerColor = BgCard, unfocusedContainerColor = BgCard))
            }
        }

        AnimatedVisibility(error != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            error?.let {
                Card(Modifier.fillMaxWidth().padding(top = 12.dp), colors = CardDefaults.cardColors(containerColor = AccentRed.copy(alpha = 0.1f)), shape = RoundedCornerShape(12.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.ErrorOutline, null, tint = AccentRed, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(it, color = AccentRed, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Button(onConnect, Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, disabledContainerColor = AccentBlue.copy(alpha = 0.3f)),
            enabled = !isConnecting && shareCode.isNotBlank() && password.isNotBlank()
        ) {
            if (isConnecting) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.White, strokeWidth = 2.5.dp)
                Spacer(Modifier.width(12.dp))
                Text(if (status == RemoteConnectionStatus.AUTHENTICATING) "Authenticating…" else "Connecting…", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            } else {
                Icon(Icons.Rounded.Link, null, Modifier.size(20.dp)); Spacer(Modifier.width(10.dp))
                Text("Establish P2P Link", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }

        Spacer(Modifier.height(20.dp))
        Row(Modifier.clip(RoundedCornerShape(20.dp)).background(BgSurface).border(1.dp, BorderDefault, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Shield, null, tint = AccentGreen, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text("End-to-end encrypted • WebRTC P2P", fontSize = 11.sp, color = TextDim, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable private fun FieldLabel(text: String) {
    Text(text, style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TextDim, letterSpacing = 1.sp, fontFamily = FontFamily.Monospace))
}

@Composable private fun ConnectionRadar(isConnecting: Boolean) {
    val inf = rememberInfiniteTransition("radar")
    val pulse by inf.animateFloat(0.8f, 1.2f, infiniteRepeatable(tween(1200, easing = EaseInOut), RepeatMode.Reverse), "p")
    val alpha by inf.animateFloat(0.3f, 0.08f, infiniteRepeatable(tween(1200, easing = EaseInOut), RepeatMode.Reverse), "a")
    Box(contentAlignment = Alignment.Center) {
        if (isConnecting) {
            Box(Modifier.size(100.dp).scale(pulse).alpha(alpha).clip(CircleShape).background(AccentBlue))
            Box(Modifier.size(72.dp).scale(pulse * 0.9f).alpha(alpha * 2f).clip(CircleShape).background(AccentBlue))
        }
        Box(Modifier.size(56.dp).clip(CircleShape).background(Brush.radialGradient(listOf(AccentBlue.copy(alpha = 0.25f), BgSurface))).border(1.5.dp, AccentBlue.copy(alpha = 0.4f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Dns, null, tint = AccentBlue, modifier = Modifier.size(28.dp))
        }
    }
}

@Composable private fun ConnectionSteps(status: RemoteConnectionStatus) {
    val steps = listOf("Signaling" to true, "ICE Negotiation" to true, "Authenticating" to (status == RemoteConnectionStatus.AUTHENTICATING))
    Card(Modifier.fillMaxWidth().padding(bottom = 20.dp), colors = CardDefaults.cardColors(containerColor = BgSurface), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(16.dp)) {
            steps.forEachIndexed { i, (label, active) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (active) AccentBlue else TextDim.copy(alpha = 0.3f)))
                    Spacer(Modifier.width(12.dp))
                    Text(label, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = if (active) TextW else TextDim, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                    if (active && i < steps.size - 1) { Spacer(Modifier.weight(1f)); CircularProgressIndicator(modifier = Modifier.size(12.dp), color = AccentBlue, strokeWidth = 1.5.dp) }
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
    viewModel: RemoteVaultViewModel,
    shareCode: String, path: String, files: List<RemoteFile>,
    searchQuery: String, sortMode: SortMode,
    storageStats: StorageStats?, selectedFiles: Set<String>,
    isSelectionMode: Boolean, completedDownloads: List<CompletedDownload>
) {
    var showSearch by remember { mutableStateOf(false) }
    var showDownloads by remember { mutableStateOf(false) }
    var detailFile by remember { mutableStateOf<RemoteFile?>(null) }
    val context = LocalContext.current
    val uploadLauncher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetMultipleContents()) { uris ->
        uris.forEach { uri -> viewModel.uploadFile(uri, context) }
    }

    // Filter + sort
    val processed = remember(files, searchQuery, sortMode) {
        files.filter { searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true) }
            .sortedWith(compareByDescending<RemoteFile> { it.isDirectory }.then(
                when (sortMode) {
                    SortMode.NAME_ASC -> compareBy { it.name.lowercase() }
                    SortMode.NAME_DESC -> compareByDescending { it.name.lowercase() }
                    SortMode.SIZE_ASC -> compareBy { it.size }
                    SortMode.SIZE_DESC -> compareByDescending { it.size }
                    SortMode.DATE_DESC -> compareByDescending { it.lastModified }
                }
            ))
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(BgDeep)) {
            // Top bar
            ExplorerTopBar(shareCode, storageStats, showSearch, { showSearch = !showSearch }, { showDownloads = !showDownloads },
                completedDownloads.size, { viewModel.refresh() }, { viewModel.disconnect() })

            // Search
            AnimatedVisibility(showSearch, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                SearchBar(searchQuery) { viewModel.updateSearchQuery(it) }
            }

            // Back nav + breadcrumb
            if (path.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().clickable { viewModel.navigateTo(path.substringBeforeLast("/", "")) }
                    .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ArrowBack, "Back", tint = AccentBlue, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    BreadcrumbText(path)
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Home, null, tint = AccentBlue, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Root", fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = TextW, fontWeight = FontWeight.SemiBold)
                }
            }

            // Sort chips
            SortChips(sortMode) { viewModel.setSortMode(it) }

            // File count
            if (processed.isNotEmpty()) {
                val fc = processed.count { it.isDirectory }; val ff = processed.count { !it.isDirectory }
                Text(
                    buildString {
                        if (fc > 0) append("$fc folder${if (fc > 1) "s" else ""}")
                        if (fc > 0 && ff > 0) append(" · ")
                        if (ff > 0) append("$ff file${if (ff > 1) "s" else ""}")
                    },
                    fontSize = 11.sp, color = TextDim, fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            Divider(color = BorderDefault.copy(alpha = 0.3f), thickness = 0.5.dp)

            // File list
            if (processed.isEmpty()) {
                EmptyState(if (searchQuery.isNotBlank()) "No files match \"$searchQuery\"" else "This folder is empty",
                    if (searchQuery.isNotBlank()) Icons.Rounded.SearchOff else Icons.Rounded.FolderOpen)
            } else {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = if (isSelectionMode) 80.dp else 16.dp)) {
                    items(processed, key = { it.path.ifBlank { it.id } }) { file ->
                        FileCard(file = file, progress = viewModel.getFileProgress(file.path),
                            isSelected = selectedFiles.contains(file.path), isSelectionMode = isSelectionMode,
                            downloaded = viewModel.isFileDownloaded(file.path),
                            onClick = {
                                if (isSelectionMode) viewModel.toggleFileSelection(file.path)
                                else if (file.isDirectory) viewModel.navigateTo(file.path)
                                else detailFile = file
                            },
                            onLongClick = {
                                if (!file.isDirectory) {
                                    viewModel.enterSelectionMode()
                                    viewModel.toggleFileSelection(file.path)
                                }
                            }
                        )
                    }
                }
            }
        }

        // Multi-select bar
        AnimatedVisibility(isSelectionMode, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)) {
            SelectionBar(selectedFiles.size, { viewModel.downloadSelected() }, { viewModel.selectAll() }, { viewModel.clearSelection() })
        }

        // Download history panel
        AnimatedVisibility(showDownloads, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)) {
            DownloadHistoryPanel(completedDownloads, { viewModel.openFile(it) }, { viewModel.shareFile(it) }, { showDownloads = false })
        }

        // File detail sheet
        detailFile?.let { file ->
            FileDetailSheet(file = file, downloaded = viewModel.isFileDownloaded(file.path), progress = viewModel.getFileProgress(file.path),
                onDownload = { viewModel.downloadFile(file) },
                onOpen = { dl -> viewModel.openFile(dl.localFile) },
                onShare = { dl -> viewModel.shareFile(dl.localFile) },
                onDelete = { viewModel.deleteRemoteFile(file.path); detailFile = null },
                onDismiss = { detailFile = null })
        }

        // Upload FAB
        if (!showSearch && !isSelectionMode) {
            FloatingActionButton(
                onClick = { uploadLauncher.launch("*/*") },
                containerColor = AccentBlue,
                contentColor = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .padding(bottom = 70.dp)
            ) {
                Icon(Icons.Rounded.CloudUpload, "Upload File")
            }
        }
    }
}

// ─── Top bar ─────────────────────────────────────────────────────────────────
@Composable
private fun ExplorerTopBar(
    shareCode: String, storageStats: StorageStats?, showSearch: Boolean,
    onToggleSearch: () -> Unit, onToggleDownloads: () -> Unit, downloadCount: Int,
    onRefresh: () -> Unit, onDisconnect: () -> Unit
) {
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(BgSurface, BgDeep))).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        // Connected badge
        Row(Modifier.clip(RoundedCornerShape(20.dp)).background(AccentGreen.copy(alpha = 0.1f)).border(1.dp, AccentGreen.copy(alpha = 0.2f), RoundedCornerShape(20.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(AccentGreen))
            Spacer(Modifier.width(6.dp))
            Text(shareCode, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = AccentGreen)
        }

        // Storage
        if (storageStats != null && storageStats.total > 0) {
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("${fmtSize(storageStats.used)} / ${fmtSize(storageStats.total)}", fontSize = 9.sp, color = TextDim, fontFamily = FontFamily.Monospace)
                LinearProgressIndicator(progress = (storageStats.used.toFloat() / storageStats.total.toFloat()).coerceIn(0f, 1f),
                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                    color = if (storageStats.used > storageStats.total * 0.9) AccentRed else AccentBlue, trackColor = BorderDefault)
            }
        } else {
            Spacer(Modifier.weight(1f))
        }

        // Actions
        IconButton(onToggleSearch, Modifier.size(34.dp)) { Icon(if (showSearch) Icons.Rounded.SearchOff else Icons.Rounded.Search, "Search", tint = TextMuted, modifier = Modifier.size(20.dp)) }
        
        Box {
            IconButton(onToggleDownloads, Modifier.size(34.dp)) { Icon(Icons.Rounded.Download, "Downloads", tint = TextMuted, modifier = Modifier.size(20.dp)) }
            if (downloadCount > 0) {
                Box(Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp).size(16.dp).clip(CircleShape).background(AccentBlue), contentAlignment = Alignment.Center) {
                    Text("$downloadCount", fontSize = 8.sp, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        IconButton(onRefresh, Modifier.size(34.dp)) { Icon(Icons.Rounded.Refresh, "Refresh", tint = TextMuted, modifier = Modifier.size(20.dp)) }
        IconButton(onDisconnect, Modifier.size(34.dp)) { Icon(Icons.Rounded.LinkOff, "Disconnect", tint = AccentRed.copy(alpha = 0.8f), modifier = Modifier.size(20.dp)) }
    }
}

// ─── Search ──────────────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchBar(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(query, onQueryChange, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        placeholder = { Text("Search files…", color = TextDim) },
        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = TextDim, modifier = Modifier.size(18.dp)) },
        trailingIcon = {
            if (query.isNotBlank()) IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Rounded.Close, "Clear", tint = TextMuted, modifier = Modifier.size(18.dp)) }
        },
        textStyle = TextStyle(fontSize = 14.sp, color = TextW), singleLine = true, shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentBlue, unfocusedBorderColor = BorderDefault, cursorColor = AccentBlue, focusedContainerColor = BgCard, unfocusedContainerColor = BgCard))
}

// ─── Sort chips ──────────────────────────────────────────────────────────────
@Composable
private fun SortChips(current: SortMode, onSelect: (SortMode) -> Unit) {
    val chips = listOf("Name ↑" to SortMode.NAME_ASC, "Name ↓" to SortMode.NAME_DESC, "Size ↑" to SortMode.SIZE_ASC, "Size ↓" to SortMode.SIZE_DESC, "Recent" to SortMode.DATE_DESC)
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(chips) { (label, mode) ->
            val selected = current == mode
            Surface(Modifier.clip(RoundedCornerShape(16.dp)).clickable { onSelect(mode) },
                color = if (selected) AccentBlue.copy(alpha = 0.15f) else Color.Transparent,
                border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) AccentBlue.copy(alpha = 0.4f) else BorderDefault),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(label, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, color = if (selected) AccentBlue else TextDim)
            }
        }
    }
}

// ─── Breadcrumb ──────────────────────────────────────────────────────────────
@Composable
private fun BreadcrumbText(path: String) {
    val parts = path.split("/").filter { it.isNotBlank() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Home, null, tint = AccentBlue.copy(alpha = 0.6f), modifier = Modifier.size(14.dp))
        parts.forEachIndexed { i, p ->
            Icon(Icons.Rounded.ChevronRight, null, tint = TextDim.copy(alpha = 0.4f), modifier = Modifier.size(14.dp))
            Text(p, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = if (i == parts.lastIndex) TextW else TextDim,
                fontWeight = if (i == parts.lastIndex) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ─── Empty state ─────────────────────────────────────────────────────────────
@Composable
private fun EmptyState(message: String, icon: ImageVector) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(BgCard), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = TextDim.copy(alpha = 0.5f), modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(message, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextMuted, textAlign = TextAlign.Center)
        }
    }
}

// ─── File card ───────────────────────────────────────────────────────────────
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileCard(
    file: RemoteFile, progress: Float?, isSelected: Boolean, isSelectionMode: Boolean,
    downloaded: CompletedDownload?, onClick: () -> Unit, onLongClick: () -> Unit
) {
    val isDownloading = progress != null
    val bgColor = when {
        isSelected -> AccentBlue.copy(alpha = 0.08f)
        else -> Color.Transparent
    }

    Column(Modifier.fillMaxWidth().background(bgColor).combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            // Selection checkbox or file icon
            if (isSelectionMode && !file.isDirectory) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(if (isSelected) AccentBlue.copy(alpha = 0.2f) else BgCard.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center) {
                    if (isSelected) Icon(Icons.Rounded.CheckCircle, null, tint = AccentBlue, modifier = Modifier.size(24.dp))
                    else Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = TextDim.copy(alpha = 0.4f), modifier = Modifier.size(24.dp))
                }
            } else {
                FileTypeIcon(file)
            }

            Spacer(Modifier.width(14.dp))

            Column(Modifier.weight(1f)) {
                Text(file.name, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextW, letterSpacing = (-0.1).sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (file.isDirectory) {
                        Text("Folder", fontSize = 11.sp, color = TextDim, fontFamily = FontFamily.Monospace)
                    } else {
                        Text(fmtSize(file.size), fontSize = 11.sp, color = TextDim, fontFamily = FontFamily.Monospace)
                        val ext = file.name.substringAfterLast(".", "").uppercase()
                        if (ext.isNotBlank() && ext.length <= 5 && ext != file.name.uppercase()) {
                            Spacer(Modifier.width(6.dp))
                            Text(ext, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = extColor(ext),
                                modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(extColor(ext).copy(alpha = 0.1f)).padding(horizontal = 5.dp, vertical = 1.dp))
                        }
                    }
                    if (file.lastModified > 0) { Spacer(Modifier.width(6.dp)); Text("· ${fmtTime(file.lastModified)}", fontSize = 11.sp, color = TextDim.copy(alpha = 0.7f)) }
                }
                if (isDownloading && progress != null) {
                    Spacer(Modifier.height(3.dp))
                    Text("Downloading · ${(progress * 100).toInt()}%", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AccentBlue, fontFamily = FontFamily.Monospace)
                }
            }

            // Right indicator
            when {
                isDownloading && progress != null -> {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(progress = progress, modifier = Modifier.size(30.dp), color = AccentBlue, strokeWidth = 3.dp, trackColor = BorderDefault)
                        Text("${(progress * 100).toInt()}", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = AccentBlue, fontFamily = FontFamily.Monospace)
                    }
                }
                downloaded != null && !file.isDirectory -> Icon(Icons.Rounded.CheckCircle, "Downloaded", tint = AccentGreen, modifier = Modifier.size(20.dp))
                !file.isDirectory -> Icon(Icons.Rounded.ChevronRight, null, tint = TextDim.copy(alpha = 0.3f), modifier = Modifier.size(20.dp))
                file.isDirectory -> Icon(Icons.Rounded.ChevronRight, null, tint = TextDim.copy(alpha = 0.4f), modifier = Modifier.size(20.dp))
            }
        }
        if (isDownloading && progress != null) {
            LinearProgressIndicator(progress, Modifier.fillMaxWidth().height(2.dp).padding(horizontal = 16.dp), AccentBlue, trackColor = BorderDefault)
        }
        Divider(modifier = Modifier.padding(start = 60.dp), color = BorderDefault.copy(alpha = 0.3f), thickness = 0.5.dp)
    }
}

// ─── File type icon ──────────────────────────────────────────────────────────
@Composable
private fun FileTypeIcon(file: RemoteFile) {
    val c = if (file.isDirectory) FolderGold else fileIconColor(file)
    Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(c.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
        Icon(fileIcon(file), null, tint = c, modifier = Modifier.size(22.dp))
    }
}

// ─── Selection bar ───────────────────────────────────────────────────────────
@Composable
private fun SelectionBar(count: Int, onDownload: () -> Unit, onSelectAll: () -> Unit, onClear: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(12.dp), colors = CardDefaults.cardColors(containerColor = BgSurface),
        shape = RoundedCornerShape(16.dp), elevation = CardDefaults.cardElevation(8.dp)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$count selected", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextW)
            Spacer(Modifier.weight(1f))
            TextButton(onSelectAll) { Text("All", fontSize = 12.sp, color = AccentBlue) }
            TextButton(onClear) { Text("Clear", fontSize = 12.sp, color = TextMuted) }
            Spacer(Modifier.width(4.dp))
            Button(onDownload, shape = RoundedCornerShape(10.dp), colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                enabled = count > 0, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                Icon(Icons.Rounded.Download, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                Text("Download", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ─── Download history panel ──────────────────────────────────────────────────
@Composable
private fun DownloadHistoryPanel(downloads: List<CompletedDownload>, onOpen: (java.io.File) -> Unit, onShare: (java.io.File) -> Unit, onClose: () -> Unit) {
    Card(Modifier.fillMaxWidth().fillMaxHeight(0.5f).padding(8.dp), colors = CardDefaults.cardColors(containerColor = BgSurface),
        shape = RoundedCornerShape(16.dp), elevation = CardDefaults.cardElevation(8.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Downloads", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextW)
                Spacer(Modifier.weight(1f))
                IconButton(onClose, Modifier.size(28.dp)) { Icon(Icons.Rounded.Close, "Close", tint = TextMuted, modifier = Modifier.size(18.dp)) }
            }
            Divider(color = BorderDefault, thickness = 0.5.dp)
            if (downloads.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("No downloads yet", fontSize = 13.sp, color = TextDim)
                }
            } else {
                LazyColumn(Modifier.weight(1f)) {
                    items(downloads) { dl ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.InsertDriveFile, null, tint = AccentGreen, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(dl.name, fontSize = 13.sp, color = TextW, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(fmtSize(dl.size), fontSize = 10.sp, color = TextDim, fontFamily = FontFamily.Monospace)
                            }
                            IconButton(onClick = { onOpen(dl.localFile) }, Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.OpenInNew, "Open", tint = AccentBlue, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onShare(dl.localFile) }, Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.Share, "Share", tint = TextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                        Divider(modifier = Modifier.padding(start = 48.dp), color = BorderDefault.copy(alpha = 0.3f), thickness = 0.5.dp)
                    }
                }
            }
        }
    }
}

// ─── File detail sheet ───────────────────────────────────────────────────────
@Composable
private fun FileDetailSheet(
    file: RemoteFile, downloaded: CompletedDownload?, progress: Float?,
    onDownload: () -> Unit, onOpen: (CompletedDownload) -> Unit, onShare: (CompletedDownload) -> Unit,
    onDelete: () -> Unit, onDismiss: () -> Unit
) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() }) {
        Card(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            colors = CardDefaults.cardColors(containerColor = BgSurface), shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
            Column(Modifier.padding(24.dp)) {
                // Handle bar
                Box(Modifier.align(Alignment.CenterHorizontally).width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(BorderDefault))
                Spacer(Modifier.height(20.dp))

                // File icon + info
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val c = fileIconColor(file)
                    Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                        Icon(fileIcon(file), null, tint = c, modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(file.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextW, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        Row {
                            Text(fmtSize(file.size), fontSize = 12.sp, color = TextDim, fontFamily = FontFamily.Monospace)
                            if (file.lastModified > 0) {
                                Text(" · ${fmtTime(file.lastModified)}", fontSize = 12.sp, color = TextDim)
                            }
                        }
                        if (downloaded != null) {
                            Spacer(Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = AccentGreen, modifier = Modifier.size(12.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Downloaded", fontSize = 11.sp, color = AccentGreen, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }

                // Progress
                if (progress != null) {
                    Spacer(Modifier.height(16.dp))
                    LinearProgressIndicator(progress, Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)), AccentBlue, trackColor = BorderDefault)
                    Text("${(progress * 100).toInt()}%", Modifier.fillMaxWidth().padding(top = 4.dp), fontSize = 11.sp, color = AccentBlue, fontFamily = FontFamily.Monospace, textAlign = TextAlign.End)
                }

                Spacer(Modifier.height(24.dp))

                // Action buttons
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (downloaded != null) {
                        ActionButton(Modifier.weight(1f), "Open", Icons.Rounded.OpenInNew, AccentBlue) { onOpen(downloaded) }
                        ActionButton(Modifier.weight(1f), "Share", Icons.Rounded.Share, Color(0xFFA855F7)) { onShare(downloaded) }
                    } else {
                        ActionButton(Modifier.weight(1f), if (progress != null) "Downloading…" else "Download", Icons.Rounded.Download, AccentBlue, enabled = progress == null) { onDownload() }
                    }
                    ActionButton(Modifier.weight(1f), "Delete", Icons.Rounded.DeleteOutline, AccentRed) { onDelete() }
                }
            }
        }
    }
}

@Composable
private fun ActionButton(modifier: Modifier, label: String, icon: ImageVector, color: Color, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(onClick, modifier.height(48.dp), shape = RoundedCornerShape(12.dp), enabled = enabled,
        border = androidx.compose.foundation.BorderStroke(1.dp, if (enabled) color.copy(alpha = 0.3f) else BorderDefault),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color, disabledContentColor = TextDim)) {
        Icon(icon, null, Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// HELPERS
// ═════════════════════════════════════════════════════════════════════════════
private fun fileIcon(f: RemoteFile): ImageVector = if (f.isDirectory) Icons.Rounded.Folder else when (f.name.substringAfterLast(".", "").lowercase()) {
    "jpg","jpeg","png","gif","webp","bmp","svg" -> Icons.Rounded.Image; "mp4","mkv","avi","mov","webm" -> Icons.Rounded.VideoFile
    "mp3","wav","flac","aac","ogg","m4a" -> Icons.Rounded.MusicNote; "pdf" -> Icons.Rounded.PictureAsPdf
    "zip","tar","gz","rar","7z" -> Icons.Rounded.FolderZip; "doc","docx","txt","md" -> Icons.Rounded.Article
    "xls","xlsx","csv" -> Icons.Rounded.TableChart; "apk" -> Icons.Rounded.Android; else -> Icons.Rounded.InsertDriveFile
}

private fun fileIconColor(f: RemoteFile): Color = when (f.name.substringAfterLast(".", "").lowercase()) {
    "jpg","jpeg","png","gif","webp","bmp","svg" -> Color(0xFF22D3EE); "mp4","mkv","avi","mov","webm" -> Color(0xFFF472B6)
    "mp3","wav","flac","aac","ogg","m4a" -> Color(0xFFA78BFA); "pdf" -> Color(0xFFEF4444)
    "zip","tar","gz","rar","7z" -> Color(0xFFFBBF24); "doc","docx","txt","md" -> Color(0xFF60A5FA)
    "xls","xlsx","csv" -> Color(0xFF34D399); "apk" -> Color(0xFF4ADE80); else -> Color(0xFF94A3B8)
}

private fun extColor(ext: String) = when (ext.lowercase()) {
    "jpg","jpeg","png","gif","webp","bmp","svg" -> Color(0xFF22D3EE); "mp4","mkv","avi","mov","webm" -> Color(0xFFF472B6)
    "mp3","wav","flac","aac","ogg","m4a" -> Color(0xFFA78BFA); "pdf" -> Color(0xFFEF4444)
    "zip","tar","gz","rar","7z" -> Color(0xFFFBBF24); "doc","docx","txt","md" -> Color(0xFF60A5FA)
    "xls","xlsx","csv" -> Color(0xFF34D399); "apk" -> Color(0xFF4ADE80); else -> Color(0xFF94A3B8)
}

private fun fmtSize(bytes: Long): String {
    val u = listOf("B","KB","MB","GB"); var v = bytes.toDouble(); var i = 0
    while (v >= 1024 && i < u.size - 1) { v /= 1024; i++ }
    return "%.1f %s".format(v, u[i])
}

private fun fmtTime(ms: Long): String {
    if (ms <= 0) return ""
    val d = System.currentTimeMillis() - ms
    return when {
        d < 60_000L -> "just now"; d < 3_600_000L -> "${d / 60_000}m ago"
        d < 86_400_000L -> "${d / 3_600_000}h ago"; d < 604_800_000L -> "${d / 86_400_000}d ago"
        else -> java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault()).format(java.util.Date(ms))
    }
}
