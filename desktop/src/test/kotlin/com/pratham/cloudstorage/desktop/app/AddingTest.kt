package com.pratham.cloudstorage.desktop.app

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 40 files added at once are one row that says how far they all are. */
class AddingTest {
    @Test fun `one total for many files, and a steady time left`() {
        val adding = Adding(); assertFalse(adding.many)
        val batch = adding.begin(40, 400_000_000); assertTrue(adding.many)
        var at = 0L
        assertEquals("0 of 40 files · 0 bytes of 400 MB", adding.row(0, at).size)
        repeat(12) { at += 1000; adding.row(9_000_000, at); adding.oneDone(10_000_000) }
        val row = adding.row(0, at)
        assertEquals("Adding 40 files", row.name); assertEquals("12 of 40 files · 120 MB of 400 MB", row.size); assertEquals(30, row.percent); assertEquals(28, row.files)
        assertTrue(row.speed in 9_000_000..11_000_000, "${row.speed}"); assertEquals("less than a minute left", row.left)

        // More files dropped meanwhile join them.
        val more = adding.begin(10, 100_000_000)
        assertEquals("12 of 50 files · 120 MB of 500 MB", adding.row(0, at).size)
        adding.end(more); assertTrue(adding.many)
        adding.stop(); assertTrue(batch.stopped); assertEquals("Stopping", adding.row(0, at).left); assertFalse(adding.row(0, at).canStop)
        adding.end(batch); assertFalse(adding.many)
    }

    @Test fun `the total never goes back between two files`() {
        val adding = Adding(); adding.begin(2, 200)
        assertEquals(45, adding.row(90, 0).percent); assertEquals(45, adding.row(0, 300).percent)
        adding.oneDone(100); assertEquals(50, adding.row(0, 600).percent)
    }

    @Test fun `one file is a row of its own`() { val adding = Adding(); adding.begin(1, 5); assertFalse(adding.many) }
}
