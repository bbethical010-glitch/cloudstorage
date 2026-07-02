package com.pratham.cloudstorage.ui.sharing

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun <T> LiveData<T>.observeAsState(initial: T? = null): State<T?> {
    val lifecycleOwner = LocalLifecycleOwner.current
    val state = remember { mutableStateOf(initial ?: value) }
    DisposableEffect(this, lifecycleOwner) {
        val observer = Observer<T> { state.value = it }
        observe(lifecycleOwner, observer)
        onDispose {
            removeObserver(observer)
        }
    }
    return state
}

/**
 * Dashboard for displaying and managing share links with accessibility and UX enhancements.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareDashboardScreen(
    viewModel: ShareLinkViewModel = viewModel(),
    onNavigateTo: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val getString = { id: Int -> context.getString(id) }
    val showSnackbar = { message: String ->
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    val shareList by viewModel.shareList.observeAsState()

    // UI States
    val isLoading by remember { mutableStateOf(false) }
    val errorMessage by remember { mutableStateOf<String?>(null) }
    var showShareDialog by remember { mutableStateOf(false) }
    var editingShareId by remember { mutableStateOf<String?>(null) }
    var editingSharePermission by remember { mutableStateOf<ShareLink.Permission?>(null) }
    var refreshProgress by remember { mutableStateOf(0f) }
    var isRefreshing by remember { mutableStateOf(false) }

    // Formatters
    val dateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
    val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    // Get current date for filtering
    val currentDate = Date()

    // Filter shares (only show non-expired shares)
    val activeShares = shareList?.filter { !it.isExpired() } ?: emptyList()
    val expiringSoonShares = shareList?.filter { it.isExpiringSoon() } ?: emptyList()
    val recentShares = shareList?.sortedByDescending { it.createdDate }
        ?.take(5) ?: emptyList() // Show 5 most recent

    // Handler for toggling active status
    val handleToggleActive = { shareId: String ->
        viewModel.toggleActive(shareId)
        // Show success feedback
        showSnackbar("Status updated")
    }

    // Handler for extending expiry
    val handleExtendExpiry = { shareId: String ->
        viewModel.extendExpiry(shareId)
        // Show success feedback
        showSnackbar("Expiry extended")
    }

    // Handler for regenerating link
    val handleRegenerateLink = { shareId: String ->
        viewModel.regenerateLink(shareId)
        // Show success feedback
        showSnackbar("Link regenerated")
    }

    // Snackbar holder
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarHostState) {
        snackbarHostState.showSnackbar(
            message = "Action completed",
            actionLabel = "Dismiss"
        )
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = getString(com.pratham.cloudstorage.R.string.sharing_dashboard),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    IconButton(
                        onClick = { /* TODO: Settings or filters */ },
                        modifier = Modifier
                            .size(48.dp)
                            .semantics {
                                this.contentDescription = getString(com.pratham.cloudstorage.R.string.settings)
                                this.role = Role.Button
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Default.FilterList,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // Info button for help
                    IconButton(
                        onClick = { /* Show help dialog */ },
                        modifier = Modifier
                            .size(48.dp)
                            .semantics {
                                this.contentDescription = getString(com.pratham.cloudstorage.R.string.help)
                                this.role = Role.Button
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            // Add refresh capability
            if (!isRefreshing) {
                FloatingActionButton(
                    onClick = {
                        // Show share creation dialog
                        showShareDialog = true
                        editingShareId = null
                        editingSharePermission = null
                    },
                    modifier = Modifier
                        .padding(16.dp)
                        .semantics {
                            this.contentDescription = context.getString(com.pratham.cloudstorage.R.string.create_new_share)
                        }
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = VaultdropColors.CharcoalInk
                    )
                }
            } else {
                // Show refresh indicator
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(48.dp)
                        .padding(16.dp),
                    strokeWidth = 2.dp
                )
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { padding ->
        // Main content with refresh capability

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { /* Handle tap if needed */ }
                    )
                }
        ) {
            // Main content
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { /* Handle tap if needed */ }
                        )
                    }
            ) {
                // Show loading state if applicable
                if (isLoading) {
                    LoadingScreen()
                } else if (errorMessage != null) {
                    ErrorScreen(
                        message = errorMessage ?: "",
                        onRetry = { /* Retry logic */ }
                    )
                } else {
                    // Active shares section
                    if (activeShares.isNotEmpty()) {
                        SectionHeader(
                            title = getString(com.pratham.cloudstorage.R.string.active_links),
                            modifier = Modifier
                                .padding(vertical = 8.dp)
                                .semantics {
                                    heading()
                                }
                        )
                        AnimatedVisibility(
                            visible = activeShares.isNotEmpty(),
                            enter = expandVertically(),
                            exit = shrinkVertically()
                        ) {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp)
                                    .padding(4.dp)
                            ) {
                                items(
                                    items = activeShares,
                                    key = { it.id }
                                ) { share ->
                                    ShareCardItem(
                                        share = share,
                                        onCopyLink = { /* TODO: Implement copy link */ },
                                        onEdit = {
                                            // Set the editingShareId and permission to share.id and share.permission
                                            editingShareId = share.id
                                            editingSharePermission = share.permission
                                            showShareDialog = true
                                        },
                                        onDelete = {
                                            // Delete the share via ViewModel
                                            viewModel.deleteShare(share.id)
                                            showSnackbar("Share deleted")
                                        },
                                        onToggleActive = { handleToggleActive(share.id) },
                                        onExtendExpiry = { handleExtendExpiry(share.id) },
                                        onRegenerateLink = { handleRegenerateLink(share.id) }
                                    )
                                    Divider(
                                        color = VaultdropColors.CharcoalInk,
                                        modifier = Modifier
                                            .padding(horizontal = 16.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        EnhancedEmptyState(
                            message = getString(com.pratham.cloudstorage.R.string.no_active_shares),
                            icon = Icons.Default.Link,
                            actionText = getString(com.pratham.cloudstorage.R.string.create_share),
                            onActionClick = {
                                showShareDialog = true
                                editingShareId = null
                                editingSharePermission = null
                            }
                        )
                    }

                Spacer(modifier = Modifier.height(24.dp))

                // Expiring soon section
                if (expiringSoonShares.isNotEmpty()) {
                    SectionHeader(
                        title = getString(com.pratham.cloudstorage.R.string.expiring_soon),
                        modifier = Modifier
                            .padding(vertical = 8.dp)
                            .semantics {
                                heading()
                            }
                    )
                    AnimatedVisibility(
                        visible = expiringSoonShares.isNotEmpty(),
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .padding(4.dp)
                        ) {
                            items(
                                items = expiringSoonShares,
                                key = { it.id }
                            ) { share ->
                                ShareCardItem(
                                    share = share,
                                    onCopyLink = { /* TODO: Implement copy link */ },
                                    onEdit = {
                                        editingShareId = share.id
                                        editingSharePermission = share.permission
                                        showShareDialog = true
                                    },
                                    onDelete = {
                                        viewModel.deleteShare(share.id)
                                        showSnackbar("Share deleted")
                                    },
                                    onToggleActive = { handleToggleActive(share.id) },
                                    onExtendExpiry = { handleExtendExpiry(share.id) },
                                    onRegenerateLink = { handleRegenerateLink(share.id) }
                                )
                                Divider(
                                    color = VaultdropColors.CharcoalInk,
                                    modifier = Modifier
                                        .padding(horizontal = 16.dp)
                                )
                            }
                        }
                    }
                } else {
                    EnhancedEmptyState(
                        message = getString(com.pratham.cloudstorage.R.string.no_expiring_soon),
                        icon = Icons.Default.AccessTime
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Recently used section
                if (recentShares.isNotEmpty()) {
                    SectionHeader(
                        title = getString(com.pratham.cloudstorage.R.string.recently_used),
                        modifier = Modifier
                            .padding(vertical = 8.dp)
                            .semantics {
                                heading()
                            }
                    )
                    AnimatedVisibility(
                        visible = recentShares.isNotEmpty(),
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .padding(4.dp)
                        ) {
                            items(
                                items = recentShares,
                                key = { it.id }
                            ) { share ->
                                ShareCardItem(
                                    share = share,
                                    onCopyLink = { /* TODO: Implement copy link */ },
                                    onEdit = {
                                        editingShareId = share.id
                                        editingSharePermission = share.permission
                                        showShareDialog = true
                                    },
                                    onDelete = {
                                        viewModel.deleteShare(share.id)
                                        showSnackbar("Share deleted")
                                    },
                                    onToggleActive = { handleToggleActive(share.id) },
                                    onExtendExpiry = { handleExtendExpiry(share.id) },
                                    onRegenerateLink = { handleRegenerateLink(share.id) }
                                )
                                Divider(
                                    color = VaultdropColors.CharcoalInk,
                                    modifier = Modifier
                                        .padding(horizontal = 16.dp)
                                )
                            }
                        }
                    }
                } else {
                    EnhancedEmptyState(
                        message = getString(com.pratham.cloudstorage.R.string.no_recent_shares),
                        icon = Icons.Default.History
                    )
                }
            }
        }

            // Pull to refresh indicator (simplified)
            if (isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                        .size(24.dp),
                    strokeWidth = 2.dp
                )
            }
        }
    }

    // Share creation/editing dialog
    if (showShareDialog) {
        ShareLinkDialog(
            onDismiss = {
                showShareDialog = false
                editingShareId = null
                editingSharePermission = null
            },
            initialName = shareList?.firstOrNull { it.id == editingShareId }?.name ?: "",
            initialPath = shareList?.firstOrNull { it.id == editingShareId }?.filePath ?: "",
            initialExpirationDate = shareList?.firstOrNull { it.id == editingShareId }?.expirationDate,
            initialPasswordProtected = shareList?.firstOrNull { it.id == editingShareId }?.passwordProtected ?: false,
            initialPermission = editingSharePermission ?: ShareLink.Permission.VIEWER,
            onSave = { name, path, expirationDate, passwordProtected, permission ->
                if (editingShareId != null) {
                    // Update existing share
                    viewModel.updateShare(
                        shareId = editingShareId!!,
                        name = name,
                        filePath = path,
                        expirationDate = expirationDate,
                        passwordProtected = passwordProtected,
                        permission = permission
                    )
                    showSnackbar("Share updated")
                } else {
                    // Create new share
                    viewModel.createShare(
                        name = name,
                        filePath = path,
                        expirationDate = expirationDate,
                        passwordProtected = passwordProtected,
                        permission = permission
                    )
                    showSnackbar("Share created")
                }
                showShareDialog = false
                editingShareId = null
                editingSharePermission = null
            }
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier
            .padding(bottom = 8.dp)
            .padding(top = 16.dp)
            .semantics {
                heading()
            }
    )
}

