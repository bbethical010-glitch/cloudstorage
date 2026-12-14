package com.pratham.cloudstorage.ui_v2.screens

import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pratham.cloudstorage.ui_v2.components.BrutalistBadge
import com.pratham.cloudstorage.ui_v2.components.BrutalistButton
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard
import com.pratham.cloudstorage.ui_v2.theme.*

/**
 * Clean post-tutorial setup modal:
 * Prompts user for storage folder authorization and owner username/password setup.
 * strictly AFTER the tutorial has been finished or skipped.
 */
@Composable
fun InitialStorageSetupSheetV2(
    folderUri: Uri?,
    hasPasswordSet: Boolean,
    onSelectFolder: () -> Unit,
    onSetPassword: (username: String, pass: String) -> Unit,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(GraphiteTheme.colors.overlay)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            val scrollState = rememberScrollState()

            BrutalistCard(
                backgroundColor = GraphiteTheme.colors.bg,
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BrutalistBadge(
                            text = "INITIAL SETUP",
)
                        Text(
                            text = "REQUIRED TO START",
                            style = EnablitTypographyV2.labelSmall,
                            color = GraphiteTheme.colors.text2,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "SET UP YOUR CLOUD",
                            style = EnablitTypographyV2.headlineMedium,
                            color = GraphiteTheme.colors.text,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Authorize a folder to store files and create an 8-character password to protect your cloud.",
                            style = EnablitTypographyV2.bodySmall,
                            color = GraphiteTheme.colors.text2
                        )
                    }

                    // ── Step 1: Storage Folder Selection ──────────────────────────
                    BrutalistCard(
                        backgroundColor = if (folderUri != null) GraphiteTheme.colors.surface else GraphiteTheme.colors.surface2,
                        onClick = onSelectFolder
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(if (folderUri != null) GraphiteTheme.colors.successBg else GraphiteTheme.colors.primarySubtle)
                                    .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (folderUri != null) Icons.Filled.Check else Icons.Filled.FolderOpen,
                                    contentDescription = null,
                                    tint = if (folderUri != null) GraphiteTheme.colors.success else GraphiteTheme.colors.primaryText,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (folderUri != null) "1. STORAGE FOLDER READY" else "1. SELECT STORAGE FOLDER",
                                    style = EnablitTypographyV2.labelMedium,
                                    color = GraphiteTheme.colors.text,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (folderUri != null) "Folder authorized and ready for file sharing." else "Tap to choose a folder on your phone or USB drive.",
                                    style = EnablitTypographyV2.bodySmall,
                                    color = GraphiteTheme.colors.text2
                                )
                            }

                            Icon(
                                imageVector = if (folderUri != null) Icons.Filled.CheckCircle else Icons.Filled.ArrowForward,
                                contentDescription = null,
                                tint = if (folderUri != null) GraphiteTheme.colors.success else GraphiteTheme.colors.text
                            )
                        }
                    }

                    // ── Step 2: Owner Username and Password Setup ───────────────────
                    BrutalistCard(
                        backgroundColor = if (hasPasswordSet) GraphiteTheme.colors.surface else GraphiteTheme.colors.surface2,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .background(if (hasPasswordSet) GraphiteTheme.colors.successBg else GraphiteTheme.colors.surface2),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (hasPasswordSet) Icons.Filled.Check else Icons.Filled.Lock,
                                            contentDescription = null,
                                            tint = if (hasPasswordSet) GraphiteTheme.colors.success else GraphiteTheme.colors.text,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Text(
                                         text = if (hasPasswordSet) "2. OWNER ACCOUNT ESTABLISHED" else "2. SET OWNER ACCOUNT",
                                        style = EnablitTypographyV2.labelMedium,
                                        color = GraphiteTheme.colors.text,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                BrutalistBadge(
                                     text = "USERNAME + PASSWORD",
                                    backgroundColor = GraphiteTheme.colors.surface3,
                                    textColor = GraphiteTheme.colors.text
                                )
                            }

                            if (!hasPasswordSet) {
                                Text(
                                     text = "Use this username and password to log in from your computer browser and manage files.",
                                    style = EnablitTypographyV2.bodySmall,
                                    color = GraphiteTheme.colors.text2
                                )

                                OutlinedTextField(
                                    value = username,
                                    onValueChange = {
                                        username = it
                                        validationError = null
                                    },
                                    label = { Text("Username", style = EnablitTypographyV2.labelSmall) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = GraphiteTheme.colors.primary,
                                        unfocusedBorderColor = GraphiteTheme.colors.controlBorder,
                                        focusedContainerColor = GraphiteTheme.colors.surface,
                                        unfocusedContainerColor = GraphiteTheme.colors.surface
                                    )
                                )

                                OutlinedTextField(
                                    value = password,
                                    onValueChange = {
                                        password = it
                                        validationError = null
                                    },
                                    label = { Text("Password (min 8 characters)", style = EnablitTypographyV2.labelSmall) },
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

                                OutlinedTextField(
                                    value = confirmPassword,
                                    onValueChange = {
                                        confirmPassword = it
                                        validationError = null
                                    },
                                    label = { Text("Confirm Password", style = EnablitTypographyV2.labelSmall) },
                                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = GraphiteTheme.colors.primary,
                                        unfocusedBorderColor = GraphiteTheme.colors.controlBorder,
                                        focusedContainerColor = GraphiteTheme.colors.surface,
                                        unfocusedContainerColor = GraphiteTheme.colors.surface
                                    )
                                )

                                if (validationError != null) {
                                    Text(
                                        text = validationError!!,
                                        color = GraphiteTheme.colors.error,
                                        style = EnablitTypographyV2.bodySmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else {
                                Text(
                                    text = "Your password is set and ready.",
                                    style = EnablitTypographyV2.bodySmall,
                                    color = GraphiteTheme.colors.success,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // ── Completion Button ─────────────────────────────────────────
                    BrutalistButton(
                        text = "COMPLETE SETUP & START",
                        onClick = {
                            if (!hasPasswordSet) {
                                val normalizedUsername = username.trim()
                                if (normalizedUsername.length !in 1..64 || normalizedUsername.any { it.isISOControl() }) {
                                    validationError = "Enter a username between 1 and 64 characters."
                                    return@BrutalistButton
                                }
                                if (password.length < 8) {
                                    validationError = "Password must be at least 8 characters."
                                    return@BrutalistButton
                                }
                                if (password != confirmPassword) {
                                    validationError = "Passwords do not match."
                                    return@BrutalistButton
                                }
                            }
                            if (folderUri == null) {
                                validationError = "Please select a storage folder to continue."
                                onSelectFolder()
                                return@BrutalistButton
                            }
                            if (!hasPasswordSet) {
                                onSetPassword(username.trim(), password)
                            }
                            onComplete()
                        },
                        backgroundColor = GraphiteTheme.colors.surface,
                borderColor = GraphiteTheme.colors.controlBorder,
                        textColor = GraphiteTheme.colors.text,
                        icon = Icons.Filled.ArrowForward
                    )
                }
            }
        }
    }
}
