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

    @Test fun `notification wording follows the same state as Home`() {
        assertEquals("Online — reachable from your browser", hostStatusText(true, false, "Connected").notification)
        for (status in listOf("Connecting", "Reconnecting", "Error", "Offline")) {
            assertFalse(status, hostStatusText(true, false, status).notification.startsWith("Online"))
        }
    }

    @Test fun `transfer progress caption never fakes a percentage or success`() {
        assertEquals("IN PROGRESS • SIZE UNKNOWN", transferProgressCaption(500, -1))
        assertEquals("AWAITING COMPLETION CONFIRMATION", transferProgressCaption(100, 100))
        assertEquals("50% IN PROGRESS", transferProgressCaption(50, 100))
        assertEquals("99% IN PROGRESS", transferProgressCaption(999, 1000))
        assertEquals("0% IN PROGRESS", transferProgressCaption(0, 1000))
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
        val banned = listOf("PROTECTED & SECURE", "0 CONNECTED", "READY TO CONNECT", "COMPLETED TRANSFERS", "DEVICE STATUS", "Enter in laptop browser", "COPY CODE", "684-920", "CONNECT CODE", "/storage/emulated/0/SecureVault",
            "end-to-end", "military-grade", "zero-knowledge", "100% secure")
        for (file in screens) {
            val text = file.readText()
            for (phrase in banned) assertFalse("${file.name} contains \"$phrase\"", text.contains(phrase, ignoreCase = true))
        }
    }
}
