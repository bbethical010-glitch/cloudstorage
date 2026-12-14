package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.ui_v2.icons.Lucide
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.*
import com.pratham.cloudstorage.ui_v2.components.weather.rememberDeviceOnline
import com.pratham.cloudstorage.ui_v2.components.weather.weatherState
import com.pratham.cloudstorage.ui_v2.components.BrutalistBadge
import com.pratham.cloudstorage.ui_v2.theme.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip

enum class AppTabV2(val label: String, val icon: ImageVector) {
    Host("Host", Lucide.Server),
    Files("Files", Lucide.FolderOpen),
    Transfers("Transfers", Lucide.ArrowLeftRight),
    Shared("Shared", Lucide.Share2),
    Remote("Remote", Lucide.Cloud),
    Settings("Settings", Lucide.SlidersHorizontal)
}

/**
 * Main application shell orchestrating Neo-Bauhaus screens,
 * bottom navigation, onboarding flow, and storage disconnected states.
 */
@Composable
fun MainAppContainerV2(
    profileManager: ProfileManager,
    uiState: AndroidUiStateV2,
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
    hasSeenTutorial: Boolean = false,
    onFinishTutorial: () -> Unit = {},
    onToggleNode: () -> Unit,
    onSelectFolder: () -> Unit,
    onCopyCode: () -> Unit,
    onShareInvite: (VaultRole, Int) -> Unit,
    onScanQr: () -> Unit,
    onUploadFile: () -> Unit,
    onNavigateFiles: (CanonicalStoragePath) -> Unit,
    onRefreshFiles: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFile: (NativeDocument, String) -> Unit,
    onDeleteFile: (NativeDocument) -> Unit,
    onOpenFile: (com.pratham.cloudstorage.NativeFileEntry) -> Unit,
    onCancelTransfer: (String) -> Unit,
    onClearTransferHistory: () -> Unit,
    onConnectRemote: (String, String, String, String) -> Unit,
    onDisconnectRemote: () -> Unit,
    onRefreshRemoteFiles: () -> Unit,
    onToggleGuestAccess: (Boolean) -> Unit,
    onSetMemoryMode: (String) -> Unit,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onSetThemeMode: (ThemeMode) -> Unit = {},
    onUpdateRelayBaseUrl: (String) -> Unit,
    onResetPassword: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onSetOwnerPassword: (String, String) -> Unit,
    onRetryOperation: () -> Unit = {},
    onDismissOperation: () -> Unit = {}
) {
    var showTutorial by remember { mutableStateOf(!hasSeenTutorial) }
    var currentTab by remember { mutableStateOf(AppTabV2.Host) }
    val deviceOnline = rememberDeviceOnline()
    var showQrScannerModal by remember { mutableStateOf(false) }
    var showUsers by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }
    var pendingRemoteNodeId by remember { mutableStateOf<String?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        if (showQrScannerModal) {
            QrScannerPairingScreenV2(
                onScanQr = onScanQr,
                onManualConnect = { nodeId ->
                    pendingRemoteNodeId = nodeId
                    showQrScannerModal = false
                    currentTab = AppTabV2.Remote
                },
                onClose = { showQrScannerModal = false }
            )
        } else {
            Scaffold(
                containerColor = GraphiteTheme.colors.bg,
                bottomBar = {
                    BottomNavBarV2(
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
                    when {
                        currentTab == AppTabV2.Settings && showLogs -> com.pratham.cloudstorage.DiagnosticsScreen(onBack = { showLogs = false })
                        currentTab == AppTabV2.Settings && showUsers -> UsersScreenV2(profileManager,
                            consoleUrl = NodeUrlBuilder.buildWebConsoleUrl(relayBaseUrl, shareCode), onBack = { showUsers = false })
                        currentTab == AppTabV2.Host && uiState.dashboardLoading ->
                            DashboardSkeletonV2()

                        currentTab == AppTabV2.Files && uiState.storage.isUnavailable ->
                            StorageDisconnectedScreenV2(
                                onSelectFolder = onSelectFolder,
                                onRetry = onRefreshFiles,
                                lastKnownLocation = selectedUri?.lastPathSegment ?: "No folder selected"
                            )

                        currentTab == AppTabV2.Host -> HomeScreenV2(
                            weather = uiState.weatherState(
                                reachability = hostStatusText(isNodeRunning, isNodeStarting, tunnelStatus).reachability,
                                deviceOnline = deviceOnline
                            ),
                            isNodeRunning = isNodeRunning,
                            isNodeStarting = isNodeStarting,
                            tunnelStatus = tunnelStatus,
                            shareCode = shareCode,
                            consoleUrl = NodeUrlBuilder.buildWebConsoleUrl(relayBaseUrl, shareCode),
                            folderUri = selectedUri,
                            cpu = cpu,
                            memory = memory,
                            speed = speed,
                            recentEvents = recentEvents,
                            onToggleNode = onToggleNode,
                            onSelectFolder = onSelectFolder,
                            onCopyCode = onCopyCode,
                            onShareInvite = { role, hours -> onShareInvite(role, hours) },
                            onNavigateToFiles = { currentTab = AppTabV2.Files },
                            onNavigateToTransfers = { currentTab = AppTabV2.Transfers },
                            onNavigateToShared = { currentTab = AppTabV2.Shared },
                            onNavigateToVault = { currentTab = AppTabV2.Files }
                        )

                        currentTab == AppTabV2.Files -> FilesScreenV2(
                            state = filesState,
                            folderUri = selectedUri,
                            onNavigate = onNavigateFiles,
                            onRefresh = onRefreshFiles,
                            onCreateFolder = onCreateFolder,
                            onRename = onRenameFile,
                            onDelete = onDeleteFile,
                            onOpen = onOpenFile,
                            onSelectStorageFolder = onSelectFolder,
                            onUploadFile = onUploadFile,
                            onBack = { currentTab = AppTabV2.Host }
                        )

                        currentTab == AppTabV2.Transfers -> TransfersScreenV2(
                            snapshot = transferSnapshot,
                            onCancelTransfer = onCancelTransfer,
                            onClearHistory = onClearTransferHistory
                        )

                        currentTab == AppTabV2.Shared -> SharedAccessControlScreenV2(
                            shareCode = shareCode,
                            onCopyCode = onCopyCode,
                            consoleUrl = NodeUrlBuilder.buildWebConsoleUrl(relayBaseUrl, shareCode),
                            onShareInvite = onShareInvite,
                            currentFolderPath = com.pratham.cloudstorage.storageFolderLabel(selectedUri?.lastPathSegment),
                            onManageUsers = { currentTab = AppTabV2.Settings; showUsers = true }
                        )

                        currentTab == AppTabV2.Remote -> RemoteScreenV2(
                            remoteSnapshot = remoteSnapshot,
                            initialNodeId = pendingRemoteNodeId,
                            shareCode = shareCode,
                            relayBaseUrl = relayBaseUrl,
                            onScanQr = onScanQr,
                            onConnectRemote = onConnectRemote,
                            onDisconnectRemote = onDisconnectRemote,
                            onRefreshFiles = onRefreshRemoteFiles
                        )

                        currentTab == AppTabV2.Settings -> SettingsScreenV2(
                            guestAccessEnabled = guestAccessEnabled,
                            memoryMode = memoryMode,
                            relayBaseUrl = relayBaseUrl,
                            onToggleGuestAccess = onToggleGuestAccess,
                            onSetMemoryMode = onSetMemoryMode,
                            themeMode = themeMode,
                            onSetThemeMode = onSetThemeMode,
                            onUpdateRelayBaseUrl = onUpdateRelayBaseUrl,
                            onResetPassword = onResetPassword,
                            onOpenBatterySettings = onOpenBatterySettings,
                            onOpenNotificationSettings = onOpenNotificationSettings,
                            onManageUsers = { showUsers = true },
                            onReplayTutorial = { showTutorial = true },
                            onViewLogs = { showLogs = true }
                        )
                    }
                }
            }
        }

        // Post-tutorial setup modal: only appears after tutorial is completed or skipped
        if (!showTutorial && (selectedUri == null || !hasOwnerAccount)) {
            InitialStorageSetupSheetV2(
                folderUri = selectedUri,
                hasPasswordSet = hasOwnerAccount,
                onSelectFolder = onSelectFolder,
                onSetPassword = onSetOwnerPassword,
                onComplete = {}
            )
        }

        // Interactive in-app spotlight walkthrough overlay
        if (showTutorial) {
            AppWalkthroughOverlayV2(
                onComplete = {
                    showTutorial = false
                    onFinishTutorial()
                },
                onSkip = {
                    showTutorial = false
                    onFinishTutorial()
                },
                onStepChange = { tab ->
                    currentTab = tab
                }
            )
        }

        uiState.operationError?.let { error ->
            OperationErrorCardV2(
                error = error,
                onRetry = onRetryOperation,
                onDismiss = onDismissOperation,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp)
            )
        }
    }
}

@Composable
private fun BottomNavBarV2(
    currentTab: AppTabV2,
    onSelectTab: (AppTabV2) -> Unit,
    activeTransferCount: Int
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(GraphiteTheme.colors.surface)
            .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppTabV2.values().forEach { tab ->
                val isSelected = currentTab == tab
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .selectable(selected = isSelected, role = Role.Tab) { onSelectTab(tab) }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(GraphiteRadius.Button))
                            .background(if (isSelected) GraphiteTheme.colors.primarySubtle else Color.Transparent)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = if (isSelected) GraphiteTheme.colors.primaryText else GraphiteTheme.colors.text2,
                                modifier = Modifier.size(20.dp)
                            )
                            if (tab == AppTabV2.Transfers && activeTransferCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(GraphiteTheme.colors.primary)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = tab.label.uppercase(),
                        style = EnablitTypographyV2.labelSmall,
                        color = if (isSelected) GraphiteTheme.colors.primaryText else GraphiteTheme.colors.text2,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

    }
}
