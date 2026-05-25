package com.pratham.cloudstorage

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui.theme.*

@Composable
fun SettingsScreen(viewModel: RemoteVaultViewModel) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 24.dp)
    ) {
        Text(
            text = "Settings",
            color = TextTitle,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 24.dp)
        )

        // Cloud Access
        SectionHeader("CLOUD ACCESS")
        SettingsCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBox(icon = Icons.Rounded.Wifi, color = HighlightPurple)
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Connection Endpoint", color = TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text("Secure gateway for global file access", color = TextSecondary, fontSize = 12.sp)
                }
                TextButton(onClick = { /* TODO */ }) {
                    Text("Change", color = PrimaryBlue)
                }
            }
            Divider(color = DarkDivider)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .background(DarkBackground, RoundedCornerShape(8.dp))
                    .padding(12.dp)
            ) {
                val context = androidx.compose.ui.platform.LocalContext.current
                val prefs = remember { context.getSharedPreferences("cloud_storage_app", android.content.Context.MODE_PRIVATE) }
                val relayBaseUrl = remember { prefs.getString("relay_base_url", BuildConfig.RELAY_BASE_URL) ?: BuildConfig.RELAY_BASE_URL }
                Text(
                    text = relayBaseUrl,
                    color = PrimaryBlue,
                    fontSize = 12.sp,
                    fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Node Health
        SectionHeader("NODE HEALTH")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HealthCard(title = "CPU Usage", value = "12%", icon = Icons.Rounded.Speed, color = PrimaryBlue, modifier = Modifier.weight(1f))
            HealthCard(title = "Memory", value = "256 MB", icon = Icons.Rounded.Memory, color = SuccessGreen, modifier = Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HealthCard(title = "Network", value = "42 ms", icon = Icons.Rounded.Wifi, color = HighlightPurple, modifier = Modifier.weight(1f))
            HealthCard(title = "Storage IO", value = "Idle", icon = Icons.Rounded.Storage, color = Color(0xFFF59E0B), modifier = Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Guest Access
        SectionHeader("GUEST ACCESS")
        SettingsCard {
            var guestAccess by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBox(
                    icon = if (guestAccess) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                    color = if (guestAccess) SuccessGreen else TextSecondary
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Public Folder Access", color = TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text("Allow unauthenticated read-only access", color = TextSecondary, fontSize = 12.sp)
                }
                Switch(
                    checked = guestAccess,
                    onCheckedChange = { guestAccess = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = SuccessGreen,
                        checkedTrackColor = SuccessGreen.copy(alpha = 0.5f)
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // General
        SectionHeader("GENERAL")
        SettingsCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { com.pratham.cloudstorage.VaultTheme.isDarkTheme = !com.pratham.cloudstorage.VaultTheme.isDarkTheme }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBox(icon = Icons.Rounded.Palette, color = PrimaryBlue)
                Spacer(modifier = Modifier.width(16.dp))
                Text("App Theme", color = TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(if (com.pratham.cloudstorage.VaultTheme.isDarkTheme) "Dark" else "Light", color = TextSecondary, fontSize = 12.sp)
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = com.pratham.cloudstorage.VaultTheme.isDarkTheme,
                    onCheckedChange = { com.pratham.cloudstorage.VaultTheme.isDarkTheme = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = PrimaryBlue,
                        checkedTrackColor = PrimaryBlue.copy(alpha = 0.5f)
                    )
                )
            }
            Divider(color = DarkDivider)
            SettingsListItem(icon = Icons.Rounded.Build, label = "Background Service", value = "Optimized")
            Divider(color = DarkDivider)
            SettingsListItem(icon = Icons.Rounded.Notifications, label = "Notifications", value = "All Alerts")
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Storage & Network
        SectionHeader("STORAGE & NETWORK")
        SettingsCard {
            SettingsListItem(icon = Icons.Rounded.Folder, label = "Storage Location", value = "/Documents")
            Divider(color = DarkDivider)
            SettingsListItem(icon = Icons.Rounded.Security, label = "Storage Permissions", value = "Granted")
            Divider(color = DarkDivider)
            SettingsListItem(icon = Icons.Rounded.Sync, label = "Sync Logs", value = "Up to date")
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Security
        SectionHeader("SECURITY")
        SettingsCard {
            SettingsListItem(icon = Icons.Rounded.Lock, label = "Reset Node Password")
        }
        
        Spacer(modifier = Modifier.height(32.dp))

        // Sign Out Button
        Button(
            onClick = { viewModel.disconnect() },
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444).copy(alpha = 0.1f)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Rounded.Logout, contentDescription = null, tint = Color(0xFFEF4444))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Sign Out Node", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
        }
        
        Spacer(modifier = Modifier.height(32.dp))
        
        Text(
            text = "EASY STORAGE CLOUD V1.0.0",
            color = TextSecondary.copy(alpha = 0.5f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        
        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
fun SectionHeader(title: String) {
    Text(
        text = title,
        color = TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 8.dp, start = 4.dp)
    )
}

@Composable
fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkDivider)
    ) {
        Column(content = content)
    }
}

@Composable
fun IconBox(icon: ImageVector, color: Color) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(DarkBackground, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun HealthCard(title: String, value: String, icon: ImageVector, color: Color, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkDivider),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(title, color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(value, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun SettingsListItem(icon: ImageVector, label: String, value: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBox(icon = icon, color = PrimaryBlue)
        Spacer(modifier = Modifier.width(16.dp))
        Text(label, color = TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp, modifier = Modifier.weight(1f))
        if (value != null) {
            Text(value, color = TextSecondary, fontSize = 12.sp)
            Spacer(modifier = Modifier.width(8.dp))
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = DarkDivider, modifier = Modifier.size(20.dp))
    }
}
