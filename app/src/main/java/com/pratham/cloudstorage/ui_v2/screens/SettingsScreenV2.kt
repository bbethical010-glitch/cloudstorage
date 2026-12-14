package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui_v2.components.BrutalistBadge
import com.pratham.cloudstorage.ui_v2.components.BrutalistButton
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard
import com.pratham.cloudstorage.ui_v2.theme.*

/**
 * Screen 16-inspired: Enablit Node Configuration & Settings Screen.
 * Hardware profiles, memory optimization modes, local Wi-Fi guest policy,
 * relay routing, and credentials reset.
 */
@Composable
fun SettingsScreenV2(
    guestAccessEnabled: Boolean,
    memoryMode: String,
    relayBaseUrl: String,
    onToggleGuestAccess: (Boolean) -> Unit,
    onSetMemoryMode: (String) -> Unit,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onSetThemeMode: (ThemeMode) -> Unit = {},
    onUpdateRelayBaseUrl: (String) -> Unit,
    onResetPassword: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onManageUsers: () -> Unit,
    onReplayTutorial: () -> Unit = {},
    onViewLogs: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    var relayUrlInput by remember { mutableStateOf(relayBaseUrl) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GraphiteTheme.colors.bg)
            .statusBarsPadding()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ── Top Header ────────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "SETTINGS & POLICY",
                    style = EnablitTypographyV2.titleLarge,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "App settings and storage security",
                    style = EnablitTypographyV2.bodySmall,
                    color = GraphiteTheme.colors.text2
                )
            }

            BrutalistBadge(
                text = "SETTINGS",
                backgroundColor = GraphiteTheme.colors.surface3,
                textColor = GraphiteTheme.colors.text
            )
        }

        BrutalistCard {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("USERS & ACCESS", style = EnablitTypographyV2.titleMedium)
                Text("Give each person their own username, password and Viewer, Contributor or Manager role.")
                BrutalistButton(text = "MANAGE USERS", onClick = onManageUsers, icon = Icons.Filled.People)
            }
        }

        // ── Security & Credentials ────────────────────────────────────────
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
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = GraphiteTheme.colors.text,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "OWNER CREDENTIALS",
                        style = EnablitTypographyV2.titleMedium,
                        color = GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Change the owner password used to authenticate web and remote access.",
                    style = EnablitTypographyV2.bodySmall,
                    color = GraphiteTheme.colors.text2
                )

                Spacer(modifier = Modifier.height(16.dp))

                BrutalistButton(
                    text = "RESET OWNER PASSWORD",
                    onClick = onResetPassword,
                    backgroundColor = GraphiteTheme.colors.errorFill,
                    textColor = GraphiteTheme.colors.onError,
                    icon = Icons.Filled.LockReset
                )
            }
        }

        // ── Network & Guest Access Policy ─────────────────────────────────
        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = "LOCAL WI-FI GUEST ACCESS",
                    style = EnablitTypographyV2.titleMedium,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Allow devices on your local Wi-Fi network to browse files without requiring an invite token.",
                    style = EnablitTypographyV2.bodySmall,
                    color = GraphiteTheme.colors.text2
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GraphiteTheme.colors.surface2)
                        .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (guestAccessEnabled) "LOCAL GUEST ACCESS ENABLED" else "RESTRICTED (INVITES ONLY)",
                        style = EnablitTypographyV2.labelSmall,
                        color = if (guestAccessEnabled) GraphiteTheme.colors.success else GraphiteTheme.colors.text2,
                        fontWeight = FontWeight.Bold
                    )

                    Switch(
                        checked = guestAccessEnabled,
                        onCheckedChange = onToggleGuestAccess,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = GraphiteTheme.colors.onPrimary,
                            checkedTrackColor = GraphiteTheme.colors.primary,
                            uncheckedThumbColor = GraphiteTheme.colors.text2,
                            uncheckedTrackColor = GraphiteTheme.colors.surface3
                        )
                    )
                }
            }
        }

        ControlPrivacyCardV2()

        // ── Hardware & Memory Tuning ──────────────────────────────────────
        // ── Appearance (Graphite Signal light / dark) ─────────────────────
        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = "Appearance",
                    style = EnablitTypographyV2.titleMedium,
                    color = GraphiteTheme.colors.text
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Use the phone's setting, or always light or dark.",
                    style = EnablitTypographyV2.bodySmall,
                    color = GraphiteTheme.colors.text2
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        ThemeMode.SYSTEM to "System",
                        ThemeMode.LIGHT to "Light",
                        ThemeMode.DARK to "Dark"
                    ).forEach { (mode, label) ->
                        val isSelected = themeMode == mode
                        val shape = RoundedCornerShape(GraphiteRadius.Button)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(shape)
                                .background(if (isSelected) GraphiteTheme.colors.primarySubtle else GraphiteTheme.colors.surface)
                                .border(
                                    if (isSelected) GraphiteStroke.Emphasis else GraphiteStroke.Hairline,
                                    if (isSelected) GraphiteTheme.colors.primary else GraphiteTheme.colors.controlBorder,
                                    shape
                                )
                                .selectable(selected = isSelected, role = Role.RadioButton) { onSetThemeMode(mode) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = EnablitTypographyV2.labelLarge,
                                color = if (isSelected) GraphiteTheme.colors.primaryText else GraphiteTheme.colors.text
                            )
                        }
                    }
                }
            }
        }

        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = "HARDWARE MEMORY MODE",
                    style = EnablitTypographyV2.titleMedium,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Optimize app performance and memory usage for file transfers.",
                    style = EnablitTypographyV2.bodySmall,
                    color = GraphiteTheme.colors.text2
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Low", "Balanced", "Performance").forEach { mode ->
                        val isSelected = memoryMode.equals(mode, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .background(if (isSelected) GraphiteTheme.colors.primarySubtle else GraphiteTheme.colors.surface2)
                                .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                                .selectable(selected = isSelected, role = Role.RadioButton) { onSetMemoryMode(mode) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.uppercase(),
                                style = EnablitTypographyV2.labelSmall,
                                color = if (isSelected) GraphiteTheme.colors.primaryText else GraphiteTheme.colors.text,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // ── Relay Server Routing ──────────────────────────────────────────
        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = "RELAY GATEWAY ENDPOINT",
                    style = EnablitTypographyV2.titleMedium,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Public gateway used for fallback NAT traversal when direct WebRTC fails.",
                    style = EnablitTypographyV2.bodySmall,
                    color = GraphiteTheme.colors.text2
                )

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = relayUrlInput,
                    onValueChange = { relayUrlInput = it },
                    singleLine = true,
                    textStyle = EnablitTypographyV2.bodySmall.copy(fontFamily = PlexMonoV2),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GraphiteTheme.colors.primary,
                        unfocusedBorderColor = GraphiteTheme.colors.controlBorder,
                        focusedContainerColor = GraphiteTheme.colors.surface2,
                        unfocusedContainerColor = GraphiteTheme.colors.surface2
                    )
                )

                Spacer(modifier = Modifier.height(10.dp))

                BrutalistButton(
                    text = "SAVE RELAY ENDPOINT",
                    onClick = { onUpdateRelayBaseUrl(relayUrlInput.trim()) },
                    backgroundColor = GraphiteTheme.colors.surface,
                borderColor = GraphiteTheme.colors.controlBorder,
                    textColor = GraphiteTheme.colors.text,
                    enabled = relayUrlInput.isNotBlank() && relayUrlInput != relayBaseUrl
                )
            }
        }

        // ── App Walkthrough Tour ──────────────────────────────────────────
        BrutalistCard(
            modifier = Modifier.fillMaxWidth(),
            backgroundColor = GraphiteTheme.colors.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "APP FEATURE TOUR",
                    style = EnablitTypographyV2.labelMedium,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Replay the interactive icon walkthrough.",
                    style = EnablitTypographyV2.bodySmall,
                    color = GraphiteTheme.colors.text2
                )
                BrutalistButton(
                    text = "REPLAY TOUR",
                    onClick = onReplayTutorial,
                    backgroundColor = GraphiteTheme.colors.primary,
                    textColor = GraphiteTheme.colors.onPrimary,
                    icon = Icons.Filled.Tour
                )
            }
        }

        // ── Logs & Diagnostics ────────────────────────────────────────────
        // Error messages across the app point here ("Open Settings → View logs").
        BrutalistCard(
            modifier = Modifier.fillMaxWidth(),
            backgroundColor = GraphiteTheme.colors.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "LOGS & DIAGNOSTICS",
                    style = EnablitTypographyV2.labelMedium,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Copy or download a report of connection stages and recent crashes. Passwords, tokens and file names are never included.",
                    style = EnablitTypographyV2.bodySmall,
                    color = GraphiteTheme.colors.text2
                )
                BrutalistButton(
                    text = "VIEW LOGS",
                    onClick = onViewLogs,
                    backgroundColor = GraphiteTheme.colors.surface,
                    textColor = GraphiteTheme.colors.text,
                    icon = Icons.Filled.BugReport
                )
            }
        }

        // ── System Optimization Shortcuts ─────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BrutalistButton(
                text = "BATTERY OPTS",
                onClick = onOpenBatterySettings,
                backgroundColor = GraphiteTheme.colors.surface,
                textColor = GraphiteTheme.colors.text,
                icon = Icons.Filled.BatteryChargingFull,
                modifier = Modifier.weight(1f)
            )

            BrutalistButton(
                text = "NOTIFICATIONS",
                onClick = onOpenNotificationSettings,
                backgroundColor = GraphiteTheme.colors.surface,
                textColor = GraphiteTheme.colors.text,
                icon = Icons.Filled.Notifications,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
