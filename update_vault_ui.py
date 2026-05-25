import re
import sys

with open('app/src/main/java/com/pratham/cloudstorage/RemoteVaultScreen.kt', 'r') as f:
    content = f.read()

# Add imports
imports_to_add = """
import androidx.compose.foundation.lazy.grid.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.zIndex
"""
content = content.replace('import androidx.compose.foundation.lazy.*', 'import androidx.compose.foundation.lazy.*\n' + imports_to_add.strip())

# Replace RemoteVaultScreen
new_remote_vault_screen = """@Composable
fun RemoteVaultScreen(
    viewModel: RemoteVaultViewModel,
    modifier: Modifier = Modifier
) {
    val connectionState by viewModel.connectionState.collectAsState()
    var showSuccessAnim by remember { mutableStateOf(false) }
    var hasShownSuccess by remember { mutableStateOf(false) }
    
    LaunchedEffect(connectionState) {
        if (connectionState is ConnectionState.Connected && !hasShownSuccess) {
            showSuccessAnim = true
            hasShownSuccess = true
            kotlinx.coroutines.delay(2500)
            showSuccessAnim = false
        } else if (connectionState !is ConnectionState.Connected) {
            hasShownSuccess = false
            showSuccessAnim = false
        }
    }

    Box(modifier = modifier.fillMaxSize().background(VaultTheme.BgDeep)) {
        when (val state = connectionState) {
            is ConnectionState.Idle, is ConnectionState.Failed -> {
                ConnectScreen(viewModel, state)
            }
            is ConnectionState.Connecting -> {
                ConnectScreen(viewModel, state)
            }
            is ConnectionState.Connected -> {
                AnimatedContent(
                    targetState = showSuccessAnim,
                    transitionSpec = {
                        fadeIn(tween(500)) togetherWith fadeOut(tween(500))
                    }
                ) { isSuccess ->
                    if (isSuccess) {
                        ConnectionSuccessScreen(state.peerInfo)
                    } else {
                        FileExplorerScreen(viewModel, state.peerInfo)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionSuccessScreen(peerInfo: VaultPeerInfo) {
    val infiniteTransition = rememberInfiniteTransition()
    val scale by infiniteTransition.animateFloat(0.8f, 1.2f, infiniteRepeatable(tween(1000), RepeatMode.Reverse))
    val alpha by infiniteTransition.animateFloat(0.5f, 0f, infiniteRepeatable(tween(1000)))
    
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(200.dp)) {
            drawCircle(color = VaultTheme.AccentGreen.copy(alpha = alpha), radius = size.width / 2 * scale)
            drawCircle(color = VaultTheme.AccentGreen.copy(alpha = alpha * 0.5f), radius = size.width / 2 * (scale * 1.5f))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.zIndex(2f)) {
            Box(Modifier.size(80.dp).clip(CircleShape).background(VaultTheme.AccentGreen), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(48.dp))
            }
            Spacer(Modifier.height(24.dp))
            Text("Connected!", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(8.dp))
            Text("Secure P2P link established with", fontSize = 14.sp, color = VaultTheme.TextMuted)
            Text(peerInfo.name, fontSize = 18.sp, color = VaultTheme.AccentBlue, fontWeight = FontWeight.Bold)
        }
    }
}"""

content = re.sub(r'@Composable\nfun RemoteVaultScreen\(.*?\n    }\n}', new_remote_vault_screen, content, flags=re.DOTALL)

