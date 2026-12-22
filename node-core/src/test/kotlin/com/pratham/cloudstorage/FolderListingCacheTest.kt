package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Test

/** A large folder's pages come from one read; any change through the node drops what was kept. */
class FolderListingCacheTest {
    private var now = 0L
    private var reads = 0
    private val cache = FolderListingCache(ttlMillis = 8_000, clock = { now })
    private fun entry(name: String) = HostEntry(id = name, name = name, mimeType = "image/jpeg", isDirectory = false, size = 1, lastModified = 1)
    private fun read(folder: String): List<HostEntry> { reads++; return listOf(entry("$folder-$reads")) }

    @Test fun pagesOfOneFolderShareOneRead() {
        repeat(34) { cache.list("camera", ::read) }
        assertEquals(1, reads)
    }

    @Test fun aKeptListingExpires() {
        cache.list("camera", ::read); now += 8_001; cache.list("camera", ::read)
        assertEquals(2, reads)
    }

    @Test fun anyChangeDropsKeptListings() {
        cache.list("camera", ::read)
        cache.changeStarted(); cache.changeFinished()
        assertEquals("camera-2", cache.list("camera", ::read).single().name)
    }

    @Test fun aListingReadWhileAChangeRunsIsNotKept() {
        cache.changeStarted()
        cache.list("camera", ::read)
        cache.changeFinished()
        cache.list("camera", ::read)
        assertEquals(2, reads)
    }
}
