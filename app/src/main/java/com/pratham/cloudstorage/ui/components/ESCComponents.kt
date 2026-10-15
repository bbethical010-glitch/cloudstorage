package com.pratham.cloudstorage.ui.components

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui.theme.*

// ── Press-feedback Modifier (Swiggy Instamart-style bouncy interaction) ──
fun Modifier.pressFeedback(
    pressedScale: Float = ESCMotion.PRESS_SCALE
): Modifier = composed {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = ESCMotion.interactionSpring(),
        label = "press_feedback_scale"
    )

    this
        .scale(scale)
        .pointerInput(Unit) {
            while (true) {
                awaitPointerEventScope {
                    awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    waitForUpOrCancellation()
                    isPressed = false
                }
            }
        }
}

// ── Bauhaus Card Container ──
@Composable
fun ESCCard(
    modifier: Modifier = Modifier,
    backgroundColor: Color = Surface,
    borderColor: Color = BorderDefault,
    shape: Shape = RoundedCornerShape(ESCRadius.Large),
    contentPadding: PaddingValues = PaddingValues(20.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val clickableModifier = if (onClick != null) {
        Modifier
            .pressFeedback()
            .clickable(onClick = onClick)
    } else Modifier

    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(clickableModifier),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = backgroundColor),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

// ── Primary Action Button (Midnight filled, white text, spring motion) ──
@Composable
fun ESCButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    backgroundColor: Color = Midnight,
    contentColor: Color = Color.White
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .pressFeedback()
            .heightIn(min = 48.dp),
        shape = RoundedCornerShape(ESCRadius.Medium),
        colors = ButtonDefaults.buttonColors(
            containerColor = backgroundColor,
            contentColor = contentColor,
            disabledContainerColor = BorderDefault,
            disabledContentColor = InkSubtle
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

// ── Secondary Action Button (Ice Blue filled or outlined, Midnight text) ──
@Composable
fun ESCSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .pressFeedback()
            .heightIn(min = 48.dp),
        shape = RoundedCornerShape(ESCRadius.Medium),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = IceBlue,
            contentColor = Midnight,
            disabledContainerColor = Surface,
            disabledContentColor = InkSubtle
        ),
        border = BorderStroke(1.dp, IceBlueDark),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = Midnight
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = Midnight,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

// ── Ghost / Text Button ──
@Composable
fun ESCGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    textColor: Color = Midnight
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.pressFeedback(),
        shape = RoundedCornerShape(ESCRadius.Medium),
        colors = ButtonDefaults.textButtonColors(
            contentColor = textColor,
            disabledContentColor = InkSubtle
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium
        )
    }
}

// ── Status Badge with Bauhaus Circle Motif ──
@Composable
fun ESCStatusBadge(
    label: String,
    color: Color = FreshMint,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(ESCRadius.Pill))
            .background(color.copy(alpha = 0.12f))
            .border(BorderStroke(1.dp, color.copy(alpha = 0.35f)), RoundedCornerShape(ESCRadius.Pill))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = Ink
        )
    }
}

// ── Role Pill (Plain-Language RBAC) ──
@Composable
fun ESCRolePill(
    roleLabel: String,
    modifier: Modifier = Modifier,
    backgroundColor: Color = IceBlue,
    textColor: Color = Midnight
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(ESCRadius.Pill))
            .background(backgroundColor)
            .border(BorderStroke(1.dp, if (backgroundColor == IceBlue) IceBlueDark else backgroundColor), RoundedCornerShape(ESCRadius.Pill))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = roleLabel,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            fontWeight = FontWeight.SemiBold
        )
    }
}

// ── Shimmer Skeleton Loader ──
@Composable
fun ESCSkeleton(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(ESCRadius.Small),
    baseAlpha: Float = 0.15f,
    shimmerAlpha: Float = 0.35f
) {
    val transition = rememberInfiniteTransition(label = "esc_skeleton_shimmer")
    val alpha by transition.animateFloat(
        initialValue = baseAlpha,
        targetValue = shimmerAlpha,
        animationSpec = infiniteRepeatable(
            animation = tween(1200),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "esc_skeleton_alpha"
    )

    Box(
        modifier = modifier
            .clip(shape)
            .background(BorderHighlight.copy(alpha = alpha))
    )
}

// ── Animated Gradient Progress Bar ──
@Composable
fun ESCProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clampedProgress,
        animationSpec = ESCMotion.interactionSpring(),
        label = "esc_progress_anim"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(ESCRadius.Pill))
            .background(BorderLight)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animatedProgress)
                .fillMaxHeight()
                .clip(RoundedCornerShape(ESCRadius.Pill))
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Midnight, FreshMint)
                    )
                )
        )
    }
}

// ── Bauhaus Empty State (Illustration + Plain-Language Message + CTA) ──
@Composable
fun ESCEmptyState(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Bauhaus geometric circle accent
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(IceBlue)
                .border(BorderStroke(1.5.dp, IceBlueDark), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                    tint = Midnight
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(CoralFlame)
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = Ink,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(6.dp))

        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = InkSecondary,
            textAlign = TextAlign.Center,
            maxLines = 2
        )

        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            ESCButton(
                text = actionText,
                onClick = onAction
            )
        }
    }
}

// ── Hero Cloud Toggle Control (Big on/off button with lively spring) ──
@Composable
fun ESCHeroCloudToggle(
    isRunning: Boolean,
    isStarting: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val buttonBg = when {
        isRunning -> FreshMint
        isStarting -> Amber
        enabled -> Midnight
        else -> BorderDefault
    }

    val statusTitle = when {
        isStarting -> "Starting Your Cloud…"
        isRunning -> "Your Cloud is On"
        !enabled -> "Choose a Folder First"
        else -> "Start Your Cloud"
    }

    val statusSubtitle = when {
        isStarting -> "Validating storage and starting local services"
        isRunning -> "Tap to turn off • Accessible to your connected devices"
        !enabled -> "Pick the folder on your phone to share"
        else -> "Tap to turn on • Reachable from browser or friend's phone"
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .pressFeedback()
            .clip(RoundedCornerShape(ESCRadius.Large))
            .background(buttonBg)
            .clickable(enabled = enabled && !isStarting, onClick = onClick)
            .padding(24.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Status Circle Indicator
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = statusTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = statusSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.88f)
                )
            }
        }
    }
}
