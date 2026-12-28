package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

/** In-memory provider boundary, with real production traversal/authorization/mutation code. */
internal class TestNativeDocuments : NativeDocuments {
    val root = NativeDocument("root", "Test folder", true, canCreate = true, canRename = true, canDelete = true)
    val rows = linkedMapOf("" to root)
    val writes = mutableListOf<String>()
    var afterQuery: (() -> Unit)? = null
    /** The path of every folder read, in order. */
    val listed = mutableListOf<String>()
    var queryFailure = false
    var deleteFailure: String? = null
    var adjustedName = false
    fun add(path: String, directory: Boolean = false): NativeDocument = NativeDocument(
        "id:$path", path.substringAfterLast('/'), directory, 7, 123, "text/plain", true, true, true, true
    ).also { rows[path] = it }
    private fun path(document: NativeDocument) = rows.entries.single { it.value.id == document.id }.key
    override fun root() = root
    override fun children(directory: NativeDocument): List<NativeDocument> {
        if (queryFailure) throw IOException("Synthetic provider failure")
        val parent = path(directory)
        listed += parent
        val result = rows.filter { (key, _) -> key.isNotEmpty() && key.substringBeforeLast('/', "") == parent }.values.toList()
        afterQuery?.invoke()
        return result
    }
    override fun createDirectory(parent: NativeDocument, name: String): NativeDocument {
        writes += "create:$name"
        val actual = if (adjustedName) "$name (1)" else name
        return add(listOf(path(parent), actual).filter { it.isNotEmpty() }.joinToString("/"), true)
    }
    override fun rename(document: NativeDocument, name: String): NativeDocument {
        writes += "rename:${document.name}"
        val old = path(document)
        val parent = old.substringBeforeLast('/', "")
        rows.remove(old)
        return document.copy(name = name).also { rows[listOf(parent, name).filter { it.isNotEmpty() }.joinToString("/")] = it }
    }
    override fun delete(document: NativeDocument) {
        writes += "delete:${document.name}"
        if (deleteFailure == document.name) throw IOException("Provider failed")
        rows.remove(path(document))
    }
    override fun move(document: NativeDocument, from: NativeDocument, to: NativeDocument): NativeDocument {
        writes += "move:${document.name}"
        val old = path(document); val new = listOf(path(to), document.name).filter { it.isNotEmpty() }.joinToString("/")
        assertEquals(path(from), old.substringBeforeLast('/', ""))
        for (key in rows.keys.filter { it == old || it.startsWith("$old/") }) rows[new + key.removePrefix(old)] = rows.remove(key)!!
        return rows.getValue(new)
    }
    override fun readUri(document: NativeDocument) = "content://test/tree/root/document/${document.id}"
    /** Runs before a question about one document. */
    var onReread: (() -> Unit)? = null
    override fun reread(document: NativeDocument) = onReread?.invoke().let { rows.values.singleOrNull { it.id == document.id } ?: throw IOException("Gone") }
}

class NativeFileRepositoryTest {
    private val root = CanonicalStoragePath.parse("")
    private fun failure(block: () -> Unit): Exception = try { block(); throw AssertionError("Expected failure") } catch (error: Exception) { error }

    @Test fun listsRealNestedEntriesAndFiltersReservedInternalPaths() {
        val provider = TestNativeDocuments()
        provider.add("notes.txt"); provider.add("照片", true); provider.add("照片/一.txt")
        provider.add(".nodeauthsettings", true); provider.add(".partial_work")
        val repo = NativeFileRepository(provider) {}
        assertEquals(listOf("照片", "notes.txt"), repo.list(root).entries.map { it.document.name })
        assertEquals("照片/一.txt", repo.list(root.child("照片")).entries.single().path.relative)
        assertTrue(failure { repo.list(root.child(".nodeauthsettings")) } is NativeFileProblem)
    }

