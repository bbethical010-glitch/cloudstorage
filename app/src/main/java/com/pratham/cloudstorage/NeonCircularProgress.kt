package com.pratham.cloudstorage

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun NeonCircularProgress(progress: Float, modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition()
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(3000, easing = LinearEasing), RepeatMode.Restart)
    )

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            rotate(rotation) {
                val colors = listOf(
                    VaultTheme.AccentBlue,
                    VaultTheme.AccentGreen,
                    Color(0xFF8B5CF6), // Purple
                    Color(0xFFF59E0B)  // Yellow
                )

                for (i in 0 until 4) {
                    val startAngle = i * 90f + 10f
                    val sweepAngle = 70f
                    
                    // Core arc
                    drawArc(
                        color = colors[i],
                        startAngle = startAngle,
                        sweepAngle = sweepAngle,
                        useCenter = false,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                    // Glow arc (simulated by thicker transparent arc)
                    drawArc(
                        color = colors[i].copy(alpha = 0.3f),
                        startAngle = startAngle - 2f,
                        sweepAngle = sweepAngle + 4f,
                        useCenter = false,
                        style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }
        Text(
            text = "${(progress * 100).toInt()}%",
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = com.pratham.cloudstorage.ui.theme.InterFontFamily
        )
    }
}
