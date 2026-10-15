package com.pratham.cloudstorage.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography as M3Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.VaultTheme

// ── CloudStorageTheme — Delegates to the canonical ESCTheme ──────────
// Retained for backward compatibility with any code importing this name.

@Composable
fun CloudStorageTheme(
    useDarkTheme: Boolean = VaultTheme.isDarkTheme,
    content: @Composable () -> Unit
) {
    ESCTheme(darkTheme = useDarkTheme, content = content)
}

// Legacy shapes alias — redirected to ESCShapes
val Shapes = ESCShapes