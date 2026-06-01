package com.pratham.cloudstorage

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import com.journeyapps.barcodescanner.ScanContract
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.zIndex
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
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
}

// ═════════════════════════════════════════════════════════════════════════════
// SCREEN 1: CONNECT SCREEN
// ═════════════════════════════════════════════════════════════════════════════
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectScreen(viewModel: RemoteVaultViewModel, state: ConnectionState) {
    val shareCode by viewModel.shareCode.collectAsState()
    val username by viewModel.username.collectAsState()
    val password by viewModel.password.collectAsState()
    var passVisible by remember { mutableStateOf(false) }

    val isConnecting = state is ConnectionState.Connecting

    Box(Modifier.fillMaxSize()) {
        RadarBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(110.dp))

            // Vibrant Local Share Code Display
            val context = LocalContext.current
            val prefs = remember { context.getSharedPreferences("cloud_storage_app", android.content.Context.MODE_PRIVATE) }
            val localShareCode = remember { prefs.getString("share_code", "") ?: "" }
            var showQrCode by remember { mutableStateOf(false) }

            if (localShareCode.isNotBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                    colors = CardDefaults.cardColors(containerColor = VaultTheme.AccentBlue.copy(alpha = 0.1f)),
                    border = BorderStroke(1.dp, VaultTheme.AccentBlue.copy(alpha = 0.3f)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("YOUR CONNECTION CODE", fontSize = 10.sp, color = VaultTheme.AccentBlue, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
                            Text(localShareCode, fontSize = 28.sp, color = Color.White, letterSpacing = 6.sp, fontWeight = FontWeight.Bold, fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily)
                        }
                        IconButton(onClick = { showQrCode = true }, modifier = Modifier.background(VaultTheme.AccentBlue.copy(alpha = 0.2f), CircleShape)) {
                            Icon(Icons.Rounded.QrCode, contentDescription = "Show QR Code", tint = VaultTheme.AccentBlue)
                        }
                    }
                }
            }

            if (showQrCode && localShareCode.isNotBlank()) {
                val authPrefs = remember { context.getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE) }
                val localUsername = remember { NodeSecurity.getStoredUsername(authPrefs) ?: "admin" }
                val localPassword = remember { NodeSecurity.getStoredPasswordPlain(authPrefs) ?: "" }
                ShareQRCodeDialog(localShareCode, localUsername, localPassword, onDismiss = { showQrCode = false })
            }
            
            Text("Connect to Device", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("Enter a connection code to link devices", fontSize = 14.sp, color = VaultTheme.TextMuted)
            
            Spacer(modifier = Modifier.height(24.dp))

            // Credentials Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = VaultTheme.BgSurface),
                border = BorderStroke(1.dp, VaultTheme.BorderDefault),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // SHARE CODE
                    Column {
                        Text("Connection Code", fontSize = 10.sp, color = VaultTheme.TextHint, letterSpacing = 1.sp)
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(
                            value = shareCode,
                            onValueChange = { viewModel.updateShareCode(it) },
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = TextStyle(fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily, fontSize = 22.sp, letterSpacing = 4.sp, color = VaultTheme.TextPrimary),
                            leadingIcon = { Icon(Icons.Rounded.Wifi, null, tint = VaultTheme.TextMuted) },
                            trailingIcon = {
                                val qrLauncher = androidx.activity.compose.rememberLauncherForActivityResult(ScanContract()) { result ->
                                    if (result.contents != null) {
                                        try {
                                            val json = org.json.JSONObject(result.contents)
                                            val c = json.optString("c", "")
                                            val u = json.optString("u", "")
                                            val p = json.optString("p", "")
                                            if (c.isNotBlank()) {
                                                viewModel.updateShareCode(c)
                                                if (u.isNotBlank()) viewModel.updateUsername(u)
                                                if (p.isNotBlank()) {
                                                    viewModel.updatePassword(p)
                                                    viewModel.connect()
                                                }
                                            } else {
                                                viewModel.updateShareCode(result.contents)
                                            }
                                        } catch (e: Exception) {
                                            viewModel.updateShareCode(result.contents)
                                        }
                                    }
                                }
                                IconButton(onClick = {
                                    val options = com.journeyapps.barcodescanner.ScanOptions()
                                    options.setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
                                    options.setPrompt("Scan Connection Code")
                                    options.setBeepEnabled(false)
                                    options.setOrientationLocked(false)
                                    qrLauncher.launch(options)
                                }) {
                                    Icon(Icons.Rounded.QrCodeScanner, null, tint = VaultTheme.AccentBlue)
                                }
                            },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Password),
                            visualTransformation = VisualTransformation.None,
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VaultTheme.AccentBlue, unfocusedBorderColor = VaultTheme.BorderDefault,
                                focusedContainerColor = VaultTheme.BgCard, unfocusedContainerColor = VaultTheme.BgCard, cursorColor = VaultTheme.AccentBlue
                            )
                        )
                    }

                    // USERNAME
                    Column {
                        Text("USERNAME", fontSize = 10.sp, color = VaultTheme.TextHint, letterSpacing = 1.sp)
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(
                            value = username,
                            onValueChange = { viewModel.updateUsername(it) },
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = TextStyle(fontSize = 14.sp, color = VaultTheme.TextPrimary),
                            leadingIcon = { Icon(Icons.Rounded.Person, null, tint = VaultTheme.TextMuted) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VaultTheme.AccentBlue, unfocusedBorderColor = VaultTheme.BorderDefault,
                                focusedContainerColor = VaultTheme.BgCard, unfocusedContainerColor = VaultTheme.BgCard, cursorColor = VaultTheme.AccentBlue
                            )
                        )
                    }

                    // PASSKEY
                    Column {
                        Text("PASSKEY", fontSize = 10.sp, color = VaultTheme.TextHint, letterSpacing = 1.sp)
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(
                            value = password,
                            onValueChange = { viewModel.updatePassword(it) },
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = TextStyle(fontSize = 14.sp, color = VaultTheme.TextPrimary),
                            leadingIcon = { Icon(Icons.Rounded.Lock, null, tint = VaultTheme.TextMuted) },
                            trailingIcon = {
                                IconButton(onClick = { passVisible = !passVisible }) {
                                    Icon(if (passVisible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, null, tint = VaultTheme.TextMuted)
                                }
                            },
                            visualTransformation = if (passVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VaultTheme.AccentBlue, unfocusedBorderColor = VaultTheme.BorderDefault,
                                focusedContainerColor = VaultTheme.BgCard, unfocusedContainerColor = VaultTheme.BgCard, cursorColor = VaultTheme.AccentBlue
                            )
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            // Connect Button
            AnimatedScaleButton(
                onClick = { viewModel.connect() },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = VaultTheme.AccentBlue),
                enabled = !isConnecting
            ) {
                if (isConnecting) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Text("Establish P2P Link", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Shield, null, tint = VaultTheme.AccentGreen, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("End-to-end encrypted · WebRTC P2P", fontSize = 12.sp, color = VaultTheme.TextMuted)
            }

            // Connection Steps
            AnimatedVisibility(visible = isConnecting, enter = expandVertically()) {
                if (state is ConnectionState.Connecting) {
                    ConnectionStepsCard(state.step)
                }
            }
        }

        // Error Dialog
        if (state is ConnectionState.Failed) {
            AlertDialog(
                onDismissRequest = { viewModel.disconnect() },
                title = { Text("Connection Failed", color = VaultTheme.TextPrimary) },
                text = { Text(state.reason, color = VaultTheme.TextMuted) },
                confirmButton = {
                    TextButton(onClick = { viewModel.disconnect() }) {
                        Text("Dismiss", color = VaultTheme.AccentBlue)
                    }
                },
                containerColor = VaultTheme.BgSurface,
                titleContentColor = VaultTheme.TextPrimary,
                textContentColor = VaultTheme.TextMuted
            )
        }

        if (isConnecting) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.85f))
                    .clickable(enabled = false) {},
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val infiniteTransition = androidx.compose.animation.core.rememberInfiniteTransition()
                    val offset by infiniteTransition.animateFloat(
                        initialValue = -30f,
                        targetValue = 30f,
                        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                            animation = androidx.compose.animation.core.tween(800, easing = androidx.compose.animation.core.LinearEasing),
                            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
                        )
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Smartphone, contentDescription = null, modifier = Modifier.size(64.dp), tint = VaultTheme.AccentBlue)
                        Spacer(modifier = Modifier.width(24.dp))
                        Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(48.dp).offset(x = offset.dp), tint = VaultTheme.AccentGreen)
                        Spacer(modifier = Modifier.width(24.dp))
                        Icon(Icons.Rounded.Dns, contentDescription = null, modifier = Modifier.size(64.dp), tint = VaultTheme.AccentBlue)
                    }
                    Spacer(Modifier.height(32.dp))
                    Text("Establishing Secure P2P Link...", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Spacer(Modifier.height(24.dp))
                    TextButton(onClick = { viewModel.disconnect() }) {
                        Text("Cancel", color = VaultTheme.AccentBlue, fontSize = 16.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionStepsCard(activeStep: ConnectionStep) {
    Card(Modifier.fillMaxWidth().padding(top = 24.dp), colors = CardDefaults.cardColors(containerColor = VaultTheme.BgSurface), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ConnectionStepRow("Signaling", ConnectionStep.SIGNALING, activeStep)
            ConnectionStepRow("ICE Negotiation", ConnectionStep.ICE_NEGOTIATION, activeStep)
            ConnectionStepRow("Authenticating", ConnectionStep.AUTHENTICATING, activeStep)
        }
    }
}

@Composable
private fun ConnectionStepRow(label: String, step: ConnectionStep, activeStep: ConnectionStep) {
    val status = when {
        activeStep.ordinal > step.ordinal -> 2 // Complete
        activeStep.ordinal == step.ordinal -> 1 // Active
        else -> 0 // Pending
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
            when (status) {
                2 -> Box(Modifier.size(8.dp).clip(CircleShape).background(VaultTheme.AccentGreen))
                1 -> CircularProgressIndicator(Modifier.size(12.dp), color = VaultTheme.AccentBlue, strokeWidth = 1.5.dp)
                0 -> Box(Modifier.size(8.dp).clip(CircleShape).border(1.dp, VaultTheme.TextHint, CircleShape))
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 14.sp, color = when (status) { 2 -> VaultTheme.TextMuted; 1 -> Color.White; else -> VaultTheme.TextHint })
    }
}

@Composable
private fun RadarBackground() {
    val inf = rememberInfiniteTransition()
    val r1 by inf.animateFloat(0.6f, 1.4f, infiniteRepeatable(tween(2500, easing = LinearEasing), RepeatMode.Restart))
    val r2 by inf.animateFloat(0.6f, 1.4f, infiniteRepeatable(tween(3500, easing = LinearEasing), RepeatMode.Restart))
    val r3 by inf.animateFloat(0.6f, 1.4f, infiniteRepeatable(tween(4500, easing = LinearEasing), RepeatMode.Restart))

    Canvas(Modifier.fillMaxWidth().height(200.dp)) {
        val center = Offset(size.width / 2, size.height / 2)
        drawCircle(color = VaultTheme.AccentBlue.copy(alpha = 0.04f), radius = 100.dp.toPx() * r1, center = center, style = Stroke(2.dp.toPx()))
        drawCircle(color = VaultTheme.AccentBlue.copy(alpha = 0.03f), radius = 100.dp.toPx() * r2, center = center, style = Stroke(2.dp.toPx()))
        drawCircle(color = VaultTheme.AccentBlue.copy(alpha = 0.02f), radius = 100.dp.toPx() * r3, center = center, style = Stroke(2.dp.toPx()))
    }
    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Wifi, null, tint = VaultTheme.AccentBlue, modifier = Modifier.size(32.dp))
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// SCREEN 2: FILE EXPLORER (AIRDROP STYLE)
// ═════════════════════════════════════════════════════════════════════════════
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileExplorerScreen(viewModel: RemoteVaultViewModel, peerInfo: VaultPeerInfo) {
    val files by viewModel.filteredAndSortedFiles.collectAsState()
    val currentPath by viewModel.currentPath.collectAsState()
    val selectedFiles by viewModel.selectedFiles.collectAsState()
    val activeTransfers by TransferManager.transferItems.collectAsState(initial = emptyMap())
    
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
                        FlyingFileAnimation(isUpload = !transfer.isDownload)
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileDetailSheet(file: RemoteFile, viewModel: RemoteVaultViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = VaultTheme.BgSurface, shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("====", color = VaultTheme.TextHint)
            Spacer(Modifier.height(16.dp))
            Icon(fileIcon(file), null, tint = fileColor(file), modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(8.dp))
            Text(file.name, fontSize = 18.sp, color = Color.White, textAlign = TextAlign.Center)
            Text("${fmtSize(file.size)} · ${file.name.substringAfterLast(".", "").uppercase()} · ${fmtTime(file.lastModified)}", fontSize = 13.sp, color = VaultTheme.TextMuted, fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily)
            
            Spacer(Modifier.height(24.dp))
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = VaultTheme.BgCard), shape = RoundedCornerShape(8.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetaRow("PATH", file.path)
                    MetaRow("SIZE", fmtSize(file.size))
                    MetaRow("TYPE", file.name.substringAfterLast(".", "").uppercase())
                }
            }
            
            Spacer(Modifier.height(24.dp))
            
            val completedDownloads by viewModel.completedDownloads.collectAsState(emptyList())
            val downloaded = completedDownloads.find { it.name == file.path.substringAfterLast("/") }
            var previewing by remember { mutableStateOf(false) }

            LaunchedEffect(downloaded, previewing) {
                if (downloaded != null && previewing) {
                    previewing = false
                    viewModel.openFile(downloaded.localFile)
                }
            }

            if (downloaded != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { viewModel.openFile(downloaded.localFile) }, modifier = Modifier.weight(1f).height(52.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = VaultTheme.AccentGreen), border = BorderStroke(1.dp, VaultTheme.AccentGreen)) { Text("Preview") }
                    OutlinedButton(onClick = { viewModel.shareFile(downloaded.localFile) }, modifier = Modifier.weight(1f).height(52.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = VaultTheme.AccentBlue), border = BorderStroke(1.dp, VaultTheme.AccentBlue)) { Text("Share") }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { 
                        viewModel.downloadFile(file)
                        previewing = true 
                    }, modifier = Modifier.weight(1f).height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = VaultTheme.AccentGreen)) {
                        Icon(Icons.Rounded.Visibility, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Preview")
                    }
                    Button(onClick = { 
                        viewModel.downloadFile(file)
                        onDismiss() 
                    }, modifier = Modifier.weight(1f).height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = VaultTheme.AccentBlue)) {
                        Icon(Icons.Rounded.Download, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Download")
                    }
                }
            }
            
            Spacer(Modifier.height(8.dp))
            var confirmDel by remember { mutableStateOf(false) }
            OutlinedButton(onClick = { confirmDel = true }, modifier = Modifier.fillMaxWidth().height(52.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = VaultTheme.AccentRed), border = BorderStroke(1.dp, VaultTheme.AccentRed)) {
                Icon(Icons.Rounded.Delete, null)
                Spacer(Modifier.width(8.dp))
                Text("Delete from remote")
            }
            AnimatedVisibility(confirmDel, enter = expandVertically()) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Permanently delete?", color = Color.White, modifier = Modifier.weight(1f))
                    TextButton(onClick = { confirmDel = false }) { Text("Cancel", color = VaultTheme.TextMuted) }
                    Button(onClick = { viewModel.deleteRemoteFile(file.path); onDismiss() }, colors = ButtonDefaults.buttonColors(containerColor = VaultTheme.AccentRed)) { Text("Confirm") }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun MetaRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, fontSize = 11.sp, color = VaultTheme.TextHint, modifier = Modifier.weight(1f))
        Text(value, fontSize = 13.sp, color = VaultTheme.TextPrimary, fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily)
    }
}

