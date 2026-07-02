package com.pratham.cloudstorage.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.ui.theme.VaultdropColors

@Composable
fun EscCard(
    modifier: Modifier = Modifier,
    elevation: Int = 1, // 0 is flat, > 0 gives neo-brutalist shadow
    contentPadding: Dp = Spacing.`4`,
    showDivider: Boolean = false,
    dividerColor: Color = VaultdropColors.CharcoalInk,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val clickableModifier = if (onClick != null) {
        Modifier.clickable { onClick() }
    } else {
        Modifier
    }

    val cardContent = @Composable {
        Column(modifier = Modifier.padding(contentPadding)) {
            content()
        }
    }

    if (elevation > 0) {
        Box(modifier = modifier.then(clickableModifier)) {
            // Shadow layer
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .offset(x = (-4).dp, y = 4.dp)
                    .background(VaultdropColors.CharcoalInk, RoundedCornerShape(2.dp))
            )
            // Foreground card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, VaultdropColors.CharcoalInk, RoundedCornerShape(2.dp)),
                shape = RoundedCornerShape(2.dp),
                colors = CardDefaults.cardColors(
                    containerColor = VaultdropColors.FrostWhite
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                cardContent()
            }
        }
    } else {
        // Flat card without shadow wrapper
        Card(
            modifier = modifier
                .then(clickableModifier)
                .fillMaxWidth()
                .border(1.dp, VaultdropColors.CharcoalInk, RoundedCornerShape(2.dp)),
            shape = RoundedCornerShape(2.dp),
            colors = CardDefaults.cardColors(
                containerColor = VaultdropColors.FrostWhite
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            cardContent()
        }
    }
}

// Card variants
@Composable
fun EscElevatedCard(
    modifier: Modifier = Modifier,
    elevation: Int = 2,
    contentPadding: Dp = Spacing.`4`,
    content: @Composable () -> Unit
) {
    EscCard(
        modifier = modifier,
        elevation = elevation,
        contentPadding = contentPadding,
        content = content
    )
}

@Composable
fun EscOutlinedCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = Spacing.`4`,
    content: @Composable () -> Unit
) {
    EscCard(
        modifier = modifier,
        elevation = 0, // Flat but with border
        contentPadding = contentPadding,
        content = content
    )
}

@Composable
fun EscFlatCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = Spacing.`4`,
    content: @Composable () -> Unit
) {
    EscCard(
        modifier = modifier,
        elevation = 0,
        contentPadding = contentPadding,
        content = content
    )
}