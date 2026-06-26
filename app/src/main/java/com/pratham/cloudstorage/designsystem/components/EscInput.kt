package com.pratham.cloudstorage.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.designsystem.Color as DesignColor
import com.pratham.cloudstorage.designsystem.Radius
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography
import androidx.compose.foundation.shape.RoundedCornerShape

/**
 * ESC Input Field - Neo-Brutalist Style
 * Text input field following MotherDuck design system
 */
@Composable
fun EscInput(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String = "",
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier.padding(16.dp)
            ) {
                if (value.text.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = DesignColor.TextSecondary,
                        fontSize = Typography.textLG
                    )
                }
                innerTextField()
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = DesignColor.Surface,
                shape = RoundedCornerShape(Radius.SM)
            )
            .border(
                width = 1.dp,
                color = if (enabled) DesignColor.Border else DesignColor.Border.copy(alpha = 0.38f),
                shape = RoundedCornerShape(Radius.SM)
            )
    )
}