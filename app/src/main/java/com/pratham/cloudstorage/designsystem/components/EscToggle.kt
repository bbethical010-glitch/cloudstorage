package com.pratham.cloudstorage.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.pratham.cloudstorage.designsystem.Color as AppColor
import com.pratham.cloudstorage.designsystem.EsctTheme
import com.pratham.cloudstorage.designsystem.Radius
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography


/**

 * ESC Switch - Neo-Brutalist Style
 * Binary switch control following MotherDuck design system
 */
@Composable
fun EscSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val trackColor = if (!enabled) {
        AppColor.TextPrimary.copy(alpha = 0.12f)
    } else if (checked) {
        AppColor.Primary
    } else {
        AppColor.TextPrimary.copy(alpha = 0.38f)
    }
    val thumbColor = if (!enabled) {
        AppColor.Surface.copy(alpha = 0.38f)
    } else {
        AppColor.Surface
    }
    val strokeColor = if (!enabled) {
        AppColor.TextPrimary.copy(alpha = 0.38f)
    } else if (checked) {
        AppColor.Primary
    } else {
        AppColor.Border
    }

    val trackHeight = 20.dp
    val thumbSize = 24.dp
    val thumbOffset = if (checked) 4.dp else -4.dp

    // Container for switch
    Box(
        modifier = modifier
            .size(44.dp, 24.dp) // Standard switch size
            .clickable { if (enabled) onCheckedChange(!checked) }
    ) {
        // Track
        Box(
            modifier = Modifier
                .size(44.dp, 20.dp)
                .align(alignment = Alignment.Center)
                .background(
                    color = trackColor,
                    shape = RoundedCornerShape(12.dp)
                )
                .border(
                    width = 1.dp,
                    color = strokeColor,
                    shape = RoundedCornerShape(12.dp)
                )
        ) {
            // Thumb
            Box(
                modifier = Modifier
                    .size(thumbSize)
                    .offset(x = thumbOffset)
                    .background(
                        color = thumbColor,
                        shape = CircleShape
                    )
                    .border(
                        width = 1.dp,
                        color = strokeColor,
                        shape = CircleShape
                    )
            )
        }
    }
}

/**

 * ESC Checkbox - Neo-Brutalist Style
 */
@Composable
fun EscCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val size = 20.dp
    val checkSize = 12.dp
    val borderColor = if (!enabled) {
        AppColor.TextPrimary.copy(alpha = 0.38f)
    } else if (checked) {
        AppColor.Primary
    } else {
        AppColor.Border
    }
    val backgroundColor = if (checked) AppColor.Primary else AppColor.Surface
    val iconColor = if (checked) AppColor.TextInverse else Color.Transparent
    Box(
        modifier = modifier
            .size(size)
            .clickable { if (enabled) onCheckedChange(!checked) }
    ) {
        // Box background and border
        Box(
            modifier = Modifier
                .size(size)
                .background(
                    color = backgroundColor,
                    shape = RoundedCornerShape(4.dp)
                )
                .border(
                    width = 1.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(4.dp)
                )
        ) {
            // Checkmark icon
            if (checked) {
                Box(
                    modifier = Modifier
                        .size(checkSize)
                        .align(alignment = Alignment.Center)
                        .background(
                            color = iconColor
                        )
                )
            }
        }
    }
}

/**

 * ESC Radio Button - Neo-Brutalist Style
 */
@Composable
fun EscRadioButton(
    selected: Boolean,
    onSelect: (() -> Unit),
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val size = 20.dp
    val innerSize = 12.dp
    val borderColor = if (!enabled) {
        AppColor.TextPrimary.copy(alpha = 0.38f)
    } else if (selected) {
        AppColor.Primary
    } else {
        AppColor.Border
    }
    val backgroundColor = if (selected) AppColor.Primary else AppColor.Surface
    val innerColor = if (selected) AppColor.TextInverse else Color.Transparent

    Box(
        modifier = modifier
            .size(size)
            .clickable { if (enabled) onSelect() }
    ) {
        // Outer ring
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(
                    color = backgroundColor
                )
                .border(
                    width = 2.dp,
                    color = borderColor,
                    shape = CircleShape
                )
        ) {
            // Inner dot
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(innerSize)
                        .background(
                            color = innerColor
                        )
                        .align(alignment = Alignment.Center)
                )
            }
        }
    }
}

// Toggle group for radio buttons
@Composable
fun EscToggleGroup(
    selected: String,
    onValueChange: (String) -> Unit,
    options: List<String>,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    vertical: Boolean = false
) {
    if (vertical) {
        Column(
            modifier = modifier
                .padding(vertical = 4.dp)
        ) {
            ToggleGroupContent(options, selected, enabled, onValueChange)
        }
    } else {
        Row(
            modifier = modifier
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToggleGroupContent(options, selected, enabled, onValueChange)
        }
    }
}

@Composable
private fun ToggleGroupContent(
    options: List<String>,
    selected: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit
) {
    options.forEach { option ->
        Row(
            modifier = Modifier
                .padding(vertical = 4.dp)
        ) {
            EscRadioButton(
                selected = (option == selected),
                onSelect = { if (enabled) onValueChange(option) },
                enabled = enabled
            )
            Text(
                text = option,
                color = if (enabled) AppColor.TextPrimary else AppColor.TextSecondary,
                fontSize = Typography.textBase,
                fontWeight = if (option == selected) Typography.fontWeightMedium else Typography.fontWeightRegular,
                modifier = Modifier
                    .padding(start = 4.dp)
            )
        }
    }
}