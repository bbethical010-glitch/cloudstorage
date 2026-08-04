package com.pratham.cloudstorage.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui.theme.GlassBackgroundLight
import com.pratham.cloudstorage.ui.theme.GlassBorderLight

val ESCGlassShape = RoundedCornerShape(24.dp)

@Composable
fun ESCCard(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    // A Card with a subtle glass effect (translucent background + faint border)
    Box(
        modifier = modifier
            .clip(ESCGlassShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        GlassBackgroundLight,
                        Color.Transparent
                    )
                )
            )
            .border(1.dp, GlassBorderLight, ESCGlassShape)
            .padding(20.dp),
        content = content
    )
}

@Composable
fun ESCSolidCard(
    modifier: Modifier = Modifier,
    containerColor: Color = com.pratham.cloudstorage.ui.theme.Stone,
    content: @Composable BoxScope.() -> Unit
) {
    Card(
        modifier = modifier,
        shape = ESCGlassShape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Box(modifier = Modifier.padding(20.dp), content = content)
    }
}
