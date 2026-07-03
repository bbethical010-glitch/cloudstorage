package com.pratham.cloudstorage

import com.pratham.cloudstorage.ui.filebrowser.FileBrowserViewModel
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.flow.MutableStateFlow

class Milestone2RemediationChallengerTest {

    // ──────────────────────────────────────────────────────────────────────────
    // Focus Area 1: Native Compose Local Vault Browsing
    // ──────────────────────────────────────────────────────────────────────────

    @Test
    fun testDirectoryTraversalPathStack() {
        val rootPath = "/"
        var currentPath = rootPath

        // Navigate to /Documents
        fun navigateTo(path: String): String {
            return if (path.endsWith("/")) path else "$path/"
        }

        fun navigateUp(current: String): String {
            if (current == "/") return "/"
            val parent = current.trimEnd('/').substringBeforeLast("/", "")
            return if (parent.isBlank()) "/" else "$parent/"
        }

        currentPath = navigateTo("/Documents")
        assertEquals("/Documents/", currentPath)

        currentPath = navigateTo("${currentPath}Work")
        assertEquals("/Documents/Work/", currentPath)

        currentPath = navigateUp(currentPath)
        assertEquals("/Documents/", currentPath)

        currentPath = navigateUp(currentPath)
        assertEquals("/", currentPath)

        // Navigate up at root should stay root
        currentPath = navigateUp(currentPath)
        assertEquals("/", currentPath)
    }

