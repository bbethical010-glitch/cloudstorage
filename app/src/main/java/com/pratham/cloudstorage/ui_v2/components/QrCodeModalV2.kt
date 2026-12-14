package com.pratham.cloudstorage.ui_v2.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.pratham.cloudstorage.ui_v2.theme.*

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
        null
    }
}

/**
 * Reusable Neo-Brutalist QR Code dialog modal.
 */
@Composable
fun QrCodeModalV2(
    title: String = "MY NODE QR CODE",
    subtitle: String = "Scan this QR code from another device to connect instantly.",
    /** Null when there is no valid node ID yet: shows an explanation instead of a dead QR. */
    qrContent: String?,
    codeDisplay: String = "",
    onDismiss: () -> Unit
) {
    val qrBitmap = remember(qrContent) {
        qrContent?.let { generateQrBitmap(it, 512) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GraphiteTheme.colors.bg,
        shape = RoundedCornerShape(0.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = EnablitTypographyV2.titleMedium,
                    color = GraphiteTheme.colors.text,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onDismiss) {
                    Icon(imageVector = Icons.Filled.Close, contentDescription = "Close", tint = GraphiteTheme.colors.text)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = subtitle,
                    style = EnablitTypographyV2.bodySmall,
                    color = GraphiteTheme.colors.text2,
                    textAlign = TextAlign.Center
                )

                if (qrBitmap != null) {
                    Box(
                        modifier = Modifier
                            .background(Color.White) // graphite-allow: QR codes need a white quiet zone in both themes
                            .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                            .padding(12.dp)
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "QR Code",
                            modifier = Modifier.size(190.dp)
                        )
                    }
                } else if (qrContent == null) {
                    Text(
                        text = "No node ID yet. Start the node to get a QR code.",
                        color = GraphiteTheme.colors.text
                    )
                }

                if (codeDisplay.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(GraphiteTheme.colors.surface2)
                            .border(GraphiteStroke.Hairline, GraphiteTheme.colors.border)
                            .padding(vertical = 8.dp, horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val clean = codeDisplay.take(6).uppercase()
                        val formatted = if (clean.length == 6) "${clean.take(3)}-${clean.takeLast(3)}" else clean
                        Text(
                            text = formatted,
                            style = EnablitTypographyV2.titleLarge.copy(
                                fontFamily = PlexMonoV2,
                                letterSpacing = 3.sp
                            ),
                            color = GraphiteTheme.colors.text,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        confirmButton = {
            BrutalistButton(
                text = "DONE",
                onClick = onDismiss,
                backgroundColor = GraphiteTheme.colors.surface,
                borderColor = GraphiteTheme.colors.controlBorder,
                textColor = GraphiteTheme.colors.text,
            )
        }
    )
}
