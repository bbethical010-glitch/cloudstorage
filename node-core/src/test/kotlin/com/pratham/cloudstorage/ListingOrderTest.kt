package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Test

/** The console shows a folder in pages, so its order must be the same however the drive reports it. */
class ListingOrderTest {
    private fun entry(name: String, folder: Boolean = false) = HostEntry(id = name, name = name, mimeType = null, isDirectory = folder, size = 1, lastModified = 1)

    @Test fun foldersComeFirstThenNamesWithoutRegardToCase() {
        val drive = listOf(entry("b.jpg"), entry("Zoo", true), entry("A.jpg"), entry("apps", true), entry("a.jpg"), entry("C.jpg"))
        val expected = listOf("apps", "Zoo", "A.jpg", "a.jpg", "b.jpg", "C.jpg")
        assertEquals(expected, drive.sortedWith(LISTING_ORDER).map { it.name })
        assertEquals(expected, drive.reversed().sortedWith(LISTING_ORDER).map { it.name })
    }
}
