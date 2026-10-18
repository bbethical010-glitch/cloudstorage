package com.pratham.cloudstorage.ui_v2.screens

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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.VaultRole
import com.pratham.cloudstorage.ui_v2.components.BrutalistBadge
import com.pratham.cloudstorage.ui_v2.components.BrutalistButton
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard
import com.pratham.cloudstorage.ui_v2.components.QrCodeModalV2
import com.pratham.cloudstorage.ui_v2.theme.*

/**
 * Screen 06: Shared & Access Control Screen.
 * Role-Based Access Control (RBAC), ephemeral peer codes, invite generation,
 * and session revocation.
 */
@Composable
fun SharedAccessControlScreenV2(
    shareCode: String,
    onCopyCode: () -> Unit,
    onShareInvite: (VaultRole, Int) -> Unit,
    onScanQr: (() -> Unit)? = null,
    onGenerateQr: (() -> Unit)? = null,
    currentFolderPath: String = "/storage/emulated/0/SecureVault",
    modifier: Modifier = Modifier
) {
    var selectedRole by remember { mutableStateOf<VaultRole>(VaultRole.Editor) }
    val presetOptions = listOf(
        "1 Hour" to 1,
        "6 Hours" to 6,
        "24 Hours" to 24,
        "7 Days" to 168,
        "30 Days" to 720,
        "Custom" to -1
    )
    var selectedPresetIndex by remember { mutableIntStateOf(2) } // default: 24 Hours
    var customAmountInput by remember { mutableStateOf("3") }
    var customUnitIsDays by remember { mutableStateOf(false) } // false = Hours, true = Days
    var guestPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var showQrModal by remember { mutableStateOf(false) }

    val effectiveExpiryHours = remember(selectedPresetIndex, customAmountInput, customUnitIsDays) {
        if (selectedPresetIndex != 5) {
            presetOptions[selectedPresetIndex].second
        } else {
            val amount = customAmountInput.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
            if (customUnitIsDays) amount * 24 else amount
        }
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CanvasV2)
            .statusBarsPadding()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ── Top Header Strip ──────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "ENABLIT",
                    style = EnablitTypographyV2.labelSmall,
                    color = CharcoalMutedV2,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "SHARED & ACCESS",
                    style = EnablitTypographyV2.titleLarge,
                    color = CharcoalV2,
                    fontWeight = FontWeight.Bold
                )
            }

            BrutalistBadge(
                text = "PERMISSIONS ACTIVE",
                backgroundColor = FreshMintV2,
                textColor = CharcoalV2
            )
        }

        // ── Security Protocol Status Banner ───────────────────────────────
        BrutalistCard(
            backgroundColor = SurfaceContainerHighestV2,
            shadowOffset = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(ElectricBlueV2),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PROTECTED & SECURE",
                        style = EnablitTypographyV2.labelSmall,
                        color = CharcoalV2,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Only people with your permission can access shared folders.",
                        style = EnablitTypographyV2.bodySmall,
                        color = CharcoalMutedV2
                    )
                }
            }
        }

        // ── Active Node Share Code Card ───────────────────────────────────
        BrutalistCard(
            backgroundColor = SurfaceContainerLowestV2,
            shadowColor = CharcoalV2,
            shadowOffset = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ACTIVE CONNECT CODE",
                        style = EnablitTypographyV2.labelSmall,
                        color = CharcoalMutedV2
                    )
                    BrutalistBadge(
                        text = "HOST CODE",
                        backgroundColor = EnablitYellowV2,
                        textColor = CharcoalV2
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Display Code in high-contrast box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceContainerLowV2)
                        .border(2.dp, CharcoalV2)
                        .padding(vertical = 12.dp, horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (shareCode.isNotBlank()) {
                            val clean = shareCode.take(6).uppercase()
                            if (clean.length == 6) "${clean.take(3)}-${clean.takeLast(3)}" else clean
                        } else "684-920",
                        style = EnablitTypographyV2.displayLarge.copy(
                            fontSize = 32.sp,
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
                        text = "GENERATE QR",
                        onClick = {
                            if (onGenerateQr != null) {
                                onGenerateQr()
                            } else {
                                showQrModal = true
                            }
                        },
                        backgroundColor = CharcoalV2,
                        textColor = Color.White,
                        shadowColor = EnablitYellowV2,
                        icon = Icons.Filled.QrCode,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // ── Create New Shared Invite Card ─────────────────────────────────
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = null,
                        tint = CharcoalV2,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "SHARE A FOLDER",
                        style = EnablitTypographyV2.titleMedium,
                        color = CharcoalV2,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Target Folder Path
                Text(
                    text = "TARGET FOLDER",
                    style = EnablitTypographyV2.labelSmall,
                    color = CharcoalMutedV2
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceContainerV2)
                        .border(1.dp, CharcoalV2)
                        .padding(10.dp)
                ) {
                    Text(
                        text = currentFolderPath,
                        style = EnablitTypographyV2.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = CharcoalV2,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Role Selection Radio Cards
                Text(
                    text = "CHOOSE PERMISSIONS",
                    style = EnablitTypographyV2.labelSmall,
                    color = CharcoalMutedV2
                )
                Spacer(modifier = Modifier.height(8.dp))

                val roles = listOf(
                    Triple(VaultRole.Viewer, "VIEWER", "Can view and download only."),
                    Triple(VaultRole.Editor, "CONTRIBUTOR", "Can view and add new files."),
                    Triple(VaultRole.Manager, "MANAGER", "Can view, add, rename, and delete.")
                )

                roles.forEach { (role, title, desc) ->
                    val isSelected = selectedRole == role
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .background(if (isSelected) EnablitYellowV2 else SurfaceContainerLowV2)
                            .border(2.dp, CharcoalV2)
                            .clickable { selectedRole = role }
                            .padding(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { selectedRole = role },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = CharcoalV2,
                                    unselectedColor = CharcoalMutedV2
                                )
                            )
                            Column {
                                Text(
                                    text = title,
                                    style = EnablitTypographyV2.labelMedium,
                                    color = CharcoalV2,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = desc,
                                    style = EnablitTypographyV2.bodySmall,
                                    color = CharcoalMutedV2
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Expiry & Optional Password
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "LINK EXPIRES AFTER",
                                style = EnablitTypographyV2.labelSmall,
                                color = CharcoalV2,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Link revokes automatically after expiration",
                                style = EnablitTypographyV2.bodySmall.copy(fontSize = 11.sp),
                                color = CharcoalMutedV2
                            )
                        }

                        Box(
                            modifier = Modifier
                                .background(EnablitYellowV2)
                                .border(1.dp, CharcoalV2)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            val activeDisplay = if (selectedPresetIndex != 5) {
                                presetOptions[selectedPresetIndex].first
                            } else {
                                "$effectiveExpiryHours Hours"
                            }
                            Text(
                                text = activeDisplay.uppercase(),
                                style = EnablitTypographyV2.labelSmall,
                                color = CharcoalV2,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Preset expiration chips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        presetOptions.forEachIndexed { index, (label, _) ->
                            val isSelected = selectedPresetIndex == index
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(if (isSelected) CharcoalV2 else SurfaceContainerV2)
                                    .border(1.5.dp, CharcoalV2)
                                    .clickable { selectedPresetIndex = index }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = EnablitTypographyV2.labelSmall.copy(fontSize = 9.sp),
                                    color = if (isSelected) Color.White else CharcoalV2,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }

                    // Custom Time Frame Input when "Custom" is selected
                    if (selectedPresetIndex == 5) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(SurfaceContainerLowV2)
                                .border(1.5.dp, CharcoalV2)
                                .padding(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "CUSTOM EXPIRATION TIMEFRAME",
                                    style = EnablitTypographyV2.labelSmall,
                                    color = CharcoalV2,
                                    fontWeight = FontWeight.Bold
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = customAmountInput,
                                        onValueChange = { input ->
                                            if (input.all { it.isDigit() } && input.length <= 4) customAmountInput = input
                                        },
                                        label = { Text("Duration", style = EnablitTypographyV2.labelSmall) },
                                        placeholder = { Text("e.g. 3") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = CharcoalV2,
                                            unfocusedBorderColor = OutlineVariantV2,
                                            focusedContainerColor = SurfaceContainerLowestV2,
                                            unfocusedContainerColor = SurfaceContainerLowestV2
                                        )
                                    )

                                    Row(
                                        modifier = Modifier
                                            .background(SurfaceContainerLowestV2)
                                            .border(1.5.dp, CharcoalV2)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .background(if (!customUnitIsDays) EnablitYellowV2 else Color.Transparent)
                                                .clickable { customUnitIsDays = false }
                                                .padding(horizontal = 10.dp, vertical = 12.dp)
                                        ) {
                                            Text(
                                                text = "HOURS",
                                                style = EnablitTypographyV2.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = CharcoalV2
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .background(if (customUnitIsDays) EnablitYellowV2 else Color.Transparent)
                                                .clickable { customUnitIsDays = true }
                                                .padding(horizontal = 10.dp, vertical = 12.dp)
                                        ) {
                                            Text(
                                                text = "DAYS",
                                                style = EnablitTypographyV2.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = CharcoalV2
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = "Valid for $effectiveExpiryHours total hours (${if (effectiveExpiryHours >= 24) "${effectiveExpiryHours / 24} days" else "$effectiveExpiryHours hours"}).",
                                    style = EnablitTypographyV2.bodySmall.copy(fontSize = 11.sp),
                                    color = CharcoalMutedV2
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = guestPassword,
                    onValueChange = { guestPassword = it },
                    label = { Text("Optional Password Protection", style = EnablitTypographyV2.labelSmall) },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CharcoalV2,
                        unfocusedBorderColor = OutlineVariantV2,
                        focusedContainerColor = SurfaceContainerLowestV2,
                        unfocusedContainerColor = SurfaceContainerLowestV2
                    )
                )

                Spacer(modifier = Modifier.height(16.dp))

                BrutalistButton(
                    text = "CREATE SHARE LINK",
                    onClick = { onShareInvite(selectedRole, effectiveExpiryHours) },
                    backgroundColor = CharcoalV2,
                    textColor = Color.White,
                    shadowColor = EnablitYellowV2,
                    icon = Icons.Filled.Link
                )
            }
        }

        // ── Active Guest Sessions List ────────────────────────────────────
        BrutalistCard(
            backgroundColor = SurfaceContainerLowestV2,
            shadowColor = CharcoalV2,
            shadowOffset = 3.dp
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
                    Text(
                        text = "ACTIVE GUEST SESSIONS",
                        style = EnablitTypographyV2.labelSmall,
                        color = CharcoalV2,
                        fontWeight = FontWeight.Bold
                    )
                    BrutalistBadge(
                        text = "0 CONNECTED",
                        backgroundColor = SurfaceContainerHighestV2,
                        textColor = CharcoalMutedV2
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Empty state
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceContainerLowV2)
                        .border(1.dp, CharcoalV2)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GroupOff,
                            contentDescription = null,
                            tint = CharcoalMutedV2,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "NO ACTIVE GUESTS",
                            style = EnablitTypographyV2.labelSmall,
                            color = CharcoalV2,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Anyone connected via your shared links will appear here, and you can revoke their access anytime.",
                            style = EnablitTypographyV2.bodySmall,
                            color = CharcoalMutedV2,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }

        if (showQrModal) {
            val qrContent = if (shareCode.isNotBlank()) {
                "easystoragecloud://join?code=$shareCode&v=1"
            } else "ENABLIT_NODE"
            QrCodeModalV2(
                title = "VAULT QR CODE",
                subtitle = "Scan with any phone camera or remote client to join this shared vault.",
                qrContent = qrContent,
                codeDisplay = shareCode,
                onDismiss = { showQrModal = false }
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
