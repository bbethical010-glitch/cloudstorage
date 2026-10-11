package com.pratham.cloudstorage

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.pratham.cloudstorage.ui.theme.ESCTheme

class NativeFilesScreenScreenshotTest {
    @PreviewTest
    @Preview(name = "Files large text", widthDp = 360, heightDp = 800, fontScale = 1.3f)
    @Composable
    fun selectedFiles() {
        val root = CanonicalStoragePath.parse("")
        val folder = NativeDocument("fixture-root", "Test folder", true, canCreate = true)
        val entries = listOf(
            NativeFileEntry(root.child("Photos"), NativeDocument("fixture-folder", "Photos", true, canRename = true, canDelete = true)),
            NativeFileEntry(root.child("Trip notes ü.txt"), NativeDocument("fixture-file", "Trip notes ü.txt", false, size = 2048, canRename = true, canDelete = true))
        )
        ESCTheme {
            NativeFilesContent(NativeFilesState(folder = NativeFolder(root, folder, entries), selected = setOf("Trip notes ü.txt")),
                {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {})
        }
    }
}
