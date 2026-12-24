package com.pratham.cloudstorage.ui_v2.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonSize
import com.pratham.cloudstorage.ui_v2.components.graphite.GDialog
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.GraphiteType

fun generateQrBitmap(content: String, size: Int = 512): Bitmap? {
    if (content.isBlank()) return null
    return try {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        for (x in 0 until size) {
            for (y in 0 until size) {
                bitmap.setPixel(x, y, if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE)
            }
        }
        bitmap
    } catch (e: Exception) {
        DebugEventLogger.failure("QR_DRAW", e)
        null
    }
}

/**
 * Your phone's code as a QR (G3f). Shows the whole code with a copy button: the old six-character snippet
 * could not be typed anywhere (S17). The QR keeps a white quiet zone in both themes so cameras can read it.
 */
@Composable
fun QrCodeModalV2(
    title: String = "Your phone's code",
    subtitle: String = "Scan it from another phone's Enablit or with its camera.",
    /** Null when there is no valid code yet: shows an explanation instead of a dead QR. */
    qrContent: String?,
    codeDisplay: String = "",
    onDismiss: () -> Unit
) {
    val c = GraphiteTheme.colors
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    GDialog(
        title = title,
        message = subtitle,
        confirmLabel = "Done",
        onConfirm = onDismiss,
        onDismiss = onDismiss,
        dismissLabel = "Close",
        icon = Lucide.QrCode,
    ) {
        if (!qrContent.isNullOrBlank()) {
            QrPicture(qrContent, Modifier.align(Alignment.CenterHorizontally))
        } else {
            Text("No code yet. Turn your cloud on to get one.", style = EnablitTypographyV2.bodyMedium, color = c.text)
        }
        if (codeDisplay.isNotBlank()) {
            Text(
                codeDisplay,
                style = GraphiteType.technical,
                color = c.text,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(GraphiteRadius.Input)).background(c.surface2).padding(10.dp)
            )
            GButton(
                if (copied) "Copied" else "Copy full code",
                { clipboard.setText(AnnotatedString(codeDisplay)); copied = true },
                size = GButtonSize.Small,
                icon = if (copied) Lucide.Check else Lucide.Copy
            )
        }
    }
}

/** The code itself. The white around it stays in both themes, so cameras can read it. */
@Composable
fun QrPicture(content: String?, modifier: Modifier = Modifier) {
    val bitmap = remember(content) { content?.let { generateQrBitmap(it, 512) } }
    if (bitmap == null) ProblemText("The picture couldn't be drawn. Copy the text instead.", AppProblem("Couldn't draw the QR code", "QR_DRAW"), modifier)
    else Box(modifier.clip(RoundedCornerShape(GraphiteRadius.Card)).background(Color.White).padding(12.dp)) { // graphite-allow: QR codes need a white quiet zone in both themes
        Image(bitmap = bitmap.asImageBitmap(), contentDescription = "QR code for your phone", modifier = Modifier.size(190.dp))
    }
}
