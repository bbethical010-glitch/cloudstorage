package com.pratham.cloudstorage

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui.theme.InterFontFamily

// ──────────────────────────────────────────────────────────────────────────────
// Storage Selection Gate — Fix 3
//
// Full-screen blocking composable shown on first launch or when the previously
// selected SAF root folder is no longer accessible. Node startup is prevented
// until the user selects a valid storage folder.
// ──────────────────────────────────────────────────────────────────────────────

@Composable
fun StorageSelectionGate(
    onSelectFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VaultTheme.BgDeep),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .padding(16.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = VaultTheme.BgSurface
            ),
            border = BorderStroke(1.dp, VaultTheme.BorderDefault),
            elevation = CardDefaults.cardElevation(defaultElevation = 12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // App icon
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .background(
                            VaultTheme.AccentBlue.copy(alpha = 0.12f),
                            RoundedCornerShape(22.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "☁️",
                        fontSize = 38.sp
                    )
                }

                Spacer(Modifier.height(24.dp))

                Text(
                    text = "Welcome to Easy Storage",
                    style = TextStyle(
                        fontFamily = InterFontFamily,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = VaultTheme.TextPrimary
                    ),
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(12.dp))

                Text(
                    text = "Select a storage folder to get started. This is where your shared files will be locally stored.",
                    style = TextStyle(
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        color = VaultTheme.TextMuted,
                        lineHeight = 19.sp
                    ),
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(32.dp))

                Button(
                    onClick = onSelectFolder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VaultTheme.AccentBlue,
                        contentColor = androidx.compose.ui.graphics.Color.White
                    )
                ) {
                    Text(
                        text = "📁  Select Storage Folder",
                        style = TextStyle(
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                    )
                }

                Spacer(Modifier.height(20.dp))

                Text(
                    text = "Your files stay secure on your device.\nNo cloud account required.",
                    style = TextStyle(
                        fontFamily = InterFontFamily,
                        fontSize = 11.sp,
                        color = VaultTheme.TextMuted.copy(alpha = 0.7f),
                        lineHeight = 16.sp
                    ),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
