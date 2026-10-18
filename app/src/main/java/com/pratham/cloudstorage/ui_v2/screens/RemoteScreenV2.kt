package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.RemoteClientSnapshot
import com.pratham.cloudstorage.RemoteConnectionStatus
import com.pratham.cloudstorage.transferBytes
import com.pratham.cloudstorage.ui_v2.components.BrutalistBadge
import com.pratham.cloudstorage.ui_v2.components.BrutalistButton
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.pratham.cloudstorage.ui_v2.theme.*

private fun createQrBitmap(content: String, size: Int = 512): Bitmap? {
    if (content.isBlank()) return null
    return try {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        for (x in 0 until size) {
            for (y in 0 until size) {
                bitmap.setPixel(x, y, if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE)
            }
        }
        bitmap
    } catch (e: Exception) {
        null
    }
}

/**
 * Screen 10-inspired: Enablit Remote Client Screen.
 * Connect to another device remotely using Connect Code or QR code.
 */
@Composable
fun RemoteScreenV2(
    remoteSnapshot: RemoteClientSnapshot,
    shareCode: String = "",
    relayBaseUrl: String = "",
    onScanQr: () -> Unit = {},
    onConnectRemote: (nodeId: String, relayUrl: String, username: String, pass: String) -> Unit,
    onDisconnectRemote: () -> Unit,
    onRefreshFiles: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = remoteSnapshot.status == RemoteConnectionStatus.CONNECTED
    var nodeIdInput by remember { mutableStateOf("") }
    var relayUrlInput by remember { mutableStateOf("https://easy-storage-relay.onrender.com") }
    var usernameInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var showMyQrModal by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CanvasV2)
            .statusBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ── Top Header ────────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "REMOTE ACCESS",
                    style = EnablitTypographyV2.titleLarge,
                    color = CharcoalV2,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isConnected) "Connected to remote device" else "Browse files on another device",
                    style = EnablitTypographyV2.bodySmall,
                    color = CharcoalMutedV2
                )
            }

            if (isConnected) {
                TextButton(onClick = onDisconnectRemote) {
                    Text(
                        text = "DISCONNECT",
                        style = EnablitTypographyV2.labelSmall,
                        color = FlameRedV2,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                BrutalistBadge(
                    text = "REMOTE",
                    backgroundColor = ElectricBlueContainerV2,
                    textColor = CharcoalV2
                )
            }
        }

        if (!isConnected) {
            // Quick QR Actions Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BrutalistButton(
                    text = "SCAN QR",
                    onClick = onScanQr,
                    backgroundColor = CharcoalV2,
                    textColor = Color.White,
                    shadowColor = EnablitYellowV2,
                    icon = Icons.Filled.QrCodeScanner,
                    modifier = Modifier.weight(1f)
                )

                BrutalistButton(
                    text = "GENERATE QR",
                    onClick = { showMyQrModal = true },
                    backgroundColor = SurfaceContainerLowestV2,
                    textColor = CharcoalV2,
                    shadowColor = CharcoalV2,
                    icon = Icons.Filled.QrCode,
                    modifier = Modifier.weight(1f)
                )
            }

            // Connection Form
            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                BrutalistCard(
                    backgroundColor = SurfaceContainerLowestV2,
                    shadowColor = CharcoalV2,
                    shadowOffset = 4.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "CONNECT TO ANOTHER DEVICE",
                            style = EnablitTypographyV2.titleMedium,
                            color = CharcoalV2,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Enter the 6-digit Connect Code or scan their QR code.",
                            style = EnablitTypographyV2.bodySmall,
                            color = CharcoalMutedV2
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        OutlinedTextField(
                            value = nodeIdInput,
                            onValueChange = { nodeIdInput = it },
                            label = { Text("Connect Code or Device ID", style = EnablitTypographyV2.labelSmall) },
                            placeholder = { Text("e.g. 684-920") },
                            trailingIcon = {
                                IconButton(onClick = onScanQr) {
                                    Icon(
                                        imageVector = Icons.Filled.QrCodeScanner,
                                        contentDescription = "Scan QR",
                                        tint = CharcoalV2
                                    )
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CharcoalV2,
                                unfocusedBorderColor = OutlineVariantV2
                            )
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = usernameInput,
                            onValueChange = { usernameInput = it },
                            label = { Text("Username", style = EnablitTypographyV2.labelSmall) },
                            placeholder = { Text("e.g. friend1") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CharcoalV2,
                                unfocusedBorderColor = OutlineVariantV2
                            )
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            label = { Text("Password", style = EnablitTypographyV2.labelSmall) },
                            placeholder = { Text("Enter node password") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CharcoalV2,
                                unfocusedBorderColor = OutlineVariantV2
                            )
                        )

                        if (remoteSnapshot.error != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = remoteSnapshot.error,
                                color = AlertRedV2,
                                style = EnablitTypographyV2.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        BrutalistButton(
                            text = if (remoteSnapshot.status == RemoteConnectionStatus.CONNECTING) "CONNECTING..." else "CONNECT",
                            onClick = {
                                onConnectRemote(nodeIdInput.trim(), relayUrlInput.trim(), usernameInput.trim(), passwordInput.trim())
                            },
                            backgroundColor = CharcoalV2,
                            textColor = Color.White,
                            shadowColor = EnablitYellowV2,
                            enabled = nodeIdInput.isNotBlank() && remoteSnapshot.status != RemoteConnectionStatus.CONNECTING
                        )
                    }
                }
            }

            if (showMyQrModal) {
                AlertDialog(
                    onDismissRequest = { showMyQrModal = false },
                    containerColor = CanvasV2,
                    shape = RoundedCornerShape(0.dp),
                    title = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "MY NODE QR CODE",
                                style = EnablitTypographyV2.titleMedium,
                                color = CharcoalV2,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(onClick = { showMyQrModal = false }) {
                                Icon(imageVector = Icons.Filled.Close, contentDescription = "Close", tint = CharcoalV2)
                            }
                        }
                    },
                    text = {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Scan this QR code from another device's Remote tab to connect instantly.",
                                style = EnablitTypographyV2.bodySmall,
                                color = CharcoalMutedV2,
                                textAlign = TextAlign.Center
                            )

                            val qrContent = remember(shareCode) {
                                if (shareCode.isNotBlank()) {
                                    "easystoragecloud://join?code=$shareCode&v=1"
                                } else "ENABLIT_NODE"
                            }

                            val qrBitmap = remember(qrContent) {
                                createQrBitmap(qrContent, 512)
                            }

                            if (qrBitmap != null) {
                                Box(
                                    modifier = Modifier
                                        .background(Color.White)
                                        .border(2.dp, CharcoalV2)
                                        .padding(12.dp)
                                ) {
                                    Image(
                                        bitmap = qrBitmap.asImageBitmap(),
                                        contentDescription = "Node QR Code",
                                        modifier = Modifier.size(190.dp)
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(SurfaceContainerLowV2)
                                    .border(1.5.dp, CharcoalV2)
                                    .padding(vertical = 8.dp, horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (shareCode.isNotBlank()) {
                                        val clean = shareCode.take(6).uppercase()
                                        if (clean.length == 6) "${clean.take(3)}-${clean.takeLast(3)}" else clean
                                    } else "NO CODE",
                                    style = EnablitTypographyV2.titleLarge.copy(
                                        fontFamily = FontFamily.Monospace,
                                        letterSpacing = 3.sp
                                    ),
                                    color = CharcoalV2,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    },
                    confirmButton = {
                        BrutalistButton(
                            text = "DONE",
                            onClick = { showMyQrModal = false },
                            backgroundColor = CharcoalV2,
                            textColor = Color.White,
                            shadowColor = EnablitYellowV2
                        )
                    }
                )
            }
        } else {
            // Connected: Browse Remote Files
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "REMOTE DIRECTORY // ${remoteSnapshot.currentPath}",
                    style = EnablitTypographyV2.labelSmall,
                    color = CharcoalMutedV2,
                    fontFamily = FontFamily.Monospace
                )
                IconButton(onClick = onRefreshFiles) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh",
                        tint = CharcoalV2
                    )
                }
            }

            if (remoteSnapshot.files.isEmpty()) {
                BrutalistCard(
                    backgroundColor = SurfaceContainerLowestV2,
                    shadowOffset = 3.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No files found in remote folder.",
                            style = EnablitTypographyV2.bodyMedium,
                            color = CharcoalMutedV2
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(remoteSnapshot.files) { file ->
                        BrutalistCard(
                            backgroundColor = SurfaceContainerLowestV2,
                            shadowOffset = 2.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (file.isDirectory) Icons.Filled.Folder else Icons.Filled.InsertDriveFile,
                                        contentDescription = null,
                                        tint = if (file.isDirectory) EnablitYellowV2 else CharcoalV2
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = file.name,
                                            style = EnablitTypographyV2.labelMedium,
                                            color = CharcoalV2,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = transferBytes(file.size),
                                            style = EnablitTypographyV2.bodySmall.copy(fontSize = 11.sp),
                                            color = CharcoalMutedV2
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
