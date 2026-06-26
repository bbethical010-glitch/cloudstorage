package com.pratham.cloudstorage.ui.onboarding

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

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        if (allPermissionsGranted || permissionsGranted) {
            // Permissions already granted
            Text(
                text = "Permissions Granted",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "All necessary permissions have been granted. You can now use the app.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = { onPermissionsGranted() },
                modifier = Modifier
                    .width(200.dp)
                    .height(48.dp)
            ) {
                Text(text = "Continue")
            }
        } else {
            // Show permission request UI
            Text(
                text = "Permissions Required",
                style = MaterialTheme.typography.headlineMedium
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "To access your files and provide the best experience, we need the following permissions:",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Permission explanations
            Column(
                modifier = Modifier
                    .width(280.dp)
                    .align(Alignment.Start)
            ) {
                Text(
                    text = "• Storage Access: Read and write files to your selected storage location",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = "• Notifications: Receive alerts about file transfers and app updates",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    isRequesting = true
                    requestPermissionLauncher.launch(requiredPermissions)
                },
                enabled = !isRequesting,
                modifier = Modifier
                    .width(200.dp)
                    .height(48.dp)
            ) {
                if (isRequesting) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                } else {
                    Text(
                        text = "Request Permissions",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            TextButton(
                onClick = onSkip,
                modifier = Modifier.align(Alignment.End)
            ) {
                Text(text = "Skip for now")
            }
        }
    }
}