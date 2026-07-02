package com.pratham.cloudstorage.ui.transfercenter

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferManager
import com.pratham.cloudstorage.TransferState
import com.pratham.cloudstorage.designsystem.components.EscCard
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography

enum class TransferTab {
    Upload,
    Download,
    History
}

@Composable
fun TransferCenterScreen(
    modifier: Modifier = Modifier
) {
    val transferState by TransferManager.transferState.collectAsState()
    val transferItemsMap by TransferManager.transferItems.collectAsState()
    val transferHistory by TransferManager.transferHistory.collectAsState()

    val transferItems = transferItemsMap.values.toList()

    var selectedTab by remember { mutableStateOf(TransferTab.Upload) }

    Column(
        modifier = modifier
            .padding(Spacing.`4`)
            .fillMaxSize()
    ) {
        Text(
            text = "Transfer Center",
            fontSize = Typography.textXL,
            modifier = Modifier.padding(bottom = Spacing.`6`)
        )

        TransferCenterTabs(
            selectedTab = selectedTab,
            onTabSelected = { selectedTab = it }
        )

        Spacer(modifier = Modifier.height(Spacing.`4`))

        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.`3`),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.`4`)
        ) {
            TransferSummaryCard(
                label = "Active",
                value = transferState?.activeFiles ?: 0,
                icon = Icons.Default.Sync,
                color = Color(0xFF2196F3)
            )
            TransferSummaryCard(
                label = "Queued",
                value = (transferState?.totalFiles ?: 0) - (transferState?.activeFiles ?: 0),
                icon = Icons.Default.PendingActions,
                color = Color(0xFFFFA726)
            )
            TransferSummaryCard(
                label = "Completed",
                value = transferState?.completedFiles ?: 0,
                icon = Icons.Default.CheckCircle,
                color = VaultdropColors.MintSketch
            )
            TransferSummaryCard(
                label = "Failed",
                value = 0, // Placeholder
                icon = Icons.Default.ErrorOutline,
                color = Color(0xFFEF5350)
            )
        }

        when (selectedTab) {
            TransferTab.Upload -> UploadQueueView(
                transferItems = transferItems.filter { !it.isDownload },
                onCancelTransfer = { transferId -> TransferManager.cancelTransfer(transferId) }
            )
            TransferTab.Download -> DownloadQueueView(
                transferItems = transferItems.filter { it.isDownload },
                onCancelTransfer = { transferId -> TransferManager.cancelTransfer(transferId) }
            )
            TransferTab.History -> TransferHistoryView(
                historyItems = transferHistory
            )
        }
    }
}

@Composable
private fun TransferCenterTabs(
    selectedTab: TransferTab,
    onTabSelected: (TransferTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(Color(0xFFF5F5F5), RoundedCornerShape(2.dp))
    ) {
        TabButton(
            text = "Uploads",
            icon = Icons.Default.Upload,
            selected = selectedTab == TransferTab.Upload,
            onClick = { onTabSelected(TransferTab.Upload) }
        )
        TabButton(
            text = "Downloads",
            icon = Icons.Default.Download,
            selected = selectedTab == TransferTab.Download,
            onClick = { onTabSelected(TransferTab.Download) }
        )
        TabButton(
            text = "History",
            icon = Icons.Default.History,
            selected = selectedTab == TransferTab.History,
            onClick = { onTabSelected(TransferTab.History) }
        )
    }
}

@Composable
private fun RowScope.TabButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clickable { onClick() }
            .background(
                if (selected) Color(0xFFE3F2FD) else Color.Transparent,
                RoundedCornerShape(2.dp)
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = "$text tab",
                tint = if (selected) Color(0xFF1976D2) else Color(0xFF757575),
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = text,
                fontSize = Typography.textSM,
                color = if (selected) Color(0xFF1976D2) else Color(0xFF424242),
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
            )
        }
    }
}

@Composable
private fun TransferSummaryCard(
    label: String,
    value: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color
) {
    EscCard(
        modifier = Modifier
            .width(80.dp)
            .height(80.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = "$label icon",
                tint = color,
                modifier = Modifier.size(24.dp)
            )
            Text(
                text = value.toString(),
                fontSize = Typography.textLG,
                fontWeight = FontWeight.Bold,
                color = color
            )
            Text(
                text = label,
                fontSize = Typography.textXS,
                color = Color(0xFF757575)
            )
        }
    }
}

@Composable
private fun UploadQueueView(
    transferItems: List<TransferItem>,
    onCancelTransfer: (String) -> Unit
) {
    Column {
        Text(
            text = "Upload Queue",
            fontSize = Typography.textBase,
            modifier = Modifier.padding(bottom = Spacing.`2`)
        )

        if (transferItems.isEmpty()) {
            TransferEmptyState(
                message = "No uploads in queue",
                icon = Icons.Default.Upload
            )
        } else {
            TransferQueueList(
                items = transferItems,
                isUpload = true,
                onCancelTransfer = onCancelTransfer
            )
        }
    }
}

@Composable
private fun DownloadQueueView(
    transferItems: List<TransferItem>,
    onCancelTransfer: (String) -> Unit
) {
    Column {
        Text(
            text = "Download Queue",
            fontSize = Typography.textBase,
            modifier = Modifier.padding(bottom = Spacing.`2`)
        )

        if (transferItems.isEmpty()) {
            TransferEmptyState(
                message = "No downloads in queue",
                icon = Icons.Default.Download
            )
        } else {
            TransferQueueList(
                items = transferItems,
                isUpload = false,
                onCancelTransfer = onCancelTransfer
            )
        }
    }
}

@Composable
private fun TransferQueueList(
    items: List<TransferItem>,
    isUpload: Boolean,
    onCancelTransfer: (String) -> Unit
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(Spacing.`3`)
    ) {
        items(items) { item ->
            ESCTransferCard(
                item = item,
                isUpload = isUpload,
                onCancelClick = { onCancelTransfer(item.id) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun TransferHistoryView(
    historyItems: List<TransferItem>
) {
    Column {
        Text(
            text = "Transfer History",
            fontSize = Typography.textBase,
            modifier = Modifier.padding(bottom = Spacing.`2`)
        )

        if (historyItems.isEmpty()) {
            TransferEmptyState(
                message = "No completed transfers",
                icon = Icons.Default.History
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(Spacing.`3`)
            ) {
                items(historyItems) { item ->
                    ESCTransferCard(
                        item = item,
                        isUpload = !item.isDownload,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun TransferEmptyState(
    message: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = "Empty state",
            tint = VaultdropColors.PencilGray,
            modifier = Modifier
                .size(48.dp)
                .padding(bottom = 16.dp)
        )
        Text(
            text = message,
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = Color(0xFF757575)
        )
    }
}