# Replace SCREEN 2 completely
new_screen_2 = """// ═════════════════════════════════════════════════════════════════════════════
// SCREEN 2: FILE EXPLORER (AIRDROP STYLE)
// ═════════════════════════════════════════════════════════════════════════════
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileExplorerScreen(viewModel: RemoteVaultViewModel, peerInfo: VaultPeerInfo) {
    val files by viewModel.filteredAndSortedFiles.collectAsState()
    val currentPath by viewModel.currentPath.collectAsState()
    val selectedFiles by viewModel.selectedFiles.collectAsState()
    val activeTransfers by TransferManager.transferItems.collectAsStateWithLifecycle(emptyMap())
    
    var showDisconnect by remember { mutableStateOf(false) }
    var detailFile by remember { mutableStateOf<RemoteFile?>(null) }
    
    val context = LocalContext.current
    val uploadLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.uploadFiles(uris, context)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Top App Bar
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (currentPath.isNotEmpty()) {
                    IconButton(onClick = { viewModel.navigateTo(currentPath.substringBeforeLast("/", "")) }) {
                        Icon(Icons.Rounded.ArrowBack, null, tint = VaultTheme.TextPrimary)
                    }
                } else {
                    Spacer(Modifier.width(48.dp))
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { showDisconnect = true }) { Icon(Icons.Rounded.PowerSettingsNew, null, tint = VaultTheme.AccentRed) }
            }
            
            // Device Radar (Airdrop Style Header)
            Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                // Background Radar
                val inf = rememberInfiniteTransition()
                val r1 by inf.animateFloat(0.5f, 1f, infiniteRepeatable(tween(2000), RepeatMode.Restart))
                val a1 by inf.animateFloat(0.3f, 0f, infiniteRepeatable(tween(2000), RepeatMode.Restart))
                Canvas(Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2, size.height / 2)
                    drawCircle(color = VaultTheme.AccentBlue.copy(alpha = a1), radius = 100.dp.toPx() * r1, center = center)
                    drawCircle(color = VaultTheme.AccentBlue.copy(alpha = a1 * 0.5f), radius = 140.dp.toPx() * r1, center = center)
                }
                
                // Active Transfer Animations (Flying Files)
                if (activeTransfers.isNotEmpty()) {
                    activeTransfers.values.forEach { transfer ->
                        if (transfer.status == TransferStatus.IN_PROGRESS) {
                            FlyingFileAnimation(isUpload = transfer.direction == TransferDirection.UPLOAD)
                        }
                    }
                }
                
                // Peer Avatar
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.zIndex(2f)) {
                    Box(Modifier.size(80.dp).clip(CircleShape).background(VaultTheme.BgCard).border(2.dp, VaultTheme.AccentBlue, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Smartphone, null, modifier = Modifier.size(40.dp), tint = VaultTheme.AccentBlue)
                        // Online badge
                        Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).size(12.dp).clip(CircleShape).background(VaultTheme.AccentGreen))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(peerInfo.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("Nearby · ${peerInfo.latencyMs}ms", fontSize = 12.sp, color = VaultTheme.AccentGreen, fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily)
                }
            }

            Spacer(Modifier.height(16.dp))

            // Bottom Sheet / File Grid
            Surface(
                modifier = Modifier.fillMaxWidth().weight(1f),
                color = VaultTheme.BgSurface,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                shadowElevation = 8.dp
            ) {
                Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    // Header inside sheet
                    Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (currentPath.isEmpty()) "Remote Files" else currentPath.substringAfterLast("/"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { uploadLauncher.launch("*/*") }) {
                            Icon(Icons.Rounded.Add, null, tint = VaultTheme.AccentBlue, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Send File", color = VaultTheme.AccentBlue, fontWeight = FontWeight.Bold)
                        }
                    }
                    
                    if (files.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(64.dp), tint = VaultTheme.TextHint.copy(alpha = 0.5f))
                                Spacer(Modifier.height(16.dp))
                                Text("This folder is empty.", color = VaultTheme.TextMuted, fontSize = 14.sp)
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 100.dp),
                            contentPadding = PaddingValues(bottom = 100.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            items(files) { file ->
                                AirdropFileCard(
                                    file = file,
                                    isSelected = selectedFiles.contains(file.path),
                                    onClick = { if (file.isDirectory) viewModel.navigateTo(file.path) else detailFile = file }
                                )
                            }
                        }
                    }
                }
            }
        }
        
        if (detailFile != null) {
            FileDetailSheet(detailFile!!, viewModel, { detailFile = null })
        }

        if (showDisconnect) {
            AlertDialog(
                onDismissRequest = { showDisconnect = false },
                containerColor = VaultTheme.BgSurface,
                title = { Text("Disconnect from Vault?", fontSize = 18.sp, color = Color.White) },
                text = { Text("Active transfers will be cancelled. Partial downloads may be incomplete.", fontSize = 14.sp, color = VaultTheme.TextMuted) },
                confirmButton = { Button(onClick = { showDisconnect = false; viewModel.disconnect() }, colors = ButtonDefaults.buttonColors(containerColor = VaultTheme.AccentRed)) { Text("Disconnect") } },
                dismissButton = { TextButton(onClick = { showDisconnect = false }) { Text("Cancel", color = VaultTheme.TextMuted) } }
            )
        }
    }
}

@Composable
private fun FlyingFileAnimation(isUpload: Boolean) {
    val inf = rememberInfiniteTransition()
    val progress by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing)))
    
    // Animate from bottom to center (upload) or center to bottom (download)
    val startY = if (isUpload) 200f else 0f
    val endY = if (isUpload) 0f else 200f
    
    val yOffset = startY + (endY - startY) * progress
    val alpha = if (progress < 0.2f) progress / 0.2f else if (progress > 0.8f) (1f - progress) / 0.2f else 1f
    
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(Modifier.offset(y = yOffset.dp, x = ((Math.random() * 40) - 20).dp).alpha(alpha), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.InsertDriveFile, null, tint = VaultTheme.AccentBlue.copy(alpha = 0.8f), modifier = Modifier.size(24.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AirdropFileCard(file: RemoteFile, isSelected: Boolean, onClick: () -> Unit) {
    var isHovered by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(targetValue = if (isHovered) 0.95f else 1f)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = LocalIndication.current,
                onClick = onClick
            )
    ) {
        val c = if (file.isDirectory) VaultTheme.FolderGold else fileColor(file)
        Box(
            Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (isSelected) VaultTheme.AccentBlue.copy(alpha = 0.2f) else c.copy(alpha = 0.1f))
                .border(if (isSelected) 2.dp else 0.dp, VaultTheme.AccentBlue, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(fileIcon(file), null, tint = c, modifier = Modifier.size(36.dp))
            if (isSelected) {
                Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(16.dp).clip(CircleShape).background(VaultTheme.AccentBlue), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(10.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = file.name,
            fontSize = 12.sp,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        if (!file.isDirectory) {
            Text(
                text = fmtSize(file.size),
                fontSize = 10.sp,
                color = VaultTheme.TextHint,
                fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}
"""

content = re.sub(r'// ═════════════════════════════════════════════════════════════════════════════\n// SCREEN 2: FILE EXPLORER.*?(?=@OptIn\(ExperimentalMaterial3Api::class\)\n@Composable\nprivate fun FileDetailSheet)', new_screen_2, content, flags=re.DOTALL)

with open('app/src/main/java/com/pratham/cloudstorage/RemoteVaultScreen.kt', 'w') as f:
    f.write(content)

print("Updated RemoteVaultScreen.kt")
