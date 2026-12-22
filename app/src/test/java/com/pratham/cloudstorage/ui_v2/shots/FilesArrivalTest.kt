package com.pratham.cloudstorage.ui_v2.shots

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.NativeDocument
import com.pratham.cloudstorage.NativeFileEntry
import com.pratham.cloudstorage.NativeFilesState
import com.pratham.cloudstorage.NativeFolder
import com.pratham.cloudstorage.ui_v2.screens.FilesScreenV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A file that arrives while Files is open must be seen, and must not move the list under someone reading it. Opt-in: -PgraphiteShots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h900dp-xxhdpi")
class FilesArrivalTest {
    @get:Rule(order = 0) val still = StillAnimations()
    @get:Rule(order = 1) val rule = createComposeRule()

    private val root = CanonicalStoragePath.parse("")
    private fun files(vararg names: String) = NativeFilesState(folder = NativeFolder(root, NativeDocument("root", "Drive", true),
        names.map { NativeFileEntry(root.child(it), NativeDocument(it, it, false, 10, 1)) }))
    private val before = Array(60) { "m%02d.txt".format(it) }
    private var state by mutableStateOf(files(*before))

    private fun show() {
        rule.setContent {
            EnablitThemeV2(themeMode = ThemeMode.LIGHT) {
                FilesScreenV2(state, Uri.parse("content://test/tree/d"), {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {})
            }
        }
        rule.waitForIdle()
    }

    @Test fun atTheTopANewFirstFileIsInView() {
        show()
        state = files("a-new.txt", *before)
        rule.waitForIdle()
        rule.onNodeWithText("a-new.txt").assertIsDisplayed()
    }

    @Test fun furtherDownTheListStaysPut() {
        show()
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(30)
        rule.onNodeWithText("m30.txt").assertIsDisplayed()
        state = files("a-new.txt", *before)
        rule.waitForIdle()
        rule.onNodeWithText("m30.txt").assertIsDisplayed()
        rule.onNodeWithText("a-new.txt").assertDoesNotExist()
    }
}
