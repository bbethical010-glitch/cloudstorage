package com.pratham.cloudstorage

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.pratham.cloudstorage.ui_v2.screens.UsersScreenV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class UsersInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test fun createLoginDowngradeAndRemoveRealUser() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefsName = "users-ui-test-${UUID.randomUUID()}"
        val prefs = context.keyValueStore(prefsName)
        try {
            NodeSecurity.establishLocalOwner(prefs, "owner", "synthetic owner password")
            val manager = ProfileManager(prefs)
            compose.setContent { EnablitThemeV2 { UsersScreenV2(manager, null, onBack = {}) } }
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Signs in as owner").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Add someone").performScrollTo().assertIsEnabled().performClick()
            compose.onNode(hasSetTextAction() and hasContentDescription("Username")).performScrollTo().performTextInput("alice")
            compose.onNode(hasSetTextAction() and hasContentDescription("Password")).performScrollTo().performTextInput("alice test password")
            compose.onNodeWithText("Manager", substring = false).performScrollTo().performClick()
            compose.onNodeWithText("Save").performClick()
            compose.waitUntil(10_000) { manager.listProfiles().any { it.displayName == "alice" } }
            val token = NodeSecurity.login(prefs, "alice", "alice test password")!!
            assertEquals("MANAGER", (NodeSecurity.sessionStatus(prefs, token) as NodeSecurity.SessionStatus.Valid).record.role)
            compose.onNodeWithContentDescription("Edit alice").performScrollTo().performClick()
            compose.onNodeWithText("Viewer", substring = false).performScrollTo().performClick()
            compose.onNodeWithText("Save").performClick()
            compose.waitUntil(10_000) { manager.listProfiles().any { it.displayName == "alice" && it.role == "VIEWER" } }
            assertTrue(NodeSecurity.sessionStatus(prefs, token) is NodeSecurity.SessionStatus.Invalid)
            assertNotNull(NodeSecurity.login(prefs, "alice", "alice test password"))
            compose.onNodeWithContentDescription("Remove alice").performScrollTo().performClick()
            compose.onNodeWithText("Remove", substring = false).performClick()
            compose.waitUntil(10_000) { manager.listProfiles().none { it.displayName == "alice" } }
            assertNull(NodeSecurity.login(prefs, "alice", "alice test password"))
        } finally { context.deleteSharedPreferences(prefsName) }
    }
}
