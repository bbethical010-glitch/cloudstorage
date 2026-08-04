package com.pratham.cloudstorage.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui.components.ESCButton
import com.pratham.cloudstorage.ui.theme.FrostWhite
import com.pratham.cloudstorage.ui.theme.FrostWhiteMuted

@Composable
fun WelcomeScreen(
    onContinue: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // App Icon
        Icon(
            imageVector = Icons.Default.Cloud,
            contentDescription = "App Icon",
            modifier = Modifier.size(120.dp),
            tint = FrostWhite
        )
        Spacer(modifier = Modifier.height(32.dp))

        Text(
            text = "Welcome to Easy Storage",
            style = MaterialTheme.typography.headlineMedium,
            color = FrostWhite,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Turn this device into a high-speed, secure peer-to-peer cloud node. Access your files anywhere via the Web Console.",
            style = MaterialTheme.typography.bodyLarge,
            color = FrostWhiteMuted,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(64.dp))

        ESCButton(
            text = "Get Started",
            onClick = onContinue,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
