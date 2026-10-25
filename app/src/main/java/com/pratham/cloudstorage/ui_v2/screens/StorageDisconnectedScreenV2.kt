package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
 * Screen 05: Enablit Error: Storage Disconnected.
 * Displayed when the external drive / SAF storage root is unplugged or revoked.
 */
@Composable
fun StorageDisconnectedScreenV2(
    onSelectFolder: () -> Unit,
    onRetry: () -> Unit,
    lastKnownLocation: String = "Storage Folder / USB Drive",
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CanvasV2)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ── Top Header ────────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "OOPS!",
                    style = EnablitTypographyV2.headlineMedium,
                    color = CharcoalV2,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(CharcoalV2),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // ── Diagnostic Header Strip ───────────────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(FlameRedV2)
                .border(2.dp, CharcoalV2)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.size(8.dp).background(EnablitYellowV2))
                    Text(
                        text = "CAN'T FIND YOUR FILES",
                        style = EnablitTypographyV2.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }

                Box(
                    modifier = Modifier
                        .background(CharcoalV2)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "PAUSED",
                        style = EnablitTypographyV2.labelSmall.copy(fontSize = 9.sp),
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // ── Primary Error Frame ───────────────────────────────────────────
        BrutalistCard(
            backgroundColor = SurfaceContainerLowestV2,
            shadowColor = CharcoalV2,
            shadowOffset = 5.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BrutalistBadge(
                        text = "DRIVE UNPLUGGED",
                        backgroundColor = FlameRedV2,
                        textColor = Color.White
                    )

                    Box(
                        modifier = Modifier
                            .background(SurfaceContainerHighV2)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "YOUR PHONE",
                            style = EnablitTypographyV2.labelSmall.copy(fontSize = 10.sp),
                            color = CharcoalMutedV2,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Bold Bauhaus Illustration Box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .background(SurfaceContainerLowV2)
                        .border(2.dp, CharcoalV2),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .background(CharcoalV2),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.UsbOff,
                                contentDescription = null,
                                tint = EnablitYellowV2,
                                modifier = Modifier.size(42.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FolderOff,
                                contentDescription = null,
                                tint = FlameRedV2,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "CABLE OR FOLDER DISCONNECTED",
                                style = EnablitTypographyV2.labelSmall,
                                color = FlameRedV2,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "WHERE DID YOUR FILES GO?",
                    style = EnablitTypographyV2.titleLarge,
                    color = CharcoalV2,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "We lost connection to your USB drive or folder. Plug it back in, or choose another folder on your phone to keep going.",
                    style = EnablitTypographyV2.bodyMedium,
                    color = CharcoalMutedV2
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Code Problem Tag
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceContainerV2)
                        .border(1.dp, CharcoalV2)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "PROBLEM:",
                            style = EnablitTypographyV2.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = CharcoalV2
                        )
                        Text(
                            text = "FOLDER NOT FOUND",
                            style = EnablitTypographyV2.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = FlameRedV2,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Actions
                    BrutalistButton(
                        text = "CHOOSE FOLDER",
                        onClick = onSelectFolder,
                        backgroundColor = EnablitYellowV2,
                    textColor = CharcoalV2,
                    shadowColor = CharcoalV2,
                    icon = Icons.Filled.FolderOpen
                )

                Spacer(modifier = Modifier.height(10.dp))

                    BrutalistButton(
                        text = "TRY AGAIN",
                    onClick = onRetry,
                    backgroundColor = SurfaceContainerLowestV2,
                    textColor = CharcoalV2,
                    shadowColor = CharcoalV2,
                    icon = Icons.Filled.Refresh
                )
            }
        }

        // ── Operational Tip Card ──────────────────────────────────────────
        BrutalistCard(
            backgroundColor = SurfaceContainerV2,
            shadowOffset = 3.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(ElectricBlueV2),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Column {
                    Text(
                        text = "HANDY TIP",
                        style = EnablitTypographyV2.labelSmall,
                        color = CharcoalV2,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Keep your USB drive plugged in so your other devices can open your files seamlessly.",
                        style = EnablitTypographyV2.bodySmall,
                        color = CharcoalMutedV2
                    )
                }
            }
        }

        // ── Diagnostic Telemetry Matrix ───────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(SurfaceContainerLowestV2)
                    .border(2.dp, CharcoalV2)
                    .padding(10.dp)
            ) {
                Column {
                    Text("STATUS", style = EnablitTypographyV2.labelSmall.copy(fontSize = 9.sp), color = CharcoalMutedV2)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("UNPLUGGED", style = EnablitTypographyV2.labelMedium, color = FlameRedV2, fontWeight = FontWeight.Bold)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(SurfaceContainerLowestV2)
                    .border(2.dp, CharcoalV2)
                    .padding(10.dp)
            ) {
                Column {
                    Text("LAST LOCATION", style = EnablitTypographyV2.labelSmall.copy(fontSize = 9.sp), color = CharcoalMutedV2)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(lastKnownLocation, style = EnablitTypographyV2.labelMedium, color = CharcoalV2, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}
