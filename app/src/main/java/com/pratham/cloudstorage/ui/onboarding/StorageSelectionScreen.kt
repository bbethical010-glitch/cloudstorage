package com.pratham.cloudstorage.ui.onboarding

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.designsystem.components.EscButton
import com.pratham.cloudstorage.designsystem.components.ButtonSize
import com.pratham.cloudstorage.designsystem.Typography

@Composable
fun StorageSelectionScreen(
    onStorageSelected: (Uri) -> Unit,
    onSkip: () -> Unit = {}
) {
    val context = LocalContext.current
    var selectedUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            val takeFlags: Int = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(it, takeFlags)
            selectedUri = it
            onStorageSelected(it)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .padding(top = 48.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = "Select Storage",
                tint = Color(0xFF2196F3),
                modifier = Modifier.size(80.dp)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Select Storage Location",
            fontSize = Typography.textXL,
            color = Color(0xFF212121),
            modifier = Modifier.padding(bottom = 8.dp)
        )

        Text(
            text = "Easy Storage Cloud needs a folder on your device to store and sync your cloud files. You can choose any folder or create a new one.",
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = Color(0xFF757575),
            modifier = Modifier.padding(bottom = 32.dp)
        )

        selectedUri?.let { uri ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Selected Folder:",
                        fontSize = Typography.textXS,
                        color = Color(0xFF1976D2)
                    )
                    Text(
                        text = uri.path ?: "External Storage",
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF0D47A1)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        EscButton(
            onClick = { launcher.launch(null) },
            text = if (selectedUri != null) "Change Folder" else "Select Folder",
            size = ButtonSize.Large,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        )

        Spacer(modifier = Modifier.height(16.dp))

        if (selectedUri == null) {
            TextButton(
                onClick = onSkip,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text(
                    text = "Skip for now",
                    color = Color(0xFF757575),
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}