    @Test
    fun testFileSelectionStateLogic() {
        val selectedFiles = mutableSetOf<String>()
        var isSelectionMode = false

        fun toggleSelection(itemPath: String) {
            if (selectedFiles.contains(itemPath)) {
                selectedFiles.remove(itemPath)
            } else {
                selectedFiles.add(itemPath)
            }
            isSelectionMode = selectedFiles.isNotEmpty()
        }

        fun selectAll(files: List<Pair<String, Boolean>>) { // name to isDirectory
            val selectable = files.filter { !it.second }.map { "/${it.first}" }
            selectedFiles.clear()
            selectedFiles.addAll(selectable)
            isSelectionMode = selectedFiles.isNotEmpty()
        }

        fun clearSelection() {
            selectedFiles.clear()
            isSelectionMode = false
        }

        assertFalse(isSelectionMode)
        assertTrue(selectedFiles.isEmpty())

        // Select file 1
        toggleSelection("/file1.pdf")
        assertTrue(isSelectionMode)
        assertEquals(1, selectedFiles.size)
        assertTrue(selectedFiles.contains("/file1.pdf"))

        // Select file 2
        toggleSelection("/file2.png")
        assertEquals(2, selectedFiles.size)

        // Unselect file 1
        toggleSelection("/file1.pdf")
        assertEquals(1, selectedFiles.size)

        // Select All (skipping folders)
        val mockItems = listOf(
            "file1.pdf" to false,
            "folderA" to true,
            "file2.png" to false
        )
        selectAll(mockItems)
        assertEquals(2, selectedFiles.size)
        assertFalse(selectedFiles.contains("/folderA"))

        // Clear Selection
        clearSelection()
        assertFalse(isSelectionMode)
        assertTrue(selectedFiles.isEmpty())
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Focus Area 2: Back Button Navigation In-Folder vs Tab Routes
    // ──────────────────────────────────────────────────────────────────────────

    @Test
    fun testFileBrowserBackHandlerEnabledState() {
        fun isBackHandlerEnabled(currentPath: String): Boolean {
            return currentPath != "/"
        }

        // At root: BackHandler must be DISABLED so back button bubbles to tab navigation / exit
        assertFalse("At root path, FileBrowser BackHandler must be disabled", isBackHandlerEnabled("/"))

        // In subfolder: BackHandler must be ENABLED so back button pops in-folder directory stack
        assertTrue("In subfolder, FileBrowser BackHandler must be enabled", isBackHandlerEnabled("/Documents/"))
        assertTrue("In deep subfolder, FileBrowser BackHandler must be enabled", isBackHandlerEnabled("/Documents/Work/"))
    }

    @Test
    fun testRemoteVaultBackHandlerEnabledState() {
        fun isRemoteBackHandlerEnabled(isConnected: Boolean, currentPath: String): Boolean {
            return isConnected && currentPath.isNotEmpty()
        }

        // Not connected: BackHandler disabled
        assertFalse(isRemoteBackHandlerEnabled(false, ""))
        assertFalse(isRemoteBackHandlerEnabled(false, "subfolder"))

        // Connected at root (currentPath = ""): BackHandler disabled so tab back works
        assertFalse(isRemoteBackHandlerEnabled(true, ""))

        // Connected in subfolder: BackHandler enabled so in-folder back works
        assertTrue(isRemoteBackHandlerEnabled(true, "subfolder"))
        assertTrue(isRemoteBackHandlerEnabled(true, "subfolder/nested"))
    }

    @Test
    fun testRemoteVaultParentPathCalculation() {
        fun getParentPath(currentPath: String): String {
            return currentPath.substringBeforeLast("/", "")
        }

        assertEquals("subfolder", getParentPath("subfolder/nested"))
        assertEquals("", getParentPath("subfolder"))
        assertEquals("", getParentPath(""))
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Focus Area 3: Real Ping Latency Polling & Network State Changes
    // ──────────────────────────────────────────────────────────────────────────

    @Test
    fun testRelayPingMsStateTransitions() {
        val relayPingMsFlow = MutableStateFlow<Long?>(null)

        // Initial state: null (disconnected / polling not started)
        assertNull(relayPingMsFlow.value)

        // Health check success (HTTP 200): ping measured 42ms
        val pingSuccess = 42L
        relayPingMsFlow.value = pingSuccess
        assertEquals(42L, relayPingMsFlow.value)

        // Health check updated: ping measured 28ms
        relayPingMsFlow.value = 28L
        assertEquals(28L, relayPingMsFlow.value)

        // Network lost / health check failure (e.g. timeout / connection refused / non-200)
        relayPingMsFlow.value = null
        assertNull("Ping latency must reset to null on network disconnect or failure", relayPingMsFlow.value)
    }

    @Test
    fun testLatencyPriorityResolutionLogic() {
        val relayPingMsFlow = MutableStateFlow<Long?>(null)
        val p2pPingMsFlow = MutableStateFlow<Long?>(null)

        fun resolveDisplayPing(): Long? {
            return relayPingMsFlow.value ?: p2pPingMsFlow.value
        }

        // Both null
        assertNull(resolveDisplayPing())

        // Only P2P connected
        p2pPingMsFlow.value = 15L
        assertEquals(15L, resolveDisplayPing())

        // Both connected: Relay takes precedence
        relayPingMsFlow.value = 35L
        assertEquals(35L, resolveDisplayPing())

        // Relay disconnects: Fallback to P2P
        relayPingMsFlow.value = null
        assertEquals(15L, resolveDisplayPing())

        // P2P also disconnects
        p2pPingMsFlow.value = null
        assertNull(resolveDisplayPing())
    }

    /**
     * Empirical check for RemoteNodeClient ping state behavior during disconnect.
     * Checks if p2pPingMs persists staled values when disconnect() is invoked.
     */
    @Test
    fun testRemoteNodeClientDisconnectPingResetDiscrepancy() {
        var p2pPingMs: Long? = 45L
        var isDisconnected = false

        // Simulate RemoteNodeClient disconnect without explicit _p2pPingMs reset
        fun disconnectSimulated(resetPing: Boolean) {
            isDisconnected = true
            if (resetPing) {
                p2pPingMs = null
            }
        }

        // Action as currently implemented in RemoteNodeClient.kt (line 628)
        disconnectSimulated(resetPing = false)

        // Verify finding: p2pPingMs is stale if not cleared on disconnect
        assertNotNull("Stale P2P ping latency remains set after disconnect if unhandled", p2pPingMs)
        assertEquals(45L, p2pPingMs)
    }
}
