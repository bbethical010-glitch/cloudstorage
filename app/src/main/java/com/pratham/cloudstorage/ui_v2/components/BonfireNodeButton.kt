package com.pratham.cloudstorage.ui_v2.components

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui_v2.theme.*
import kotlin.math.sin

/**
 * Animated Bonfire Node Controller Button.
 * Uses Compose Canvas to render multi-layer Bauhaus bonfire illustration with
 * rising sparks, crossed logs, and dynamic flame flickers.
 */
@Composable
fun BonfireNodeButton(
    isNodeRunning: Boolean,
    isNodeStarting: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val infiniteTransition = rememberInfiniteTransition(label = "bonfire")

    // Flame flicker animation
    val flameOscillation by infiniteTransition.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "flameOscillation"
    )

    val flameHeightPulse by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(650, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "flameHeightPulse"
    )

    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowAlpha"
    )

    // Sparks cycle
    val sparkPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sparkPhase"
    )

    val buttonScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "bonfirePress"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                // TalkBack: "Double-tap to stop your cloud" instead of only reading the status text.
                onClickLabel = if (isNodeRunning) "stop your cloud" else "start your cloud",
                onClick = onToggle
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Neo-Brutalist Frame around Bonfire
        BrutalistCard(
            backgroundColor = if (isNodeRunning) GraphiteTheme.colors.surface else GraphiteTheme.colors.surface2,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp, horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Tag Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BrutalistBadge(
                        text = if (isNodeRunning) "CLOUD ACTIVE" else if (isNodeStarting) "STARTING..." else "CLOUD OFFLINE",
                        backgroundColor = if (isNodeRunning) GraphiteTheme.colors.successBg else if (isNodeStarting) GraphiteTheme.colors.warningBg else GraphiteTheme.colors.surface2,
                        textColor = if (isNodeRunning) GraphiteTheme.colors.success else if (isNodeStarting) GraphiteTheme.colors.warning else GraphiteTheme.colors.neutral
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.size(8.dp).background(GraphiteTheme.colors.primary))
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(GraphiteTheme.colors.secondary))
                        Box(modifier = Modifier.size(8.dp).background(GraphiteTheme.colors.text))
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Canvas Bonfire Graphic
                val gc = GraphiteTheme.colors
                Canvas(
                    modifier = Modifier
                        .size(170.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    val cx = w / 2f
                    val cy = h * 0.65f

                    // 1. Ambient Glow behind flame
                    if (isNodeRunning || isNodeStarting) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    gc.secondary.copy(alpha = glowAlpha * 0.8f),
                                    gc.primary.copy(alpha = glowAlpha * 0.3f),
                                    Color.Transparent
                                ),
                                center = Offset(cx, cy),
                                radius = w * 0.45f
                            ),
                            radius = w * 0.45f,
                            center = Offset(cx, cy)
                        )
                    }

                    // 2. Rising Spark particles (when running)
                    if (isNodeRunning) {
                        val sparkOffsets = listOf(
                            Offset(cx - 24f + (flameOscillation * 2), cy - 60f - (sparkPhase * 90f)),
                            Offset(cx + 28f - (flameOscillation * 2), cy - 70f - (((sparkPhase + 0.33f) % 1f) * 100f)),
                            Offset(cx - 4f + (flameOscillation * 3), cy - 80f - (((sparkPhase + 0.66f) % 1f) * 110f)),
                            Offset(cx + 12f, cy - 50f - (((sparkPhase + 0.5f) % 1f) * 85f))
                        )
                        sparkOffsets.forEachIndexed { idx, offset ->
                            val sparkSize = if (idx % 2 == 0) 5.dp.toPx() else 4.dp.toPx()
                            val sparkColor = if (idx % 2 == 0) gc.secondary else gc.primary
                            drawRect(
                                color = sparkColor,
                                topLeft = Offset(offset.x, offset.y),
                                size = Size(sparkSize, sparkSize)
                            )
                            drawRect(
                                color = gc.text,
                                topLeft = Offset(offset.x, offset.y),
                                size = Size(sparkSize, sparkSize),
                                style = Stroke(1.5.dp.toPx())
                            )
                        }
                    }

                    // 3. Crossed Firewood Logs (Bauhaus block style)
                    // Back Log (Rotated -15 deg)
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

                    // Front Log (Rotated 16 deg)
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

                    // Hearth Stones / Charcoal Base Blocks
                    val stone1 = Offset(cx - 30.dp.toPx(), cy + 32.dp.toPx())
                    drawRect(color = gc.text, topLeft = stone1, size = Size(18.dp.toPx(), 10.dp.toPx()))
                    val stone2 = Offset(cx - 4.dp.toPx(), cy + 34.dp.toPx())
                    drawRect(color = gc.text, topLeft = stone2, size = Size(20.dp.toPx(), 11.dp.toPx()))
                    val stone3 = Offset(cx + 22.dp.toPx(), cy + 31.dp.toPx())
                    drawRect(color = gc.text, topLeft = stone3, size = Size(16.dp.toPx(), 9.dp.toPx()))

                    // 4. Flames (If running or starting)
                    if (isNodeRunning || isNodeStarting) {
                        val pulse = if (isNodeRunning) flameHeightPulse else 0.85f
                        val osc = if (isNodeRunning) flameOscillation else 0f

                        // Outer Flame (Red)
                        val outerFlame = Path().apply {
                            val tipX = cx + osc
                            val tipY = cy - (75.dp.toPx() * pulse)
                            moveTo(tipX, tipY)
                            // right curve down
                            cubicTo(
                                cx + 38.dp.toPx(), cy - 25.dp.toPx(),
                                cx + 36.dp.toPx(), cy + 15.dp.toPx(),
                                cx, cy + 24.dp.toPx()
                            )
                            // left curve up
                            cubicTo(
                                cx - 36.dp.toPx(), cy + 15.dp.toPx(),
                                cx - 38.dp.toPx(), cy - 25.dp.toPx(),
                                tipX, tipY
                            )
                            close()
                        }
                        drawPath(path = outerFlame, color = gc.primary)
                        drawPath(path = outerFlame, color = gc.text, style = Stroke(3.5.dp.toPx()))

                        // Core Mid Flame (Amber Gold)
                        val midFlame = Path().apply {
                            val tipX = cx - (osc * 0.6f)
                            val tipY = cy - (52.dp.toPx() * pulse)
                            moveTo(tipX, tipY)
                            cubicTo(
                                cx + 24.dp.toPx(), cy - 15.dp.toPx(),
                                cx + 22.dp.toPx(), cy + 15.dp.toPx(),
                                cx, cy + 22.dp.toPx()
                            )
                            cubicTo(
                                cx - 22.dp.toPx(), cy + 15.dp.toPx(),
                                cx - 24.dp.toPx(), cy - 15.dp.toPx(),
                                tipX, tipY
                            )
                            close()
                        }
                        drawPath(path = midFlame, color = gc.secondary)
                        drawPath(path = midFlame, color = gc.text, style = Stroke(3.dp.toPx()))

                        // Inner White-Hot Flame Tongue
                        val innerFlame = Path().apply {
                            val tipX = cx + (osc * 0.3f)
                            val tipY = cy - (30.dp.toPx() * pulse)
                            moveTo(tipX, tipY)
                            cubicTo(
                                cx + 12.dp.toPx(), cy - 5.dp.toPx(),
                                cx + 12.dp.toPx(), cy + 12.dp.toPx(),
                                cx, cy + 18.dp.toPx()
                            )
                            cubicTo(
                                cx - 12.dp.toPx(), cy + 12.dp.toPx(),
                                cx - 12.dp.toPx(), cy - 5.dp.toPx(),
                                tipX, tipY
                            )
                            close()
                        }
                        drawPath(path = innerFlame, color = gc.surface)
                        drawPath(path = innerFlame, color = gc.text, style = Stroke(2.5.dp.toPx()))
                    } else {
                        // Dormant Embers: small dormant glow
                        drawCircle(
                            color = gc.primary.copy(alpha = 0.4f),
                            radius = 12.dp.toPx(),
                            center = Offset(cx, cy + 12.dp.toPx())
                        )
                        drawCircle(
                            color = gc.secondary.copy(alpha = 0.6f),
                            radius = 6.dp.toPx(),
                            center = Offset(cx, cy + 12.dp.toPx())
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Hero Status & Click Prompt
                Text(
                    text = when {
                        isNodeStarting -> "STARTING CLOUD..."
                        isNodeRunning -> "CLOUD IS RUNNING"
                        else -> "START YOUR CLOUD"
                    },
                    style = EnablitTypographyV2.titleLarge,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = when {
                        isNodeStarting -> "Connecting your secure storage..."
                        isNodeRunning -> "Tap to stop • Serving files to connected devices"
                        else -> "Tap to share files securely with other devices"
                    },
                    style = EnablitTypographyV2.bodySmall,
                    color = GraphiteTheme.colors.text2
                )
            }
        }
    }
}
