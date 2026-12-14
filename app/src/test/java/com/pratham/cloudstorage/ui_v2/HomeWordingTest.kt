package com.pratham.cloudstorage.ui_v2

import com.pratham.cloudstorage.AuditAction
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.AuditStatus
import com.pratham.cloudstorage.ui_v2.screens.homeLabel
import com.pratham.cloudstorage.ui_v2.screens.inviteDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HomeWordingTest {
    private val banned = Regex("\\b(node|host|server|relay|tunnel|endpoint|peer|console|credentials?|authenticate)\\b", RegexOption.IGNORE_CASE)

    @Test fun everyActivityLabelIsPlain() {
        AuditAction.entries.forEach { action ->
            val label = AuditEvent(actor = "owner", action = action, path = "Docs/a.txt", sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS).homeLabel().second
            assertFalse("$action: $label", banned.containsMatchIn(label))
            assertFalse("$action is ALL CAPS: $label", label.length > 3 && label == label.uppercase())
        }
        assertEquals("Added a.txt", AuditEvent(actor = "o", action = AuditAction.FILE_UPLOAD, path = "Docs/a.txt", sizeBytes = 1, durationMs = 1, status = AuditStatus.SUCCESS).homeLabel().second)
    }

    @Test fun inviteDurationsReadNaturally() {
        assertEquals("1 hour", inviteDuration(1))
        assertEquals("6 hours", inviteDuration(6))
        assertEquals("1 day", inviteDuration(24))
        assertEquals("30 days", inviteDuration(720))
        assertEquals("30 hours", inviteDuration(30))
    }
}