@Composable
private fun AnimatedScaleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: androidx.compose.ui.graphics.Shape,
    colors: ButtonColors,
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(targetValue = if (isPressed) 0.85f else 1f)
    
    Button(
        onClick = onClick,
        modifier = modifier.scale(scale),
        enabled = enabled,
        shape = shape,
        colors = colors,
        interactionSource = interactionSource,
        content = content
    )
}

private fun fileIcon(f: RemoteFile): ImageVector = if (f.isDirectory) Icons.Rounded.Folder else when (f.name.substringAfterLast(".", "").lowercase()) {
    "jpg","jpeg","png","gif","webp","bmp","svg" -> Icons.Rounded.Image; "mp4","mkv","avi","mov","webm" -> Icons.Rounded.VideoFile
    "mp3","wav","flac","aac","ogg","m4a" -> Icons.Rounded.MusicNote; "pdf" -> Icons.Rounded.PictureAsPdf
    "zip","tar","gz","rar","7z" -> Icons.Rounded.FolderZip; "doc","docx","txt","md" -> Icons.Rounded.Article
    "xls","xlsx","csv" -> Icons.Rounded.TableChart; "apk" -> Icons.Rounded.Android; else -> Icons.Rounded.InsertDriveFile
}

private fun fileColor(f: RemoteFile): Color = when (f.name.substringAfterLast(".", "").lowercase()) {
    "jpg","jpeg","png","gif","webp","bmp","svg" -> Color(0xFF0284C7); "mp4","mkv","avi","mov","webm" -> Color(0xFFDB2777)
    "mp3","wav","flac","aac","ogg","m4a" -> Color(0xFF7C3AED); "pdf" -> Color(0xFFDC2626)
    "zip","tar","gz","rar","7z" -> Color(0xFFD97706); "doc","docx","txt","md" -> Color(0xFF2563EB)
    "xls","xlsx","csv" -> Color(0xFF34D399); "apk" -> Color(0xFF16A34A); else -> VaultTheme.TextMuted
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
        else -> java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(ms))
    }
}

