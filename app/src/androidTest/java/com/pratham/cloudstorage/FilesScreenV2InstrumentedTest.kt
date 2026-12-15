package com.pratham.cloudstorage

import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.pratham.cloudstorage.ui_v2.screens.FilesScreenV2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** S11 (V2): a file tap opens the file; rename stays in the row's menu; a folder tap navigates. */
class FilesScreenV2InstrumentedTest {
    @get:Rule val compose = createComposeRule()

    private val root = CanonicalStoragePath.parse("")
    private val file = NativeFileEntry(root.child("report.pdf"),
        NativeDocument("doc-file", "report.pdf", directory = false, size = 2048, mimeType = "application/pdf", canRename = true, canDelete = true))
    private val folder = NativeFileEntry(root.child("Docs"),
        NativeDocument("doc-dir", "Docs", directory = true, canRename = true, canDelete = true))

    @Test fun fileTapOpensTheFileAndRenameHasItsOwnControl() {
        var opened: NativeFileEntry? = null
        var navigated: CanonicalStoragePath? = null
        compose.setContent {
            FilesScreenV2(
                state = NativeFilesState(path = root, folder = NativeFolder(root, NativeDocument("root", "Storage", directory = true), listOf(folder, file))),
                folderUri = Uri.parse("content://test/tree"),
                onNavigate = { navigated = it }, onRefresh = {}, onCreateFolder = {}, onRename = { _, _ -> },
                onDelete = {}, onOpen = { opened = it }, onSelectStorageFolder = {}, onUploadFile = {}, onBack = {}
            )
        }

        compose.onNodeWithText("report.pdf").performClick()
        compose.runOnIdle { assertEquals(file, opened) }
        compose.onNodeWithText("Pick a new name for \u201Creport.pdf\u201D.").assertDoesNotExist()

        // Rename lives in the row's own "More" menu (G3f), never on a plain tap.
        compose.onNodeWithContentDescription("More for report.pdf").performClick()
        compose.onNodeWithText("Rename").performClick()
        compose.onNodeWithText("Pick a new name for \u201Creport.pdf\u201D.").assertIsDisplayed()
    }

    @Test fun folderTapNavigatesInsteadOfOpening() {
        var opened: NativeFileEntry? = null
        var navigated: CanonicalStoragePath? = null
        compose.setContent {
            FilesScreenV2(
                state = NativeFilesState(path = root, folder = NativeFolder(root, NativeDocument("root", "Storage", directory = true), listOf(folder, file))),
                folderUri = Uri.parse("content://test/tree"),
                onNavigate = { navigated = it }, onRefresh = {}, onCreateFolder = {}, onRename = { _, _ -> },
                onDelete = {}, onOpen = { opened = it }, onSelectStorageFolder = {}, onUploadFile = {}, onBack = {}
            )
        }
        compose.onNodeWithText("Docs").performClick()
        compose.runOnIdle {
            assertEquals(folder.path, navigated)
            assertNull(opened)
        }
    }
}
