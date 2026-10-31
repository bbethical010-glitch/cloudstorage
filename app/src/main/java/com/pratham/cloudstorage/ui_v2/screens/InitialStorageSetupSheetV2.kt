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
                .background(Color(0x991A1A1A))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            val scrollState = rememberScrollState()

            BrutalistCard(
                backgroundColor = CanvasV2,
                shadowColor = CharcoalV2,
                shadowOffset = 6.dp,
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
                            backgroundColor = EnablitYellowV2,
                            textColor = CharcoalV2
                        )
                        Text(
                            text = "REQUIRED TO START",
                            style = EnablitTypographyV2.labelSmall,
                            color = CharcoalMutedV2,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "SET UP YOUR CLOUD",
                            style = EnablitTypographyV2.headlineMedium,
                            color = CharcoalV2,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Authorize a folder to store files and create an 8-character password to protect your cloud.",
                            style = EnablitTypographyV2.bodySmall,
                            color = CharcoalMutedV2
                        )
                    }

                    // ── Step 1: Storage Folder Selection ──────────────────────────
                    BrutalistCard(
                        backgroundColor = if (folderUri != null) SurfaceContainerLowestV2 else SurfaceContainerLowV2,
                        shadowOffset = 3.dp,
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
                                    .background(if (folderUri != null) FreshMintV2 else EnablitYellowV2)
                                    .border(2.dp, CharcoalV2),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (folderUri != null) Icons.Filled.Check else Icons.Filled.FolderOpen,
                                    contentDescription = null,
                                    tint = CharcoalV2,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (folderUri != null) "1. STORAGE FOLDER READY" else "1. SELECT STORAGE FOLDER",
                                    style = EnablitTypographyV2.labelMedium,
                                    color = CharcoalV2,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (folderUri != null) "Folder authorized and ready for file sharing." else "Tap to choose a folder on your phone or USB drive.",
                                    style = EnablitTypographyV2.bodySmall.copy(fontSize = 11.sp),
                                    color = CharcoalMutedV2
                                )
                            }

                            Icon(
                                imageVector = if (folderUri != null) Icons.Filled.CheckCircle else Icons.Filled.ArrowForward,
                                contentDescription = null,
                                tint = if (folderUri != null) FreshMintV2 else CharcoalV2
                            )
                        }
                    }

                    // ── Step 2: Owner Username and Password Setup ───────────────────
                    BrutalistCard(
                        backgroundColor = if (hasPasswordSet) SurfaceContainerLowestV2 else SurfaceContainerLowV2,
                        shadowOffset = 3.dp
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
                                            .background(if (hasPasswordSet) FreshMintV2 else CharcoalV2),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (hasPasswordSet) Icons.Filled.Check else Icons.Filled.Lock,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Text(
                                         text = if (hasPasswordSet) "2. OWNER ACCOUNT ESTABLISHED" else "2. SET OWNER ACCOUNT",
                                        style = EnablitTypographyV2.labelMedium,
                                        color = CharcoalV2,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                BrutalistBadge(
                                     text = "USERNAME + PASSWORD",
                                    backgroundColor = SurfaceContainerHighestV2,
                                    textColor = CharcoalV2
                                )
                            }

                            if (!hasPasswordSet) {
                                Text(
                                     text = "Use this username and password to log in from your computer browser and manage files.",
                                    style = EnablitTypographyV2.bodySmall.copy(fontSize = 11.sp),
                                    color = CharcoalMutedV2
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
                                        focusedBorderColor = CharcoalV2,
                                        unfocusedBorderColor = OutlineVariantV2,
                                        focusedContainerColor = SurfaceContainerLowestV2,
                                        unfocusedContainerColor = SurfaceContainerLowestV2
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
                                        focusedBorderColor = CharcoalV2,
                                        unfocusedBorderColor = OutlineVariantV2,
                                        focusedContainerColor = SurfaceContainerLowestV2,
                                        unfocusedContainerColor = SurfaceContainerLowestV2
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
                                        focusedBorderColor = CharcoalV2,
                                        unfocusedBorderColor = OutlineVariantV2,
                                        focusedContainerColor = SurfaceContainerLowestV2,
                                        unfocusedContainerColor = SurfaceContainerLowestV2
                                    )
                                )

                                if (validationError != null) {
                                    Text(
                                        text = validationError!!,
                                        color = AlertRedV2,
                                        style = EnablitTypographyV2.bodySmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else {
                                Text(
                                    text = "Your password is set and ready.",
                                    style = EnablitTypographyV2.bodySmall,
                                    color = FreshMintV2,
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
                        backgroundColor = CharcoalV2,
                        textColor = Color.White,
                        shadowColor = EnablitYellowV2,
                        icon = Icons.Filled.ArrowForward
                    )
                }
            }
        }
    }
}
