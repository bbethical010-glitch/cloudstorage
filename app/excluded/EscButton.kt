package com.pratham.cloudstorage.designsystem.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.builder.BuildAnnotatedString
import androidx.compose.ui.text.style.SpanStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.designsystem.Color
import com.pratham.cloudstorage.designsystem.EsctTheme
import com.pratham.cloudstorage.designsystem.Radius
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography

/**
 * Example ESC Button component demonstrating use of design tokens
 */
@Composable
fun EscButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    isSecondary: Boolean = false
) {
    val bgColor = if (isSecondary) {
        if (enabled) Color.Surface else Color.onSurface.copy(alpha = 0.05f)
    } else {
        if (enabled) Color.Primary else Color.onSurface.copy(alpha = 0.1f)
    }

    val contentColor = if (isSecondary) {
        if (enabled) Color.TextPrimary else Color.TextSecondary
    } else {
        if (enabled) Color.Surface else Color.onSurface.copy(alpha = 0.3f)
    }

    val borderColor = if (isSecondary) {
        if (enabled) Color.Border.Color else Color.onSurface.copy(alpha = 0.1f)
    } else {
        if (enabled) Color.Primary else Color.onSurface.copy(alpha = 0.1f)
    }

    androidx.compose.foundation.layout.Button(
        onClick = { if (enabled) onClick() },
        enabled = enabled,
        modifier = modifier
            .height(36.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .background(color = bgColor, shape = RoundedCornerShape(Radius.SM))
            .border(width = 1.dp, color = borderColor, shape = RoundedCornerShape(Radius.SM))
    ) {
        androidx.compose.foundation.text.DefaultTextStyle(
            color = contentColor,
            fontSize = 14.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
        ) {
            androidx.compose.foundation.layout.Text(text = text)
        }
    }
}