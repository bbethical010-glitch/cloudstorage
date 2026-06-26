package com.pratham.cloudstorage.ui.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.R
import com.pratham.cloudstorage.designsystem.components.EscButton
import com.pratham.cloudstorage.designsystem.components.ButtonSize
import com.pratham.cloudstorage.designsystem.components.EscCard
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography

/**
 * Welcome Screen for the onboarding flow.
 */
@Composable
fun WelcomeScreen(
    onNavigateTo: () -> Unit
) {
    // Main content with padding
    Column(
        modifier = Modifier.fillMaxSize()
            .padding(24.dp)
            .padding(top = 48.dp)
    ) {
        // Logo or illustration
        Row(
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.Cloud,
                contentDescription = "Welcome to Easy Storage Cloud",
                tint = Color(0xFF2196F3),
                modifier = Modifier.size(80.dp)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Title
        Text(
            text = "Welcome to Easy Storage Cloud",
            fontSize = Typography.textXL,
            color = Color(0xFF212121),
            modifier = Modifier
                .align(Alignment.Start)
                .padding(bottom = 8.dp)
        )

        // Description
        Text(
            text = "Store, sync, and share your files securely across all your devices.",
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = Color(0xFF757575),
            modifier = Modifier
                .align(Alignment.Start)
                .padding(bottom = 32.dp)
                .wrapContentWidth()
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Get Started Button
        EscButton(
            onClick = { onNavigateTo() },
            text = "Get Started",
            size = ButtonSize.Large,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        )
    }
}