package com.pratham.cloudstorage.designsystem.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shapes.*
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as AndroidColor
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.onValueChange
import androidx.compose.unit.dp
import androidx.compose.unit.sp
import com.pratham.cloudstorage.designsystem.Color
import com.pratham.cloudstorage.designsystem.EsctTheme
import com.pratham.cloudstorage.designsystem.Radius
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography

/**
 * Example ESC Input component demonstrating use of design tokens
 */
@Composable
fun EscInput(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String = "",
    label: String = "",
    isError: Boolean = false,
    modifier: Modifier = Modifier
) {
    val labelColor = if (isError) Color.Error else Color.TextSecondary
    val placeholderColor = Color.TextSecondary
    val textColor = Color.TextPrimary
    val borderColor = if (isError) Color.Error else Color.onSurface.copy(alpha = 0.2f)
    val focusedBorderColor = if (isError) Color.Error else Color.Primary

    androidx.compose.foundation.layout.Column(
        modifier = modifier
    ) {
        if (label.isNotEmpty()) {
            Text(
                text = label,
                color = labelColor,
                fontSize = 12.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(4.dp))
        }

        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = {
                Text(
                    text = placeholder,
                    color = placeholderColor,
                    fontSize = 16.sp
                )
            },
            textStyle = androidx.compose.material3.TextStyle(
                color = textColor,
                fontSize = 16.sp,
                fontFamily = FontFamily.Default
            ),
            decorator = {
                androidx.compose.foundation.text.BaseTextFieldDecoration(
                    value = value,
                    innerTextField = {
                        androidx.compose.foundation.text.BasicTextField(
                            value = value,
                            onValueChange = onValueChange,
                            modifier = Modifier
                                .horizontal = 12.dp, vertical = 8.dp
                                .background(Color.Surface, shape = RoundedCornerShape(Radius.MD))
                                .border(
                                    width = 1.dp,
                                    color = if (it.isFocused) focusedBorderColor else borderColor,
                                    shape = RoundedCornerShape(Radius.MD)
                                )
                        )
                    }
                )
            },
            singleLine = false,
            maxLines = 1,
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
        )

        // Show error message if applicable
        if (isError) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Error message",
                color = Color.Error,
                fontSize = 12.sp
            )
        }
    }
}