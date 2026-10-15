package com.pratham.cloudstorage.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.*
import com.pratham.cloudstorage.ui.components.*
import com.pratham.cloudstorage.ui.theme.*

@Composable
fun RemoteScreen(
    remoteSnapshot: RemoteClientSnapshot,
    onConnectRemote: (nodeId: String, relayUrl: String, username: String, pass: String) -> Unit,
    onDisconnectRemote: () -> Unit,
    onRefreshFiles: () -> Unit
) {
    val isConnected = remoteSnapshot.status == RemoteConnectionStatus.CONNECTED
    var nodeIdInput by remember { mutableStateOf("") }
    var relayUrlInput by remember { mutableStateOf("https://easy-storage-relay.onrender.com") }
    var usernameInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas)
            .padding(horizontal = ESCSpacing.Sp24, vertical = ESCSpacing.Sp16)
    ) {
        // ── Top Header ─────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Connect to a Friend",
                    style = MaterialTheme.typography.headlineLarge,
                    color = Ink
                )
                Text(
                    text = if (isConnected) "Connected to friend's cloud" else "Browse files on another phone",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
            if (isConnected) {
                ESCButton(
                    text = "Disconnect",
                    onClick = onDisconnectRemote,
                    variant = ESCButtonVariant.Ghost
                )
            }
        }

        Spacer(modifier = Modifier.height(ESCSpacing.Sp16))

        if (!isConnected) {
            // Connection Form
            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(ESCSpacing.Sp16)
            ) {
                ESCCard(
                    backgroundColor = Surface,
                    radius = ESCRadius.Large
                ) {
                    Text(
                        text = "Enter Friend's Details",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Ink
                    )
                    Spacer(modifier = Modifier.height(ESCSpacing.Sp4))
                    Text(
                        text = "Ask your friend for their Connect Code and sign-in details.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary
                    )
                    Spacer(modifier = Modifier.height(ESCSpacing.Sp16))

                    ESCTextField(
                        value = nodeIdInput,
                        onValueChange = { nodeIdInput = it },
                        label = "Friend's Connect Code",
                        placeholder = "Paste 64-character code",
                        leadingIcon = Icons.Filled.Key
                    )

                    Spacer(modifier = Modifier.height(ESCSpacing.Sp12))

                    ESCTextField(
                        value = usernameInput,
                        onValueChange = { usernameInput = it },
                        label = "Username",
                        placeholder = "e.g. friend1",
                        leadingIcon = Icons.Filled.Person
                    )

                    Spacer(modifier = Modifier.height(ESCSpacing.Sp12))

                    ESCPasswordField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = "Password",
                        placeholder = "Enter cloud password"
                    )

                    if (remoteSnapshot.error != null) {
                        Spacer(modifier = Modifier.height(ESCSpacing.Sp12))
                        Text(
                            text = remoteSnapshot.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = AlertRed
                        )
                    }

                    Spacer(modifier = Modifier.height(ESCSpacing.Sp24))

                    ESCButton(
                        text = if (remoteSnapshot.status == RemoteConnectionStatus.CONNECTING) "Connecting…" else "Connect to Cloud",
                        onClick = {
                            if (nodeIdInput.isNotBlank() && usernameInput.isNotBlank() && passwordInput.isNotBlank()) {
                                onConnectRemote(nodeIdInput.trim(), relayUrlInput.trim(), usernameInput.trim(), passwordInput)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        variant = ESCButtonVariant.Primary,
                        isLoading = remoteSnapshot.status == RemoteConnectionStatus.CONNECTING,
                        enabled = nodeIdInput.isNotBlank() && usernameInput.isNotBlank() && passwordInput.isNotBlank()
                    )
                }
            }
        } else {
            // Connected: Browse Remote Files
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Shared Files",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Ink
                )
                ESCIconButton(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "Refresh",
                    onClick = onRefreshFiles
                )
            }

            Spacer(modifier = Modifier.height(ESCSpacing.Sp12))

            if (remoteSnapshot.files.isEmpty()) {
                ESCEmptyState(
                    title = "No files shared",
                    description = "Your friend hasn't added any files to this folder yet.",
                    icon = Icons.Filled.FolderOpen
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(ESCSpacing.Sp8)
                ) {
                    items(remoteSnapshot.files, key = { it.id }) { file ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(ESCRadius.Medium),
                            color = Surface,
                            border = BorderStroke(1.dp, BorderDefault)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = ESCSpacing.Sp16, vertical = ESCSpacing.Sp12),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(if (file.isDirectory) Amber.copy(alpha = 0.2f) else IceBlue),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (file.isDirectory) Icons.Filled.Folder else Icons.Filled.InsertDriveFile,
                                        contentDescription = null,
                                        tint = if (file.isDirectory) Amber else Midnight,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(ESCSpacing.Sp12))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = file.name,
                                        style = MaterialTheme.typography.bodyLarge,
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
                        }
                    }
                }
            }
        }
    }
}
