package com.pratham.cloudstorage.ui_v2

import com.pratham.cloudstorage.NativeDocument
import com.pratham.cloudstorage.NativeFilesErrorKind
import com.pratham.cloudstorage.ui_v2.screens.FilesFilter
import com.pratham.cloudstorage.ui_v2.screens.accepts
import com.pratham.cloudstorage.ui_v2.screens.filesProblem
import com.pratham.cloudstorage.ui_v2.screens.friendlyDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale

class FilesHelpersTest {
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = Calendar.getInstance().apply { set(y, m, d, h, 0, 0) }.timeInMillis
    private val now = at(2026, Calendar.DECEMBER, 15, 9)

    @Test fun daysReadNaturally() {
        assertEquals("Today", friendlyDay(at(2026, Calendar.DECEMBER, 15, 1), now, Locale.UK))
        assertEquals("Yesterday", friendlyDay(at(2026, Calendar.DECEMBER, 14, 23), now, Locale.UK))
        assertEquals("2 Dec", friendlyDay(at(2026, Calendar.DECEMBER, 2), now, Locale.UK))
        assertEquals("1 Jan", friendlyDay(at(2026, Calendar.JANUARY, 1), now, Locale.UK))
        assertEquals("31 Dec 2025", friendlyDay(at(2025, Calendar.DECEMBER, 31), now, Locale.UK))
        // Yesterday across a year boundary.
        assertEquals("Yesterday", friendlyDay(at(2025, Calendar.DECEMBER, 31), at(2026, Calendar.JANUARY, 1, 8), Locale.UK))
        assertEquals("Date unknown", friendlyDay(null, now))
        assertEquals("Date unknown", friendlyDay(0, now))
    }

    @Test fun filtersKeepFoldersAndMatchTypes() {
        val folder = NativeDocument("1", "Photos", directory = true)
        val jpg = NativeDocument("2", "beach.jpg", directory = false, mimeType = "image/jpeg")
        val pdf = NativeDocument("3", "Resume.pdf", directory = false, mimeType = "application/pdf")
        val mp4 = NativeDocument("4", "clip.mp4", directory = false, mimeType = "video/mp4")
        assertTrue(FilesFilter.Photos.accepts(folder))
        assertTrue(FilesFilter.Photos.accepts(jpg)); assertFalse(FilesFilter.Photos.accepts(pdf))
        assertTrue(FilesFilter.Documents.accepts(pdf)); assertFalse(FilesFilter.Documents.accepts(mp4))
        assertTrue(FilesFilter.Photos.accepts(mp4)) // a camera roll holds both
        assertTrue(listOf(folder, jpg, pdf, mp4).all { FilesFilter.All.accepts(it) })
    }

    @Test fun everyFolderProblemIsPlain() {
        val banned = Regex("\\b(node|host|server|relay|tunnel|endpoint|peer|console|SAF|URI|provider)\\b", RegexOption.IGNORE_CASE)
        (NativeFilesErrorKind.entries + listOf(null)).forEach { kind ->
            val p = filesProblem(kind)
            assertFalse("$kind: ${p.title} / ${p.why}", banned.containsMatchIn(p.title + " " + p.why))
        }
    }
}
