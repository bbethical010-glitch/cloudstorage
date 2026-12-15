package com.pratham.cloudstorage

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.pratham.cloudstorage.ui_v2.screens.SetupFlowV2
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Verifies the real setup flow sends the username the person typed and only moves on once the account exists. */
class InitialStorageSetupInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun ownerSetupSubmitsEnteredUsernameInsteadOfHardcodedOwner() {
        var submittedUsername: String? = null
        var completed = false

        compose.setContent {
            var hasPassword by remember { mutableStateOf(false) }
            SetupFlowV2(
                folderUri = Uri.parse("content://test/cloud-test"),
                hasPasswordSet = hasPassword,
                onSelectFolder = {},
                onSetPassword = { username, _ -> submittedUsername = username; hasPassword = true },
                onComplete = { completed = true },
                isNodeRunning = true,
            )
        }

        compose.onNodeWithText("Let's go").performScrollTo().performClick()
        compose.onNodeWithText("Next").performScrollTo().performClick() // folder already chosen
        compose.onNodeWithText("Next").performScrollTo().assertIsNotEnabled() // nothing typed yet
        compose.onNode(hasSetTextAction() and hasContentDescription("Your name")).performTextInput("alice")
        compose.onNode(hasSetTextAction() and hasContentDescription("Password")).performTextInput("test-owner-password")
        compose.onNode(hasSetTextAction() and hasContentDescription("Type it again")).performTextInput("test-owner-password")
        compose.onNodeWithText("Next").performScrollTo().performClick()
        compose.onNodeWithText("I'll do this later").performScrollTo().performClick() // keep it awake
        compose.onNodeWithText("Go on without waiting").performScrollTo().performClick() // already on
        compose.onNodeWithText("I'll do it later").performScrollTo().performClick() // laptop step

        compose.runOnIdle {
            assertEquals("alice", submittedUsername)
            assertEquals(true, completed)
        }
    }
}