    @Test fun queryFailureAndRevokedGrantNeverReturnAnEmptySuccess() {
        val provider = TestNativeDocuments().also { it.queryFailure = true }
        assertTrue(failure { NativeFileRepository(provider) {}.list(root) } is IOException)
        provider.queryFailure = false
        assertTrue(failure { NativeFileRepository(provider) { throw SecurityException() }.list(root) } is SecurityException)
        assertTrue(NativeFileRepository(provider) {}.list(root).entries.isEmpty())
    }

    @Test fun createRenameOpenDeleteUseProviderIdentityAndConfirmEffects() {
        val provider = TestNativeDocuments()
        val repo = NativeFileRepository(provider) {}
        repo.createFolder(root, "新 folder")
        assertTrue(repo.list(root).entries.single().document.directory)
        provider.add("read.txt")
        val entry = repo.list(root).entries.single { !it.document.directory }
        assertTrue(repo.open(entry).contains(entry.document.id))
        repo.rename(entry, "renamed.txt")
        val renamed = repo.list(root).entries.single { !it.document.directory }
        assertEquals(entry.document.id, renamed.document.id)
        repo.delete(listOf(renamed))
        assertFalse(provider.rows.containsKey("renamed.txt"))
        assertEquals(listOf("create:新 folder", "rename:read.txt", "delete:renamed.txt"), provider.writes)
    }

    @Test fun invalidNamesTraversalAndCollisionsCannotMutate() {
        val provider = TestNativeDocuments(); provider.add("existing")
        val repo = NativeFileRepository(provider) {}
        listOf("", "../escape", "a/b", "a\\b", ".", "..", ".profiles", ".partial_1", " name ", "a\u0000", "x".repeat(256)).forEach {
            failure { repo.createFolder(root, it) }
        }
        failure { repo.createFolder(root, "existing") }
        provider.add("original")
        failure { repo.rename(repo.list(root).entries.single { it.document.name == "original" }, "existing") }
        assertTrue(provider.writes.isEmpty())
    }

    @Test fun readOnlyGrantAllowsListingButDeniesMutation() {
        val provider = TestNativeDocuments(); provider.add("file")
        val repo = NativeFileRepository(provider) { if (it) throw SecurityException() }
        val entry = repo.list(root).entries.single()
        assertTrue(failure { repo.rename(entry, "other") } is SecurityException)
        assertTrue(provider.writes.isEmpty())
    }

    @Test fun replacedSourceWithSameNameCannotBeRenamedDeletedOrOpened() {
        val provider = TestNativeDocuments(); provider.add("file")
        val repo = NativeFileRepository(provider) {}
        val old = repo.list(root).entries.single()
        provider.rows["file"] = old.document.copy(id = "replacement")
        failure { repo.rename(old, "new") }; failure { repo.delete(listOf(old)) }; failure { repo.open(old) }
        assertTrue(provider.writes.isEmpty())
    }

    @Test fun rootOrOwnerChangeDuringLookupStopsBeforeFirstWrite() {
        val provider = TestNativeDocuments(); provider.add("file")
        var current = true
        val repo = NativeFileRepository(provider) { if (!current) throw NativeFileProblem("Root changed") }
        val entry = repo.list(root).entries.single()
        provider.afterQuery = { current = false }
        failure { repo.rename(entry, "new") }
        assertTrue(provider.writes.isEmpty())
    }

    @Test fun recursiveDeletePreflightsReservedDescendantsBeforeAnyWrite() {
        val provider = TestNativeDocuments(); provider.add("folder", true); provider.add("folder/a"); provider.add("folder/.profiles", true)
        val repo = NativeFileRepository(provider) {}
        failure { repo.delete(repo.list(root).entries) }
        assertTrue(provider.writes.isEmpty())
    }

    @Test fun recursiveDeletionIsLeavesFirstAndReportsPartialFailureWithoutRetry() {
        val provider = TestNativeDocuments(); provider.add("folder", true); provider.add("folder/a"); provider.add("folder/b")
        val repo = NativeFileRepository(provider) {}
        provider.deleteFailure = "a"
        val error = failure { repo.delete(repo.list(root).entries) }
        assertTrue(error.message!!.contains("1 item(s) confirmed"))
        assertEquals(listOf("delete:b", "delete:a"), provider.writes)
        assertTrue(provider.rows.containsKey("folder")); assertFalse(provider.rows.containsKey("folder/b"))
    }

