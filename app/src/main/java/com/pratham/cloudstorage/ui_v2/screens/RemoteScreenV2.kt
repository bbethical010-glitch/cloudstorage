package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.AppProblem
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.BuildConfig
import com.pratham.cloudstorage.JoinLinkContract
import com.pratham.cloudstorage.NodeUrlBuilder
import com.pratham.cloudstorage.RemoteClientSnapshot
import com.pratham.cloudstorage.RemoteConnectionStatus
import com.pratham.cloudstorage.nodeIdFromUserInput
import com.pratham.cloudstorage.transferBytes
import com.pratham.cloudstorage.ui_v2.components.QrCodeModalV2
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GEmptyState
import com.pratham.cloudstorage.ui_v2.components.graphite.GDialog
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorLevel
import com.pratham.cloudstorage.ui_v2.components.graphite.GFileRow
import com.pratham.cloudstorage.ui_v2.components.graphite.listCardSegment
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GProgressBar
import com.pratham.cloudstorage.ui_v2.components.graphite.GProgressTone
import com.pratham.cloudstorage.ui_v2.components.graphite.GStatus
import com.pratham.cloudstorage.ui_v2.components.graphite.GStatusBadge
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.fileTypeClassOf

/** The address used to reach the other phone: this app's own online address, else the built-in default. */
internal fun remoteRelayAddress(configured: String): String = configured.trim().ifBlank { BuildConfig.RELAY_BASE_URL }

/**
 * Connect another phone (G3f; opens from More). Same callbacks as before. Uses the app's configured online
 * address instead of a hard-coded one, so a custom address in More applies here too.
 */
