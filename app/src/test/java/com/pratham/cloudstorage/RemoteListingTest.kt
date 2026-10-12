package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test

class RemoteListingTest {
    private fun response(path: String = "/Common/note.txt", offset: Int = 0, more: Boolean = false, total: Int = 1) =
        """{"items":[{"name":"note.txt","path":"$path","isDirectory":false,"size":4}],"total":$total,"offset":$offset,"hasMore":$more}""".toByteArray()

    @Test fun `reads real envelope and canonical child instead of obsolete bare array`() {
        val page = RemoteListing.parse(response(more = true, total = 2), CanonicalStoragePath.parse("Common"), 0)
        assertEquals("Common/note.txt", page.items.single().path)
        assertEquals(4L, page.items.single().size)
        assertTrue(page.hasMore)
    }

    @Test fun `empty successful folder differs from malformed or missing response`() {
        val page = RemoteListing.parse("""{"items":[],"offset":0,"total":0,"hasMore":false}""".toByteArray(), CanonicalStoragePath.parse(""), 0)
        assertTrue(page.items.isEmpty())
        assertFalse(page.hasMore)
        for (body in listOf("[]", "{}", """{"items":[],"offset":0,"total":1,"hasMore":true}""")) {
            assertTrue(runCatching { RemoteListing.parse(body.toByteArray(), CanonicalStoragePath.parse(""), 0) }.isFailure)
        }
    }

    @Test fun `rejects sibling paths stale pages and understated continuation`() {
        val parent = CanonicalStoragePath.parse("Common")
        for (body in listOf(response(path = "/Private/note.txt"), response(offset = 2), response(total = 2), response(total = 10_001))) {
            assertTrue(runCatching { RemoteListing.parse(body, parent, 0) }.isFailure)
        }
    }
}
