package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard
import com.pratham.cloudstorage.ui_v2.theme.*

/**
 * Screen 03: Enablit Dashboard Skeleton State.
 * Neo-Brutalist shimmer skeleton matching the exact layout of the live dashboard.
 */
@Composable
fun DashboardSkeletonV2(
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val translateAnim by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerTranslate"
    )

    val shimmerBrush = Brush.linearGradient(
        colors = listOf(
            SurfaceContainerV2,
            SurfaceContainerLowestV2.copy(alpha = 0.6f),
            SurfaceContainerV2
        ),
        start = Offset(translateAnim, translateAnim),
        end = Offset(translateAnim + 200f, translateAnim + 200f)
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CanvasV2)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ── Top Header ────────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "ENABLIT",
                    style = EnablitTypographyV2.titleLarge,
                    color = CharcoalV2
                )
                Box(
                    modifier = Modifier
                        .size(60.dp, 20.dp)
                        .background(shimmerBrush)
                        .border(1.dp, CharcoalV2)
                )
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(CharcoalV2)
            )
        }

        // ── System Status Banner ──────────────────────────────────────────
        BrutalistCard(
            backgroundColor = SurfaceContainerV2,
            shadowOffset = 3.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(modifier = Modifier.size(12.dp).background(EnablitYellowV2))
                    Box(modifier = Modifier.size(120.dp, 12.dp).background(shimmerBrush))
                }
                Box(modifier = Modifier.size(50.dp, 14.dp).background(shimmerBrush))
            }
        }

        // ── Hero Bonfire Skeleton Card ────────────────────────────────────
        BrutalistCard(
            backgroundColor = SurfaceContainerLowV2,
            shadowOffset = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(modifier = Modifier.size(80.dp, 12.dp).background(shimmerBrush))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.size(8.dp).background(CharcoalV2))
                        Box(modifier = Modifier.size(8.dp).background(EnablitYellowV2))
                        Box(modifier = Modifier.size(8.dp).background(FlameRedV2))
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Bonfire Orbit Motif Skeleton
                Box(
                    modifier = Modifier
                        .size(140.dp)
                        .background(SurfaceContainerV2)
                        .border(2.dp, CharcoalV2),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(70.dp)
                            .background(shimmerBrush)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Box(modifier = Modifier.size(160.dp, 28.dp).background(shimmerBrush).border(1.dp, CharcoalV2))
                Spacer(modifier = Modifier.height(6.dp))
                Box(modifier = Modifier.size(100.dp, 10.dp).background(shimmerBrush))
            }
        }

        // ── 6-Digit Share Code Skeleton Card ──────────────────────────────
        BrutalistCard(
            backgroundColor = SurfaceContainerLowestV2,
            shadowOffset = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(modifier = Modifier.size(90.dp, 12.dp).background(shimmerBrush))
                    Box(modifier = Modifier.size(20.dp).background(CharcoalV2))
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 6 Slots
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .background(SurfaceContainerLowV2)
                        .border(2.dp, CharcoalV2)
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(3) {
                        Box(modifier = Modifier.size(32.dp).background(shimmerBrush).border(1.dp, CharcoalV2))
                    }
                    Box(modifier = Modifier.size(6.dp).background(CharcoalV2))
                    repeat(3) {
                        Box(modifier = Modifier.size(32.dp).background(shimmerBrush).border(1.dp, CharcoalV2))
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(modifier = Modifier.size(110.dp, 10.dp).background(shimmerBrush))
                    Box(modifier = Modifier.size(60.dp, 10.dp).background(shimmerBrush))
                }
            }
        }

        // ── Connection Status Skeleton Items ──────────────────────────────
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            repeat(3) {
                BrutalistCard(
                    backgroundColor = SurfaceContainerV2,
                    shadowOffset = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(modifier = Modifier.size(24.dp).background(shimmerBrush).border(1.dp, CharcoalV2))
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(modifier = Modifier.size(100.dp, 12.dp).background(shimmerBrush))
                                Box(modifier = Modifier.size(60.dp, 8.dp).background(shimmerBrush))
                            }
                        }
                        Box(modifier = Modifier.size(50.dp, 20.dp).background(shimmerBrush).border(1.dp, CharcoalV2))
                    }
                }
            }
        }

        // ── Dual Bottom Action Skeletons ──────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .background(EnablitYellowV2)
                    .border(2.dp, CharcoalV2)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .background(SurfaceContainerLowestV2)
                    .border(2.dp, CharcoalV2)
            )
        }
    }
}
