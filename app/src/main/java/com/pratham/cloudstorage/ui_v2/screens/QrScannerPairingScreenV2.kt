package com.pratham.cloudstorage.ui_v2.screens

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
            .background(CanvasV2)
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
                        tint = CharcoalV2
                    )
                }
                Text(
                    text = "PAIR DEVICE",
                    style = EnablitTypographyV2.titleLarge,
                    color = CharcoalV2,
                    fontWeight = FontWeight.Bold
                )
            }

            BrutalistBadge(
                text = "FAST CONNECT",
                backgroundColor = EnablitYellowV2,
                textColor = CharcoalV2
            )
        }

        // ── Viewfinder Card ───────────────────────────────────────────────
        BrutalistCard(
            backgroundColor = CharcoalV2,
            shadowColor = EnablitYellowV2,
            shadowOffset = 5.dp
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
                    color = EnablitYellowV2,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Viewfinder Target Frame
                Box(
                    modifier = Modifier
                        .size(240.dp)
                        .background(Color.Black.copy(alpha = 0.5f))
                        .border(2.dp, EnablitYellowV2),
                    contentAlignment = Alignment.TopCenter
                ) {
                    // Corner Brackets
                    Box(modifier = Modifier.size(20.dp, 4.dp).align(Alignment.TopStart).background(Color.White))
                    Box(modifier = Modifier.size(4.dp, 20.dp).align(Alignment.TopStart).background(Color.White))
                    Box(modifier = Modifier.size(20.dp, 4.dp).align(Alignment.TopEnd).background(Color.White))
                    Box(modifier = Modifier.size(4.dp, 20.dp).align(Alignment.TopEnd).background(Color.White))
                    Box(modifier = Modifier.size(20.dp, 4.dp).align(Alignment.BottomStart).background(Color.White))
                    Box(modifier = Modifier.size(4.dp, 20.dp).align(Alignment.BottomStart).background(Color.White))
                    Box(modifier = Modifier.size(20.dp, 4.dp).align(Alignment.BottomEnd).background(Color.White))
                    Box(modifier = Modifier.size(4.dp, 20.dp).align(Alignment.BottomEnd).background(Color.White))

                    // Animated Laser Scan Line
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .offset(y = laserOffset.dp)
                            .background(FlameRedV2)
                    )

                    // Center Reticle
                    Icon(
                        imageVector = Icons.Filled.QrCodeScanner,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.3f),
                        modifier = Modifier
                            .size(64.dp)
                            .align(Alignment.Center)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                BrutalistButton(
                    text = "OPEN CAMERA SCANNER",
                    onClick = onScanQr,
                    backgroundColor = EnablitYellowV2,
                    textColor = CharcoalV2,
                    shadowColor = Color.White,
                    icon = Icons.Filled.PhotoCamera
                )
            }
        }

        // ── Manual Code Entry Fallback ────────────────────────────────────
        BrutalistCard(
            backgroundColor = SurfaceContainerLowestV2,
            shadowColor = CharcoalV2,
            shadowOffset = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = "OR ENTER 6-DIGIT CODE",
                    style = EnablitTypographyV2.titleMedium,
                    color = CharcoalV2,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Ask the host for their node ID or console link (shown on their Home screen).",
                    style = EnablitTypographyV2.bodySmall,
                    color = CharcoalMutedV2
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
                            style = EnablitTypographyV2.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                        )
                    },
                    singleLine = true,
                    textStyle = EnablitTypographyV2.titleMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 2.sp
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CharcoalV2,
                        unfocusedBorderColor = OutlineVariantV2,
                        focusedContainerColor = SurfaceContainerLowV2,
                        unfocusedContainerColor = SurfaceContainerLowV2
                    )
                )

                Spacer(modifier = Modifier.height(16.dp))

                BrutalistButton(
                    text = "CONNECT TO PEER",
                    onClick = {
                        com.pratham.cloudstorage.nodeIdFromUserInput(manualCode)?.let(onManualConnect)
                    },
                    backgroundColor = CharcoalV2,
                    textColor = Color.White,
                    shadowColor = EnablitYellowV2,
                    icon = Icons.Filled.ArrowForward,
                    enabled = com.pratham.cloudstorage.nodeIdFromUserInput(manualCode) != null
                )
            }
        }
    }
}
