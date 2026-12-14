package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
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
            .background(GraphiteTheme.colors.bg)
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
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(GraphiteTheme.colors.surface2),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = null,
                    tint = GraphiteTheme.colors.text,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // ── Diagnostic Header Strip ───────────────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(GraphiteTheme.colors.errorBg)
                .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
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
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(GraphiteTheme.colors.error))
                    Text(
                        text = "CAN'T FIND YOUR FILES",
                        style = EnablitTypographyV2.labelSmall,
                        color = GraphiteTheme.colors.error,
                        fontWeight = FontWeight.Bold
                    )
                }

                Box(
                    modifier = Modifier
                        .background(GraphiteTheme.colors.surface2)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "PAUSED",
                        style = EnablitTypographyV2.labelSmall,
                        color = GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // ── Primary Error Frame ───────────────────────────────────────────
        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.surface,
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
                        backgroundColor = GraphiteTheme.colors.errorBg,
                        textColor = GraphiteTheme.colors.error
                    )

                    Box(
                        modifier = Modifier
                            .background(GraphiteTheme.colors.surface3)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "YOUR PHONE",
                            style = EnablitTypographyV2.labelSmall,
                            color = GraphiteTheme.colors.text2,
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
                        .background(GraphiteTheme.colors.surface2)
                        .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .background(GraphiteTheme.colors.surface2),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.UsbOff,
                                contentDescription = null,
                                tint = GraphiteTheme.colors.text,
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
                                tint = GraphiteTheme.colors.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "CABLE OR FOLDER DISCONNECTED",
                                style = EnablitTypographyV2.labelSmall,
                                color = GraphiteTheme.colors.error,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "WHERE DID YOUR FILES GO?",
                    style = EnablitTypographyV2.titleLarge,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "We lost connection to your USB drive or folder. Plug it back in, or choose another folder on your phone to keep going.",
                    style = EnablitTypographyV2.bodyMedium,
                    color = GraphiteTheme.colors.text2
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Code Problem Tag
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GraphiteTheme.colors.surface2)
                        .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "PROBLEM:",
                            style = EnablitTypographyV2.labelSmall,
                            fontFamily = PlexMonoV2,
                            color = GraphiteTheme.colors.text
                        )
                        Text(
                            text = "FOLDER NOT FOUND",
                            style = EnablitTypographyV2.labelSmall,
                            fontFamily = PlexMonoV2,
                            color = GraphiteTheme.colors.error,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Actions
                    BrutalistButton(
                        text = "CHOOSE FOLDER",
                        onClick = onSelectFolder,
                        backgroundColor = GraphiteTheme.colors.primary,
                    textColor = GraphiteTheme.colors.onPrimary,
                    icon = Icons.Filled.FolderOpen
                )

                Spacer(modifier = Modifier.height(10.dp))

                    BrutalistButton(
                        text = "TRY AGAIN",
                    onClick = onRetry,
                    backgroundColor = GraphiteTheme.colors.surface,
                    textColor = GraphiteTheme.colors.text,
                    icon = Icons.Filled.Refresh
                )
            }
        }

        // ── Operational Tip Card ──────────────────────────────────────────
        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.surface2,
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
                        .background(GraphiteTheme.colors.infoBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = GraphiteTheme.colors.info,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Column {
                    Text(
                        text = "HANDY TIP",
                        style = EnablitTypographyV2.labelSmall,
                        color = GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Keep your USB drive plugged in so your other devices can open your files seamlessly.",
                        style = EnablitTypographyV2.bodySmall,
                        color = GraphiteTheme.colors.text2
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
                    .background(GraphiteTheme.colors.surface)
                    .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                    .padding(10.dp)
            ) {
                Column {
                    Text("STATUS", style = EnablitTypographyV2.labelSmall, color = GraphiteTheme.colors.text2)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("UNPLUGGED", style = EnablitTypographyV2.labelMedium, color = GraphiteTheme.colors.error, fontWeight = FontWeight.Bold)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(GraphiteTheme.colors.surface)
                    .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                    .padding(10.dp)
            ) {
                Column {
                    Text("LAST LOCATION", style = EnablitTypographyV2.labelSmall, color = GraphiteTheme.colors.text2)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(lastKnownLocation, style = EnablitTypographyV2.labelMedium, color = GraphiteTheme.colors.text, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}
