package com.pratham.cloudstorage.ui.onboarding

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat.checkSelfPermission

/**
 * Screen for requesting necessary permissions
 */
@Composable
fun PermissionScreen(
    onPermissionsGranted: () -> Unit,
    onSkip: () -> Unit = {}
) {
    val context = LocalContext.current as ComponentActivity
    var isRequesting by remember { mutableStateOf(false) }
    var permissionsGranted by rememberSaveable { mutableStateOf(false) }

    // Define required permissions
    val basePermissions = arrayOf(
        Manifest.permission.READ_EXTERNAL_STORAGE,
        Manifest.permission.WRITE_EXTERNAL_STORAGE
    )

    // For Android 13+, also need POST_NOTIFICATIONS
    val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        basePermissions + Manifest.permission.POST_NOTIFICATIONS
    } else {
        basePermissions
    }

    // Check if all permissions are granted
    val allPermissionsGranted = requiredPermissions.all { permission ->
        checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    // Request permissions launcher
    val requestPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { map ->
        val allGranted = map.all { it.value }
        permissionsGranted = allGranted
        isRequesting = false
        if (allGranted) {
            onPermissionsGranted()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VaultdropColors.CreamPaper) // cream-paper
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp)
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(32.dp)
        ) {
            // Heading
            Text(
                text = if (allPermissionsGranted || permissionsGranted) "Permissions Granted" else "Permissions Required",
                fontSize = 32.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = VaultdropColors.CharcoalInk,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )

            // Subtitle
            Text(
                text = if (allPermissionsGranted || permissionsGranted) 
                    "All necessary permissions have been granted. You can now use the app." 
                else 
                    "To access your files and provide the best experience, we need the following permissions:",
                fontSize = 16.sp,
                color = Color(0xFF818181),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                lineHeight = 26.sp
            )

            if (!allPermissionsGranted && !permissionsGranted) {
                // Permission cards — INSIDE this column
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PermissionCard(
                        icon = androidx.compose.material.icons.Icons.Rounded.Folder,
                        title = "Storage Access",
                        description = "Read and write files to your selected storage location"
                    )
                    PermissionCard(
                        icon = androidx.compose.material.icons.Icons.Rounded.Notifications,
                        title = "Notifications",
                        description = "Receive alerts about file transfers and app updates"
                    )
                }
            }

            // Request button
            Button(
                onClick = {
                    if (allPermissionsGranted || permissionsGranted) {
                        onPermissionsGranted()
                    } else {
                        isRequesting = true
                        requestPermissionLauncher.launch(requiredPermissions)
                    }
                },
                enabled = !isRequesting,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .offset(x = (-3).dp, y = 3.dp), // hard shadow offset
                shape = androidx.compose.foundation.shape.RoundedCornerShape(2.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF6FC2FF)
                ),
                border = androidx.compose.foundation.BorderStroke(1.dp, VaultdropColors.CharcoalInk)
            ) {
                if (isRequesting) {
                    CircularProgressIndicator(
                        color = VaultdropColors.CharcoalInk,
                        modifier = Modifier.size(24.dp)
                    )
                } else {
                    Text(
                        text = if (allPermissionsGranted || permissionsGranted) "Continue" else "Request Permissions",
                        fontSize = 16.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        color = VaultdropColors.CharcoalInk
                    )
                }
            }
        }

        if (!allPermissionsGranted && !permissionsGranted) {
            // Skip — bottom center, not bottom-right
            TextButton(
                onClick = onSkip,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 32.dp)
            ) {
                Text(
                    text = "Skip for now",
                    fontSize = 14.sp,
                    color = Color(0xFF6FC2FF),
                    textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                )
            }
        }
    }
}

@Composable
fun PermissionCard(
    icon: ImageVector,
    title: String,
    description: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(VaultdropColors.FrostWhite, RoundedCornerShape(2.dp))
            .border(1.dp, VaultdropColors.CharcoalInk, RoundedCornerShape(2.dp))
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color(0xFF6FC2FF),
            modifier = Modifier.size(24.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = VaultdropColors.CharcoalInk
            )
            Text(
                text = description,
                fontSize = 13.sp,
                color = Color(0xFF818181),
                lineHeight = 20.sp
            )
        }
    }
}