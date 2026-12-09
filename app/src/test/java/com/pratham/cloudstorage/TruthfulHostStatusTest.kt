package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** S09: the native UI must not fabricate a Connected state or unconditional security claims. */
class TruthfulHostStatusTest {
    @Test fun `online is shown only when the relay tunnel is connected`() {
        assertEquals(HostReachability.REACHABLE, hostStatusText(true, false, "Connected").reachability)
        assertEquals("ONLINE", hostStatusText(true, false, "Connected").badge)
        for (status in listOf("Connecting", "Reconnecting", "Error", "Offline")) {
            val text = hostStatusText(true, false, status)
            assertNotEquals(status, "ONLINE", text.badge)
            assertFalse(status, text.line.contains("READY TO CONNECT") || text.line.startsWith("ONLINE"))
        }
        assertEquals(HostReachability.RELAY_ERROR, hostStatusText(true, false, "Error").reachability)
        assertEquals(HostReachability.LOCAL_ONLY, hostStatusText(true, false, "Offline").reachability)
        assertEquals(HostReachability.OFFLINE, hostStatusText(false, false, "Connected").reachability)
        assertEquals(HostReachability.STARTING, hostStatusText(false, true, "Offline").reachability)
    }

    @Test fun `storage folder label shows the chosen folder, never a placeholder path`() {
        assertEquals("RelayTest", storageFolderLabel("primary:RelayTest"))
        assertEquals("Docs/Share", storageFolderLabel("primary:Docs/Share"))
        assertEquals("No storage folder selected", storageFolderLabel(null))
        assertEquals("No storage folder selected", storageFolderLabel("  "))
    }

    @Test fun `native V2 screens carry no fabricated status or absolute security claims`() {
        val screens = File("src/main/java/com/pratham/cloudstorage/ui_v2").walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue(screens.isNotEmpty())
        val banned = listOf("PROTECTED & SECURE", "0 CONNECTED", "READY TO CONNECT", "/storage/emulated/0/SecureVault",
            "end-to-end", "military-grade", "zero-knowledge", "100% secure")
        for (file in screens) {
            val text = file.readText()
            for (phrase in banned) assertFalse("${file.name} contains \"$phrase\"", text.contains(phrase, ignoreCase = true))
        }
    }
}
