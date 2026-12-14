package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.ui_v2.components.weather.WeatherNodeControl
import com.pratham.cloudstorage.HostLifecycleUiState
import com.pratham.cloudstorage.StorageAccessUiState
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.components.weather.weatherStateOf

import com.pratham.cloudstorage.ui_v2.icons.Lucide
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import com.pratham.cloudstorage.HostReachability
import com.pratham.cloudstorage.hostStatusText

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.VaultRole
import com.pratham.cloudstorage.ui_v2.components.BrutalistBadge
import com.pratham.cloudstorage.ui_v2.components.BrutalistButton
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard
import com.pratham.cloudstorage.ui_v2.components.QrCodeModalV2
import com.pratham.cloudstorage.ui_v2.theme.*

/**
 * Screen 09-inspired: Enablit Host Dashboard Home Screen.
 * Houses the animated Bonfire controller, the console link, quick navigation cards,
 * real-time hardware telemetry, and recent audit activity.
 */
@Composable
fun HomeScreenV2(
    isNodeRunning: Boolean,
    isNodeStarting: Boolean,
    tunnelStatus: String,
    shareCode: String,
    /** S17: the console link the browser accepts (null until the node has a valid id and relay). */
    consoleUrl: String? = null,
    folderUri: Uri?,
    cpu: String,
    memory: String,
    speed: String,
    recentEvents: List<AuditEvent>,
    onToggleNode: () -> Unit,
    onSelectFolder: () -> Unit,
    onCopyCode: () -> Unit,
    onShareInvite: (VaultRole, Int) -> Unit,
    onNavigateToFiles: () -> Unit,
    onNavigateToTransfers: () -> Unit,
    onNavigateToShared: () -> Unit,
    onNavigateToVault: () -> Unit,
    modifier: Modifier = Modifier,
    /** The core element's state (G2). Null falls back to what this screen's own parameters show. */
    weather: WeatherState? = null,
) {
    val scrollState = rememberScrollState()
    // S09: "online" only when the relay tunnel is actually connected.
    val hostStatus = hostStatusText(isNodeRunning, isNodeStarting, tunnelStatus)
    var selectedRole by remember { mutableStateOf<VaultRole>(VaultRole.Editor) }
    val presetOptions = listOf(
        "1 Hour" to 1,
        "6 Hours" to 6,
        "24 Hours" to 24,
        "7 Days" to 168,
        "30 Days" to 720,
        "Custom" to -1
    )
    var selectedPresetIndex by remember { mutableIntStateOf(2) } // default: 24 Hours
    var customAmountInput by remember { mutableStateOf("3") }
    var customUnitIsDays by remember { mutableStateOf(false) } // false = Hours, true = Days
    var showQrModal by remember { mutableStateOf(false) }

    val effectiveExpiryHours = remember(selectedPresetIndex, customAmountInput, customUnitIsDays) {
        if (selectedPresetIndex != 5) {
            presetOptions[selectedPresetIndex].second
        } else {
            val amount = customAmountInput.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
            if (customUnitIsDays) amount * 24 else amount
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GraphiteTheme.colors.bg)
            .statusBarsPadding()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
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
                    style = EnablitTypographyV2.headlineMedium,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp
                )

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(GraphiteRadius.Button))
                        .background(when (hostStatus.reachability) {
                            HostReachability.REACHABLE -> GraphiteTheme.colors.successBg
                            HostReachability.STARTING, HostReachability.CONNECTING -> GraphiteTheme.colors.warningBg
                            HostReachability.RELAY_ERROR -> GraphiteTheme.colors.errorBg
                            else -> GraphiteTheme.colors.surface2
                        })
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = hostStatus.badge,
                        style = EnablitTypographyV2.labelSmall,
                        color = when (hostStatus.reachability) {
                            HostReachability.REACHABLE -> GraphiteTheme.colors.success
                            HostReachability.STARTING, HostReachability.CONNECTING -> GraphiteTheme.colors.warning
                            HostReachability.RELAY_ERROR -> GraphiteTheme.colors.error
                            else -> GraphiteTheme.colors.neutral
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(GraphiteTheme.colors.surface2),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Lucide.User,
                    contentDescription = null,
                    tint = GraphiteTheme.colors.text,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // ── System Status Strip ───────────────────────────────────────────
        BrutalistCard(
            backgroundColor = if (isNodeRunning) GraphiteTheme.colors.successBg else GraphiteTheme.colors.surface2,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (hostStatus.reachability == HostReachability.REACHABLE) GraphiteTheme.colors.success else GraphiteTheme.colors.error)
                    )
                    Text(
                        text = hostStatus.line,
                        style = EnablitTypographyV2.labelSmall,
                        color = if (isNodeRunning) GraphiteTheme.colors.success else GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = tunnelStatus.uppercase(),
                    style = GraphiteType.technical,
                    color = if (isNodeRunning) GraphiteTheme.colors.success else GraphiteTheme.colors.text2
                )
            }
        }

        // ── Typed remote-access problem (hidden while connected or stopped) ──
        ControlNoticeCardV2()
        RelayIssueCardV2(isNodeRunning = isNodeRunning)
        BackgroundAccessCardV2(isNodeRunning = isNodeRunning)
        AutoLaunchCardV2(isNodeRunning = isNodeRunning)

        // ── Core element: the Weather is the cloud's status and its on/off control (G2) ──
        WeatherNodeControl(
            weather = weather ?: weatherStateOf(
                lifecycle = when {
                    isNodeStarting -> HostLifecycleUiState.STARTING
                    isNodeRunning -> HostLifecycleUiState.RUNNING
                    else -> HostLifecycleUiState.STOPPED
                },
                reachability = hostStatus.reachability,
                storage = if (folderUri == null) StorageAccessUiState.NOT_CONFIGURED else StorageAccessUiState.READY,
                deviceOnline = true,
                transfers = TransferSnapshot(),
                hostStartFailed = false,
            ),
            isNodeRunning = isNodeRunning,
            isNodeStarting = isNodeStarting,
            onToggle = onToggleNode
        )

        // ── Console link card (S17: replaces the unusable 6-digit code) ──
        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "OPEN FROM A BROWSER",
                            style = EnablitTypographyV2.titleMedium,
                            color = GraphiteTheme.colors.text,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Open this link in a laptop browser, then sign in",
                            style = EnablitTypographyV2.bodySmall,
                            color = GraphiteTheme.colors.text2
                        )
                    }

                    BrutalistBadge(
                        text = "CONSOLE LINK",
)
                }

                Spacer(modifier = Modifier.height(12.dp))

                // High-Contrast Slot
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GraphiteTheme.colors.surface2)
                        .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // S17: shows the real console link; the old 6-character code could not be used in any browser.
                    Text(
                        text = consoleUrl ?: "Start the node and set a relay address to get a link.",
                        style = EnablitTypographyV2.bodySmall.copy(
                            fontSize = 13.sp,
                            fontFamily = PlexMonoV2
                        ),
                        color = GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Divider line with label
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.weight(1f).height(1.dp).background(GraphiteTheme.colors.border))
                    Text(
                        text = "SHARING OPTIONS",
                        style = EnablitTypographyV2.labelSmall,
                        color = GraphiteTheme.colors.text2,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Box(modifier = Modifier.weight(1f).height(1.dp).background(GraphiteTheme.colors.border))
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 1. User Permissions Selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "USER PERMISSIONS",
                        style = EnablitTypographyV2.labelSmall,
                        color = GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when (selectedRole) {
                            VaultRole.Viewer -> "READ ONLY"
                            VaultRole.Editor -> "VIEW & UPLOAD"
                            VaultRole.Manager -> "FULL CONTROL"
                            VaultRole.Owner -> "OWNER"
                        },
                        style = EnablitTypographyV2.labelSmall,
                        color = GraphiteTheme.colors.text2,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Permissions Selection Chips
                val roles = listOf(
                    VaultRole.Viewer to "VIEWER",
                    VaultRole.Editor to "CONTRIBUTOR",
                    VaultRole.Manager to "MANAGER"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    roles.forEach { (role, label) ->
                        val isSelected = selectedRole == role
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(GraphiteRadius.Button))
                                .background(if (isSelected) GraphiteTheme.colors.primarySubtle else GraphiteTheme.colors.surface2)
                                .border(if (isSelected) GraphiteStroke.Emphasis else GraphiteStroke.Hairline, if (isSelected) GraphiteTheme.colors.primary else GraphiteTheme.colors.border, RoundedCornerShape(GraphiteRadius.Button))
                                .selectable(selected = isSelected, role = Role.RadioButton) { selectedRole = role }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = EnablitTypographyV2.labelSmall,
                                color = if (isSelected) GraphiteTheme.colors.primaryText else GraphiteTheme.colors.text,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }

                // Subtitle explaining selected permission
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = when (selectedRole) {
                        VaultRole.Viewer -> "Connected users can browse and download files only."
                        VaultRole.Editor -> "Connected users can browse, download, and upload new files."
                        VaultRole.Manager -> "Connected users have full access: view, upload, rename, and delete."
                        VaultRole.Owner -> "Full administrative access."
                    },
                    style = EnablitTypographyV2.bodySmall,
                    color = GraphiteTheme.colors.text2
                )

                Spacer(modifier = Modifier.height(14.dp))

                // 2. Link Timing of Expiration Options
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "LINK EXPIRATION",
                        style = EnablitTypographyV2.labelSmall,
                        color = GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(GraphiteRadius.Button))
                            .background(GraphiteTheme.colors.surface2)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        val activeDisplay = if (selectedPresetIndex != 5) {
                            presetOptions[selectedPresetIndex].first
                        } else {
                            "$effectiveExpiryHours Hours"
                        }
                        Text(
                            text = activeDisplay.uppercase(),
                            style = EnablitTypographyV2.labelSmall,
                            color = GraphiteTheme.colors.text,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Expiration Preset Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    presetOptions.forEachIndexed { index, (label, _) ->
                        val isSelected = selectedPresetIndex == index
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .background(if (isSelected) GraphiteTheme.colors.primarySubtle else GraphiteTheme.colors.surface2)
                                .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                                .selectable(selected = isSelected, role = Role.RadioButton) { selectedPresetIndex = index }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = EnablitTypographyV2.labelSmall,
                                color = if (isSelected) GraphiteTheme.colors.primaryText else GraphiteTheme.colors.text,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }

                // Custom Time Frame Input when "Custom" is selected
                if (selectedPresetIndex == 5) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(GraphiteTheme.colors.surface2)
                            .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                            .padding(10.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "CUSTOM EXPIRATION DURATION",
                                style = EnablitTypographyV2.labelSmall,
                                color = GraphiteTheme.colors.text,
                                fontWeight = FontWeight.Bold
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = customAmountInput,
                                    onValueChange = { input ->
                                        if (input.all { it.isDigit() } && input.length <= 4) customAmountInput = input
                                    },
                                    label = { Text("Duration", style = EnablitTypographyV2.labelSmall) },
                                    placeholder = { Text("e.g. 3") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = GraphiteTheme.colors.primary,
                                        unfocusedBorderColor = GraphiteTheme.colors.controlBorder,
                                        focusedContainerColor = GraphiteTheme.colors.surface,
                                        unfocusedContainerColor = GraphiteTheme.colors.surface
                                    )
                                )

                                Row(
                                    modifier = Modifier
                                        .background(GraphiteTheme.colors.surface)
                                        .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .background(if (!customUnitIsDays) GraphiteTheme.colors.primarySubtle else Color.Transparent)
                                            .selectable(selected = !customUnitIsDays, role = Role.RadioButton) { customUnitIsDays = false }
                                            .padding(horizontal = 10.dp, vertical = 12.dp)
                                    ) {
                                        Text(
                                            text = "HOURS",
                                            style = EnablitTypographyV2.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = GraphiteTheme.colors.text
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .background(if (customUnitIsDays) GraphiteTheme.colors.primarySubtle else Color.Transparent)
                                            .selectable(selected = customUnitIsDays, role = Role.RadioButton) { customUnitIsDays = true }
                                            .padding(horizontal = 10.dp, vertical = 12.dp)
                                    ) {
                                        Text(
                                            text = "DAYS",
                                            style = EnablitTypographyV2.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = GraphiteTheme.colors.text
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "Link valid for $effectiveExpiryHours total hours (${if (effectiveExpiryHours >= 24) "${effectiveExpiryHours / 24} days" else "$effectiveExpiryHours hours"}).",
                                style = EnablitTypographyV2.bodySmall,
                                color = GraphiteTheme.colors.text2
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Actions: Copy console link, Generate QR, Invite Link
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BrutalistButton(
                        text = "COPY LINK",
                        onClick = onCopyCode,
                        backgroundColor = GraphiteTheme.colors.surface,
                        textColor = GraphiteTheme.colors.text,
                        icon = Lucide.Copy,
                        modifier = Modifier.weight(1f)
                    )

                    BrutalistButton(
                        text = "GENERATE QR",
                        onClick = { showQrModal = true },
                        backgroundColor = GraphiteTheme.colors.surface,
                        textColor = GraphiteTheme.colors.text,
                        icon = Lucide.QrCode,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                BrutalistButton(
                    text = "INVITE LINK",
                    onClick = { onShareInvite(selectedRole, effectiveExpiryHours) },
                    backgroundColor = GraphiteTheme.colors.surface,
                borderColor = GraphiteTheme.colors.controlBorder,
                    textColor = GraphiteTheme.colors.text,
                    icon = Lucide.Share2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (showQrModal) {
            val qrContent = com.pratham.cloudstorage.JoinLinkContract.qrPayload(shareCode)
            QrCodeModalV2(
                title = "HOST QR CODE",
                subtitle = "Scan with another phone's Remote tab or phone camera to connect.",
                qrContent = qrContent,
                codeDisplay = shareCode,
                onDismiss = { showQrModal = false }
            )
        }

        // ── Quick Navigation Cards Row ────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // My Files Card
            BrutalistCard(
                modifier = Modifier.weight(1f),
                backgroundColor = GraphiteTheme.colors.surface,
                onClick = onNavigateToFiles
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(GraphiteRadius.Button))
                            .background(GraphiteTheme.colors.surface2),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Lucide.Folder,
                            contentDescription = null,
                            tint = GraphiteTheme.colors.ftFolder,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "MY FILES",
                        style = EnablitTypographyV2.labelMedium,
                        color = GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (folderUri != null) "Ready to browse" else "Select folder",
                        style = EnablitTypographyV2.bodySmall,
                        color = GraphiteTheme.colors.text2
                    )
                }
            }

            // Transfers Card
            BrutalistCard(
                modifier = Modifier.weight(1f),
                backgroundColor = GraphiteTheme.colors.surface,
                onClick = onNavigateToTransfers
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(GraphiteTheme.colors.infoBg)
                            .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Lucide.ArrowLeftRight,
                            contentDescription = null,
                            tint = GraphiteTheme.colors.text,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "TRANSFERS",
                        style = EnablitTypographyV2.labelMedium,
                        color = GraphiteTheme.colors.text,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Live queue & speed",
                        style = EnablitTypographyV2.bodySmall,
                        color = GraphiteTheme.colors.text2
                    )
                }
            }
        }

        // ── System Health Section ─────────────────────────────────────────
        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Text(
                    text = "NODE APP USAGE",
                    style = EnablitTypographyV2.labelSmall,
                    color = GraphiteTheme.colors.text2,
                    letterSpacing = 1.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // S12: these are this app's process figures (MainActivity sampler), not phone-wide.
                    HealthMetricBox(label = "APP CPU", value = cpu, modifier = Modifier.weight(1f))
                    HealthMetricBox(label = "APP MEMORY", value = memory, modifier = Modifier.weight(1f))
                    HealthMetricBox(label = "APP NETWORK", value = speed, modifier = Modifier.weight(1f))
                }
            }
        }

        // ── Recent Activity Section ───────────────────────────────────────
        BrutalistCard(
            backgroundColor = GraphiteTheme.colors.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "RECENT ACTIVITY",
                        style = EnablitTypographyV2.labelSmall,
                        color = GraphiteTheme.colors.text2,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "${recentEvents.size} EVENTS",
                        style = EnablitTypographyV2.labelSmall,
                        fontFamily = PlexMonoV2,
                        color = GraphiteTheme.colors.text2
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (recentEvents.isEmpty()) {
                    Text(
                        text = "No recent transfer or authentication events.",
                        style = EnablitTypographyV2.bodySmall,
                        color = GraphiteTheme.colors.text3
                    )
                } else {
                    recentEvents.take(5).forEach { event ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(GraphiteTheme.colors.success)
                            )
                            val label = when (event.action) {
                                com.pratham.cloudstorage.AuditAction.FILE_UPLOAD -> "Uploaded ${event.path.substringAfterLast('/')}"
                                com.pratham.cloudstorage.AuditAction.FILE_DOWNLOAD -> "Downloaded ${event.path.substringAfterLast('/')}"
                                com.pratham.cloudstorage.AuditAction.FILE_DELETE -> "Deleted ${event.path.substringAfterLast('/')}"
                                com.pratham.cloudstorage.AuditAction.FILE_RENAME -> "Renamed ${event.path.substringAfterLast('/')}"
                                com.pratham.cloudstorage.AuditAction.FOLDER_CREATE -> "Created folder ${event.path.substringAfterLast('/')}"
                                com.pratham.cloudstorage.AuditAction.FOLDER_DELETE -> "Deleted folder ${event.path.substringAfterLast('/')}"
                                com.pratham.cloudstorage.AuditAction.LOGIN_SUCCESS -> "Node sign-in verified"
                                com.pratham.cloudstorage.AuditAction.LOGIN_FAILURE -> "Sign-in challenge failed"
                                com.pratham.cloudstorage.AuditAction.SHARE_CREATED -> "Share link generated"
                                com.pratham.cloudstorage.AuditAction.SHARE_REVOKED -> "Share link revoked"
                            }
                            Text(
                                text = label,
                                style = EnablitTypographyV2.bodySmall,
                                color = GraphiteTheme.colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun HealthMetricBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(GraphiteTheme.colors.surface2)
            .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
            .padding(8.dp)
    ) {
        Column {
            Text(
                text = label,
                style = EnablitTypographyV2.labelSmall,
                color = GraphiteTheme.colors.text2
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = EnablitTypographyV2.labelMedium,
                fontFamily = PlexMonoV2,
                color = GraphiteTheme.colors.text,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}
