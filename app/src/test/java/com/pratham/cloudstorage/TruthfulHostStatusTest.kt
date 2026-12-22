package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** S09: the native UI must not fabricate a Connected state or unconditional security claims. */
class TruthfulHostStatusTest {
    @Test fun `online is shown only when the relay tunnel is connected`() {
        assertEquals(HostReachability.REACHABLE, hostStatusText(true, false, "Connected").reachability)
        assertEquals("On", hostStatusText(true, false, "Connected").badge)
        assertTrue(hostStatusText(true, false, "Connected").line.contains("Your cloud is on"))
        for (status in listOf("Connecting", "Reconnecting", "Error", "Offline")) {
            val text = hostStatusText(true, false, status)
            assertNotEquals(status, "On", text.badge)
            assertFalse(status, text.line.contains("is on", ignoreCase = true) || text.line.contains("any browser", ignoreCase = true))
        }
        assertEquals(HostReachability.RELAY_ERROR, hostStatusText(true, false, "Error").reachability)
        assertEquals(HostReachability.LOCAL_ONLY, hostStatusText(true, false, "Offline").reachability)
        assertEquals(HostReachability.OFFLINE, hostStatusText(false, false, "Connected").reachability)
        assertFalse(hostStatusText(false, false, "Connected").line.contains("is on"))
        assertEquals(HostReachability.STARTING, hostStatusText(false, true, "Offline").reachability)
    }

    @Test fun `notification wording follows the same state as Home`() {
        assertEquals("Your cloud is on. Open it from any browser.", hostStatusText(true, false, "Connected").notification)
        for (status in listOf("Connecting", "Reconnecting", "Error", "Offline")) {
            val n = hostStatusText(true, false, status).notification
            assertFalse(status, n.contains("is on", ignoreCase = true) || n.contains("any browser", ignoreCase = true))
        }
    }

    @Test fun `status wording is plain (P1)`() {
        val all = listOf(true to false, false to true, false to false).flatMap { (running, starting) ->
            listOf("Connected", "Connecting", "Reconnecting", "Error", "Offline").map { hostStatusText(running, starting, it) }
        }
        val banned = Regex("\\b(node|host|relay|tunnel|server|console|remote access)\\b", RegexOption.IGNORE_CASE)
        for (t in all) for (text in listOf(t.badge, t.line, t.notification)) {
            assertFalse(text, banned.containsMatchIn(text))
            assertFalse(text, Regex("[A-Z]{4,}").containsMatchIn(text))
        }
    }

    @Test fun `transfer progress caption never fakes a percentage or success`() {
        assertEquals("In progress · size unknown", transferProgressCaption(500, -1))
        // All bytes in but not yet confirmed saved: still 99%, never 100% or "done".
        assertEquals("99% done", transferProgressCaption(100, 100))
        assertEquals("50% done", transferProgressCaption(50, 100))
        assertEquals("99% done", transferProgressCaption(999, 1000))
        assertEquals("0% done", transferProgressCaption(0, 1000))
    }

    @Test fun `storage folder label shows the chosen folder, never a placeholder path`() {
        assertEquals("RelayTest", storageFolderLabel("primary:RelayTest"))
        assertEquals("Docs/Share", storageFolderLabel("primary:Docs/Share"))
        assertEquals("No folder chosen yet", storageFolderLabel(null))
        assertEquals("No folder chosen yet", storageFolderLabel("  "))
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
