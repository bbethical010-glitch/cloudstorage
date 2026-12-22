package com.pratham.cloudstorage.ui_v2

import com.pratham.cloudstorage.BuildConfig
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.VaultPathPolicy
import com.pratham.cloudstorage.VaultRole
import com.pratham.cloudstorage.ui_v2.screens.plainDescription
import com.pratham.cloudstorage.ui_v2.screens.plainLabel
import com.pratham.cloudstorage.ui_v2.screens.remoteRelayAddress
import com.pratham.cloudstorage.ui_v2.screens.userEditorValid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class G3fWordingTest {
    private val banned = Regex("\\b(node|host|server|relay|tunnel|endpoint|peer|console|credentials?|authenticate)\\b", RegexOption.IGNORE_CASE)

    @Test fun transferWordsArePlainAndNeverClaimDoneEarly() {
        TransferStatus.entries.forEach { s ->
            listOf(true, false).forEach { down -> assertFalse("$s", banned.containsMatchIn(s.plainLabel(down))) }
        }
        // S12: only a confirmed completion reads "Done".
        TransferStatus.entries.filter { it != TransferStatus.COMPLETED }.forEach { assertNotEquals("Done", it.plainLabel(false)) }
        assertEquals("Uploading", TransferStatus.ACTIVE.plainLabel(false))
        assertEquals("Downloading", TransferStatus.ACTIVE.plainLabel(true))
        // A moving file reads only Uploading/Downloading, through the waits between chunks and the final check.
        listOf(TransferStatus.WAITING, TransferStatus.VERIFYING).forEach {
            assertEquals("Uploading", it.plainLabel(false)); assertEquals("Downloading", it.plainLabel(true))
        }
    }

    @Test fun roleWordsArePlain() {
        VaultRole.all.forEach { assertFalse("$it", banned.containsMatchIn(it.plainDescription())) }
    }

    @Test fun vaultMessagesArePlain() {
        assertFalse(banned.containsMatchIn(VaultPathPolicy.NATIVE_WRITE_MESSAGE))
        assertFalse(banned.containsMatchIn(VaultPathPolicy.NATIVE_OPEN_MESSAGE))
    }

    @Test fun userEditorKeepsTheOldRules() {
        assertTrue(userEditorValid("alice", "12345678", needsPassword = true))
        assertFalse(userEditorValid("alice", "1234567", needsPassword = true))
        assertFalse(userEditorValid("alice", "", needsPassword = true))
        assertTrue(userEditorValid("alice", "", needsPassword = false))   // editing keeps the old password
        assertFalse(userEditorValid("", "12345678", needsPassword = true))
        assertFalse(userEditorValid("a".repeat(65), "12345678", needsPassword = true))
        assertFalse(userEditorValid("al\u0000ice", "12345678", needsPassword = true))
        assertFalse(userEditorValid("alice", "x".repeat(1025), needsPassword = true))
    }

    @Test fun anotherPhoneUsesTheConfiguredAddress() {
        assertEquals("https://my.example", remoteRelayAddress(" https://my.example "))
        assertEquals(BuildConfig.RELAY_BASE_URL, remoteRelayAddress(""))
    }
}
