package com.pratham.cloudstorage

import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.pratham.cloudstorage.ui.theme.ESCTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID

/** Real provider + production repository/controller/Compose. Requires an explicitly granted scratch tree. */
class NativeFilesInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test fun providerBackedBrowseCreateRenameOpenDeleteAndErrors() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val raw = InstrumentationRegistry.getArguments().getString("s11_tree_uri")
        // Needs a manually granted disposable SAF tree; skipped (not failed) on CI/unprepared devices.
        org.junit.Assume.assumeTrue("Choose/grant a disposable SAF tree in the host and supply -e s11_tree_uri <tree-uri>", raw != null)
        val tree = Uri.parse(raw!!)
        val resolver = context.contentResolver
        val documents = SafNativeDocuments(resolver, tree)
        val repo = NativeFileRepository(documents) { write ->
            check(resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission && (!write || it.isWritePermission) }) {
                "The host needs a persisted read/write grant for the disposable test tree"
            }
        }
        val root = CanonicalStoragePath.parse("")
        val name = "S11_test_${UUID.randomUUID()}"
        repo.createFolder(root, name)
        val sandbox = repo.list(root).entries.single { it.document.name == name }
        val scoped = object : NativeDocuments by documents { override fun root() = sandbox.document }
        var deny = false
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = NativeFilesController(scope, { NativeFileRepository(scoped) { if (deny) throw SecurityException() } })
        try {
            // Seed actual bytes through the provider, then open through production authorized lookup.
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(tree, sandbox.document.id)
            val file = DocumentsContract.createDocument(resolver, parentUri, "text/plain", "bytes.txt")!!
            val bytes = "Unicode ü exact bytes".toByteArray()
            resolver.openOutputStream(file, "w")!!.use { it.write(bytes) }
            val childRepo = NativeFileRepository(scoped) {}
            val entry = childRepo.list(root).entries.single()
            assertArrayEquals(bytes, resolver.openInputStream(Uri.parse(childRepo.open(entry)))!!.use { it.readBytes() })
            compose.setContent {
                val state by controller.state.collectAsState()
                ESCTheme {
                    NativeFilesContent(state, {}, {}, {}, { controller.refresh() }, controller::up, controller::navigate,
                        controller::select, controller::clearSelection, controller::create, controller::rename, controller::deleteSelected) {}
                }
            }
            compose.runOnIdle { controller.refresh() }
            compose.waitUntil(10_000) { controller.state.value.folder != null }
            compose.onNodeWithText("bytes.txt").assertIsDisplayed()
            compose.onNodeWithText("New Folder").performClick()
            compose.onNodeWithText("Name").performTextInput("新 folder")
            compose.onNodeWithText("Save").performClick()
            compose.waitUntil(10_000) { controller.state.value.folder?.entries?.size == 2 }
            compose.onNodeWithText("新 folder").performClick()
            compose.waitUntil(10_000) { controller.state.value.path.relative == "新 folder" && controller.state.value.folder != null }
            compose.onNodeWithText("This folder is empty").assertIsDisplayed()
            compose.onNodeWithText("Back").performClick()
            compose.waitUntil(10_000) { controller.state.value.path == root && controller.state.value.folder != null }
            compose.onNodeWithContentDescription("Select bytes.txt").performClick()
            compose.onNodeWithText("Rename").performClick()
            compose.onNodeWithText("Name").performTextReplacement("renamed.txt")
            compose.onNodeWithText("Save").performClick()
            compose.waitUntil(10_000) { controller.state.value.folder?.entries?.any { it.document.name == "renamed.txt" } == true }
            compose.onNodeWithContentDescription("Select renamed.txt").performClick()
            compose.onNodeWithText("Delete").performClick()
            compose.onNodeWithText("Cancel").performClick()
            assertEquals(2, childRepo.list(root).entries.size)
            compose.onNodeWithText("Delete").performClick()
            compose.onAllNodesWithText("Delete").onLast().performClick()
            compose.waitUntil(10_000) { controller.state.value.folder?.entries?.size == 1 }
            assertFalse(childRepo.list(root).entries.any { it.document.name == "renamed.txt" })
            compose.runOnIdle { deny = true; controller.refresh() }
            compose.waitUntil(10_000) { controller.state.value.error != null }
            compose.onNodeWithText("Storage access was denied or revoked. Choose the folder again.").assertIsDisplayed()
            assertNull(controller.state.value.folder)
        } finally {
            scope.cancel()
            // Delete only the UUID test folder after re-querying its current provider metadata.
            repo.list(root).entries.singleOrNull { it.document.id == sandbox.document.id }?.let { repo.delete(listOf(it)) }
        }
    }
}
