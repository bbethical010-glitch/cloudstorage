package com.pratham.cloudstorage.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import com.pratham.cloudstorage.designsystem.Color as DesignColor
import com.pratham.cloudstorage.designsystem.Radius
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography
import androidx.compose.foundation.shape.RoundedCornerShape


/**

 * Horizontal Progress Bar
 */
@Composable
fun EscHorizontalProgress(
    modifier: Modifier = Modifier,
    progress: Float = 0.0f, // 0.0 to 1.0
    trackColor: Color = DesignColor.Border,
    progressColor: Color = DesignColor.Primary,
    height: Dp = 4.dp,
    cornerRadius: Dp = 2.dp,
    showProgressText: Boolean = false,
    width: Dp = 200.dp
) {
    Row(
        modifier = modifier
            .width(width)
            .height(height)
    ) {
        // Background track
        Box(
            modifier = Modifier
                .weight(1f)
                .height(height)
                .background(
                    color = trackColor,
                    shape = RoundedCornerShape(cornerRadius)
                )
        ) {
            // Progress bar
            if (progress > 0f) {
                Box(
                    modifier = Modifier
                        .width((width * progress).coerceAtLeast(1.dp)) // Ensure at least 1px
                        .height(height)
                        .align(alignment = Alignment.CenterStart)
                        .background(
                            color = progressColor,
                            shape = when {
                                progress < 1f -> RoundedCornerShape(
                                    topStart = cornerRadius,
                                    topEnd = 0.dp,
                                    bottomEnd = 0.dp,
                                    bottomStart = cornerRadius
                                )
                                else -> RoundedCornerShape(cornerRadius)
                            }
                        )
                )
            }

            // Progress text (optional)
            if (showProgressText) {
                Text(
                    text = "${(progress * 100).toInt()}%",
                    color = DesignColor.TextPrimary,
                    fontSize = Typography.textXS,
                    fontWeight = Typography.fontWeightMedium,
                    modifier = Modifier
                        .align(alignment = Alignment.Center)
                )
            }
        }
    }
}

/**

 * Circular Progress Indicator using Material3 as base
 */
@Composable
fun EscCircularProgress(
    modifier: Modifier = Modifier,
    progress: Float = 0.0f, // 0.0 to 1.0
    trackColor: Color = DesignColor.Border,
    progressColor: Color = DesignColor.Primary,
    size: Dp = 24.dp,
    strokeWidth: Dp = 2.dp,
    indent: Dp = 0.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .offset(y = indent)
    ) {
        CircularProgressIndicator(
            modifier = Modifier
                .fillMaxSize(),
            progress = progress,
            color = progressColor,
            trackColor = trackColor,
            strokeWidth = strokeWidth
        )
    }
}

/**

 * Indeterminate Progress (spinner)
 */
@Composable
fun EscIndeterminateProgress(
    modifier: Modifier = Modifier,
    color: Color = DesignColor.Primary,
    size: Dp = 24.dp,
    strokeWidth: Dp = 2.dp
) {
    CircularProgressIndicator(
        modifier = Modifier
            .size(size),
        progress = 0.0f, // Indeterminate shows animation
        color = color,
        strokeWidth = strokeWidth
    )
}

/**

 * Progress bar variants
 */
@Composable
fun EscProgress(
    modifier: Modifier = Modifier,
    progress: Float = 0.0f,
    variant: ProgressVariant = ProgressVariant.Horizontal,
    size: Dp = 24.dp
) {
    when (variant) {
        ProgressVariant.Horizontal -> EscHorizontalProgress(
            modifier = modifier,
            progress = progress
        )
        ProgressVariant.Circular -> EscCircularProgress(
            modifier = modifier,
            progress = progress,
            size = size
        )
        ProgressVariant.Indeterminate -> EscIndeterminateProgress(
            modifier = modifier,
            size = size
        )
    }
}

// Enums
enum class ProgressVariant { Horizontal, Circular, Indeterminate }