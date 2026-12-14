package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.JoinLinkContract
import com.pratham.cloudstorage.VaultRole
import com.pratham.cloudstorage.ui_v2.components.QrCodeModalV2
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonSize
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.GraphiteType

/**
 * Sharing (G3f). Says what each action really does: your own link, inviting someone (their own sign-in with a
 * role, the same invite as before via onShareInvite(role, hours)), and where single-file links are made.
 * The old screen's "password protection" field was never sent anywhere, so it is gone rather than kept as a
 * control that does nothing. Same parameters and callbacks as before.
 */
@Composable
fun SharedAccessControlScreenV2(
    shareCode: String,
    onCopyCode: () -> Unit,
    /** S17: the console link the browser accepts (null until the node has a valid id and relay). */
    consoleUrl: String? = null,
    onShareInvite: (VaultRole, Int) -> Unit,
    onScanQr: (() -> Unit)? = null,
    onGenerateQr: (() -> Unit)? = null,
    currentFolderPath: String = "No folder chosen yet",
    onManageUsers: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val c = GraphiteTheme.colors
    var showQr by remember { mutableStateOf(false) }
    var showInvite by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column {
            Text("Sharing", style = EnablitTypographyV2.headlineSmall, color = c.text, modifier = Modifier.semantics { heading() })
            Text("Who can open your files, and how.", style = EnablitTypographyV2.bodySmall, color = c.text2)
        }

        GCard {
            Text("Your link", style = EnablitTypographyV2.titleSmall, color = c.text, modifier = Modifier.semantics { heading() })
            Text("Open it in any browser, then sign in with your name and password.", style = EnablitTypographyV2.bodySmall, color = c.text2)
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(GraphiteRadius.Input)).background(c.surface2).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    consoleUrl ?: "Your link appears once your cloud is on and online.",
                    style = if (consoleUrl != null) GraphiteType.technical else EnablitTypographyV2.bodySmall,
                    color = if (consoleUrl != null) c.text else c.text2,
                    maxLines = 2,
                    modifier = Modifier.weight(1f).padding(vertical = 12.dp)
                )
                if (consoleUrl != null) GIconButton(Lucide.Copy, "Copy link", onCopyCode)
            }
            Spacer(Modifier.height(10.dp))
            GButton(
                "Show code",
                { if (onGenerateQr != null) onGenerateQr() else showQr = true },
                size = GButtonSize.Small,
                icon = Lucide.QrCode
            )
        }

        GCard {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Lucide.Users, contentDescription = null, tint = c.text2)
                Column(Modifier.weight(1f)) {
                    Text("Invite someone", style = EnablitTypographyV2.titleSmall, color = c.text, modifier = Modifier.semantics { heading() })
                    Text(
                        "They get their own sign-in. You choose what they can do and how long the invite works. " +
                            "After that, the invite stops working.",
                        style = EnablitTypographyV2.bodySmall,
                        color = c.text2
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            GButton("Make an invite", { showInvite = true }, style = GButtonStyle.Primary, icon = Lucide.Share2, fullWidth = true)
        }

        GCard {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Lucide.Link, contentDescription = null, tint = c.text2)
                Column(Modifier.weight(1f)) {
                    Text("Share one file or folder", style = EnablitTypographyV2.titleSmall, color = c.text, modifier = Modifier.semantics { heading() })
                    Text(
                        "On your laptop, open a file's menu and choose Share. Anyone with that link can open just that item, " +
                            "until the time you pick runs out. You can add a password there too.",
                        style = EnablitTypographyV2.bodySmall,
                        color = c.text2
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("Your folder: $currentFolderPath", style = EnablitTypographyV2.labelMedium, color = c.text2)
                }
            }
        }

        if (onManageUsers != null) {
            GCard(onClick = onManageUsers, onClickLabel = "manage people") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Lucide.ShieldCheck, contentDescription = null, tint = c.text2)
                    Column(Modifier.weight(1f)) {
                        Text("People", style = EnablitTypographyV2.titleSmall, color = c.text)
                        Text("See who can sign in, change what they can do, or remove them.", style = EnablitTypographyV2.bodySmall, color = c.text2)
                    }
                    Icon(Lucide.ChevronRight, contentDescription = null, tint = c.text2)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showQr) {
        QrCodeModalV2(
            title = "Your phone's code",
            subtitle = "Scan it from another phone's Enablit (More, then Connect another phone) or with its camera.",
            qrContent = JoinLinkContract.qrPayload(shareCode),
            codeDisplay = shareCode,
            onDismiss = { showQr = false }
        )
    }
    if (showInvite) {
        InviteSheet(
            onDismiss = { showInvite = false },
            onCreate = { role, hours ->
                showInvite = false
                onShareInvite(role, hours)
            }
        )
    }
}
