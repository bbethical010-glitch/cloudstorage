package com.pratham.cloudstorage.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui.components.*
import com.pratham.cloudstorage.ui.theme.*

@Composable
fun OnboardingScreen(
    folderUri: Uri?,
    hasPasswordSet: Boolean,
    onSelectFolder: () -> Unit,
    onSetPassword: (username: String, pass: String) -> Unit,
    onComplete: () -> Unit
) {
    var step by remember { mutableIntStateOf(if (folderUri == null) 1 else if (!hasPasswordSet) 2 else 3) }
    var username by remember { mutableStateOf("owner") }
    var password by remember { mutableStateOf("") }
    var passwordError by remember { mutableStateOf<String?>(null) }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas)
            .verticalScroll(scrollState)
            .padding(horizontal = ESCSpacing.Sp24, vertical = ESCSpacing.Sp32),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Bauhaus circular hero mark
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .background(Midnight),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudQueue,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(48.dp)
                )
            }

            Spacer(modifier = Modifier.height(ESCSpacing.Sp24))

            Text(
                text = "Easy Storage Cloud",
                style = MaterialTheme.typography.displayLarge,
                color = Ink,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(ESCSpacing.Sp8))

            Text(
                text = "Turn your phone into your personal cloud. Reach your files from your laptop or share with friends.",
                style = MaterialTheme.typography.bodyLarge,
                color = InkSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(0.9f)
            )

            Spacer(modifier = Modifier.height(ESCSpacing.Sp32))

            // Step Indicator
            Row(
                horizontalArrangement = Arrangement.spacedBy(ESCSpacing.Sp8),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(1, 2, 3).forEach { index ->
                    Box(
                        modifier = Modifier
                            .size(if (step == index) 28.dp else 12.dp)
                            .clip(CircleShape)
                            .background(if (step >= index) Midnight else BorderLight),
                        contentAlignment = Alignment.Center
                    ) {
                        if (step == index) {
                            Text(
                                text = "$index",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(ESCSpacing.Sp32))

            // Step Contents
            when (step) {
                1 -> {
                    ESCCard(
                        backgroundColor = Surface,
                        radius = ESCRadius.Large
                    ) {
                        Text(
                            text = "Step 1: Choose Your Folder",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Ink
                        )
                        Spacer(modifier = Modifier.height(ESCSpacing.Sp8))
                        Text(
                            text = "Select a folder on your phone to store all files you want to access from your laptop or share with friends.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary
                        )
                        Spacer(modifier = Modifier.height(ESCSpacing.Sp24))

                        if (folderUri != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = FreshMint)
                                Spacer(modifier = Modifier.width(ESCSpacing.Sp8))
                                Text("Folder selected", fontWeight = FontWeight.SemiBold, color = Ink)
                            }
                            Spacer(modifier = Modifier.height(ESCSpacing.Sp16))
                        }

                        ESCButton(
                            text = if (folderUri == null) "Select Folder" else "Change Folder",
                            onClick = onSelectFolder,
                            variant = ESCButtonVariant.Secondary,
                            icon = Icons.Filled.FolderOpen,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                2 -> {
                    ESCCard(
                        backgroundColor = Surface,
                        radius = ESCRadius.Large
                    ) {
                        Text(
                            text = "Step 2: Create a Password",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Ink
                        )
                        Spacer(modifier = Modifier.height(ESCSpacing.Sp8))
                        Text(
                            text = "Set a secure password so only you can access your files when signing in from a browser.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary
                        )
                        Spacer(modifier = Modifier.height(ESCSpacing.Sp16))

                        ESCTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = "Username"
                        )

                        Spacer(modifier = Modifier.height(ESCSpacing.Sp12))

                        ESCPasswordField(
                            value = password,
                            onValueChange = {
                                password = it
                                passwordError = null
                            },
                            label = "Password (12+ characters)",
                            isError = passwordError != null,
                            errorMessage = passwordError
                        )
                    }
                }
                3 -> {
                    ESCCard(
                        backgroundColor = Surface,
                        radius = ESCRadius.Large
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(FreshMint.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = FreshMint, modifier = Modifier.size(36.dp))
                        }
                        Spacer(modifier = Modifier.height(ESCSpacing.Sp16))
                        Text(
                            text = "You're all set!",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Ink
                        )
                        Spacer(modifier = Modifier.height(ESCSpacing.Sp8))
                        Text(
                            text = "Your phone is ready to run your personal cloud. Tap below to launch your dashboard.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary
                        )
                    }
                }
            }
        }

        // Navigation Action Button
        Column(modifier = Modifier.fillMaxWidth()) {
            Spacer(modifier = Modifier.height(ESCSpacing.Sp24))
            ESCButton(
                text = when (step) {
                    1 -> if (folderUri != null) "Continue" else "Pick Folder to Continue"
                    2 -> "Save Password & Continue"
                    else -> "Start Your Cloud"
                },
                onClick = {
                    when (step) {
                        1 -> {
                            if (folderUri != null) step = 2
                            else onSelectFolder()
                        }
                        2 -> {
                            if (password.length < 12) {
                                passwordError = "Password must be at least 12 characters long"
                            } else {
                                onSetPassword(username, password)
                                step = 3
                            }
                        }
                        3 -> onComplete()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                variant = ESCButtonVariant.Primary
            )
        }
    }
}
