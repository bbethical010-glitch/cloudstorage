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
import com.pratham.cloudstorage.ui.theme.VaultdropColors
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
    val trackColor = if (checked) {
        VaultdropColors.MintSketch
    } else {
        VaultdropColors.FrostWhite
    }
    
    val thumbColor = VaultdropColors.CharcoalInk
    val strokeColor = VaultdropColors.CharcoalInk

    val trackWidth = 44.dp
    val trackHeight = 24.dp
    val thumbSize = 20.dp // Padded 2.dp from track height (24 - 4 = 20)
    
    // offset ranges from 2.dp to trackWidth - thumbSize - 2.dp
    val minOffset = 2.dp
    val maxOffset = trackWidth - thumbSize - 2.dp
    val thumbOffset = if (checked) maxOffset else minOffset

    // Container for switch
    Box(
        modifier = modifier
            .size(trackWidth, trackHeight)
            .clickable { if (enabled) onCheckedChange(!checked) }
    ) {
        // Track
        Box(
            modifier = Modifier
                .size(trackWidth, trackHeight)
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
                    .align(Alignment.CenterStart)
                    .background(
                        color = thumbColor,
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
        VaultdropColors.PencilGray.copy(alpha = 0.38f)
    } else if (checked) {
        VaultdropColors.SkyCrayon
    } else {
        VaultdropColors.CharcoalInk
    }
    val backgroundColor = if (checked) VaultdropColors.SkyCrayon else VaultdropColors.FrostWhite
    val iconColor = if (checked) VaultdropColors.CharcoalInk else Color.Transparent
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
                    shape = RoundedCornerShape(2.dp)
                )
                .border(
                    width = 1.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(2.dp)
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
        VaultdropColors.PencilGray.copy(alpha = 0.38f)
    } else if (selected) {
        VaultdropColors.SkyCrayon
    } else {
        VaultdropColors.CharcoalInk
    }
    val backgroundColor = if (selected) VaultdropColors.SkyCrayon else VaultdropColors.FrostWhite
    val innerColor = if (selected) VaultdropColors.CharcoalInk else Color.Transparent

    Box(
        modifier = modifier
            .size(size)
            .clickable { if (enabled) onSelect() }
    ) {
        // Outer ring
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(2.dp))
                .background(
                    color = backgroundColor
                )
                .border(
                    width = 2.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(2.dp)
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
                color = if (enabled) VaultdropColors.CharcoalInk else VaultdropColors.Graphite,
                fontSize = Typography.textBase,
                fontWeight = if (option == selected) Typography.fontWeightMedium else Typography.fontWeightRegular,
                modifier = Modifier
                    .padding(start = 4.dp)
            )
        }
    }
}