@Composable
fun RemoteScreenV2(
    remoteSnapshot: RemoteClientSnapshot,
    shareCode: String = "",
    relayBaseUrl: String = "",
    onScanQr: () -> Unit = {},
    onConnectRemote: (nodeId: String, relayUrl: String, username: String, pass: String) -> Unit,
    onDisconnectRemote: () -> Unit,
    onRefreshFiles: () -> Unit,
    /** Node ID handed over from manual QR-pairing entry (S17: it used to be discarded). */
    initialNodeId: String? = null,
    modifier: Modifier = Modifier,
    /** Back to More (this screen has no tab of its own since G3c). */
    onBack: (() -> Unit)? = null,
    onOpenInBrowser: (String) -> Unit = {},
) {
    val c = GraphiteTheme.colors
    val connected = remoteSnapshot.status == RemoteConnectionStatus.CONNECTED
    val connecting = remoteSnapshot.status == RemoteConnectionStatus.CONNECTING || remoteSnapshot.status == RemoteConnectionStatus.AUTHENTICATING
    var codeInput by remember(initialNodeId) { mutableStateOf(initialNodeId.orEmpty()) }
    var usernameInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var showMyCode by remember { mutableStateOf(false) }
    // A pasted web address opens in the browser, the only way into a computer's cloud.
    val webLink = JoinLinkContract.parseWebLink(codeInput, remoteRelayAddress(relayBaseUrl))?.let { NodeUrlBuilder.buildWebConsoleUrl(remoteRelayAddress(relayBaseUrl), it.nodeId) }

    if (onBack != null) BackHandler { onBack() }

    Column(
        modifier = modifier.fillMaxSize().background(c.bg).statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) GIconButton(Lucide.ArrowLeft, "Back to More", onBack, tint = c.text)
            Text("Another phone", style = EnablitTypographyV2.headlineLarge, color = c.text, modifier = Modifier.weight(1f).semantics { heading() })
            if (connected) GStatusBadge(GStatus.Online, label = "Connected")
        }

        if (!connected) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Open another Enablit from this phone. Scan the code it shows, or paste its link. You also need a username and password for it.",
                    style = EnablitTypographyV2.bodyMedium,
                    color = c.text2
                )
                GButton("Scan their code", onScanQr, style = GButtonStyle.Secondary, icon = Lucide.ScanQrCode, fullWidth = true)
                GCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        GTextField(
                            value = codeInput,
                            onValueChange = { codeInput = it },
                            label = "Their code or link",
                            helper = "The long code under their QR code, or the link they sent you.",
                            trailing = { GIconButton(Lucide.ScanQrCode, "Scan their code", onScanQr) }
                        )
                        if (webLink != null) {
                            GButton("Open in the browser", { onOpenInBrowser(webLink) }, style = GButtonStyle.Primary, icon = Lucide.ExternalLink, fullWidth = true)
                            Text("A computer's cloud always opens in the browser. For a phone, you can also sign in here:", style = EnablitTypographyV2.bodySmall, color = c.text2)
                        }
                        GTextField(value = usernameInput, onValueChange = { usernameInput = it }, label = "Username")
                        GTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            label = "Password",
                            visualTransformation = PasswordVisualTransformation()
                        )
                        remoteSnapshot.error?.let { message ->
                            GErrorCard(
                                level = GErrorLevel.Nudge,
                                title = "Couldn't connect",
                                why = "Check the code, username and password, and that their cloud is on. For a computer, scan its code or paste its link.",
                                problem = AppProblem("Couldn't connect", "REMOTE_CONNECTION"),
                                supportDetails = message
                            )
                        }
                        GButton(
                            if (connecting) "Connecting…" else "Connect",
                            {
                                onConnectRemote(
                                    nodeIdFromUserInput(codeInput) ?: codeInput.trim(),
                                    remoteRelayAddress(relayBaseUrl),
                                    usernameInput.trim(),
                                    passwordInput
                                )
                            },
                            style = if (webLink != null) GButtonStyle.Secondary else GButtonStyle.Primary,
                            loading = connecting,
                            enabled = codeInput.isNotBlank() && !connecting,
                            fullWidth = true
                        )
                    }
                }
                GButton("Show my phone's code", { showMyCode = true }, style = GButtonStyle.Tertiary, icon = Lucide.QrCode, fullWidth = true)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    (listOf("Their files") + remoteSnapshot.currentPath.split('/').filter { it.isNotBlank() }).joinToString(" / "),
                    style = EnablitTypographyV2.bodySmall,
                    color = c.text2,
                    modifier = Modifier.weight(1f)
                )
                GIconButton(Lucide.RefreshCw, "Refresh", onRefreshFiles)
            }
            if (remoteSnapshot.loading) GProgressBar(null, GProgressTone.Pending)
            if (remoteSnapshot.files.isEmpty()) {
                GEmptyState(Lucide.FolderOpen, "Their folder is empty", "Nothing to show here yet.")
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    itemsIndexed(remoteSnapshot.files, key = { _, file -> file.id }) { index, file ->
                        GFileRow(
                            modifier = Modifier.listCardSegment(c, first = index == 0, last = index == remoteSnapshot.files.lastIndex),
                            name = file.name,
                            type = fileTypeClassOf(file.isDirectory, file.mimeType, file.name),
                            sizeText = if (file.isDirectory) "Folder" else transferBytes(file.size),
                            modifiedText = friendlyDay(file.lastModified),
                        )
                    }
                }
            }
            GButton("Disconnect", onDisconnectRemote, style = GButtonStyle.Secondary, icon = Lucide.Unplug, fullWidth = true)
        }
    }

    if (showMyCode) {
        QrCodeModalV2(
            title = "Your phone's code",
            subtitle = "Scan it from another phone's Enablit (More, then Connect another phone) or with its camera.",
            qrContent = JoinLinkContract.qrPayload(shareCode),
            codeDisplay = shareCode,
            onDismiss = { showMyCode = false }
        )
    }
}

/** After scanning a web address, such as the code a computer shows. */
@Composable
internal fun OpenCloudDialogV2(onOpen: () -> Unit, onDismiss: () -> Unit) {
    GDialog("Open this cloud?", "It opens in your browser. Sign in there with the name and password for that cloud.",
        "Open", onOpen, onDismiss, icon = Lucide.ExternalLink)
}
