package com.pratham.cloudstorage

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Who did what stays known after a restart, and a damaged file never costs more than its damaged lines. */
class HistoryTest {
    @get:Rule val temporary = TemporaryFolder()
    private val file get() = File(temporary.root, "history-v1.jsonl")
    private fun event(path: String) = AuditEvent(actor = "Sam", action = AuditAction.FILE_UPLOAD, path = path, sizeBytes = 5, durationMs = null, status = AuditStatus.SUCCESS)
    private fun journal(keep: Int = 1000) = FileAuditJournal(temporary.root, keep)
    private fun paths(keep: Int = 1000) = journal(keep).load().map { it.path }

    @Before @After fun fresh() = AuditLogger.forget()

    @Test fun nothingIsLeftOnceItIsErasedAndNewThingsAreKeptAgain() {
        AuditLogger.attachJournal(journal())
        AuditLogger.done(AuditAction.FILE_UPLOAD, "a.txt", "Sam"); AuditLogger.erase()
        assertEquals(emptyList<AuditEvent>(), AuditLogger.history.value); assertEquals(false, file.exists())
        AuditLogger.done(AuditAction.FILE_UPLOAD, "b.txt", "Sam"); AuditLogger.forget()
        assertEquals(listOf("b.txt"), paths())
    }

    @Test fun aRestartBringsTheHistoryBackNewestFirst() {
        AuditLogger.attachJournal(journal())
        AuditLogger.done(AuditAction.FILE_UPLOAD, "a.txt", "Sam", 5); AuditLogger.done(AuditAction.FILE_MOVE, "Docs/a.txt", "Bob")
        AuditLogger.forget()
        assertEquals(emptyList<AuditEvent>(), AuditLogger.history.value)
        AuditLogger.attachJournal(journal())
        AuditLogger.done(AuditAction.FILE_DELETE, "Docs/a.txt", "Sam") // Before or after the old ones are read: it stays the newest.
        val end = System.currentTimeMillis() + 5_000
        while (AuditLogger.history.value.size < 3 && System.currentTimeMillis() < end) Thread.sleep(5)
        assertEquals(listOf(AuditAction.FILE_DELETE, AuditAction.FILE_MOVE, AuditAction.FILE_UPLOAD), AuditLogger.history.value.map { it.action })
        assertEquals(listOf("Sam", "Bob", "Sam"), AuditLogger.history.value.map { it.actor })
    }

    @Test fun damagedLinesAreLeftOutAndTheRestStays() {
        journal().apply { append(event("one.txt")); append(event("two.txt")) }
        val whole = file.readText()
        file.writeText(whole.lines()[0] + "\n{\"id\":\"x\",\"actor\":\"Sam\",\"action\":\"FROM_A_NEWER_VERSION\",\"path\":\"p\",\"status\":\"SUCCESS\"}\n{}\nnot json\n" + whole.lines()[1] + "\n" + whole.take(40))
        assertEquals(listOf("one.txt", "two.txt"), paths())
        journal().apply { load(); append(event("three.txt")) }
        assertEquals("the cut line doesn't swallow the next one", listOf("one.txt", "two.txt", "three.txt"), paths())
    }

    @Test fun theFileDoesNotGrowForEver() {
        journal(10).apply { repeat(95) { append(event("$it")) } }
        assert(file.readLines().size <= 20) { "${file.readLines().size} lines" }
        assertEquals((85..94).map { "$it" }, paths(10))
    }

    @Test fun memoryKeepsTheNewestOnly() {
        repeat(AuditLogger.MAX_EVENTS + 5) { AuditLogger.done(AuditAction.FILE_UPLOAD, "$it", "Sam") }
        assertEquals(AuditLogger.MAX_EVENTS, AuditLogger.history.value.size)
        assertEquals("${AuditLogger.MAX_EVENTS + 4}", AuditLogger.history.value.first().path)
    }

    @Test fun playingAVideoIsOneOpening() {
        repeat(5) { AuditLogger.played("a.mp4", "Alice", 9) }; AuditLogger.played("a.mp4", "Bob", 9); AuditLogger.played("b.mp4", "Alice", 9)
        assertEquals(listOf("Alice b.mp4", "Bob a.mp4", "Alice a.mp4"), AuditLogger.history.value.map { "${it.actor} ${it.path}" })
    }

    @Test fun favoritesFollowWhatIsRenamedOrMoved() {
        val prefs = MemoryStore(); val store = FavoritesStore(prefs) { 1 }
        listOf("Photos", "Photos/beach.jpg", "Photos 2/x.jpg", "cv.pdf").forEach { store.add("sam", it) }; store.add("bob", "Photos")
        store.moved("sam", "Photos", "Old/Pictures")
        assertEquals(listOf("cv.pdf", "Photos 2/x.jpg", "Old/Pictures/beach.jpg", "Old/Pictures"), FavoritesStore(prefs).list("sam").map { it.path })
        store.moved("sam", "cv.pdf", "Old/Pictures")
        assertEquals("one place, one favorite", listOf("Old/Pictures", "Photos 2/x.jpg", "Old/Pictures/beach.jpg"), store.list("sam").map { it.path })
        assertEquals(listOf("Photos"), store.list("bob").map { it.path })
    }
}
