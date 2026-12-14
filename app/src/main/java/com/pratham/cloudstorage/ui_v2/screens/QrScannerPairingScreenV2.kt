package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui_v2.components.BrutalistBadge
import com.pratham.cloudstorage.ui_v2.components.BrutalistButton
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard
import com.pratham.cloudstorage.ui_v2.theme.*

/**
 * Screen 10: QR Scanner — Fast Peer Pairing.
 * Camera viewfinder styling with corner brackets, laser scan line,
 * and 6-digit manual pairing fallback.
 */
@Composable
fun QrScannerPairingScreenV2(
    onScanQr: () -> Unit,
    onManualConnect: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var manualCode by remember { mutableStateOf("") }

    val infiniteTransition = rememberInfiniteTransition(label = "scanner")
    val laserOffset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 220f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laserOffset"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GraphiteTheme.colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ── Top Header ────────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = GraphiteTheme.colors.text
                    )
                }
                Text(
                    text = "PAIR DEVICE",
                    style = EnablitTypographyV2.titleLarge,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )
            }

            BrutalistBadge(
                text = "FAST CONNECT",
)
        }

        // ── Viewfinder Card ───────────────────────────────────────────────
        // The viewfinder always uses the dark palette, like a camera view, in both app themes.
        CompositionLocalProvider(LocalGraphiteColors provides GraphiteDarkColors) {
        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.bg,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "SCAN QR CODE",
                    style = EnablitTypographyV2.labelSmall,
                    color = GraphiteTheme.colors.secondary,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Viewfinder Target Frame
                Box(
                    modifier = Modifier
                        .size(240.dp)
                        .background(GraphiteTheme.colors.surface)
                        .border(GraphiteStroke.Hairline, GraphiteTheme.colors.secondary),
                    contentAlignment = Alignment.TopCenter
                ) {
                    // Corner Brackets
                    Box(modifier = Modifier.size(20.dp, 4.dp).align(Alignment.TopStart).background(GraphiteTheme.colors.text))
                    Box(modifier = Modifier.size(4.dp, 20.dp).align(Alignment.TopStart).background(GraphiteTheme.colors.text))
                    Box(modifier = Modifier.size(20.dp, 4.dp).align(Alignment.TopEnd).background(GraphiteTheme.colors.text))
                    Box(modifier = Modifier.size(4.dp, 20.dp).align(Alignment.TopEnd).background(GraphiteTheme.colors.text))
                    Box(modifier = Modifier.size(20.dp, 4.dp).align(Alignment.BottomStart).background(GraphiteTheme.colors.text))
                    Box(modifier = Modifier.size(4.dp, 20.dp).align(Alignment.BottomStart).background(GraphiteTheme.colors.text))
                    Box(modifier = Modifier.size(20.dp, 4.dp).align(Alignment.BottomEnd).background(GraphiteTheme.colors.text))
                    Box(modifier = Modifier.size(4.dp, 20.dp).align(Alignment.BottomEnd).background(GraphiteTheme.colors.text))

                    // Animated Laser Scan Line
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .offset(y = laserOffset.dp)
                            .background(GraphiteTheme.colors.primary)
                    )

                    // Center Reticle
                    Icon(
                        imageVector = Icons.Filled.QrCodeScanner,
                        contentDescription = null,
                        tint = GraphiteTheme.colors.text3,
                        modifier = Modifier
                            .size(64.dp)
                            .align(Alignment.Center)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                BrutalistButton(
                    text = "OPEN CAMERA SCANNER",
                    onClick = onScanQr,
                    backgroundColor = GraphiteTheme.colors.primary,
                    textColor = GraphiteTheme.colors.onPrimary,
                    icon = Icons.Filled.PhotoCamera
                )
            }
        }
        }

        // ── Manual Code Entry Fallback ────────────────────────────────────
        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = "OR ENTER 6-DIGIT CODE",
                    style = EnablitTypographyV2.titleMedium,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Ask the host for their node ID or console link (shown on their Home screen).",
                    style = EnablitTypographyV2.bodySmall,
                    color = GraphiteTheme.colors.text2
                )

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = manualCode,
                    onValueChange = {
                        if (it.length <= 512) manualCode = it // a node ID or a pasted link
                    },
                    placeholder = {
                        Text(
                            "Paste the node ID or console link",
                            style = EnablitTypographyV2.bodyMedium.copy(fontFamily = PlexMonoV2)
                        )
                    },
                    singleLine = true,
                    textStyle = EnablitTypographyV2.titleMedium.copy(
                        fontFamily = PlexMonoV2,
                        letterSpacing = 2.sp
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GraphiteTheme.colors.primary,
                        unfocusedBorderColor = GraphiteTheme.colors.controlBorder,
                        focusedContainerColor = GraphiteTheme.colors.surface2,
                        unfocusedContainerColor = GraphiteTheme.colors.surface2
                    )
                )

                Spacer(modifier = Modifier.height(16.dp))

                BrutalistButton(
                    text = "CONNECT TO PEER",
                    onClick = {
                        com.pratham.cloudstorage.nodeIdFromUserInput(manualCode)?.let(onManualConnect)
                    },
                    backgroundColor = GraphiteTheme.colors.surface,
                borderColor = GraphiteTheme.colors.controlBorder,
                    textColor = GraphiteTheme.colors.text,
                    icon = Icons.Filled.ArrowForward,
                    enabled = com.pratham.cloudstorage.nodeIdFromUserInput(manualCode) != null
                )
            }
        }
    }
}
