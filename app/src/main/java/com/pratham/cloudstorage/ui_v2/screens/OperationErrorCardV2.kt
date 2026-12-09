package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.AndroidOperationErrorV2
import com.pratham.cloudstorage.AndroidOperationV2
import com.pratham.cloudstorage.ui_v2.components.BrutalistButton
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard
import com.pratham.cloudstorage.ui_v2.theme.AlertRedV2
import com.pratham.cloudstorage.ui_v2.theme.CharcoalMutedV2
import com.pratham.cloudstorage.ui_v2.theme.CharcoalV2
import com.pratham.cloudstorage.ui_v2.theme.FlameRedV2
import com.pratham.cloudstorage.ui_v2.theme.SurfaceContainerLowestV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitYellowV2

@Composable
fun OperationErrorCardV2(
    error: AndroidOperationErrorV2,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    BrutalistCard(
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        backgroundColor = SurfaceContainerLowestV2,
        shadowColor = FlameRedV2,
        shadowOffset = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = "Operation failed",
                    tint = AlertRedV2
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = error.operation.label(),
                        color = CharcoalMutedV2,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                    Text(
                        text = error.kind.title,
                        color = CharcoalV2,
                        fontWeight = FontWeight.Bold
                    )
                    Text(text = error.kind.guidance, color = CharcoalV2)
                    Text(text = error.message, color = CharcoalMutedV2, fontSize = 12.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BrutalistButton(
                    text = "RETRY",
                    onClick = onRetry,
                    backgroundColor = EnablitYellowV2,
                    textColor = CharcoalV2,
                    shadowColor = CharcoalV2,
                    icon = Icons.Filled.Refresh,
                    modifier = Modifier.weight(1f)
                )
                BrutalistButton(
                    text = "DISMISS",
                    onClick = onDismiss,
                    backgroundColor = SurfaceContainerLowestV2,
                    textColor = CharcoalV2,
                    shadowColor = CharcoalV2,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun AndroidOperationV2.label(): String = when (this) {
    AndroidOperationV2.HOST_START -> "HOST START FAILED"
    AndroidOperationV2.HOST_STOP -> "HOST STOP FAILED"
    AndroidOperationV2.OWNER_SETUP -> "OWNER SETUP FAILED"
    AndroidOperationV2.FILE_LISTING -> "FILE LISTING FAILED"
    AndroidOperationV2.UPLOAD -> "UPLOAD FAILED"
    AndroidOperationV2.DOWNLOAD -> "DOWNLOAD FAILED"
    AndroidOperationV2.QR_SCAN -> "QR SCAN FAILED"
    AndroidOperationV2.REMOTE_CONNECTION -> "REMOTE CONNECTION FAILED"
    AndroidOperationV2.RELAY_ENDPOINT -> "RELAY ENDPOINT FAILED"
    AndroidOperationV2.PASSWORD_RESET -> "PASSWORD RESET FAILED"
    AndroidOperationV2.INVITE -> "INVITATION FAILED"
}
