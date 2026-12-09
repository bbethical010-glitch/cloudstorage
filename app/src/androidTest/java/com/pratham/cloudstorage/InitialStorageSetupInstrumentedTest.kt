package com.pratham.cloudstorage

import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.pratham.cloudstorage.ui_v2.screens.InitialStorageSetupSheetV2
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Verifies the real V2 setup sheet sends the username that the user entered. */
class InitialStorageSetupInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun ownerSetupSubmitsEnteredUsernameInsteadOfHardcodedOwner() {
        var submittedUsername: String? = null
        var completed = false

        compose.setContent {
            InitialStorageSetupSheetV2(
                folderUri = Uri.parse("content://test/cloud-test"),
                hasPasswordSet = false,
                onSelectFolder = {},
                onSetPassword = { username, _ -> submittedUsername = username },
                onComplete = { completed = true }
            )
        }

        compose.onNodeWithText("Username").performTextInput("alice")
        compose.onNodeWithText("Password (min 8 characters)").performTextInput("test-owner-password")
        compose.onNodeWithText("Confirm Password").performTextInput("test-owner-password")
        // The sheet scrolls; on small screens (CI emulator) the button starts below the fold.
        compose.onNodeWithText("COMPLETE SETUP & START").performScrollTo().performClick()

        compose.runOnIdle {
            assertEquals("alice", submittedUsername)
            assertEquals(true, completed)
        }
    }
}
