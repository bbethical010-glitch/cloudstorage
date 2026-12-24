package com.pratham.cloudstorage.ui_v2.shots

import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.NativeDocument
import com.pratham.cloudstorage.NativeFileEntry
import com.pratham.cloudstorage.NativeFilesState
import com.pratham.cloudstorage.NativeFolder
import com.pratham.cloudstorage.ui_v2.files.FILE_PICTURE
import com.pratham.cloudstorage.ui_v2.files.FileViewerV2
import com.pratham.cloudstorage.ui_v2.files.PreviewKind
import com.pratham.cloudstorage.ui_v2.files.previewKind
import com.pratham.cloudstorage.ui_v2.screens.FilesScreenV2
import com.pratham.cloudstorage.ui_v2.screens.FilesSort
import com.pratham.cloudstorage.ui_v2.screens.order
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Moving around the Files tab and looking at files without leaving the app. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class FilesBrowsingTest {
    @get:Rule val still = StillAnimations()
    @get:Rule val rule = createComposeRule()

    private val tree = Uri.parse("content://test/tree/d")
    private fun path(value: String) = CanonicalStoragePath.parse(value)
    private fun entry(at: String, dir: Boolean = false, mime: String = "text/plain", size: Long = 10, modified: Long = 1_000) =
        NativeFileEntry(path(at), NativeDocument("id/$at", at.substringAfterLast('/'), dir, size, modified, mime))
    private fun folder(at: String, vararg entries: NativeFileEntry) =
        NativeFilesState(path = path(at), folder = NativeFolder(path(at), NativeDocument("id/$at", "x", true), entries.toList()))

    private var state by mutableStateOf(NativeFilesState())
    private val went = mutableListOf<String>()
    private val opened = mutableListOf<String>()
    private var viewed: Pair<List<String>, Int>? = null
    private fun show() = rule.setContent {
        EnablitThemeV2(themeMode = ThemeMode.LIGHT) {
            FilesScreenV2(state, tree, { went += it.relative }, {}, {}, { _, _ -> }, {}, { opened += it.path.relative }, {}, {}, {},
                onView = { files, index, _ -> viewed = files.map { it.path.relative } to index })
        }
    }

    @Test fun everyStepOfThePathGoesToItsFolder() {
        state = folder("Trips/2026/May", entry("Trips/2026/May/a.txt"))
        show()
        rule.onNodeWithText("2026").performClick()
        rule.onNodeWithText("Trips").performClick()
        rule.onNodeWithText("Files").performClick()
        assertEquals(listOf("Trips/2026", "Trips", ""), went)
    }

    @Test fun goingBackUpReturnsToTheSamePlaceInTheList() {
        val home = folder("", entry("A", dir = true), *Array(80) { entry("f%02d.txt".format(it)) })
        state = home
        show()
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(60)
        rule.onNodeWithText("f60.txt").assertIsDisplayed()
        state = folder("A", *Array(80) { entry("A/g%02d.txt".format(it)) })
        rule.waitForIdle()
        rule.onNodeWithText("g00.txt").assertIsDisplayed()
        state = home
        rule.waitForIdle()
        rule.onNodeWithText("f60.txt").assertIsDisplayed()
    }

    @Test fun aTapLooksAtAFileHereAndOnlyOthersLeaveForAnotherApp() {
        state = folder("", entry("a.jpg", mime = "image/jpeg"), entry("b.zip", mime = "application/zip"), entry("c.txt"))
        show()
        rule.onNodeWithText("c.txt").performClick()
        assertEquals(listOf("a.jpg", "c.txt") to 1, viewed)
        rule.onNodeWithText("b.zip").performClick()
        assertEquals(listOf("b.zip"), opened)
    }

    @Test fun filesSortAndFoldersStayFirst() {
        val small = entry("a", size = 1, modified = 3); val large = entry("b", size = 9, modified = 1); val middle = entry("c", size = 5, modified = 2)
        val files = listOf(small, large, middle)
        assertEquals(files, FilesSort.Name.order(files))
        assertEquals(listOf(small, middle, large), FilesSort.Newest.order(files))
        assertEquals(listOf(large, middle, small), FilesSort.Oldest.order(files))
        assertEquals(listOf(large, middle, small), FilesSort.Largest.order(files))
        state = folder("", entry("Folder", dir = true), entry("old.txt", modified = 1), entry("new.txt", modified = 9))
        show()
        rule.onNodeWithContentDescription("Show as pictures").performClick()
        rule.onNodeWithText("Folder").assertIsDisplayed()
        rule.onNodeWithText("new.txt").assertIsDisplayed()
        rule.onNodeWithContentDescription("Show as a list").performClick()
        rule.onNodeWithText("old.txt").assertIsDisplayed()
    }

    @Test fun theViewerReadsTextMovesOnAndCloses() {
        val files = listOf(entry("one.txt"), entry("two.txt"), entry("gone.txt"))
        val resolver = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver
        for ((name, text) in listOf("one.txt" to "The first file", "two.txt" to "The second file"))
            shadowOf(resolver).registerInputStreamSupplier(DocumentsContract.buildDocumentUriUsingTree(tree, "id/$name")) { text.byteInputStream() }
        shadowOf(resolver).registerInputStreamSupplier(DocumentsContract.buildDocumentUriUsingTree(tree, "id/gone.txt")) { throw IllegalStateException("The drive is gone") }
        var closed = 0; var showing = ""
        rule.setContent {
            EnablitThemeV2(themeMode = ThemeMode.LIGHT) { FileViewerV2(files, 0, com.pratham.cloudstorage.PhoneFolder(tree), { showing = it.path.relative }, { opened += it.path.relative }, { closed++ }) }
        }
        fun waitFor(text: String) = rule.waitUntil(5_000) { runCatching { rule.onNodeWithText(text).assertIsDisplayed() }.isSuccess }
        waitFor("The first file")
        rule.onNodeWithContentDescription("Previous file").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Next file").performClick()
        waitFor("The second file")
        assertEquals("two.txt", showing)
        rule.onNodeWithContentDescription("Next file").performClick()
        waitFor("Can't show this one here")
        rule.onNodeWithContentDescription("Open in another app").performClick()
        assertEquals(listOf("gone.txt"), opened)
        rule.onNodeWithContentDescription("Close").performClick()
        assertEquals(1, closed)
    }

    @Test fun filesShowTheirOwnPictureInTheListAndAsTilesWithoutBeingOpened() {
        val resolver = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver
        val photo = java.io.ByteArrayOutputStream().also { android.graphics.Bitmap.createBitmap(400, 300, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
        shadowOf(resolver).registerInputStreamSupplier(DocumentsContract.buildDocumentUriUsingTree(tree, "id/a.jpg")) { photo.inputStream() }
        shadowOf(resolver).registerInputStreamSupplier(DocumentsContract.buildDocumentUriUsingTree(tree, "id/broken.jpg")) { "not a picture".byteInputStream() }
        state = folder("", entry("a.jpg", mime = "image/jpeg"), entry("broken.jpg", mime = "image/jpeg"), entry("c.txt"))
        show()
        fun one() { rule.waitUntil(8_000) { rule.mainClock.advanceTimeBy(100); rule.onAllNodesWithTag(FILE_PICTURE, useUnmergedTree = true).fetchSemanticsNodes().size == 1 } }
        one()
        rule.onNodeWithContentDescription("Show as pictures").performClick()
        one()
        rule.onNodeWithText("broken.jpg").assertIsDisplayed()
        assertEquals(emptyList<String>(), opened)
    }

    @Test fun eachKindOfFileHasItsPreview() {
        fun kind(name: String, mime: String = "application/octet-stream") = previewKind(NativeDocument("1", name, false, 1, 1, mime))
        assertEquals(PreviewKind.IMAGE, kind("a.HEIC")); assertEquals(PreviewKind.VIDEO, kind("a.mp4")); assertEquals(PreviewKind.AUDIO, kind("a.mp3"))
        assertEquals(PreviewKind.PDF, kind("a.pdf")); assertEquals(PreviewKind.TEXT, kind("a.md")); assertEquals(PreviewKind.TEXT, kind("a", "text/plain"))
        assertNull(kind("a.docx")); assertNull(kind("a.zip"))
    }
}
