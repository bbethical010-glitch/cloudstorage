package com.pratham.cloudstorage.ui_v2

import com.pratham.cloudstorage.AuditAction
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.AuditStatus
import com.pratham.cloudstorage.DriveInfo
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferScope
import com.pratham.cloudstorage.TransferSource
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.ui_v2.copy.deviceRows
import com.pratham.cloudstorage.ui_v2.copy.historyRows
import com.pratham.cloudstorage.ui_v2.files.whenAdded
import com.pratham.cloudstorage.ui_v2.screens.line
import com.pratham.cloudstorage.ui_v2.screens.timeLeft
import com.pratham.cloudstorage.ui_v2.screens.inviteDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeWordingTest {
    private val banned = Regex("\\b(node|host|server|relay|tunnel|endpoint|peer|console|credentials?|authenticate)\\b", RegexOption.IGNORE_CASE)

    private fun event(action: AuditAction, path: String = "Docs/a.txt", actor: String = "Sam", at: Long = NOON, status: AuditStatus = AuditStatus.SUCCESS) =
        AuditEvent(actor = actor, action = action, path = path, sizeBytes = null, durationMs = null, status = status, timestamp = at)

    @Test fun everyLineOfTheHistoryIsPlain() {
        AuditAction.entries.forEach { action ->
            val row = historyRows(listOf(event(action)), "Sam").single()
            listOfNotNull(row.title, row.place).forEach { assertFalse("$action: $it", banned.containsMatchIn(it)) }
            assertTrue("$action: ${row.title}", row.title.startsWith("You "))
        }
        assertEquals("You added a.txt" to "In Docs", historyRows(listOf(event(AuditAction.FILE_UPLOAD)), "Sam").single().let { it.title to it.place })
        assertEquals("Alice opened a.txt", historyRows(listOf(event(AuditAction.FILE_DOWNLOAD, actor = "Alice")), "Sam").single().title)
    }

    @Test fun theHistoryNeverShowsACodeOrNothing() {
        fun row(path: String) = historyRows(listOf(event(AuditAction.FILE_DOWNLOAD, path)), "Sam").single().let { it.title to it.place }
        assertEquals("You opened the whole drive" to null, row("/"))
        assertEquals("You made a link to the whole drive", historyRows(listOf(event(AuditAction.SHARE_CREATED, "/")), "Sam").single().title)
        assertEquals("You opened a private folder" to "In Private", row("Private/3f2a"))
        assertEquals("You opened a.txt" to "In a private folder", row("Private/3f2a/a.txt"))
        assertEquals("You opened a.txt" to "In Docs", row("Private/3f2a/Docs/a.txt"))
    }

    @Test fun manyChangesInARowAreOneLine() {
        val minute = 60_000L
        fun rows(vararg events: AuditEvent) = historyRows(events.toList(), "Sam").map { it.title }
        val upload = List(3000) { event(AuditAction.FILE_UPLOAD, "Trip/$it.jpg", at = NOON - it * 100L) }
        assertEquals(listOf("You added 3000 files"), rows(*upload.toTypedArray()))
        assertEquals("the same file twice is one file", listOf("Alice opened a.txt"), rows(event(AuditAction.FILE_DOWNLOAD, actor = "Alice"), event(AuditAction.FILE_DOWNLOAD, actor = "Alice", at = NOON - minute)))
        assertEquals("someone else's are their own line", listOf("You added a.txt", "Bob added b.txt"), rows(event(AuditAction.FILE_UPLOAD), event(AuditAction.FILE_UPLOAD, "b.txt", "Bob", NOON - minute)))
        assertEquals("hours apart are two lines", 2, rows(event(AuditAction.FILE_UPLOAD), event(AuditAction.FILE_UPLOAD, "b.txt", at = NOON - 180 * minute)).size)
        assertEquals("what didn't work didn't happen", emptyList<String>(), rows(event(AuditAction.FILE_DELETE, status = AuditStatus.entries.first { it != AuditStatus.SUCCESS })))
    }

    @Test fun whatThisPhoneSavedOrSentIsInTheHistoryToo() {
        fun item(id: String, saving: Boolean, source: TransferSource, status: TransferStatus = TransferStatus.COMPLETED) = TransferItem(id, "$id.jpg", 5, 5, saving, NOON, status = status, source = source)
        assertEquals(listOf("You saved in.jpg", "You sent out.jpg"), deviceRows(listOf(item("in", true, TransferSource.OTHER_DEVICE), item("out", false, TransferSource.OTHER_DEVICE),
            item("browser", false, TransferSource.HOST_API), item("half", true, TransferSource.OTHER_DEVICE, TransferStatus.INTERRUPTED))).map { it.title })
        // The computer app says where from, in the same words.
        assertEquals(listOf("You saved in.jpg from Laptop" to "To this computer"), deviceRows(listOf(item("in", true, TransferSource.OTHER_DEVICE).copy(scope = TransferScope(device = "Laptop"))), "this computer").map { it.title to it.place })
    }

    @Test fun timeLeftIsRoundedToWhatPeopleSay() {
        assertEquals(null, timeLeft(1_000, 0)); assertEquals("Less than a minute left", timeLeft(1_000, 1_000)); assertEquals("About a minute left", timeLeft(55, 1))
        assertEquals("About 3 minutes left", timeLeft(170, 1)); assertEquals("About 2 hours left", timeLeft(7_200, 1))
    }

    @Test fun aDriveSaysHowMuchRoomIsLeftAndNothingItDoesNotKnow() {
        val gb = 1_000_000_000L
        assertEquals("87 GB free of 128 GB", DriveInfo("Pen", true, null, 128 * gb, 87 * gb).line())
        assertEquals("Almost full · 3 GB free", DriveInfo("Pen", true, null, 128 * gb, 3 * gb).line())
        assertEquals("Docs/Enablit · 41 GB free", DriveInfo("Phone storage", false, "Docs/Enablit", 128 * gb, 41 * gb).line())
        assertFalse(DriveInfo("Pen", true, null, 0, 0).run { sized || low || line().contains("free") || line().contains("plugged", true) })
    }

    @Test fun newFilesSayMinutesAndOlderOnesTheDay() {
        fun ago(ms: Long) = whenAdded(NOON - ms, NOON)
        assertEquals(listOf("Just now", "5 min ago", "2 h ago", "Yesterday"), listOf(ago(10_000), ago(300_000), ago(7_200_000), ago(86_400_000)))
        assertEquals("Date unknown", whenAdded(null, NOON))
    }

    @Test fun inviteDurationsReadNaturally() {
        assertEquals("1 hour", inviteDuration(1))
        assertEquals("6 hours", inviteDuration(6))
        assertEquals("1 day", inviteDuration(24))
        assertEquals("30 days", inviteDuration(720))
        assertEquals("30 hours", inviteDuration(30))
    }

    private companion object {
        val NOON: Long = java.util.Calendar.getInstance().apply { set(2026, 11, 22, 12, 0, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
    }
}
