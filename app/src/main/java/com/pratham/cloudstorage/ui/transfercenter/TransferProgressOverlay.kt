package com.pratham.cloudstorage.ui.transfercenter

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.TransferState
import com.pratham.cloudstorage.designsystem.Typography

@Composable
fun TransferProgressOverlay(
    transferState: TransferState,
    onClose: () -> Unit,
    onMinimize: () -> Unit
) {
    val progress = if (transferState.totalFiles > 0) {
        transferState.activeFiles.toFloat() / transferState.totalFiles.toFloat()
    } else 0f
    val speedText = "0.0 MB/s" // Format from transferState if available
    val etaText = "Calculating..."

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x66000000)) // Semi-transparent background
            .clickable { /* Consume click */ },
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .width(320.dp)
                .wrapContentHeight(),
            colors = CardDefaults.cardColors(containerColor = VaultdropColors.CharcoalInk),
            elevation = CardDefaults.cardElevation(8.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header with title and controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Active Transfer",
                        fontSize = Typography.textBase,
                        color = Color.Black
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    Text(
                        text = "${transferState.activeFiles} of ${transferState.totalFiles}",
                        fontSize = Typography.textXS,
                        color = Color(0xFF757575)
                    )

                    Spacer(modifier = Modifier.weight(1f))

                    IconButton(
                        onClick = onMinimize,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = "Minimize",
                            tint = Color(0xFF757575)
                        )
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color(0xFF757575)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                CircularProgressIndicator(
                    progress = progress,
                    strokeWidth = 4.dp,
                    size = 60.dp
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Speed",
                            fontSize = Typography.textXS,
                            color = Color(0xFF757575)
                        )
                        Text(
                            text = speedText,
                            fontSize = Typography.textSM
                        )
                    }

                    Column {
                        Text(
                            text = "ETA",
                            fontSize = Typography.textXS,
                            color = Color(0xFF757575)
                        )
                        Text(
                            text = etaText,
                            fontSize = Typography.textSM
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = { /* Toggle pause/resume */ },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(text = "Pause")
                    }

                    Button(
                        onClick = { /* Cancel transfer */ },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(text = "Cancel")
                    }
                }
            }
        }
    }
}

@Composable
private fun CircularProgressIndicator(
    progress: Float,
    strokeWidth: Dp,
    size: Dp
) {
    Canvas(
        modifier = Modifier.size(size)
    ) {
        val center = this.center
        val radius = (this.size.minDimension / 2 - strokeWidth.toPx())

        drawCircle(
            color = VaultdropColors.PencilGray,
            center = center,
            radius = radius
        )

        drawArc(
            color = Color(0xFF2196F3),
            startAngle = -90f,
            sweepAngle = progress * 360f,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(width = strokeWidth.toPx())
        )
    }
}