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
import com.pratham.cloudstorage.ui_v2.components.QrCodeModalV2
import com.pratham.cloudstorage.ui_v2.theme.*

/**
 * Screen 10-inspired: Enablit Remote Client Screen.
 * Connect to another device remotely using its node ID, console link or QR code.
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
    /** Node ID handed over from manual QR-pairing entry (S17: it used to be discarded). */
    initialNodeId: String? = null,
    modifier: Modifier = Modifier
) {
    val isConnected = remoteSnapshot.status == RemoteConnectionStatus.CONNECTED
    var nodeIdInput by remember(initialNodeId) { mutableStateOf(initialNodeId.orEmpty()) }
    var relayUrlInput by remember { mutableStateOf("https://easy-storage-relay.onrender.com") }
    var usernameInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var showMyQrModal by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GraphiteTheme.colors.bg)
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
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isConnected) "Connected to remote device" else "Browse files on another device",
                    style = EnablitTypographyV2.bodySmall,
                    color = GraphiteTheme.colors.text2
                )
            }

            if (isConnected) {
                TextButton(onClick = onDisconnectRemote) {
                    Text(
                        text = "DISCONNECT",
                        style = EnablitTypographyV2.labelSmall,
                        color = GraphiteTheme.colors.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                BrutalistBadge(
                    text = "REMOTE",
                    backgroundColor = GraphiteTheme.colors.infoBg,
                    textColor = GraphiteTheme.colors.text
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
                    backgroundColor = GraphiteTheme.colors.surface,
                borderColor = GraphiteTheme.colors.controlBorder,
                    textColor = GraphiteTheme.colors.text,
                    icon = Icons.Filled.QrCodeScanner,
                    modifier = Modifier.weight(1f)
                )

                BrutalistButton(
                    text = "GENERATE QR",
                    onClick = { showMyQrModal = true },
                    backgroundColor = GraphiteTheme.colors.surface,
                    textColor = GraphiteTheme.colors.text,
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
                    backgroundColor = GraphiteTheme.colors.surface,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "CONNECT TO ANOTHER DEVICE",
                            style = EnablitTypographyV2.titleMedium,
                            color = GraphiteTheme.colors.text,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Paste their node ID or console link, or scan their QR code.",
                            style = EnablitTypographyV2.bodySmall,
                            color = GraphiteTheme.colors.text2
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        OutlinedTextField(
                            value = nodeIdInput,
                            onValueChange = { nodeIdInput = it },
                            label = { Text("Node ID or console link", style = EnablitTypographyV2.labelSmall) },
                            placeholder = { Text("64-character node ID") },
                            trailingIcon = {
                                IconButton(onClick = onScanQr) {
                                    Icon(
                                        imageVector = Icons.Filled.QrCodeScanner,
                                        contentDescription = "Scan QR",
                                        tint = GraphiteTheme.colors.text
                                    )
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = GraphiteTheme.colors.primary,
                                unfocusedBorderColor = GraphiteTheme.colors.controlBorder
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
                                focusedBorderColor = GraphiteTheme.colors.primary,
                                unfocusedBorderColor = GraphiteTheme.colors.controlBorder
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
                                focusedBorderColor = GraphiteTheme.colors.primary,
                                unfocusedBorderColor = GraphiteTheme.colors.controlBorder
                            )
                        )

                        if (remoteSnapshot.error != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = remoteSnapshot.error,
                                color = GraphiteTheme.colors.error,
                                style = EnablitTypographyV2.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        BrutalistButton(
                            text = if (remoteSnapshot.status == RemoteConnectionStatus.CONNECTING) "CONNECTING..." else "CONNECT",
                            onClick = {
                                onConnectRemote(com.pratham.cloudstorage.nodeIdFromUserInput(nodeIdInput) ?: nodeIdInput.trim(), relayUrlInput.trim(), usernameInput.trim(), passwordInput.trim())
                            },
                            backgroundColor = GraphiteTheme.colors.surface,
                borderColor = GraphiteTheme.colors.controlBorder,
                            textColor = GraphiteTheme.colors.text,
                            enabled = nodeIdInput.isNotBlank() && remoteSnapshot.status != RemoteConnectionStatus.CONNECTING
                        )
                    }
                }
            }

            if (showMyQrModal) {
                val qrContent = com.pratham.cloudstorage.JoinLinkContract.qrPayload(shareCode)
                QrCodeModalV2(
                    title = "MY NODE QR CODE",
                    subtitle = "Scan this QR code from another device's Remote tab to connect instantly.",
                    qrContent = qrContent,
                    codeDisplay = shareCode,
                    onDismiss = { showMyQrModal = false }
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
                    color = GraphiteTheme.colors.text2,
                    fontFamily = PlexMonoV2
                )
                IconButton(onClick = onRefreshFiles) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh",
                        tint = GraphiteTheme.colors.text
                    )
                }
            }

            if (remoteSnapshot.files.isEmpty()) {
                BrutalistCard(
                    backgroundColor = GraphiteTheme.colors.surface,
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
                            color = GraphiteTheme.colors.text2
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
                            backgroundColor = GraphiteTheme.colors.surface,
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
                                        tint = if (file.isDirectory) GraphiteTheme.colors.ftFolder else GraphiteTheme.colors.text2
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = file.name,
                                            style = EnablitTypographyV2.labelMedium,
                                            color = GraphiteTheme.colors.text,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = transferBytes(file.size),
                                            style = EnablitTypographyV2.bodySmall,
                                            color = GraphiteTheme.colors.text2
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
