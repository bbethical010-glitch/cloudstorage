package com.pratham.cloudstorage.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui.components.*
import com.pratham.cloudstorage.ui.theme.*

@Composable
fun SettingsScreen(
    guestAccessEnabled: Boolean,
    memoryMode: String,
    relayBaseUrl: String,
    onToggleGuestAccess: (Boolean) -> Unit,
    onSetMemoryMode: (String) -> Unit,
    onUpdateRelayBaseUrl: (String) -> Unit,
    onResetPassword: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit
) {
    val scrollState = rememberScrollState()
    var relayUrlInput by remember { mutableStateOf(relayBaseUrl) }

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
                text = "Settings",
                style = MaterialTheme.typography.headlineLarge,
                color = Ink
            )
            Text(
                text = "Security, network and preferences",
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )
        }

        // ── Security & Passwords ───────────────────────────────────────
        ESCCard(
            backgroundColor = Surface,
            radius = ESCRadius.Large
        ) {
            Text(
                text = "Security",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Ink
            )
            Spacer(modifier = Modifier.height(ESCSpacing.Sp4))
            Text(
                text = "Manage your cloud sign-in and device access",
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )
            Spacer(modifier = Modifier.height(ESCSpacing.Sp16))

            ESCButton(
                text = "Reset Cloud Password",
                onClick = onResetPassword,
                variant = ESCButtonVariant.Danger,
                icon = Icons.Filled.LockReset,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // ── Network Preferences ────────────────────────────────────────
        ESCCard(
            backgroundColor = Surface,
            radius = ESCRadius.Large
        ) {
            Text(
                text = "Network & Connections",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Ink
            )
            Spacer(modifier = Modifier.height(ESCSpacing.Sp12))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Guest Access on Home Wi-Fi",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = Ink
                    )
                    Text(
                        text = "Allow devices on your local Wi-Fi to browse without a code",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary
                    )
                }
                Switch(
                    checked = guestAccessEnabled,
                    onCheckedChange = onToggleGuestAccess,
                    colors = SwitchDefaults.colors(checkedThumbColor = Midnight, checkedTrackColor = IceBlue)
                )
            }

            Spacer(modifier = Modifier.height(ESCSpacing.Sp16))

            Text(
                text = "Memory Mode",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = Ink
            )
            Spacer(modifier = Modifier.height(ESCSpacing.Sp8))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ESCSpacing.Sp8)
            ) {
                listOf("Low", "Balanced", "Performance").forEach { mode ->
                    val isSelected = memoryMode == mode
                    ESCButton(
                        text = mode,
                        onClick = { onSetMemoryMode(mode) },
                        variant = if (isSelected) ESCButtonVariant.Primary else ESCButtonVariant.Secondary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(ESCSpacing.Sp16))

            ESCTextField(
                value = relayUrlInput,
                onValueChange = {
                    relayUrlInput = it
                    onUpdateRelayBaseUrl(it)
                },
                label = "Backup Connection Server (Relay)",
                placeholder = "https://..."
            )
        }

        // ── Device & System ────────────────────────────────────────────
        ESCCard(
            backgroundColor = Surface,
            radius = ESCRadius.Large
        ) {
            Text(
                text = "Phone Settings",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Ink
            )
            Spacer(modifier = Modifier.height(ESCSpacing.Sp4))
            Text(
                text = "Ensure your phone stays awake and transfers complete reliably",
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )
            Spacer(modifier = Modifier.height(ESCSpacing.Sp12))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ESCSpacing.Sp8)
            ) {
                ESCButton(
                    text = "Battery Saver",
                    onClick = onOpenBatterySettings,
                    variant = ESCButtonVariant.Secondary,
                    icon = Icons.Filled.BatteryStd,
                    modifier = Modifier.weight(1f)
                )
                ESCButton(
                    text = "Notifications",
                    onClick = onOpenNotificationSettings,
                    variant = ESCButtonVariant.Secondary,
                    icon = Icons.Filled.Notifications,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // ── About ──────────────────────────────────────────────────────
        ESCCard(
            backgroundColor = Surface,
            radius = ESCRadius.Large
        ) {
            Text(
                text = "About Easy Storage Cloud",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Ink
            )
            Spacer(modifier = Modifier.height(ESCSpacing.Sp4))
            Text(
                text = "Easy Storage Cloud turns your phone into a secure personal cloud server. Your files stay on your phone — not in a corporate data center. You can access them from any laptop browser or friend's phone securely.",
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary,
                lineHeight = 20.sp
            )
        }

        Spacer(modifier = Modifier.height(ESCSpacing.Sp32))
    }
}
