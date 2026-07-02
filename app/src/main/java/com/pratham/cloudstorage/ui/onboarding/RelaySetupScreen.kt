package com.pratham.cloudstorage.ui.onboarding

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type
import com.pratham.cloudstorage.R

/**
 * Screen for configuring relay connection settings
 */
@Composable
fun RelaySetupScreen(
    onSetupComplete: () -> Unit,
    onSkip: () -> Unit = {}
) {
    val context = LocalContext.current as ComponentActivity
    var relayUrl by rememberSaveable { mutableStateOf("") }
    var shareCode by rememberSaveable { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }

    // Load existing values from SharedPreferences
    val prefs: SharedPreferences = context.getSharedPreferences("app_config", Context.MODE_PRIVATE)
    relayUrl = prefs.getString("relay_base_url", "") ?: ""
    shareCode = prefs.getString("share_code", "") ?: ""

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .padding(bottom = 32.dp) // Extra padding for keyboard
    ) {
        Text(
            text = "Relay Server Setup",
            style = MaterialTheme.typography.headlineMedium
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Configure your relay server connection for P2P file transfers",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Relay URL input
        Text(
            text = "Relay Server URL",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.align(Alignment.Start)
        )

        TextField(
            value = relayUrl,
            onValueChange = { relayUrl = it },
            label = { Text("Enter relay URL (e.g., https://your-relay.onrender.com)") },
            placeholder = { Text("https://your-relay.onrender.com") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Share Code input
        Text(
            text = "Share Code",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.align(Alignment.Start)
        )

        TextField(
            value = shareCode,
            onValueChange = { shareCode = it },
            label = { Text("Enter your share code") },
            placeholder = { Text("ABCD-EFGH-IJKL") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = {
                isSaving = true
                // Hide keyboard
                val view = context.currentFocus
                if (view != null) {
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.hideSoftInputFromWindow(view.windowToken, 0)
                }

                // Save to SharedPreferences
                prefs.edit()
                    .putString("relay_base_url", relayUrl)
                    .putString("share_code", shareCode)
                    .apply()

                isSaving = false
                onSetupComplete()
            },
            enabled = !isSaving && relayUrl.isNotBlank() && shareCode.isNotBlank(),
            modifier = Modifier
                .width(200.dp)
                .height(48.dp)
        ) {
            if (isSaving) {
                CircularProgressIndicator(
                    color = VaultdropColors.CharcoalInk,
                    modifier = Modifier.size(24.dp)
                )
            } else {
                Text(
                    text = "Save & Continue",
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