    @Test fun rootChangeAfterDispatchedMutationNeverContinuesTheBatch() {
        val provider = TestNativeDocuments(); provider.add("a"); provider.add("b")
        val repo = NativeFileRepository(provider) { if (provider.writes.isNotEmpty()) throw NativeFileProblem("Root changed") }
        val error = failure { repo.delete(repo.list(root).entries) }
        assertEquals(1, provider.writes.size)
        assertTrue(error.message!!.contains("unconfirmed"))
    }

    @Test fun providerRenamingOnCreateIsNotPresentedAsRequestedSuccess() {
        val provider = TestNativeDocuments().also { it.adjustedName = true }
        val error = failure { NativeFileRepository(provider) {}.createFolder(root, "new") }
        assertTrue(error.message!!.contains("may have changed"))
        assertTrue(provider.rows.containsKey("new (1)")) // Never delete an unexpected provider result blindly.
    }

    @Test fun largeDirectoryFailsExplicitlyRatherThanTruncating() {
        val provider = TestNativeDocuments()
        repeat(NativeFileRepository.MAX_CHILDREN + 1) { provider.add("entry$it") }
        assertTrue(failure { NativeFileRepository(provider) {}.list(root) }.message!!.contains("10,000"))
    }

    @Test fun ambiguousProviderIdentityAndCyclicSubtreesFailClosed() {
        val provider = TestNativeDocuments(); val first = provider.add("first")
        provider.rows["second"] = first.copy(name = "second")
        val repo = NativeFileRepository(provider) {}
        failure { repo.list(root) }
        provider.rows.remove("second"); provider.rows.remove("first")
        val folder = provider.add("folder", true)
        provider.rows["folder/cycle"] = folder.copy(name = "cycle")
        failure { repo.delete(repo.list(root).entries) }
        assertTrue(provider.writes.isEmpty())
    }

    @Test fun unsupportedCapabilitiesAndChangedFileMetadataRefuseWrites() {
        val provider = TestNativeDocuments(); val original = provider.add("file")
        provider.rows["file"] = original.copy(canRename = false, canDelete = false)
        val repo = NativeFileRepository(provider) {}
        val entries = repo.list(root).entries
        failure { repo.rename(entries.single(), "new") }; failure { repo.delete(entries) }
        provider.rows["file"] = original
        val entry = repo.list(root).entries.single()
        provider.rows["file"] = original.copy(size = 99)
        failure { repo.delete(listOf(entry)) }
        assertTrue(provider.writes.isEmpty())
    }

    @Test fun recursiveDeleteRemovesTheCompleteConfirmedTree() {
        val provider = TestNativeDocuments(); provider.add("folder", true); provider.add("folder/nested", true); provider.add("folder/nested/file")
        val repo = NativeFileRepository(provider) {}
        repo.delete(repo.list(root).entries)
        assertEquals(listOf("delete:file", "delete:nested", "delete:folder"), provider.writes)
        assertTrue(repo.list(root).entries.isEmpty())
    }

    @Test fun failedReadbackAfterCreateOrRenameReportsUncertainMutation() {
        for (rename in listOf(false, true)) {
            val provider = TestNativeDocuments(); provider.add("original")
            val repo = NativeFileRepository(provider) {}
            val entry = repo.list(root).entries.single()
            provider.afterQuery = { if (provider.writes.isNotEmpty()) throw SecurityException("Provider revoked permission after write") }
            provider.onReread = provider.afterQuery
            val error = failure { if (rename) repo.rename(entry, "new") else repo.createFolder(root, "new") }
            assertTrue("Post-write readback failure must disclose possibly changed files", error is NativeFileProblem && error.message!!.contains("may have changed"))
            assertEquals(1, provider.writes.size)
            assertTrue(provider.rows.containsKey("new"))
        }
    }

