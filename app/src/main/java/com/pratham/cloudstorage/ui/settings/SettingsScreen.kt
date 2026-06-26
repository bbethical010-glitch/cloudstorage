package com.pratham.cloudstorage.ui.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.R

/**
 * Settings screen for the app
 */
@Composable
fun SettingsScreen(
    onNavigateTo: ((String) -> Unit)? = null
) {
    val context = LocalContext.current as Context
    val prefs: SharedPreferences = context.getSharedPreferences("app_config", Context.MODE_PRIVATE)

    // Settings state
    var notificationsEnabled by rememberSaveable { mutableStateOf(prefs.getBoolean("notifications_enabled", true)) }
    var autoUpdateEnabled by rememberSaveable { mutableStateOf(prefs.getBoolean("auto_update_enabled", true)) }
    var dataSaverEnabled by rememberSaveable { mutableStateOf(prefs.getBoolean("data_saver_enabled", false)) }
    var transferLimit by rememberSaveable { mutableStateOf(prefs.getInt("transfer_limit_mb", 100)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .padding(top = 48.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.displaySmall
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Account section
        Text(
            text = "Account",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.align(Alignment.Start)
        )

        Spacer(modifier = Modifier.height(12.dp))

        SettingsItem(
            icon = Icons.Default.Person,
            label = "Profile",
            onClick = { /* Navigate to profile */ }
        )

        SettingsItem(
            icon = Icons.Default.Security,
            label = "Privacy & Security",
            onClick = { /* Navigate to privacy settings */ }
        )

        Divider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

        // Preferences section
        Text(
            text = "Preferences",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.align(Alignment.Start)
        )

        Spacer(modifier = Modifier.height(12.dp))

        SettingsToggle(
            label = "Notifications",
            value = notificationsEnabled,
            onValueChange = {
                notificationsEnabled = it
                prefs.edit().putBoolean("notifications_enabled", it).apply()
            }
        )

        SettingsToggle(
            label = "Auto-update",
            value = autoUpdateEnabled,
            onValueChange = {
                autoUpdateEnabled = it
                prefs.edit().putBoolean("auto_update_enabled", it).apply()
            }
        )

        SettingsToggle(
            label = "Data Saver",
            value = dataSaverEnabled,
            onValueChange = {
                dataSaverEnabled = it
                prefs.edit().putBoolean("data_saver_enabled", it).apply()
            }
        )

        Divider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

        // Advanced section
        Text(
            text = "Advanced",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.align(Alignment.Start)
        )

        Spacer(modifier = Modifier.height(12.dp))

        SettingsItem(
            icon = Icons.Default.Settings,
            label = "Relay Server",
            onClick = { onNavigateTo?.invoke("relay_setup") }
        )

        SettingsItem(
            icon = Icons.Default.Storage,
            label = "Storage Location",
            onClick = { onNavigateTo?.invoke("storage_selection") }
        )

        SettingsItem(
            icon = Icons.Default.TransferWithinAStation,
            label = "Transfer Settings",
            onClick = { /* Show transfer settings dialog */ }
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Version 1.0.0",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

@Composable
private fun SettingsItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )

        Spacer(modifier = Modifier.width(12.dp))

        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge
        )

        Spacer(modifier = Modifier.weight(1f))

        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = "Next",
            tint = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SettingsToggle(
    label: String,
    value: Boolean,
    onValueChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )

        Switch(
            checked = value,
            onCheckedChange = onValueChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.outlineVariant
            )
        )
    }
}

@Composable
private fun Divider(
    color: Color = MaterialTheme.colorScheme.outline,
    thickness: Dp = 1.dp
) {
    androidx.compose.material3.Divider(
        color = color,
        thickness = thickness
    )
}