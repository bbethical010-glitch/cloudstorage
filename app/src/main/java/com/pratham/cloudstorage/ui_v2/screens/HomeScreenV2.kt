package com.pratham.cloudstorage.ui_v2.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.ui_v2.components.BonfireNodeButton
import com.pratham.cloudstorage.ui_v2.components.BrutalistBadge
import com.pratham.cloudstorage.ui_v2.components.BrutalistButton
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard
import com.pratham.cloudstorage.ui_v2.theme.*

/**
 * Screen 09-inspired: Enablit Host Dashboard Home Screen.
 * Houses the animated Bonfire controller, active connect code, quick navigation cards,
 * real-time hardware telemetry, and recent audit activity.
 */
@Composable
fun HomeScreenV2(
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
    onNavigateToVault: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CanvasV2)
            .statusBarsPadding()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ── Top Header ────────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "ENABLIT",
                    style = EnablitTypographyV2.headlineMedium,
                    color = CharcoalV2,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp
                )

                Box(
                    modifier = Modifier
                        .background(if (isNodeRunning) FreshMintV2 else if (isNodeStarting) EnablitYellowV2 else SurfaceContainerHighestV2)
                        .border(1.dp, CharcoalV2)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (isNodeRunning) "NODE 01 ONLINE" else if (isNodeStarting) "LIGHTING..." else "NODE DORMANT",
                        style = EnablitTypographyV2.labelSmall.copy(fontSize = 9.sp),
                        color = CharcoalV2,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(CharcoalV2),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // ── System Status Strip ───────────────────────────────────────────
        BrutalistCard(
            backgroundColor = if (isNodeRunning) FreshMintV2 else SurfaceContainerV2,
            shadowOffset = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(if (isNodeRunning) CharcoalV2 else FlameRedV2)
                    )
                    Text(
                        text = when {
                            isNodeStarting -> "LIGHTING DAEMON & TUNNEL..."
                            isNodeRunning -> "HOST DAEMON ACTIVE // P2P TUNNEL OK"
                            else -> "DAEMON DORMANT // TAP TO LIGHT"
                        },
                        style = EnablitTypographyV2.labelSmall,
                        color = CharcoalV2,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = tunnelStatus.uppercase(),
                    style = EnablitTypographyV2.labelSmall.copy(fontSize = 9.sp),
                    fontFamily = FontFamily.Monospace,
                    color = CharcoalV2
                )
            }
        }

        // ── Hero Animated Bonfire Node Controller ─────────────────────────
        BonfireNodeButton(
            isNodeRunning = isNodeRunning,
            isNodeStarting = isNodeStarting,
            onToggle = onToggleNode
        )

        // ── 6-Digit Connect Code Brutalist Card ────────────────────────────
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "CONNECT CODE",
                            style = EnablitTypographyV2.titleMedium,
                            color = CharcoalV2,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Enter in laptop browser or scan from phone",
                            style = EnablitTypographyV2.bodySmall,
                            color = CharcoalMutedV2
                        )
                    }

                    BrutalistBadge(
                        text = "DIRECT P2P",
                        backgroundColor = EnablitYellowV2,
                        textColor = CharcoalV2
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // High-Contrast Slot
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceContainerLowV2)
                        .border(2.dp, CharcoalV2)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (shareCode.isNotBlank()) {
                            val clean = shareCode.take(6).uppercase()
                            if (clean.length == 6) "${clean.take(3)}-${clean.takeLast(3)}" else clean
                        } else "STARTING...",
                        style = EnablitTypographyV2.displayLarge.copy(
                            fontSize = 28.sp,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 4.sp
                        ),
                        color = CharcoalV2,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BrutalistButton(
                        text = "COPY CODE",
                        onClick = onCopyCode,
                        backgroundColor = SurfaceContainerLowestV2,
                        textColor = CharcoalV2,
                        shadowColor = CharcoalV2,
                        icon = Icons.Filled.ContentCopy,
                        modifier = Modifier.weight(1f)
                    )

                    BrutalistButton(
                        text = "INVITE LINK",
                        onClick = onShareInvite,
                        backgroundColor = CharcoalV2,
                        textColor = Color.White,
                        shadowColor = EnablitYellowV2,
                        icon = Icons.Filled.Share,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // ── Quick Navigation Cards Row ────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // My Files Card
            BrutalistCard(
                modifier = Modifier.weight(1f),
                backgroundColor = SurfaceContainerLowestV2,
                shadowOffset = 3.dp,
                onClick = onNavigateToFiles
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(EnablitYellowV2)
                            .border(1.5.dp, CharcoalV2),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Folder,
                            contentDescription = null,
                            tint = CharcoalV2,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "MY FILES",
                        style = EnablitTypographyV2.labelMedium,
                        color = CharcoalV2,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (folderUri != null) "Ready to browse" else "Select folder",
                        style = EnablitTypographyV2.bodySmall.copy(fontSize = 11.sp),
                        color = CharcoalMutedV2
                    )
                }
            }

            // Transfers Card
            BrutalistCard(
                modifier = Modifier.weight(1f),
                backgroundColor = SurfaceContainerLowestV2,
                shadowOffset = 3.dp,
                onClick = onNavigateToTransfers
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(ElectricBlueContainerV2)
                            .border(1.5.dp, CharcoalV2),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SyncAlt,
                            contentDescription = null,
                            tint = CharcoalV2,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "TRANSFERS",
                        style = EnablitTypographyV2.labelMedium,
                        color = CharcoalV2,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Live queue & speed",
                        style = EnablitTypographyV2.bodySmall.copy(fontSize = 11.sp),
                        color = CharcoalMutedV2
                    )
                }
            }
        }

        // ── System Health Section ─────────────────────────────────────────
        BrutalistCard(
            backgroundColor = SurfaceContainerLowestV2,
            shadowOffset = 3.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Text(
                    text = "SYSTEM HEALTH TELEMETRY",
                    style = EnablitTypographyV2.labelSmall,
                    color = CharcoalMutedV2,
                    letterSpacing = 1.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HealthMetricBox(label = "CPU", value = cpu, modifier = Modifier.weight(1f))
                    HealthMetricBox(label = "MEMORY", value = memory, modifier = Modifier.weight(1f))
                    HealthMetricBox(label = "IO SPEED", value = speed, modifier = Modifier.weight(1f))
                }
            }
        }

        // ── Recent Activity Section ───────────────────────────────────────
        BrutalistCard(
            backgroundColor = SurfaceContainerLowestV2,
            shadowOffset = 3.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "RECENT ACTIVITY",
                        style = EnablitTypographyV2.labelSmall,
                        color = CharcoalMutedV2,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "${recentEvents.size} EVENTS",
                        style = EnablitTypographyV2.labelSmall.copy(fontSize = 9.sp),
                        fontFamily = FontFamily.Monospace,
                        color = CharcoalMutedV2
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (recentEvents.isEmpty()) {
                    Text(
                        text = "No recent transfer or authentication events.",
                        style = EnablitTypographyV2.bodySmall,
                        color = CharcoalSubtleV2
                    )
                } else {
                    recentEvents.take(5).forEach { event ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(FreshMintV2)
                            )
                            val label = when (event.action) {
                                com.pratham.cloudstorage.AuditAction.FILE_UPLOAD -> "Uploaded ${event.path.substringAfterLast('/')}"
                                com.pratham.cloudstorage.AuditAction.FILE_DOWNLOAD -> "Downloaded ${event.path.substringAfterLast('/')}"
                                com.pratham.cloudstorage.AuditAction.FILE_DELETE -> "Deleted ${event.path.substringAfterLast('/')}"
                                com.pratham.cloudstorage.AuditAction.FILE_RENAME -> "Renamed ${event.path.substringAfterLast('/')}"
                                com.pratham.cloudstorage.AuditAction.FOLDER_CREATE -> "Created folder ${event.path.substringAfterLast('/')}"
                                com.pratham.cloudstorage.AuditAction.FOLDER_DELETE -> "Deleted folder ${event.path.substringAfterLast('/')}"
                                com.pratham.cloudstorage.AuditAction.LOGIN_SUCCESS -> "Node sign-in verified"
                                com.pratham.cloudstorage.AuditAction.LOGIN_FAILURE -> "Sign-in challenge failed"
                                com.pratham.cloudstorage.AuditAction.SHARE_CREATED -> "Share link generated"
                                com.pratham.cloudstorage.AuditAction.SHARE_REVOKED -> "Share link revoked"
                            }
                            Text(
                                text = label,
                                style = EnablitTypographyV2.bodySmall,
                                color = CharcoalV2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun HealthMetricBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(SurfaceContainerLowV2)
            .border(1.dp, CharcoalV2)
            .padding(8.dp)
    ) {
        Column {
            Text(
                text = label,
                style = EnablitTypographyV2.labelSmall.copy(fontSize = 9.sp),
                color = CharcoalMutedV2
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = EnablitTypographyV2.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = CharcoalV2,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}
