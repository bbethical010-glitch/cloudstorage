package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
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
    /** S17: the console link the browser accepts (null until the node has a valid id and relay). */
    consoleUrl: String? = null,
    onShareInvite: (VaultRole, Int) -> Unit,
    onScanQr: (() -> Unit)? = null,
    onGenerateQr: (() -> Unit)? = null,
    currentFolderPath: String = "No storage folder selected",
    onManageUsers: (() -> Unit)? = null,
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
            .background(GraphiteTheme.colors.bg)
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
                    color = GraphiteTheme.colors.text2,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "SHARED & ACCESS",
                    style = EnablitTypographyV2.titleLarge,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )
            }

            BrutalistBadge(
                text = "ROLE-BASED ACCESS",
                backgroundColor = GraphiteTheme.colors.successBg,
                textColor = GraphiteTheme.colors.success
            )
        }

        // ── Security Protocol Status Banner ───────────────────────────────
        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.surface3,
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
                        .background(GraphiteTheme.colors.infoBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = GraphiteTheme.colors.info,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "WHO CAN OPEN YOUR FILES",
                        style = EnablitTypographyV2.labelSmall,
                        color = GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Files open only for signed-in people, limited to their role. Invite links expire and have a use limit, and redeeming one still needs a valid sign-in. Share links privately.",
                        style = EnablitTypographyV2.bodySmall,
                        color = GraphiteTheme.colors.text2
                    )
                }
            }
        }

        // ── Active Node Share Code Card ───────────────────────────────────
        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.surface,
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
                        text = "OPEN FROM A BROWSER",
                        style = EnablitTypographyV2.labelSmall,
                        color = GraphiteTheme.colors.text2
                    )
                    BrutalistBadge(
                        text = "CONSOLE LINK",
)
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Display Code in high-contrast box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GraphiteTheme.colors.surface2)
                        .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                        .padding(vertical = 12.dp, horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // S17: no unusable 6-character code and no placeholder code; the real link or an explanation.
                    Text(
                        text = consoleUrl ?: "Start the node and set a relay address to get a link.",
                        style = EnablitTypographyV2.bodySmall.copy(
                            fontSize = 13.sp,
                            fontFamily = PlexMonoV2
                        ),
                        color = GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BrutalistButton(
                        text = "COPY LINK",
                        onClick = onCopyCode,
                        backgroundColor = GraphiteTheme.colors.surface,
                        textColor = GraphiteTheme.colors.text,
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
                        backgroundColor = GraphiteTheme.colors.surface,
                borderColor = GraphiteTheme.colors.controlBorder,
                        textColor = GraphiteTheme.colors.text,
                        icon = Icons.Filled.QrCode,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // ── Create New Shared Invite Card ─────────────────────────────────
        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.surface,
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
                        tint = GraphiteTheme.colors.text,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "SHARE A FOLDER",
                        style = EnablitTypographyV2.titleMedium,
                        color = GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Target Folder Path
                Text(
                    text = "TARGET FOLDER",
                    style = EnablitTypographyV2.labelSmall,
                    color = GraphiteTheme.colors.text2
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GraphiteTheme.colors.surface2)
                        .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                        .padding(10.dp)
                ) {
                    Text(
                        text = currentFolderPath,
                        style = EnablitTypographyV2.bodySmall,
                        fontFamily = PlexMonoV2,
                        color = GraphiteTheme.colors.text,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Role Selection Radio Cards
                Text(
                    text = "CHOOSE PERMISSIONS",
                    style = EnablitTypographyV2.labelSmall,
                    color = GraphiteTheme.colors.text2
                )
                Spacer(modifier = Modifier.height(8.dp))

                val roles = listOf(
                    Triple(VaultRole.Viewer, "VIEWER", "Can view and download only."),
                    Triple(VaultRole.Editor, "CONTRIBUTOR", VaultRole.Editor.description),
                    Triple(VaultRole.Manager, "MANAGER", VaultRole.Manager.description)
                )

                roles.forEach { (role, title, desc) ->
                    val isSelected = selectedRole == role
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .background(if (isSelected) GraphiteTheme.colors.primarySubtle else GraphiteTheme.colors.surface2)
                            .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                            .selectable(selected = isSelected, role = Role.RadioButton) { selectedRole = role }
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
                                    selectedColor = GraphiteTheme.colors.primary,
                                    unselectedColor = GraphiteTheme.colors.text2
                                )
                            )
                            Column {
                                Text(
                                    text = title,
                                    style = EnablitTypographyV2.labelMedium,
                                    color = GraphiteTheme.colors.text,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = desc,
                                    style = EnablitTypographyV2.bodySmall,
                                    color = GraphiteTheme.colors.text2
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
                                color = GraphiteTheme.colors.text,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Link revokes automatically after expiration",
                                style = EnablitTypographyV2.bodySmall,
                                color = GraphiteTheme.colors.text2
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(GraphiteRadius.Button))
                                .background(GraphiteTheme.colors.surface2)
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
                                color = GraphiteTheme.colors.text,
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
                                    .background(if (isSelected) GraphiteTheme.colors.primarySubtle else GraphiteTheme.colors.surface2)
                                    .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                                    .selectable(selected = isSelected, role = Role.RadioButton) { selectedPresetIndex = index }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = EnablitTypographyV2.labelSmall,
                                    color = if (isSelected) GraphiteTheme.colors.primaryText else GraphiteTheme.colors.text,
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
                                .background(GraphiteTheme.colors.surface2)
                                .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                                .padding(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "CUSTOM EXPIRATION TIMEFRAME",
                                    style = EnablitTypographyV2.labelSmall,
                                    color = GraphiteTheme.colors.text,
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
                                            focusedBorderColor = GraphiteTheme.colors.primary,
                                            unfocusedBorderColor = GraphiteTheme.colors.controlBorder,
                                            focusedContainerColor = GraphiteTheme.colors.surface,
                                            unfocusedContainerColor = GraphiteTheme.colors.surface
                                        )
                                    )

                                    Row(
                                        modifier = Modifier
                                            .background(GraphiteTheme.colors.surface)
                                            .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .background(if (!customUnitIsDays) GraphiteTheme.colors.primarySubtle else Color.Transparent)
                                                .selectable(selected = !customUnitIsDays, role = Role.RadioButton) { customUnitIsDays = false }
                                                .padding(horizontal = 10.dp, vertical = 12.dp)
                                        ) {
                                            Text(
                                                text = "HOURS",
                                                style = EnablitTypographyV2.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = GraphiteTheme.colors.text
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .background(if (customUnitIsDays) GraphiteTheme.colors.primarySubtle else Color.Transparent)
                                                .selectable(selected = customUnitIsDays, role = Role.RadioButton) { customUnitIsDays = true }
                                                .padding(horizontal = 10.dp, vertical = 12.dp)
                                        ) {
                                            Text(
                                                text = "DAYS",
                                                style = EnablitTypographyV2.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = GraphiteTheme.colors.text
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = "Valid for $effectiveExpiryHours total hours (${if (effectiveExpiryHours >= 24) "${effectiveExpiryHours / 24} days" else "$effectiveExpiryHours hours"}).",
                                    style = EnablitTypographyV2.bodySmall,
                                    color = GraphiteTheme.colors.text2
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
                        focusedBorderColor = GraphiteTheme.colors.primary,
                        unfocusedBorderColor = GraphiteTheme.colors.controlBorder,
                        focusedContainerColor = GraphiteTheme.colors.surface,
                        unfocusedContainerColor = GraphiteTheme.colors.surface
                    )
                )

                Spacer(modifier = Modifier.height(16.dp))

                BrutalistButton(
                    text = "CREATE SHARE LINK",
                    onClick = { onShareInvite(selectedRole, effectiveExpiryHours) },
                    backgroundColor = GraphiteTheme.colors.surface,
                borderColor = GraphiteTheme.colors.controlBorder,
                    textColor = GraphiteTheme.colors.text,
                    icon = Icons.Filled.Link
                )
            }
        }

        // ── Who has access (S09: no fabricated session counts) ────────────
        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "PEOPLE AND SIGN-INS",
                    style = EnablitTypographyV2.labelSmall,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Each accepted invite adds a person with the role you chose. See who has access, change roles, or remove people in Users.",
                    style = EnablitTypographyV2.bodySmall,
                    color = GraphiteTheme.colors.text2
                )
                if (onManageUsers != null) {
                    BrutalistButton(
                        text = "MANAGE PEOPLE",
                        onClick = onManageUsers,
                        backgroundColor = GraphiteTheme.colors.primary,
                        textColor = GraphiteTheme.colors.onPrimary,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (showQrModal) {
            val qrContent = com.pratham.cloudstorage.JoinLinkContract.qrPayload(shareCode)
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
