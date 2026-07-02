package com.pratham.cloudstorage.ui.transfercenter

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Sync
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
fun TransferStatusUI(
    transferState: TransferState,
    onClick: () -> Unit
) {
    val isActive = transferState.activeFiles > 0 && !transferState.isComplete

    Row(
        modifier = Modifier
            .clickable { onClick() }
            .padding(8.dp)
            .background(
                if (isActive) Color(0xFFE3F2FD) else Color.Transparent,
                RoundedCornerShape(2.dp)
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isActive) {
                Icons.Default.Sync
            } else {
                Icons.Default.CloudDone
            },
            contentDescription = "Transfer status",
            tint = if (isActive) Color(0xFF1976D2) else Color(0xFF424242),
            modifier = Modifier.size(20.dp)
        )

        Spacer(modifier = Modifier.width(8.dp))

        Column(
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = if (transferState.activeFiles > 0) "${transferState.activeFiles} active" else "Idle",
                fontSize = Typography.textXS,
                color = if (isActive) Color(0xFF1976D2) else Color(0xFF424242)
            )

            Text(
                text = if (transferState.activeFiles > 0) "${transferState.percent}%" else "${transferState.totalFiles} items",
                fontSize = Typography.textXS,
                color = if (isActive) Color(0xFF1976D2) else Color(0xFF757575)
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        if (isActive) {
            CircularProgressIndicator(
                progress = transferState.progress,
                strokeWidth = 2.dp,
                size = 16.dp
            )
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