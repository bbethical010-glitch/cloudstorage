package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui_v2.components.BrutalistBadge
import com.pratham.cloudstorage.ui_v2.theme.*

/**
 * Screen 02: Enablit App Launching Animation Screen.
 * Neo-Brutalist initialization splash with dynamic flame Canvas, logotype,
 * indeterminate tick-marked progress meter, and hardware node fingerprint.
 */
@Composable
fun LaunchingAnimationScreenV2(
    statusMessage: String = "Starting local node...",
    nodeId: String = "",
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "launching")

    val progressFraction by infiniteTransition.animateFloat(
        initialValue = -0.4f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "progressFraction"
    )

    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GraphiteTheme.colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // ── Top Metadata Bar ──────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(GraphiteTheme.colors.primary)
                )
                Text(
                    text = "INITIALIZING",
                    style = EnablitTypographyV2.labelSmall,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp
                )
            }

            Box(
                modifier = Modifier
                    .background(GraphiteTheme.colors.surface2)
                    .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "SYS:OK",
                    style = EnablitTypographyV2.labelSmall,
                    color = GraphiteTheme.colors.text,
                    fontFamily = PlexMonoV2,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // ── Central Dynamic Focus: Bonfire, Brand & Status ─────────────────
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            // Bonfire Graphic Illustration
            Box(
                modifier = Modifier
                    .size(180.dp),
                contentAlignment = Alignment.Center
            ) {
                val gc = GraphiteTheme.colors
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val cx = w / 2f
                    val cy = h * 0.65f

                    // Ambient Warm Glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                gc.secondary.copy(alpha = 0.35f),
                                gc.primary.copy(alpha = 0.12f),
                                Color.Transparent
                            ),
                            center = Offset(cx, cy),
                            radius = w * 0.45f
                        ),
                        radius = w * 0.45f,
                        center = Offset(cx, cy)
                    )

                    // Crossed Logs
                    rotate(degrees = -15f, pivot = Offset(cx, cy + 28f)) {
                        val logWidth = 120.dp.toPx()
                        val logHeight = 16.dp.toPx()
                        val logTopLeft = Offset(cx - logWidth / 2f, cy + 20f)
                        drawRect(
                            color = gc.surface3,
                            topLeft = logTopLeft,
                            size = Size(logWidth, logHeight)
                        )
                        drawRect(
                            color = gc.text,
                            topLeft = logTopLeft,
                            size = Size(logWidth, logHeight),
                            style = Stroke(3.5.dp.toPx())
                        )
                    }

                    rotate(degrees = 16f, pivot = Offset(cx, cy + 28f)) {
                        val logWidth = 120.dp.toPx()
                        val logHeight = 16.dp.toPx()
                        val logTopLeft = Offset(cx - logWidth / 2f, cy + 18f)
                        drawRect(
                            color = gc.surface2,
                            topLeft = logTopLeft,
                            size = Size(logWidth, logHeight)
                        )
                        drawRect(
                            color = gc.text,
                            topLeft = logTopLeft,
                            size = Size(logWidth, logHeight),
                            style = Stroke(3.5.dp.toPx())
                        )
                    }

                    // Stones
                    drawRect(color = gc.text, topLeft = Offset(cx - 30.dp.toPx(), cy + 32.dp.toPx()), size = Size(18.dp.toPx(), 10.dp.toPx()))
                    drawRect(color = gc.text, topLeft = Offset(cx - 4.dp.toPx(), cy + 34.dp.toPx()), size = Size(20.dp.toPx(), 11.dp.toPx()))
                    drawRect(color = gc.text, topLeft = Offset(cx + 22.dp.toPx(), cy + 31.dp.toPx()), size = Size(16.dp.toPx(), 9.dp.toPx()))

                    // Outer Flame (Red)
                    val outerFlame = Path().apply {
                        val tipX = cx
                        val tipY = cy - (75.dp.toPx() * pulseScale)
                        moveTo(tipX, tipY)
                        cubicTo(cx + 38.dp.toPx(), cy - 25.dp.toPx(), cx + 36.dp.toPx(), cy + 15.dp.toPx(), cx, cy + 24.dp.toPx())
                        cubicTo(cx - 36.dp.toPx(), cy + 15.dp.toPx(), cx - 38.dp.toPx(), cy - 25.dp.toPx(), tipX, tipY)
                        close()
                    }
                    drawPath(path = outerFlame, color = gc.primary)
                    drawPath(path = outerFlame, color = gc.text, style = Stroke(3.5.dp.toPx()))

                    // Core Mid Flame (Amber Gold)
                    val midFlame = Path().apply {
                        val tipX = cx
                        val tipY = cy - (52.dp.toPx() * pulseScale)
                        moveTo(tipX, tipY)
                        cubicTo(cx + 24.dp.toPx(), cy - 15.dp.toPx(), cx + 22.dp.toPx(), cy + 15.dp.toPx(), cx, cy + 22.dp.toPx())
                        cubicTo(cx - 22.dp.toPx(), cy + 15.dp.toPx(), cx - 24.dp.toPx(), cy - 15.dp.toPx(), tipX, tipY)
                        close()
                    }
                    drawPath(path = midFlame, color = gc.secondary)
                    drawPath(path = midFlame, color = gc.text, style = Stroke(3.dp.toPx()))

                    // Inner White-Hot Flame
                    val innerFlame = Path().apply {
                        val tipX = cx
                        val tipY = cy - (30.dp.toPx() * pulseScale)
                        moveTo(tipX, tipY)
                        cubicTo(cx + 12.dp.toPx(), cy - 5.dp.toPx(), cx + 12.dp.toPx(), cy + 12.dp.toPx(), cx, cy + 18.dp.toPx())
                        cubicTo(cx - 12.dp.toPx(), cy + 12.dp.toPx(), cx - 12.dp.toPx(), cy - 5.dp.toPx(), tipX, tipY)
                        close()
                    }
                    drawPath(path = innerFlame, color = gc.surface)
                    drawPath(path = innerFlame, color = gc.text, style = Stroke(2.5.dp.toPx()))
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Bauhaus Brand Logotype
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "enablit",
                    style = EnablitTypographyV2.displayLarge.copy(fontSize = 44.sp),
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1).sp
                )
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(6.dp)
                        .background(GraphiteTheme.colors.secondary)
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            // Status Pill with Live Pulse Indicator
            Box(
                modifier = Modifier
                    .background(GraphiteTheme.colors.surface2)
                    .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(GraphiteTheme.colors.secondary)
                            .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                    )
                    Text(
                        text = statusMessage.uppercase(),
                        style = EnablitTypographyV2.labelSmall,
                        color = GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            // Neo-Brutalist Indeterminate Progress Bar
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .background(GraphiteTheme.colors.surface3)
                        .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val barWidth = maxWidth * 0.4f
                        val leftOffset = maxWidth * progressFraction
                        Box(
                            modifier = Modifier
                                .width(barWidth)
                                .fillMaxHeight()
                                .offset(x = leftOffset.coerceIn(0.dp, maxWidth - barWidth))
                                .background(GraphiteTheme.colors.secondary)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Progress Bar Graphic Ticks
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("00", "25", "50", "75", "100").forEach { tick ->
                        Text(
                            text = tick,
                            style = EnablitTypographyV2.labelSmall,
                            fontFamily = PlexMonoV2,
                            color = GraphiteTheme.colors.text2
                        )
                    }
                }
            }
        }

        // ── Bottom Technical Status & Node Fingerprint ──────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PORT: 8080 // HTTP",
                style = EnablitTypographyV2.labelSmall,
                fontFamily = PlexMonoV2,
                color = GraphiteTheme.colors.text2
            )

            Text(
                text = if (nodeId.isNotBlank()) "NODE: ${nodeId.take(8).uppercase()}" else "ID: INITIALIZING",
                style = EnablitTypographyV2.labelSmall,
                fontFamily = PlexMonoV2,
                color = GraphiteTheme.colors.text,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
