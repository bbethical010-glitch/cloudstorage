package com.pratham.cloudstorage.ui_v2.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import com.pratham.cloudstorage.nodeIdFromUserInput
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/**
 * Pair with another phone (G3f): scan its code with the camera, or paste the code or link it shows. Same
 * callbacks as before. The old screen asked for a "6-digit code", which no phone shows; the real input is the
 * full code or link, so it says that.
 */
@Composable
fun QrScannerPairingScreenV2(
    onScanQr: () -> Unit,
    onManualConnect: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = GraphiteTheme.colors
    var manualCode by remember { mutableStateOf("") }
    val parsed = nodeIdFromUserInput(manualCode)

    BackHandler { onClose() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GIconButton(Lucide.X, "Close", onClose, tint = c.text)
            Text("Pair with another phone", style = EnablitTypographyV2.headlineLarge, color = c.text, modifier = Modifier.semantics { heading() })
        }

        GCard {
            Box(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.size(160.dp).clip(RoundedCornerShape(GraphiteRadius.Card)).background(c.surface2),
                    contentAlignment = Alignment.Center
                ) { Icon(Lucide.ScanQrCode, contentDescription = null, tint = c.text2, modifier = Modifier.size(72.dp)) }
            }
            Text(
                "On the other phone, open Enablit and tap Show code. Then point this phone's camera at it.",
                style = EnablitTypographyV2.bodyMedium,
                color = c.text2
            )
            GButton("Open the camera", onScanQr, style = GButtonStyle.Primary, icon = Lucide.Camera, fullWidth = true,
                modifier = Modifier.padding(top = 12.dp))
        }

        GCard {
            Text("Or paste their code", style = EnablitTypographyV2.titleSmall, color = c.text, modifier = Modifier.semantics { heading() })
            Text("Use the long code under their QR code, or the link they sent you.", style = EnablitTypographyV2.bodySmall, color = c.text2)
            GTextField(
                value = manualCode,
                onValueChange = { if (it.length <= 512) manualCode = it }, // a code or a pasted link
                label = "Their code or link",
                error = if (manualCode.isNotBlank() && parsed == null) "That doesn't look like a phone code yet." else null,
                modifier = Modifier.padding(top = 10.dp)
            )
            GButton(
                "Continue",
                { parsed?.let(onManualConnect) },
                style = GButtonStyle.Secondary,
                icon = Lucide.ArrowRight,
                enabled = parsed != null,
                fullWidth = true,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}
