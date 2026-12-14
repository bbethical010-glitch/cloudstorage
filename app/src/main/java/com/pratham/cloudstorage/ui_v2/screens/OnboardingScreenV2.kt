package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui_v2.components.*
import com.pratham.cloudstorage.ui_v2.theme.*

/**
 * Screen 01: Enablit Welcome & Tutorial Screen.
 * Multi-step Bauhaus onboarding for storage selection, owner account setup,
 * and zero-setup device pairing introduction.
 */
@Composable
fun OnboardingScreenV2(
    folderUri: Uri?,
    hasPasswordSet: Boolean,
    onSelectFolder: () -> Unit,
    onSetPassword: (username: String, pass: String) -> Unit,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var currentStep by remember {
        mutableIntStateOf(
            if (folderUri == null) 0
            else if (!hasPasswordSet) 1
            else 2
        )
    }

    var ownerUsername by remember { mutableStateOf("") }
    var ownerPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GraphiteTheme.colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // ── Top Progress Bar & Eyebrow ─────────────────────────────────────
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BrutalistBadge(
                    text = "WELCOME TO ENABLIT",
)

                Text(
                    text = "SKIP TUTORIAL",
                    style = EnablitTypographyV2.labelSmall,
                    color = GraphiteTheme.colors.text2,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable(role = Role.Button) {
                            currentStep = 2
                        }
                        .padding(4.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Step Progress Pills (Bauhaus Segmented Meter)
            SegmentedStepMeter(
                stepCount = 3,
                currentStep = currentStep,
                activeColor = GraphiteTheme.colors.text,
                inactiveColor = GraphiteTheme.colors.surface3
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // ── Hero Visual Container: Phone transforming to Cloud Beacon ─────────
        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.surface,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .background(GraphiteTheme.colors.surface),
                contentAlignment = Alignment.Center
            ) {
                // Geometric corner accents
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .align(Alignment.TopStart)
                        .offset(x = 12.dp, y = 12.dp)
                        .background(GraphiteTheme.colors.primary)
                )
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .align(Alignment.TopEnd)
                        .offset(x = (-12).dp, y = 12.dp)
                        .background(GraphiteTheme.colors.info)
                )

                // Phone + Beacon Composition
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // Stylized Phone Frame
                    Box(
                        modifier = Modifier
                            .width(110.dp)
                            .height(140.dp)
                            .background(GraphiteTheme.colors.surface2)
                            .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            // Phone Speaker Notch
                            Box(
                                modifier = Modifier
                                    .width(32.dp)
                                    .height(4.dp)
                                    .background(GraphiteTheme.colors.surface2)
                            )

                            // Beacon Center Icon
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(GraphiteRadius.Card))
                                    .background(GraphiteTheme.colors.primarySubtle),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when (currentStep) {
                                        0 -> Icons.Filled.FolderOpen
                                        1 -> Icons.Filled.LocalFireDepartment
                                        else -> Icons.Filled.VpnKey
                                    },
                                    contentDescription = null,
                                    tint = GraphiteTheme.colors.primaryText,
                                    modifier = Modifier.size(26.dp)
                                )
                            }

                            // Beacon Sparks
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.size(6.dp).background(GraphiteTheme.colors.primary))
                                Box(modifier = Modifier.size(10.dp, 6.dp).background(GraphiteTheme.colors.secondary))
                                Box(modifier = Modifier.size(6.dp).background(GraphiteTheme.colors.info))
                            }

                            // Phone Home Bar
                            Box(
                                modifier = Modifier
                                    .width(40.dp)
                                    .height(4.dp)
                                    .background(GraphiteTheme.colors.surface2)
                            )
                        }
                    }

                    // Bonfire Base Pedestal
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.offset(y = (-4).dp)
                    ) {
                        Box(modifier = Modifier.size(24.dp, 8.dp).background(GraphiteTheme.colors.primary))
                        Box(modifier = Modifier.size(48.dp, 10.dp).background(GraphiteTheme.colors.surface2))
                        Box(modifier = Modifier.size(24.dp, 8.dp).background(GraphiteTheme.colors.secondary))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // ── Dynamic Heading & Step Content ──────────────────────────────────
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "CONCEPT 0${currentStep + 1} // ${when (currentStep) { 0 -> "STORAGE"; 1 -> "SECURITY"; else -> "CONNECT" }}",
                style = EnablitTypographyV2.labelSmall,
                color = GraphiteTheme.colors.text2,
                letterSpacing = 1.sp
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = when (currentStep) {
                    0 -> "YOUR PHONE\nIS YOUR CLOUD."
                    1 -> "SECURE YOUR\nPERSONAL NODE."
                    else -> "ACCESS FILES\nFROM ANYWHERE."
                },
                style = EnablitTypographyV2.displayLarge,
                color = GraphiteTheme.colors.text,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Step Content Box
            when (currentStep) {
                0 -> {
                    BrutalistCard(
                        backgroundColor = GraphiteTheme.colors.surface2,
                        onClick = onSelectFolder
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(GraphiteTheme.colors.surface2),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "1",
                                    color = GraphiteTheme.colors.text,
                                    style = EnablitTypographyV2.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (folderUri != null) "STORAGE SELECTED" else "SELECT STORAGE FOLDER",
                                    style = EnablitTypographyV2.titleMedium,
                                    color = GraphiteTheme.colors.text,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (folderUri != null) "Folder authorized and ready" else "Pick any phone folder or connected USB drive.",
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
                }

                1 -> {
                    BrutalistCard(
                        backgroundColor = GraphiteTheme.colors.surface2,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Text(
                                text = "SET OWNER ACCOUNT",
                                style = EnablitTypographyV2.titleMedium,
                                color = GraphiteTheme.colors.text,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Choose a username and password for full management access.",
                                style = EnablitTypographyV2.bodySmall,
                                color = GraphiteTheme.colors.text2
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            OutlinedTextField(
                                value = ownerUsername,
                                onValueChange = {
                                    ownerUsername = it
                                    errorMessage = null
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

                            Spacer(modifier = Modifier.height(8.dp))

                            OutlinedTextField(
                                value = ownerPassword,
                                onValueChange = {
                                    ownerPassword = it
                                    errorMessage = null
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

                            Spacer(modifier = Modifier.height(8.dp))

                            OutlinedTextField(
                                value = confirmPassword,
                                onValueChange = {
                                    confirmPassword = it
                                    errorMessage = null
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

                            if (errorMessage != null) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = errorMessage!!,
                                    color = GraphiteTheme.colors.error,
                                    style = EnablitTypographyV2.bodySmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                else -> {
                    BrutalistCard(
                        backgroundColor = GraphiteTheme.colors.surface2,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(GraphiteTheme.colors.surface2),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "3",
                                    color = GraphiteTheme.colors.text,
                                    style = EnablitTypographyV2.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "READY TO LAUNCH",
                                    style = EnablitTypographyV2.titleMedium,
                                    color = GraphiteTheme.colors.text,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Connect from any browser using your 6-digit code or QR pairing.",
                                    style = EnablitTypographyV2.bodySmall,
                                    color = GraphiteTheme.colors.text2
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Mini Steps Overview Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("1. STORAGE", "2. BONFIRE", "3. CONNECT").forEachIndexed { idx, label ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(if (idx == currentStep) GraphiteTheme.colors.primarySubtle else GraphiteTheme.colors.surface2)
                            .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                            .selectable(selected = idx == currentStep, role = Role.Tab) { currentStep = idx }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = EnablitTypographyV2.labelSmall,
                            color = if (idx == currentStep) GraphiteTheme.colors.primaryText else GraphiteTheme.colors.text2,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // ── Bottom CTA Actions ──────────────────────────────────────────────
        Column(modifier = Modifier.fillMaxWidth()) {
            BrutalistButton(
                backgroundColor = GraphiteTheme.colors.primary,
                textColor = GraphiteTheme.colors.onPrimary,
                text = when (currentStep) {
                    0 -> if (folderUri != null) "NEXT: SECURITY" else "SELECT FOLDER"
                    1 -> "SAVE & PROCEED"
                    else -> "LAUNCH CLOUD NODE"
                },
                onClick = {
                    when (currentStep) {
                        0 -> {
                            if (folderUri == null) {
                                onSelectFolder()
                            } else {
                                currentStep = 1
                            }
                        }
                        1 -> {
                            if (hasPasswordSet) {
                                currentStep = 2
                            } else if (ownerUsername.trim().length !in 1..64 || ownerUsername.any { it.isISOControl() }) {
                                errorMessage = "Enter a username between 1 and 64 characters."
                            } else if (ownerPassword.length < 8) {
                                errorMessage = "Password must be at least 8 characters."
                            } else if (ownerPassword != confirmPassword) {
                                errorMessage = "Passwords do not match."
                            } else {
                                onSetPassword(ownerUsername.trim(), ownerPassword)
                                currentStep = 2
                            }
                        }
                        else -> {
                            onComplete()
                        }
                    }
                },
                icon = Icons.Filled.ArrowForward
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "ZERO SETUP • PEER-TO-PEER",
                    style = EnablitTypographyV2.labelSmall,
                    color = GraphiteTheme.colors.text2
                )
                Text(
                    text = "STEP ${currentStep + 1} OF 3",
                    style = EnablitTypographyV2.labelSmall,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
