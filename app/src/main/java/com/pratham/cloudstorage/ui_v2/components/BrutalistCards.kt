package com.pratham.cloudstorage.ui_v2.components

import androidx.compose.ui.semantics.Role
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui_v2.theme.*

/**
 * Neo-Brutalist Card with solid offset drop shadow and crisp 2dp charcoal outline.
 */
@Composable
fun BrutalistCard(
    modifier: Modifier = Modifier,
    backgroundColor: Color = SurfaceContainerLowestV2,
    shadowColor: Color = CharcoalV2,
    borderColor: Color = CharcoalV2,
    shadowOffset: Dp = 4.dp,
    shape: Shape = RoundedCornerShape(EnablitRadius.None),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val animatedOffset by animateFloatAsState(
        targetValue = if (isPressed && onClick != null) (shadowOffset.value / 2f) else 0f,
        animationSpec = tween(durationMillis = 80),
        label = "brutalistPress"
    )

    Box(
        modifier = modifier.padding(end = shadowOffset, bottom = shadowOffset)
    ) {
        // Shadow Box behind
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = shadowOffset, y = shadowOffset)
                .clip(shape)
                .background(shadowColor)
        )

        // Main Surface Box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight()
                .offset(x = animatedOffset.dp, y = animatedOffset.dp)
                .clip(shape)
                .background(backgroundColor)
                .border(BorderStroke(2.dp, borderColor), shape)
                .then(
                    if (onClick != null) {
                        Modifier.clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Button,
                            onClick = onClick
                        )
                    } else Modifier
                ),
            content = content
        )
    }
}

/**
 * Neo-Brutalist Action Button with hard offset shadow and click depression.
 */
@Composable
fun BrutalistButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    backgroundColor: Color = CharcoalV2,
    textColor: Color = Color.White,
    shadowColor: Color = EnablitYellowV2,
    borderColor: Color = CharcoalV2,
    shadowOffset: Dp = 4.dp,
    shape: Shape = RoundedCornerShape(EnablitRadius.None),
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val animatedOffset by animateFloatAsState(
        targetValue = if (isPressed && enabled) shadowOffset.value else 0f,
        animationSpec = tween(durationMillis = 80),
        label = "btnOffset"
    )

    Box(
        modifier = modifier.padding(end = shadowOffset, bottom = shadowOffset)
    ) {
        // Hard Shadow Layer
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = shadowOffset, y = shadowOffset)
                .clip(shape)
                .background(if (enabled) shadowColor else Color.Transparent)
        )

        // Front Face
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset(x = animatedOffset.dp, y = animatedOffset.dp)
                .clip(shape)
                .background(if (enabled) backgroundColor else SurfaceDimV2)
                .border(BorderStroke(2.dp, borderColor), shape)
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) textColor else CharcoalSubtleV2,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text.uppercase(),
                style = EnablitTypographyV2.labelLarge,
                color = if (enabled) textColor else CharcoalSubtleV2,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }
    }
}

/**
 * Segmented Bauhaus Step Meter for onboarding & progress states.
 */
@Composable
fun SegmentedStepMeter(
    stepCount: Int,
    currentStep: Int,
    modifier: Modifier = Modifier,
    activeColor: Color = CharcoalV2,
    inactiveColor: Color = SurfaceContainerHighestV2
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (i in 0 until stepCount) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .background(if (i <= currentStep) activeColor else inactiveColor)
            )
        }
    }
}

/**
 * Neo-Brutalist Chip / Tag
 */
@Composable
fun BrutalistBadge(
    text: String,
    modifier: Modifier = Modifier,
    backgroundColor: Color = EnablitYellowV2,
    textColor: Color = CharcoalV2,
    shadowOffset: Dp = 2.dp
) {
    Box(
        modifier = modifier.padding(end = shadowOffset, bottom = shadowOffset)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = shadowOffset, y = shadowOffset)
                .background(CharcoalV2)
        )
        Box(
            modifier = Modifier
                .background(backgroundColor)
                .border(1.dp, CharcoalV2)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text(
                text = text.uppercase(),
                style = EnablitTypographyV2.labelSmall,
                color = textColor,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
        }
    }
}
