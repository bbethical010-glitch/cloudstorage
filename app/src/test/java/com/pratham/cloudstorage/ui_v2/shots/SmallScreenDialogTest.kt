package com.pratham.cloudstorage.ui_v2.shots

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.ProfileManager
import com.pratham.cloudstorage.keyValueStore
import com.pratham.cloudstorage.ui_v2.screens.UsersScreenV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What a small phone has left with its keyboard open: a window's buttons stay in sight, and the rest scrolls. Opt-in: -PgraphiteShots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w320dp-h380dp-xhdpi")
class SmallScreenDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `somebody can be added on a small phone`() {
        val prefs = RuntimeEnvironment.getApplication().keyValueStore("small-screen")
        NodeSecurity.establishLocalOwner(prefs, "owner", "a long enough password")
        val people = ProfileManager(prefs)
        compose.setContent { EnablitThemeV2 { UsersScreenV2(people, null, onBack = {}) } }
        compose.waitUntil(10_000) { runCatching { compose.onNodeWithText("Add someone").assertIsEnabled() }.isSuccess }
        compose.onNodeWithText("Add someone").performScrollTo().performClick()
        compose.onNodeWithText("Save").assertIsDisplayed(); compose.onNodeWithText("Cancel").assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasContentDescription("Username")).performScrollTo().performTextInput("alice")
        compose.onNode(hasSetTextAction() and hasContentDescription("Password")).performScrollTo().performTextInput("another long password")
        compose.onNodeWithText("Manager", substring = false).performScrollTo().performClick()
        compose.onNodeWithText("Save").assertIsDisplayed().performClick()
        compose.waitUntil(10_000) { people.listProfiles().any { it.displayName == "alice" && it.role == "MANAGER" } }
        assertTrue(NodeSecurity.login(prefs, "alice", "another long password") != null)
    }
}
