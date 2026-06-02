package com.pratham.cloudstorage

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui.theme.InterFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: RemoteVaultViewModel) {
    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("cloud_storage_app", android.content.Context.MODE_PRIVATE) }
    
    // Active Invitations State
    var activeInvites by remember { mutableStateOf(ServerService.listActiveInvites()) }
    
    // Live metrics from UploadNotificationManager
    val cpuUsage by UploadNotificationManager.cpuUsage.collectAsState()
    val memUsage by UploadNotificationManager.memUsage.collectAsState()
    val netLatency by UploadNotificationManager.netLatency.collectAsState()
    val storageIo by UploadNotificationManager.storageIo.collectAsState()

    // Dialog state variables
    var showResetConfirm by remember { mutableStateOf(false) }
    var showEndpointEdit by remember { mutableStateOf(false) }
    var endpointInput by remember { mutableStateOf("") }
    
    var relayBaseUrl by remember { 
        mutableStateOf(prefs.getString("relay_base_url", BuildConfig.RELAY_BASE_URL) ?: BuildConfig.RELAY_BASE_URL) 
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VaultTheme.BgDeep)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 24.dp)
    ) {
        Text(
            text = "Settings",
            color = VaultTheme.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = InterFontFamily,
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
                IconBox(icon = Icons.Rounded.Wifi, color = VaultTheme.AccentBlue)
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Connection Endpoint", color = VaultTheme.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp, fontFamily = InterFontFamily)
                    Text("Secure gateway for global file access", color = VaultTheme.TextMuted, fontSize = 12.sp, fontFamily = InterFontFamily)
                }
                TextButton(onClick = { 
                    endpointInput = relayBaseUrl
                    showEndpointEdit = true 
                }) {
                    Text("Change", color = VaultTheme.AccentBlue, fontWeight = FontWeight.SemiBold, fontFamily = InterFontFamily)
                }
            }
            Divider(color = VaultTheme.BorderDefault)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .background(VaultTheme.BgDeep, RoundedCornerShape(8.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = relayBaseUrl,
                    color = VaultTheme.AccentBlue,
                    fontSize = 12.sp,
                    fontFamily = InterFontFamily
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Node Health
        SectionHeader("NODE HEALTH")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HealthCard(title = "CPU Usage", value = cpuUsage, icon = Icons.Rounded.Speed, color = VaultTheme.AccentBlue, modifier = Modifier.weight(1f))
            HealthCard(title = "Memory", value = memUsage, icon = Icons.Rounded.Memory, color = VaultTheme.AccentGreen, modifier = Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HealthCard(title = "Network Ping", value = netLatency, icon = Icons.Rounded.Wifi, color = VaultTheme.AccentBlue, modifier = Modifier.weight(1f))
            HealthCard(title = "Storage IO", value = storageIo, icon = Icons.Rounded.Storage, color = Color(0xFFF59E0B), modifier = Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Guest Access
        SectionHeader("GUEST ACCESS")
        SettingsCard {
            val authPrefs = remember { context.getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE) }
            var guestAccess by remember { 
                mutableStateOf(authPrefs.getBoolean("guest_access_enabled", false)) 
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBox(
                    icon = if (guestAccess) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                    color = if (guestAccess) VaultTheme.AccentGreen else VaultTheme.TextMuted
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Public Folder Access", color = VaultTheme.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp, fontFamily = InterFontFamily)
                    Text("Allow unauthenticated read-only access", color = VaultTheme.TextMuted, fontSize = 12.sp, fontFamily = InterFontFamily)
                }
                Switch(
                    checked = guestAccess,
                    onCheckedChange = { checked -> 
                        guestAccess = checked
                        authPrefs.edit().putBoolean("guest_access_enabled", checked).apply()
                        android.widget.Toast.makeText(
                            context,
                            if (checked) "Public Guest Access Enabled" else "Public Guest Access Disabled",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VaultTheme.AccentGreen,
                        checkedTrackColor = VaultTheme.AccentGreen.copy(alpha = 0.5f)
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Active Invitations
        SectionHeader("ACTIVE INVITATIONS")
        if (activeInvites.isEmpty()) {
            SettingsCard {
                Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    Text("No active invitations", color = VaultTheme.TextMuted, fontSize = 14.sp, fontFamily = InterFontFamily)
                }
            }
        } else {
            SettingsCard {
                activeInvites.forEachIndexed { index, invite ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(VaultTheme.BgDeep, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(invite.role.take(1), color = VaultTheme.TextPrimary, fontWeight = FontWeight.Bold, fontFamily = InterFontFamily)
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(invite.role, color = VaultTheme.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp, fontFamily = InterFontFamily)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(invite.code, color = VaultTheme.AccentBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = InterFontFamily)
                            }
                            Text("Redeemed: ${invite.redemptionCount}/${invite.redemptionLimit}", color = VaultTheme.TextMuted, fontSize = 12.sp, fontFamily = InterFontFamily)
                        }
                        TextButton(
                            onClick = {
                                ServerService.revokeInvite(invite.code)
                                activeInvites = ServerService.listActiveInvites()
                                android.widget.Toast.makeText(context, "Invite revoked", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Text("Revoke", color = VaultTheme.AccentRed, fontWeight = FontWeight.SemiBold, fontFamily = InterFontFamily)
                        }
                    }
                    if (index < activeInvites.size - 1) {
                        Divider(color = VaultTheme.BorderDefault)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // General
        SectionHeader("GENERAL")
        SettingsCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { VaultTheme.isDarkTheme = !VaultTheme.isDarkTheme }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBox(icon = Icons.Rounded.Palette, color = VaultTheme.AccentBlue)
                Spacer(modifier = Modifier.width(16.dp))
                Text("App Theme", color = VaultTheme.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp, fontFamily = InterFontFamily, modifier = Modifier.weight(1f))
                Text(if (VaultTheme.isDarkTheme) "Dark" else "Light", color = VaultTheme.TextMuted, fontSize = 12.sp, fontFamily = InterFontFamily)
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = VaultTheme.isDarkTheme,
                    onCheckedChange = { VaultTheme.isDarkTheme = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VaultTheme.AccentBlue,
                        checkedTrackColor = VaultTheme.AccentBlue.copy(alpha = 0.5f)
                    )
                )
            }
            Divider(color = VaultTheme.BorderDefault)
            SettingsListItem(icon = Icons.Rounded.Build, label = "Background Service", value = "Optimized")
            Divider(color = VaultTheme.BorderDefault)
            SettingsListItem(icon = Icons.Rounded.Notifications, label = "Notifications", value = "All Alerts")
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Storage & Network
        SectionHeader("STORAGE & NETWORK")
        SettingsCard {
            SettingsListItem(icon = Icons.Rounded.Folder, label = "Storage Location", value = "/Documents")
            Divider(color = VaultTheme.BorderDefault)
            SettingsListItem(icon = Icons.Rounded.Security, label = "Storage Permissions", value = "Granted")
            Divider(color = VaultTheme.BorderDefault)
            SettingsListItem(icon = Icons.Rounded.Sync, label = "Sync Logs", value = "Up to date")
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Security
        SectionHeader("SECURITY")
        SettingsCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showResetConfirm = true }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBox(icon = Icons.Rounded.Lock, color = VaultTheme.AccentRed)
                Spacer(modifier = Modifier.width(16.dp))
                Text("Reset Password", color = VaultTheme.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp, fontFamily = InterFontFamily, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = VaultTheme.TextMuted, modifier = Modifier.size(20.dp))
            }
        }
        
        Spacer(modifier = Modifier.height(32.dp))

        // Sign Out Button
        Button(
            onClick = { viewModel.disconnect() },
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = VaultTheme.AccentRed.copy(alpha = 0.12f)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Rounded.Logout, contentDescription = null, tint = VaultTheme.AccentRed)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Sign Out Node", color = VaultTheme.AccentRed, fontWeight = FontWeight.Bold, fontFamily = InterFontFamily)
        }
        
        Spacer(modifier = Modifier.height(32.dp))
        
        Text(
            text = "EASY STORAGE CLOUD V1.0.0",
            color = VaultTheme.TextMuted.copy(alpha = 0.5f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = InterFontFamily,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        
        Spacer(modifier = Modifier.height(32.dp))
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Dialog 1: Connection Endpoint Editor
    // ──────────────────────────────────────────────────────────────────────────
    if (showEndpointEdit) {
        AlertDialog(
            onDismissRequest = { showEndpointEdit = false },
            containerColor = VaultTheme.BgSurface,
            title = {
                Text(
                    text = "Edit Connection Endpoint",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = VaultTheme.TextPrimary,
                    fontFamily = InterFontFamily
                )
            },
            text = {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        text = "Enter a secure gateway URL for global file access.",
                        fontSize = 12.sp,
                        color = VaultTheme.TextMuted,
                        fontFamily = InterFontFamily,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                    OutlinedTextField(
                        value = endpointInput,
                        onValueChange = { endpointInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = TextStyle(fontFamily = InterFontFamily, color = VaultTheme.TextPrimary, fontSize = 14.sp),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = VaultTheme.BgCard,
                            unfocusedContainerColor = VaultTheme.BgCard,
                            focusedBorderColor = VaultTheme.AccentBlue,
                            unfocusedBorderColor = VaultTheme.BorderDefault,
                            focusedTextColor = VaultTheme.TextPrimary,
                            unfocusedTextColor = VaultTheme.TextPrimary
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = endpointInput.trim()
                        if (!cleaned.startsWith("http://") && !cleaned.startsWith("https://")) {
                            android.widget.Toast.makeText(context, "URL must start with http:// or https://", android.widget.Toast.LENGTH_LONG).show()
                        } else {
                            relayBaseUrl = cleaned
                            prefs.edit().putString("relay_base_url", cleaned).apply()
                            android.widget.Toast.makeText(context, "Relay Endpoint saved. Restart node to apply.", android.widget.Toast.LENGTH_SHORT).show()
                            showEndpointEdit = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VaultTheme.AccentBlue)
                ) {
                    Text("Save", color = Color.White, fontWeight = FontWeight.Bold, fontFamily = InterFontFamily)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEndpointEdit = false }) {
                    Text("Cancel", color = VaultTheme.TextMuted, fontFamily = InterFontFamily)
                }
            }
        )
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Dialog 2: Reset Password Confirmation
    // ──────────────────────────────────────────────────────────────────────────
    if (showResetConfirm) {
        var newUsername by remember { mutableStateOf("") }
        var newPassword by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = VaultTheme.BgSurface,
            title = {
                Text(
                    text = "Set New Node Credentials",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = VaultTheme.AccentBlue,
                    fontFamily = InterFontFamily
                )
            },
            text = {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        text = "This will overwrite your existing node credentials. Active sessions will be invalidated.",
                        fontSize = 12.sp,
                        color = VaultTheme.TextMuted,
                        lineHeight = 16.sp,
                        fontFamily = InterFontFamily,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                    OutlinedTextField(
                        value = newUsername,
                        onValueChange = { newUsername = it },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        label = { Text("New Username", color = VaultTheme.TextMuted) },
                        textStyle = TextStyle(fontFamily = InterFontFamily, color = VaultTheme.TextPrimary, fontSize = 14.sp),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = VaultTheme.BgCard,
                            unfocusedContainerColor = VaultTheme.BgCard,
                            focusedBorderColor = VaultTheme.AccentBlue,
                            unfocusedBorderColor = VaultTheme.BorderDefault,
                            focusedTextColor = VaultTheme.TextPrimary,
                            unfocusedTextColor = VaultTheme.TextPrimary
                        )
                    )
                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("New Password", color = VaultTheme.TextMuted) },
                        textStyle = TextStyle(fontFamily = InterFontFamily, color = VaultTheme.TextPrimary, fontSize = 14.sp),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = VaultTheme.BgCard,
                            unfocusedContainerColor = VaultTheme.BgCard,
                            focusedBorderColor = VaultTheme.AccentBlue,
                            unfocusedBorderColor = VaultTheme.BorderDefault,
                            focusedTextColor = VaultTheme.TextPrimary,
                            unfocusedTextColor = VaultTheme.TextPrimary
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmedUser = newUsername.trim()
                        val trimmedPass = newPassword.trim()
                        if (trimmedUser.isBlank() || trimmedPass.isBlank()) {
                            android.widget.Toast.makeText(context, "Username and Password cannot be empty", android.widget.Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val authPrefs = context.getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE)
                        authPrefs.edit().clear().apply()
                        NodeSecurity.storePassword(authPrefs, trimmedUser, trimmedPass)
                        
                        android.widget.Toast.makeText(
                            context, 
                            "Credentials updated successfully. Please sign in again.", 
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                        showResetConfirm = false
                        viewModel.disconnect() // Force sign out so they use the new credentials
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VaultTheme.AccentBlue)
                ) {
                    Text("Save Credentials", color = Color.White, fontWeight = FontWeight.Bold, fontFamily = InterFontFamily)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel", color = VaultTheme.TextMuted, fontFamily = InterFontFamily)
                }
            }
        )
    }
}

@Composable
fun SectionHeader(title: String) {
    Text(
        text = title,
        color = VaultTheme.TextMuted,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = InterFontFamily,
        modifier = Modifier.padding(bottom = 8.dp, start = 4.dp)
    )
}

@Composable
fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = VaultTheme.BgSurface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, VaultTheme.BorderDefault)
    ) {
        Column(content = content)
    }
}

@Composable
fun IconBox(icon: ImageVector, color: Color) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(VaultTheme.BgDeep, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun HealthCard(title: String, value: String, icon: ImageVector, color: Color, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = VaultTheme.BgSurface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, VaultTheme.BorderDefault),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(title, color = VaultTheme.TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = InterFontFamily)
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(value, color = VaultTheme.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = InterFontFamily)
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
        IconBox(icon = icon, color = VaultTheme.AccentBlue)
        Spacer(modifier = Modifier.width(16.dp))
        Text(label, color = VaultTheme.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp, fontFamily = InterFontFamily, modifier = Modifier.weight(1f))
        if (value != null) {
            Text(value, color = VaultTheme.TextMuted, fontSize = 12.sp, fontFamily = InterFontFamily)
            Spacer(modifier = Modifier.width(8.dp))
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = VaultTheme.BorderDefault, modifier = Modifier.size(20.dp))
    }
}
