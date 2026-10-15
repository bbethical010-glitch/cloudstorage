package com.pratham.cloudstorage.ui.screens

import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.*
import com.pratham.cloudstorage.ui.components.*
import com.pratham.cloudstorage.ui.theme.*

enum class AppTab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Filled.Home),
    Files("Files", Icons.Filled.Folder),
    Transfers("Transfers", Icons.Filled.Send),
    Shared("Shared", Icons.Filled.Share),
    Remote("Remote", Icons.Filled.Cloud),
    Settings("Settings", Icons.Filled.Settings)
}

@Composable
fun MainAppContainer(
    isNodeRunning: Boolean,
    isNodeStarting: Boolean,
    tunnelStatus: String,
    selectedUri: Uri?,
    shareCode: String,
    relayBaseUrl: String,
    cpu: String,
    memory: String,
    speed: String,
    recentEvents: List<AuditEvent>,
    guestAccessEnabled: Boolean,
    memoryMode: String,
    remoteSnapshot: RemoteClientSnapshot,
    filesState: NativeFilesState,
    transferSnapshot: TransferSnapshot,
    hasOwnerAccount: Boolean,
    onToggleNode: () -> Unit,
    onSelectFolder: () -> Unit,
    onCopyCode: () -> Unit,
    onShareInvite: (VaultRole) -> Unit,
    onScanQr: () -> Unit,
    onUploadFile: () -> Unit,
    onNavigateFiles: (CanonicalStoragePath) -> Unit,
    onRefreshFiles: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFile: (NativeDocument, String) -> Unit,
    onDeleteFile: (NativeDocument) -> Unit,
    onCancelTransfer: (String) -> Unit,
    onClearTransferHistory: () -> Unit,
    onConnectRemote: (String, String, String, String) -> Unit,
    onDisconnectRemote: () -> Unit,
    onRefreshRemoteFiles: () -> Unit,
    onToggleGuestAccess: (Boolean) -> Unit,
    onSetMemoryMode: (String) -> Unit,
    onUpdateRelayBaseUrl: (String) -> Unit,
    onResetPassword: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onSetOwnerPassword: (String, String) -> Unit
) {
    var isOnboardingComplete by remember { mutableStateOf(selectedUri != null && hasOwnerAccount) }
    var currentTab by remember { mutableStateOf(AppTab.Home) }

    if (!isOnboardingComplete && (selectedUri == null || !hasOwnerAccount)) {
        OnboardingScreen(
            folderUri = selectedUri,
            hasPasswordSet = hasOwnerAccount,
            onSelectFolder = onSelectFolder,
            onSetPassword = onSetOwnerPassword,
            onComplete = { isOnboardingComplete = true }
        )
    } else {
        Scaffold(
            containerColor = Canvas,
            bottomBar = {
                BottomNavBar(
                    currentTab = currentTab,
                    onSelectTab = { currentTab = it },
                    activeTransferCount = transferSnapshot.active.size
                )
            }
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                when (currentTab) {
                    AppTab.Home -> HomeScreen(
                        isNodeRunning = isNodeRunning,
                        isNodeStarting = isNodeStarting,
                        tunnelStatus = tunnelStatus,
                        shareCode = shareCode,
                        folderUri = selectedUri,
                        cpu = cpu,
                        memory = memory,
                        speed = speed,
                        recentEvents = recentEvents,
                        onToggleNode = onToggleNode,
                        onSelectFolder = onSelectFolder,
                        onCopyCode = onCopyCode,
                        onShareInvite = { onShareInvite(VaultRole.Viewer) },
                        onNavigateToFiles = { currentTab = AppTab.Files },
                        onNavigateToTransfers = { currentTab = AppTab.Transfers },
                        onNavigateToShared = { currentTab = AppTab.Shared },
                        onNavigateToVault = { currentTab = AppTab.Files }
                    )
                    AppTab.Files -> FilesScreen(
                        state = filesState,
                        folderUri = selectedUri,
                        onNavigate = onNavigateFiles,
                        onRefresh = onRefreshFiles,
                        onCreateFolder = onCreateFolder,
                        onRename = onRenameFile,
                        onDelete = onDeleteFile,
                        onSelectStorageFolder = onSelectFolder,
                        onUploadFile = onUploadFile,
                        onBack = { currentTab = AppTab.Home }
                    )
                    AppTab.Transfers -> TransfersScreen(
                        snapshot = transferSnapshot,
                        onCancelTransfer = onCancelTransfer,
                        onClearHistory = onClearTransferHistory
                    )
                    AppTab.Shared -> SharedScreen(
                        shareCode = shareCode,
                        onCopyCode = onCopyCode,
                        onShareInvite = onShareInvite,
                        onScanQr = onScanQr
                    )
                    AppTab.Remote -> RemoteScreen(
                        remoteSnapshot = remoteSnapshot,
                        onConnectRemote = onConnectRemote,
                        onDisconnectRemote = onDisconnectRemote,
                        onRefreshFiles = onRefreshRemoteFiles
                    )
                    AppTab.Settings -> SettingsScreen(
                        guestAccessEnabled = guestAccessEnabled,
                        memoryMode = memoryMode,
                        relayBaseUrl = relayBaseUrl,
                        onToggleGuestAccess = onToggleGuestAccess,
                        onSetMemoryMode = onSetMemoryMode,
                        onUpdateRelayBaseUrl = onUpdateRelayBaseUrl,
                        onResetPassword = onResetPassword,
                        onOpenBatterySettings = onOpenBatterySettings,
                        onOpenNotificationSettings = onOpenNotificationSettings
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomNavBar(
    currentTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    activeTransferCount: Int
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Surface,
        border = BorderStroke(1.dp, BorderDefault),
        tonalElevation = 0.dp,
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = ESCSpacing.Sp8),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppTab.values().forEach { tab ->
                val isSelected = currentTab == tab
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(ESCRadius.Medium))
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = ESCSpacing.Sp8, vertical = ESCSpacing.Sp4)
                ) {
                    Box {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(ESCRadius.Small))
                                .background(if (isSelected) IceBlue else Color.Transparent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = if (isSelected) Midnight else InkSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        if (tab == AppTab.Transfers && activeTransferCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(FreshMint),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$activeTransferCount",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) Midnight else InkSecondary
                    )
                }
            }
        }
    }
}
