package com.pratham.cloudstorage.ui.transfercenter

import com.pratham.cloudstorage.ui.theme.VaultdropColors

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.designsystem.Typography

@Composable
fun ESCProgressBar(
    progress: Float, // 0.0 to 1.0
    showPercentage: Boolean = true,
    showLabel: Boolean = true,
    label: String = "",
    modifier: Modifier = Modifier,
    height: Dp = 4.dp
) {
    val trackColor = VaultdropColors.PencilGray // Light gray
    val progressColor = Color(0xFF2196F3) // Blue

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        if (showLabel && label.isNotEmpty()) {
            Text(
                text = label,
                fontSize = Typography.textSM,
                color = Color(0xFF424242),
                modifier = Modifier
                    .width(80.dp)
                    .height(20.dp)
            )
        }

        // Progress bar container
        Box(
            modifier = Modifier
                .weight(1f)
                .height(height)
                .background(
                    color = trackColor,
                    shape = RoundedCornerShape(height / 2)
                )
        ) {
            if (progress > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(height)
                        .background(
                            color = progressColor,
                            shape = RoundedCornerShape(height / 2)
                        )
                )
            }
        }

        if (showPercentage) {
            Text(
                text = "${(progress * 100).toInt()}%",
                fontSize = Typography.textSM,
                color = Color(0xFF424242),
                modifier = Modifier
                    .padding(start = 8.dp)
                    .align(Alignment.CenterVertically)
            )
        }
    }
}

@Composable
fun ESCircularProgressIndicator(
    progress: Float, // 0.0 to 1.0
    indicatorSize: Dp = 24.dp,
    strokeWidth: Dp = 2.dp,
    modifier: Modifier = Modifier
) {
    val trackColor = VaultdropColors.PencilGray // Light gray
    val progressColor = Color(0xFF2196F3) // Blue

    Canvas(modifier = modifier.size(indicatorSize)) {
        val center = this.center
        val radius = (this.size.minDimension / 2) - strokeWidth.toPx() / 2

        // Background track
        drawCircle(
            color = trackColor,
            center = center,
            radius = radius,
            style = Stroke(width = strokeWidth.toPx())
        )

        // Progress arc
        if (progress > 0) {
            drawArc(
                color = progressColor,
                startAngle = -90f,
                sweepAngle = 360 * progress,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2, radius * 2),
                style = Stroke(width = strokeWidth.toPx())
            )
        }
    }
}