@Composable
private fun ShareCardItem(
    share: ShareLink,
    onCopyLink: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleActive: () -> Unit,
    onExtendExpiry: () -> Unit,
    onRegenerateLink: () -> Unit,
    modifier: Modifier = Modifier
) {
    ESCShareCard(
        share = share,
        onCopyLink = onCopyLink,
        onEdit = onEdit,
        onDelete = onDelete,
        onToggleActive = onToggleActive,
        onExtendExpiry = onExtendExpiry,
        onRegenerateLink = onRegenerateLink,
        modifier = modifier
            .semantics {
                this.stateDescription = "${share.name}, ${share.filePath}, ${share.clickCount} clicks"
            }
    )
}

@Composable
private fun LoadingScreen() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
    ) {
        CircularProgressIndicator(
            modifier = Modifier
                .size(48.dp)
        )
        Text(
            text = stringResource(com.pratham.cloudstorage.R.string.loading),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .padding(top = 16.dp)
        )
    }
}

@Composable
private fun ErrorScreen(
    message: String,
    onRetry: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        Icon(
            imageVector = Icons.Default.ErrorOutline,
            contentDescription = null,
            tint = Color.Red,
            modifier = Modifier
                .size(48.dp)
                .padding(bottom = 16.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = Color.Red,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(bottom = 16.dp)
        )
        Button(
            onClick = onRetry,
            modifier = Modifier
                .width(120.dp)
        ) {
            Text(text = stringResource(com.pratham.cloudstorage.R.string.retry))
        }
    }
}

@Composable
private fun EnhancedEmptyState(
    message: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = "Empty state",
            tint = VaultdropColors.PencilGray,
            modifier = Modifier
                .size(48.dp)
                .padding(bottom = 12.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = Color(0xFF757575),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(bottom = 16.dp)
        )
        actionText?.let {
            Button(
                onClick = onActionClick ?: {},
                modifier = Modifier
                    .width(120.dp)
            ) {
                Text(text = it)
            }
        }
    }
}