@Composable
private fun ShareQRCodeDialog(shareCode: String, username: String, password: String, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val connectedPeers by ServerService.connectedPeersFlow.collectAsState()
    var qrBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    
    LaunchedEffect(connectedPeers.size) {
        if (connectedPeers.isNotEmpty()) {
            android.widget.Toast.makeText(context, "Device connected successfully!", android.widget.Toast.LENGTH_SHORT).show()
            onDismiss()
        }
    }
    
    LaunchedEffect(shareCode, username, password) {
        val bitmap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val payload = org.json.JSONObject().apply {
                    put("c", shareCode)
                    put("u", username)
                    put("p", password)
                }.toString()
                val encoder = com.journeyapps.barcodescanner.BarcodeEncoder()
                encoder.encodeBitmap(payload, com.google.zxing.BarcodeFormat.QR_CODE, 600, 600)
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }
        if (bitmap != null) {
            qrBitmap = bitmap.asImageBitmap()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultTheme.BgSurface,
        title = { Text("Your Connection Code", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text("Scan this QR Code to connect instantly.", fontSize = 14.sp, color = VaultTheme.TextMuted, textAlign = TextAlign.Center)
                Spacer(Modifier.height(24.dp))
                if (qrBitmap != null) {
                    Box(modifier = Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(12.dp)) {
                        Image(
                            bitmap = qrBitmap!!,
                            contentDescription = "QR Code",
                            modifier = Modifier.size(240.dp)
                        )
                    }
                } else {
                    Box(Modifier.size(240.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = VaultTheme.AccentBlue)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(shareCode, fontSize = 28.sp, color = VaultTheme.AccentBlue, letterSpacing = 8.sp, fontWeight = FontWeight.Bold, fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily)
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = VaultTheme.AccentBlue), modifier = Modifier.fillMaxWidth()) {
                Text("Close")
            }
        }
    )
}
