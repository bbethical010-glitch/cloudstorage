package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test

class ScopedSearchIndexTest {
    data class Document(val name: String, val children: List<Document>? = null)
    private fun collect(root: Document) = ScopedSearchIndex.collect(root, { it.children.orEmpty() }, { it.name }, { it.children != null }) { file, path ->
        IndexEntry(file.name, path, "text/plain", 20, 100, file.name.substringAfterLast('.', ""))
    }
    @Test fun `opaque provider documents retain private ancestor paths rather than basename guesses`() {
        val root = Document("selected-root", listOf(
            Document("Common", listOf(Document("ok.txt"))),
            Document("Private", listOf(Document("other", listOf(Document("secret.txt")))))
        ))
        val index = collect(root)
        assertEquals(listOf("Common/ok.txt", "Private/other/secret.txt"), index.map { it.path })
        val (matches, count) = ScopedSearchIndex.search(index, SearchQuery(nameContains = "secret")) { StorageAccessPolicy.canAccess("EDITOR", "caller", it) }
        assertTrue(matches.isEmpty()); assertEquals(0, count)
    }
    @Test fun `authorization precedes search filters counts and pagination and preserves own workspace`() {
        val index = collect(Document("root", listOf(
            Document("Private", listOf(Document("other", listOf(Document("secret.txt"))), Document("caller", listOf(Document("own.txt"))))),
            Document("Common", listOf(Document("ok.txt"))), Document(".partial_upload")
        )))
        val allowed: (String)->Boolean = { StorageAccessPolicy.canAccess("MANAGER", "caller", it) }
        val (page,total)=ScopedSearchIndex.search(index, SearchQuery(limit=1), allowed)
        assertEquals(2,total);assertEquals("Private/caller/own.txt",page.single().path)
        val (next,nextTotal)=ScopedSearchIndex.search(index, SearchQuery(offset=1,limit=1), allowed)
        assertEquals(2,nextTotal);assertEquals("Common/ok.txt",next.single().path)
    }
    @Test fun `bad traversal provider failure and numeric pagination bounds never yield an unsafe search`() {
        try { collect(Document("root",listOf(Document("../secret"))));fail("Invalid document name accepted") } catch (_: IllegalArgumentException) { }
        try { ScopedSearchIndex.collect(Document("root", emptyList()), { throw java.io.IOException("synthetic provider unavailable") }, { it.name }, { true }) { file,path -> IndexEntry(file.name,path,null,0,0,"") }; fail("Provider failure suppressed") } catch (_: java.io.IOException) { }
        val entries=listOf(IndexEntry("ok","Common/ok",null,0,0,""))
        assertEquals(emptyList<IndexEntry>(),ScopedSearchIndex.search(entries,SearchQuery(offset=Int.MAX_VALUE,limit=Int.MAX_VALUE)){true}.first)
        assertEquals(1,ScopedSearchIndex.search(entries,SearchQuery(limit=-1)){true}.second)
        assertTrue(ScopedSearchIndex.search(entries,SearchQuery(limit=-1)){true}.first.isEmpty())
    }
}
