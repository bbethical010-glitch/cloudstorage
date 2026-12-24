package com.pratham.cloudstorage.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.ui.components.*
import com.pratham.cloudstorage.ui.theme.*

@Composable
fun HomeScreen(
    isNodeRunning: Boolean,
    isNodeStarting: Boolean,
    tunnelStatus: String,
    shareCode: String,
    folderUri: Uri?,
    cpu: String,
    memory: String,
    speed: String,
    recentEvents: List<AuditEvent>,
    onToggleNode: () -> Unit,
    onSelectFolder: () -> Unit,
    onCopyCode: () -> Unit,
    onShareInvite: () -> Unit,
    onNavigateToFiles: () -> Unit,
    onNavigateToTransfers: () -> Unit,
    onNavigateToShared: () -> Unit,
    onNavigateToVault: () -> Unit
) {
    val scrollState = rememberScrollState()

    val connectionState = when {
        !isNodeRunning -> ConnectionState.Offline
        tunnelStatus == "Connected" -> ConnectionState.Connected
        tunnelStatus == "Connecting" -> ConnectionState.Connecting
        tunnelStatus.startsWith("Relay") || tunnelStatus == "Online" -> ConnectionState.BackupConnection
        else -> ConnectionState.Connecting
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas)
            .verticalScroll(scrollState)
            .padding(horizontal = ESCSpacing.Sp24, vertical = ESCSpacing.Sp16),
        verticalArrangement = Arrangement.spacedBy(ESCSpacing.Sp16)
    ) {
        // ── Top Bar ────────────────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = ESCSpacing.Sp8),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Enablit",
                    style = MaterialTheme.typography.headlineLarge,
                    color = Ink
                )
                Text(
                    text = "Your files, your phone",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSecondary
                )
            }
            ESCConnectionBadge(state = connectionState)
        }

        Spacer(modifier = Modifier.height(ESCSpacing.Sp4))

        // ── Hero Cloud Switch Card ─────────────────────────────────────
        ESCCard(
            backgroundColor = if (isNodeRunning) FreshMint else Midnight,
            borderColor = Color.Transparent,
            radius = ESCRadius.Large,
            onClick = onToggleNode
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isNodeStarting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                color = Color.White,
                                strokeWidth = 2.5.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (isNodeRunning) Icons.Filled.CloudDone else Icons.Filled.PowerSettingsNew,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(ESCSpacing.Sp16))
                    Column {
                        Text(
                            text = if (isNodeRunning) "Your Cloud is Running" else "Start Your Cloud",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(ESCSpacing.Sp4))
                        Text(
                            text = if (isNodeRunning) "Tap to turn off • Reachable anywhere" else "Tap to turn on • Reachable from browser or friend's phone",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        // ── Connect Code Card ──────────────────────────────────────────
        ESCCard(
            backgroundColor = Surface,
            radius = ESCRadius.Large
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Connect Code",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Ink
                    )
                    Spacer(modifier = Modifier.height(ESCSpacing.Sp4))
                    Text(
                        text = "Use this code to connect from your laptop or another phone",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary
                    )
                    Spacer(modifier = Modifier.height(ESCSpacing.Sp8))
                    Text(
                        text = if (shareCode.isNotBlank()) shareCode.take(24) + "…" else "Starting cloud…",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            color = Midnight
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(ESCSpacing.Sp12))
                ESCButton(
                    text = "Copy Code",
                    onClick = onCopyCode,
                    variant = ESCButtonVariant.Secondary,
                    icon = Icons.Filled.ContentCopy
                )
            }
        }

        // ── Quick Access Row (Your Files & Transfers) ──────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ESCSpacing.Sp12)
        ) {
            ESCCard(
                modifier = Modifier.weight(1f),
                onClick = onNavigateToFiles,
                backgroundColor = Surface,
                radius = ESCRadius.Medium
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(IceBlue),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Folder,
                        contentDescription = null,
                        tint = Midnight,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.height(ESCSpacing.Sp12))
                Text(
                    text = "Your Files",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Ink
                )
                Spacer(modifier = Modifier.height(ESCSpacing.Sp4))
                Text(
                    text = if (folderUri != null) "Ready to browse" else "Pick folder",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }

            ESCCard(
                modifier = Modifier.weight(1f),
                onClick = onNavigateToTransfers,
                backgroundColor = Surface,
                radius = ESCRadius.Medium
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(IceBlue),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Send,
                        contentDescription = null,
                        tint = Midnight,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.height(ESCSpacing.Sp12))
                Text(
                    text = "Transfers",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Ink
                )
                Spacer(modifier = Modifier.height(ESCSpacing.Sp4))
                Text(
                    text = "View live progress",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
        }

        // ── System Health Section ──────────────────────────────────────
        ESCCard(
            backgroundColor = Surface,
            radius = ESCRadius.Large
        ) {
            Text(
                text = "System Health",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Ink
            )
            Spacer(modifier = Modifier.height(ESCSpacing.Sp12))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ESCSpacing.Sp8)
            ) {
                HealthMetric(label = "CPU Usage", value = cpu, modifier = Modifier.weight(1f))
                HealthMetric(label = "Memory", value = memory, modifier = Modifier.weight(1f))
                HealthMetric(label = "Speed", value = speed, modifier = Modifier.weight(1f))
            }
        }

        // ── Recent Activity ────────────────────────────────────────────
        ESCCard(
            backgroundColor = Surface,
            radius = ESCRadius.Large
        ) {
            Text(
                text = "Recent Activity",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Ink
            )
            Spacer(modifier = Modifier.height(ESCSpacing.Sp8))
            if (recentEvents.isEmpty()) {
                Text(
                    text = "No recent activity yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            } else {
                recentEvents.takeLast(5).reversed().forEach { event ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = ESCSpacing.Sp4),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(FreshMint)
                        )
                        Spacer(modifier = Modifier.width(ESCSpacing.Sp8))
                        val actionLabel = when (event.action) {
                            com.pratham.cloudstorage.AuditAction.FILE_UPLOAD -> "Uploaded ${event.path.substringAfterLast('/')}"
                            com.pratham.cloudstorage.AuditAction.FILE_DOWNLOAD -> "Downloaded ${event.path.substringAfterLast('/')}"
                            com.pratham.cloudstorage.AuditAction.FILE_DELETE -> "Deleted ${event.path.substringAfterLast('/')}"
                            com.pratham.cloudstorage.AuditAction.FILE_RENAME -> "Renamed ${event.path.substringAfterLast('/')}"
                            com.pratham.cloudstorage.AuditAction.FOLDER_CREATE -> "Created folder ${event.path.substringAfterLast('/')}"
                            com.pratham.cloudstorage.AuditAction.FOLDER_DELETE -> "Deleted folder ${event.path.substringAfterLast('/')}"
                            com.pratham.cloudstorage.AuditAction.LOGIN_SUCCESS -> "Signed in successfully"
                            com.pratham.cloudstorage.AuditAction.LOGIN_FAILURE -> "Sign-in attempt"
                            com.pratham.cloudstorage.AuditAction.SHARE_CREATED -> "Created a share link"
                            com.pratham.cloudstorage.AuditAction.SHARE_REVOKED -> "Revoked a share link"
                            com.pratham.cloudstorage.AuditAction.FILE_MOVE -> "Moved ${event.path.substringAfterLast('/')}"
                            com.pratham.cloudstorage.AuditAction.FILE_RESTORE -> "Put back ${event.path.substringAfterLast('/')}"
                            com.pratham.cloudstorage.AuditAction.BIN_EMPTY -> "Emptied the Bin"
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = actionLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(ESCSpacing.Sp32))
    }
}

@Composable
private fun HealthMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(ESCRadius.Medium),
        color = SurfaceElevated
    ) {
        Column(
            modifier = Modifier.padding(ESCSpacing.Sp12),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = InkSecondary
            )
            Spacer(modifier = Modifier.height(ESCSpacing.Sp4))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = Ink,
                maxLines = 1
            )
        }
    }
}
