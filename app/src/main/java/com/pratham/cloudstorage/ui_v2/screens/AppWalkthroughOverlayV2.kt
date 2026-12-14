package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui_v2.components.BrutalistBadge
import com.pratham.cloudstorage.ui_v2.components.BrutalistButton
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard
import com.pratham.cloudstorage.ui_v2.theme.*

data class TutorialStepInfo(
    val tab: AppTabV2,
    val icon: ImageVector,
    val iconBgColor: Color,
    val stepLabel: String,
    val title: String,
    val description: String,
    val pointerTarget: String
)

/**
 * Interactive Neo-Bauhaus in-app spotlight walkthrough:
 * Highlights actual app icons, explains their function in clear, non-technical language,
 * and includes a prominent "SKIP TUTORIAL" action on every step.
 */
@Composable
fun AppWalkthroughOverlayV2(
    onComplete: () -> Unit,
    onSkip: () -> Unit,
    onStepChange: (AppTabV2) -> Unit,
    modifier: Modifier = Modifier
) {
    var stepIndex by remember { mutableIntStateOf(0) }

    val gc = GraphiteTheme.colors
    val steps = remember(gc) {
        listOf(
            TutorialStepInfo(
                tab = AppTabV2.Host,
                icon = Icons.Filled.LocalFireDepartment,
                iconBgColor = gc.primarySubtle,
                stepLabel = "1 OF 6 // HOST CLOUD",
                title = "TURN PHONE INTO CLOUD",
                description = "Tap this center flame button to turn your phone into a secure private cloud server. When lit, you can view and download your files from any laptop browser or phone.",
                pointerTarget = "Center Flame Button"
            ),
            TutorialStepInfo(
                tab = AppTabV2.Files,
                icon = Icons.Filled.FolderOpen,
                iconBgColor = gc.primarySubtle,
                stepLabel = "2 OF 6 // BROWSE FILES",
                title = "MANAGE YOUR FILES",
                description = "Browse your storage folder, create subdirectories, upload new documents, and rename or delete files securely.",
                pointerTarget = "Files Tab (Bottom Bar)"
            ),
            TutorialStepInfo(
                tab = AppTabV2.Transfers,
                icon = Icons.Filled.SyncAlt,
                iconBgColor = gc.infoBg,
                stepLabel = "3 OF 6 // LIVE QUEUE",
                title = "TRANSFER SPEEDS & QUEUE",
                description = "Monitor live uploads and downloads in realtime, track transfer speeds, and view your completed transfer log.",
                pointerTarget = "Transfers Tab (Bottom Bar)"
            ),
            TutorialStepInfo(
                tab = AppTabV2.Shared,
                icon = Icons.Filled.Share,
                iconBgColor = gc.successBg,
                stepLabel = "4 OF 6 // SHARE LINKS",
                title = "CREATE SHARE LINKS",
                description = "Create secure share links with custom expiration (1 hour, 24 hours, 7 days, 30 days, or custom duration) and optional passwords.",
                pointerTarget = "Shared Tab (Bottom Bar)"
            ),
            TutorialStepInfo(
                tab = AppTabV2.Remote,
                icon = Icons.Filled.Cloud,
                iconBgColor = gc.infoBg,
                stepLabel = "5 OF 6 // REMOTE ACCESS",
                title = "CONNECT TO OTHER PHONES",
                description = "Connect to friends or your other devices by scanning their QR code or pasting their node ID or console link.",
                pointerTarget = "Remote Tab (Bottom Bar)"
            ),
            TutorialStepInfo(
                tab = AppTabV2.Settings,
                icon = Icons.Filled.Tune,
                iconBgColor = gc.surface3,
                stepLabel = "6 OF 6 // SETTINGS",
                title = "CUSTOMIZE YOUR CLOUD",
                description = "Manage local guest access, memory optimization, battery optimization, and server connection settings.",
                pointerTarget = "Settings Tab (Bottom Bar)"
            )
        )
    }

    val currentStep = steps[stepIndex]

    LaunchedEffect(stepIndex) {
        onStepChange(currentStep.tab)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(GraphiteTheme.colors.overlay)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ── Top Bar: Skip Tutorial Action ─────────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BrutalistBadge(
                    text = "FEATURE TOUR",
)

                Box(
                    modifier = Modifier
                        .background(GraphiteTheme.colors.surface)
                        .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                        .clickable(role = Role.Button) { onSkip() }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "SKIP TUTORIAL ✕",
                        style = EnablitTypographyV2.labelSmall,
                        color = GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // ── Central Spotlight Card ────────────────────────────────────────
            BrutalistCard(
                backgroundColor = GraphiteTheme.colors.bg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Eyebrow & Target Pointer Indicator
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = currentStep.stepLabel,
                            style = EnablitTypographyV2.labelSmall,
                            color = GraphiteTheme.colors.text2,
                            letterSpacing = 1.sp
                        )

                        Box(
                            modifier = Modifier
                                .background(GraphiteTheme.colors.surface2)
                                .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "TARGET: ${currentStep.tab.label.uppercase()}",
                                style = EnablitTypographyV2.labelSmall,
                                color = GraphiteTheme.colors.text,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Large Highlighted Icon Spotlight Box
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .background(currentStep.iconBgColor)
                            .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = currentStep.icon,
                            contentDescription = currentStep.title,
                            tint = GraphiteTheme.colors.text,
                            modifier = Modifier.size(46.dp)
                        )
                    }

                    // Title & Description
                    Text(
                        text = currentStep.title,
                        style = EnablitTypographyV2.titleLarge,
                        color = GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = currentStep.description,
                        style = EnablitTypographyV2.bodyMedium,
                        color = GraphiteTheme.colors.text2,
                        textAlign = TextAlign.Center,
                        lineHeight = 22.sp
                    )

                    // Step progress indicators
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        steps.indices.forEach { idx ->
                            Box(
                                modifier = Modifier
                                    .size(if (idx == stepIndex) 18.dp else 10.dp, 8.dp)
                                    .background(if (idx == stepIndex) GraphiteTheme.colors.primary else GraphiteTheme.colors.surface3)
                                    .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Navigation Actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (stepIndex > 0) {
                            BrutalistButton(
                                text = "BACK",
                                onClick = { stepIndex-- },
                                backgroundColor = GraphiteTheme.colors.surface,
                                textColor = GraphiteTheme.colors.text,
                                icon = Icons.Filled.ArrowBack,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        BrutalistButton(
                            text = if (stepIndex == steps.lastIndex) "DONE (START)" else "NEXT ICON",
                            onClick = {
                                if (stepIndex < steps.lastIndex) {
                                    stepIndex++
                                } else {
                                    onComplete()
                                }
                            },
                            backgroundColor = GraphiteTheme.colors.surface,
                borderColor = GraphiteTheme.colors.controlBorder,
                            textColor = GraphiteTheme.colors.text,
                            icon = Icons.Filled.ArrowForward,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Bottom Pointer Note
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(GraphiteRadius.Button))
                    .background(GraphiteTheme.colors.secondary)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ArrowDownward,
                        contentDescription = null,
                        tint = GraphiteTheme.colors.onSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "HIGHLIGHTING: ${currentStep.pointerTarget.uppercase()}",
                        style = EnablitTypographyV2.labelSmall,
                        color = GraphiteTheme.colors.onSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
