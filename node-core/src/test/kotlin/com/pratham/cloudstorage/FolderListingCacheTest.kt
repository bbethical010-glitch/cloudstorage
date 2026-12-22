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

    @Test fun aFolderIsFoundOnceForAllItsPages() {
        var finds = 0
        val find = { path: String -> finds++; if (path == "/missing") null else "id-$finds" }
        repeat(6) { assertEquals("id-1", cache.folderId("/camera/trip", find)) }
        assertEquals(1, finds)
        // Moved, renamed or deleted through the node: looked up again.
        cache.changeStarted(); assertEquals("id-2", cache.folderId("/camera/trip", find)); cache.changeFinished()
        assertEquals("id-3", cache.folderId("/camera/trip", find))
        now += 8_001; assertEquals("id-4", cache.folderId("/camera/trip", find))
        // A folder that isn't there is asked for every time: it may be made at any moment.
        repeat(2) { assertEquals(null, cache.folderId("/missing", find)) }
        assertEquals(6, finds)
    }
}
