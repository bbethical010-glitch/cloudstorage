package com.pratham.cloudstorage.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.VaultRole
import com.pratham.cloudstorage.ui.components.*
import com.pratham.cloudstorage.ui.theme.*

@Composable
fun SharedScreen(
    shareCode: String,
    onCopyCode: () -> Unit,
    onShareInvite: (VaultRole) -> Unit,
    onScanQr: () -> Unit
) {
    val scrollState = rememberScrollState()
    var selectedRole by remember { mutableStateOf<VaultRole>(VaultRole.Viewer) }

    val rolesWithLabels = listOf(
        Pair(VaultRole.Viewer, Pair("Can view & download", "Can see and download files from your cloud")),
        Pair(VaultRole.Editor, Pair("Can add files", "Can upload new files and view existing ones")),
        Pair(VaultRole.Manager, Pair("Can organize files", "Can upload, rename and delete files")),
        Pair(VaultRole.Owner, Pair("Full control", "Full permissions to manage all files"))
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas)
            .verticalScroll(scrollState)
            .padding(horizontal = ESCSpacing.Sp24, vertical = ESCSpacing.Sp16),
        verticalArrangement = Arrangement.spacedBy(ESCSpacing.Sp16)
    ) {
        // ── Top Header ─────────────────────────────────────────────────
        Column {
            Text(
                text = "Share Your Cloud",
                style = MaterialTheme.typography.headlineLarge,
                color = Ink
            )
            Text(
                text = "Invite friends or connect your other devices",
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )
        }

        // ── Connect Code Card ──────────────────────────────────────────
        ESCCard(
            backgroundColor = Surface,
            radius = ESCRadius.Large
        ) {
            Text(
                text = "Your Connect Code",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Ink
            )
            Spacer(modifier = Modifier.height(ESCSpacing.Sp4))
            Text(
                text = "Give this code to a friend or enter it in your browser:",
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )
            Spacer(modifier = Modifier.height(ESCSpacing.Sp12))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ESCRadius.Medium),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, BorderDefault)
            ) {
                Row(
                    modifier = Modifier.padding(ESCSpacing.Sp16),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (shareCode.isNotBlank()) shareCode else "Starting cloud…",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            color = Midnight
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(ESCSpacing.Sp8))
                    ESCButton(
                        text = "Copy",
                        onClick = onCopyCode,
                        variant = ESCButtonVariant.Secondary,
                        icon = Icons.Filled.ContentCopy
                    )
                }
            }
        }

        // ── Invite a Friend with Permission ────────────────────────────
        ESCCard(
            backgroundColor = Surface,
            radius = ESCRadius.Large
        ) {
            Text(
                text = "Invite a Friend",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Ink
            )
            Spacer(modifier = Modifier.height(ESCSpacing.Sp4))
            Text(
                text = "Choose what permissions they will have:",
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )
            Spacer(modifier = Modifier.height(ESCSpacing.Sp12))

            rolesWithLabels.forEach { (role, labels) ->
                val (plainTitle, plainDesc) = labels
                val isSelected = selectedRole == role

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = ESCSpacing.Sp4)
                        .clickable { selectedRole = role },
                    shape = RoundedCornerShape(ESCRadius.Medium),
                    color = if (isSelected) IceBlue.copy(alpha = 0.5f) else Surface,
                    border = BorderStroke(1.5.dp, if (isSelected) Midnight else BorderDefault)
                ) {
                    Row(
                        modifier = Modifier.padding(ESCSpacing.Sp12),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { selectedRole = role },
                            colors = RadioButtonDefaults.colors(selectedColor = Midnight)
                        )
                        Spacer(modifier = Modifier.width(ESCSpacing.Sp8))
                        Column {
                            Text(
                                text = plainTitle,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = Ink
                            )
                            Text(
                                text = plainDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSecondary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(ESCSpacing.Sp16))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ESCSpacing.Sp8)
            ) {
                ESCButton(
                    text = "Share Invite Link",
                    onClick = { onShareInvite(selectedRole) },
                    modifier = Modifier.weight(1f),
                    variant = ESCButtonVariant.Primary,
                    icon = Icons.Filled.Share
                )
                ESCButton(
                    text = "Scan QR",
                    onClick = onScanQr,
                    variant = ESCButtonVariant.Secondary,
                    icon = Icons.Filled.QrCodeScanner
                )
            }
        }
    }
}
