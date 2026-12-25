package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedFilesTest {
    @Test fun onlyTheVeryFileThatWasSavedIsKnown() {
        val saved = SavedFiles(MemoryStore())
        saved.remember("A", "Trip/a.mov", 10, 5, "here")
        assertEquals("here", saved.placeOf("A", "Trip/a.mov", 10, 5))
        assertNull("another device", saved.placeOf("B", "Trip/a.mov", 10, 5))
        assertNull("another place", saved.placeOf("A", "a.mov", 10, 5))
        assertNull("another size", saved.placeOf("A", "Trip/a.mov", 11, 5))
        assertNull("another time", saved.placeOf("A", "Trip/a.mov", 10, 6))
    }

    @Test fun aFileWithoutATimeIsNeverTakenForAnOldOne() {
        val saved = SavedFiles(MemoryStore())
        saved.remember("A", "a.mov", 10, null, "here"); saved.remember("A", "a.mov", 10, 0, "here")
        assertNull(saved.placeOf("A", "a.mov", 10, null)); assertNull(saved.placeOf("A", "a.mov", 10, 0))
    }
}
