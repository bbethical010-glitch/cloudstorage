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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.designsystem.Color
import com.pratham.cloudstorage.designsystem.EsctTheme
import com.pratham.cloudstorage.designsystem.Radius
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography

/**
 * Example ESC Card component demonstrating use of design tokens
 */
@Composable
fun EscCard(
    modifier: Modifier = Modifier,
    elevation: Int = 1,
    content: @Composable () -> Unit
) {
    val backgroundColor = Color.Surface
    val elevationDP = when (elevation) {
        0 -> 0.dp
        1 -> 2.dp
        2 -> 4.dp
        3 -> 8.dp
        else -> 8.dp
    }

    androidx.compose.foundation.layout.Card(
        modifier = modifier
            .background(backgroundColor, shape = RoundedCornerShape(Radius.MD))
            .padding(16.dp)
            .shadow(elevationDP, Color.TextPrimary.copy(alpha = 0.1f)),
        shape = RoundedCornerShape(Radius.MD)
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
        ) {
            content()
        }
    }
}