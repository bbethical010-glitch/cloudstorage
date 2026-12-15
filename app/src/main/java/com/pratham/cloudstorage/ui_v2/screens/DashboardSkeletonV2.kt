package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/**
 * Home while it loads (G3g): a still outline of the real layout (weather, link card, rows). No shimmer, so it is
 * calm and needs no reduce-motion handling; TalkBack hears "Loading your cloud".
 */
@Composable
fun DashboardSkeletonV2(modifier: Modifier = Modifier) {
    val c = GraphiteTheme.colors
    @Composable fun block(height: Dp, width: Float = 1f) =
        Box(Modifier.fillMaxWidth(width).height(height).clip(RoundedCornerShape(GraphiteRadius.Card)).background(c.surface2))
    Column(
        modifier.fillMaxSize().background(c.bg).statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = "Loading your cloud" },
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(Modifier.width(120.dp).height(28.dp).clip(RoundedCornerShape(GraphiteRadius.Button)).background(c.surface2))
        block(260.dp)
        block(132.dp)
        block(64.dp)
        block(64.dp)
        block(120.dp)
    }
}