    @Test fun withABinDeletingMovesOnlyTheTopSelectedItemsAndNeverErases() {
        val documents = TestNativeDocuments()
        documents.add("Photos", directory = true); documents.add("Photos/a.jpg"); documents.add("notes.txt")
        val moved = mutableListOf<String>()
        val repository = NativeFileRepository(documents, moveToBin = { path ->
            moved += path.relative
            documents.rows.keys.filter { it == path.relative || it.startsWith(path.relative + "/") }.forEach { documents.rows.remove(it) }
        }) {}
        val listing = repository.list(root).entries
        val photo = repository.list(CanonicalStoragePath.parse("Photos")).entries.single()
        repository.delete(listing + photo)
        assertEquals(listOf("Photos", "notes.txt"), moved)
        assertFalse(documents.writes.any { it.startsWith("delete:") })
    }

    @Test fun withABinAnItemThatDoesNotLeaveItsFolderStopsWithAPlainMessage() {
        val documents = TestNativeDocuments()
        documents.add("notes.txt")
        val repository = NativeFileRepository(documents, moveToBin = { /* the provider ignores the move */ }) {}
        val error = failure { repository.delete(repository.list(root).entries) }
        assertEquals("Moving to the Bin stopped: 0 item(s) moved. Refresh the folder before trying again.", error.message)
        val full = NativeFileRepository(documents, moveToBin = { throw BinFullException() }) {}
        assertEquals("The Bin is full: 0 item(s) moved. Empty the Bin, then try again.", failure { full.delete(full.list(root).entries) }.message)
    }

    /** A folder "big" of thousands holds the open folder: changing something in there must not read "big" again. */
    @Test fun changesInAFolderNeverReadTheBigFolderAboveIt() {
        val provider = TestNativeDocuments(); provider.add("big", true); repeat(3_000) { provider.add("big/photo$it.jpg") }
        provider.add("big/trip", true); listOf("a", "b", "c").forEach { provider.add("big/trip/$it") }; provider.add("big/trip/album", true)
        val trip = CanonicalStoragePath.parse("big/trip")
        val repo = NativeFileRepository(provider, moveToBin = { path -> provider.rows.keys.removeAll { it == path.relative || it.startsWith(path.relative + "/") } }) {}
        fun entry(name: String) = repo.list(trip).entries.single { it.document.name == name }
        fun readings(block: () -> Unit): List<String> { provider.listed.clear(); block(); return provider.listed.toList() }

        val a = entry("a")
        assertEquals(listOf("big/trip"), readings { assertEquals("big/trip/z", repo.rename(a, "z").path.relative) })
        val album = entry("album")
        assertEquals("a folder is also looked through once for what must not change", listOf("big/trip", "big/trip/album"), readings { repo.rename(album, "old album") })
        assertEquals(listOf("big/trip"), readings { assertEquals("new", repo.createFolder(trip, "new").document.name) })
        val both = repo.list(trip).entries.filter { it.document.name in setOf("b", "c") }
        assertEquals("once before and once after, for any number of items", listOf("big/trip", "big/trip"), readings { repo.delete(both) })
        assertEquals(listOf("new", "old album", "z"), repo.list(trip).entries.map { it.document.name })
    }

    @Test fun aFolderReplacedByAnotherOfTheSameNameIsNotWrittenToByItsOldIdentity() {
        val provider = TestNativeDocuments(); val old = provider.add("folder", true); provider.add("folder/file")
        val repo = NativeFileRepository(provider) {}
        val entry = repo.list(root.child("folder")).entries.single()
        provider.rows["folder"] = old.copy(id = "replacement"); provider.rows["folder/file"] = entry.document.copy(id = "another file")
        failure { repo.rename(entry, "new") }; failure { repo.delete(listOf(entry)) }
        assertTrue(provider.writes.isEmpty())
        repo.createFolder(root.child("folder"), "made")
        assertTrue("made in the folder that is there now", provider.rows.containsKey("folder/made"))
    }
}
