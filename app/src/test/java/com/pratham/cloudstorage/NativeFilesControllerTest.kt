package com.pratham.cloudstorage

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class NativeFilesControllerTest {
    @Test fun navigationSelectionAndBackFollowActualFolderState() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("folder", true); provider.add("folder/file")
        val controller = NativeFilesController(this, { NativeFileRepository(provider) {} }, Dispatchers.Unconfined)
        controller.refresh(); yield()
        controller.navigate(controller.state.value.folder!!.entries.single()); yield()
        assertEquals("folder", controller.state.value.path.relative)
        controller.select(controller.state.value.folder!!.entries.single())
        controller.up()
        assertTrue(controller.state.value.selected.isEmpty())
        assertEquals("folder", controller.state.value.path.relative)
        controller.up(); yield()
        assertEquals("", controller.state.value.path.relative)
    }

    @Test fun failedProviderQueryClearsStaleEntriesAndRetryRecovers() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("file")
        val controller = NativeFilesController(this, { NativeFileRepository(provider) {} }, Dispatchers.Unconfined)
        controller.refresh(); yield()
        assertEquals(1, controller.state.value.folder!!.entries.size)
        provider.queryFailure = true
        controller.refresh(); yield()
        assertNull(controller.state.value.folder)
        assertNotNull(controller.state.value.error)
        provider.queryFailure = false
        controller.refresh(); yield()
        assertNull(controller.state.value.error)
        assertEquals(1, controller.state.value.folder!!.entries.size)
    }

    @Test fun rejectedMutationDoesNotShowSuccessAndKeepsOriginal() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("file"); provider.add("occupied")
        val controller = NativeFilesController(this, { NativeFileRepository(provider) {} }, Dispatchers.Unconfined)
        controller.refresh(); yield()
        controller.rename(controller.state.value.folder!!.entries.first(), "occupied"); yield(); yield()
        assertTrue(controller.state.value.message!!.contains("already exists"))
        assertTrue(provider.writes.isEmpty())
        assertEquals(2, controller.state.value.folder!!.entries.size)
    }

    @Test fun delayedOldRootQueryCannotReplaceNewRootListing() = runBlocking {
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        val old = TestNativeDocuments().also { it.add("old-private-name") }
        val new = TestNativeDocuments().also { it.add("new-file") }
        old.afterQuery = { entered.countDown(); check(release.await(5, TimeUnit.SECONDS)) }
        var source = old
        val controller = NativeFilesController(this, { NativeFileRepository(source) {} })
        controller.refresh()
        yield()
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        source = new
        controller.reset()
        release.countDown()
        val state = withTimeout(5000) { controller.state.first { !it.loading && it.folder != null } }
        assertEquals(listOf("new-file"), state.folder!!.entries.map { it.document.name })
    }

    @Test fun noOwnerAndRevokedGrantAreRecoverableErrors() = runBlocking {
        var denied = true
        val provider = TestNativeDocuments()
        val controller = NativeFilesController(this, {
            NativeFileRepository(provider) { if (denied) throw SecurityException("private provider details") }
        }, Dispatchers.Unconfined)
        controller.refresh(); yield()
        assertNull(controller.state.value.folder)
        assertTrue(controller.state.value.error!!.contains("denied or revoked"))
        assertFalse(controller.state.value.error!!.contains("private provider details"))
        denied = false
        controller.refresh(); yield()
        assertNotNull(controller.state.value.folder)
        assertNull(controller.state.value.error)
    }

    @Test fun rootResetClearsSelectionAndRejectsOldEntryActions() = runBlocking {
        val old = TestNativeDocuments(); old.add("private-file")
        val new = TestNativeDocuments(); new.add("different-file")
        var source = old
        val controller = NativeFilesController(this, { NativeFileRepository(source) {} }, Dispatchers.Unconfined)
        controller.refresh(); yield()
        val oldEntry = controller.state.value.folder!!.entries.single()
        controller.select(oldEntry)
        source = new; controller.reset(); yield()
        controller.rename(oldEntry, "wrong"); controller.deleteSelected()
        var launched = false
        controller.open(oldEntry) { _, _ -> launched = true }; yield()
        assertFalse(launched)
        assertTrue(controller.state.value.selected.isEmpty())
        assertTrue(old.writes.isEmpty()); assertTrue(new.writes.isEmpty())
    }

    @Test fun interruptedMutationNeverReportsSuccessOrAutomaticallyRetries() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("file")
        var interrupt = false
        val controller = NativeFilesController(this, {
            NativeFileRepository(provider) { write -> if (write && interrupt) throw CancellationException("Cancelled") }
        }, Dispatchers.Unconfined)
        controller.refresh(); yield()
        interrupt = true
        controller.rename(controller.state.value.folder!!.entries.single(), "new"); yield(); yield()
        assertTrue(controller.state.value.message!!.startsWith("Operation interrupted"))
        assertFalse(controller.state.value.working)
        assertTrue(provider.writes.isEmpty())
    }

    private fun names(controller: NativeFilesController) = controller.state.value.folder?.entries?.map { it.document.name }

    @Test fun comingBackKeepsTheListOnScreenUntilTheNewOneIsRead() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("a")
        val controller = NativeFilesController(this, { NativeFileRepository(provider) {} })
        controller.refreshQuietly() // the first time there is nothing to keep, so it loads in view
        assertTrue(controller.state.value.loading)
        withTimeout(5000) { controller.state.first { it.folder != null && !it.loading } }

        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        provider.add("b")
        provider.afterQuery = { entered.countDown(); check(release.await(5, TimeUnit.SECONDS)) }
        controller.refreshQuietly(); yield()
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        assertEquals(listOf("a"), names(controller))
        assertFalse(controller.state.value.loading)
        release.countDown()
        withTimeout(5000) { controller.state.first { it.folder!!.entries.size == 2 } }
        assertEquals(listOf("a", "b"), names(controller))
    }

    @Test fun quietReadKeepsTheOpenFolderAndSelectionAndReportsALostDrive() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("folder", true); provider.add("folder/keep"); provider.add("folder/gone")
        val controller = NativeFilesController(this, { NativeFileRepository(provider) {} }, Dispatchers.Unconfined)
        controller.refresh(CanonicalStoragePath.parse("folder")); yield()
        controller.state.value.folder!!.entries.forEach(controller::select)
        provider.rows.remove("folder/gone")
        controller.refreshQuietly(); yield()
        assertEquals("folder", controller.state.value.path.relative)
        assertEquals(setOf("folder/keep"), controller.state.value.selected)

        provider.queryFailure = true
        controller.refreshQuietly(); yield()
        assertNull(controller.state.value.folder)
        assertEquals(NativeFilesErrorKind.PROVIDER_UNAVAILABLE, controller.state.value.errorKind)
        provider.queryFailure = false // the drive is back
        controller.refreshQuietly(); yield()
        assertNull(controller.state.value.error)
        assertEquals(listOf("keep"), names(controller))
    }

    @Test fun openingAFolderWinsOverAQuietReadStillRunning() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("folder", true); provider.add("folder/inside")
        val controller = NativeFilesController(this, { NativeFileRepository(provider) {} })
        controller.refresh()
        withTimeout(5000) { controller.state.first { it.folder != null && !it.loading } }
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        provider.afterQuery = { entered.countDown(); check(release.await(5, TimeUnit.SECONDS)) }
        controller.refreshQuietly(); yield()
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        controller.navigate(controller.state.value.folder!!.entries.single())
        release.countDown()
        withTimeout(5000) { controller.state.first { it.folder != null && !it.loading } }
        repeat(5) { yield() }
        assertEquals("folder", controller.state.value.path.relative)
        assertEquals(listOf("inside"), names(controller))
    }

    @Test fun filesThatArriveShowUpWithoutARefreshAndABatchIsReadOnce() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("a")
        val controller = NativeFilesController(this, { NativeFileRepository(provider) {} }, Dispatchers.Unconfined)
        controller.refresh(); yield()
        var reads = 0
        provider.afterQuery = { reads++ }
        val changes = kotlinx.coroutines.flow.MutableStateFlow(7L)
        val following = launch { controller.followChanges(changes, settleMs = 50) }
        delay(150)
        assertEquals("the value at the start is not a change", 0, reads)
        repeat(20) { provider.add("new$it"); changes.value++ }
        withTimeout(5000) { controller.state.first { it.folder!!.entries.size == 21 } }
        delay(200)
        assertTrue("20 files read the folder $reads times", reads <= 2)
        following.cancel()
    }

    @Test fun anArrivalKeepsTheMessageAboutWhatWasJustTried() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("a")
        val controller = NativeFilesController(this, { NativeFileRepository(provider) {} }, Dispatchers.Unconfined)
        controller.refresh(); yield()
        controller.reportFailure("No app can open this file.")
        controller.refreshQuietly(keepNotice = true); yield()
        assertEquals("No app can open this file.", controller.state.value.error)
        controller.refreshQuietly(); yield()
        assertNull(controller.state.value.error)
    }

    @Test fun aFolderDeletedElsewhereMovesUpInsteadOfBlamingTheDrive() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("a", true); provider.add("a/b", true); provider.add("a/b/file"); provider.add("other")
        val controller = NativeFilesController(this, { NativeFileRepository(provider) {} }, Dispatchers.Unconfined)
        controller.refresh(CanonicalStoragePath.parse("a/b")); yield()
        controller.select(controller.state.value.folder!!.entries.single())
        provider.rows.keys.removeAll { it.startsWith("a/b") }
        controller.refreshQuietly(); yield()
        assertEquals("a", controller.state.value.path.relative)
        assertNull(controller.state.value.error)
        assertTrue(controller.state.value.selected.isEmpty())
        provider.rows.remove("a")
        controller.refreshQuietly(); yield()
        assertEquals("", controller.state.value.path.relative)
        assertEquals(listOf("other"), names(controller))
    }

    @Test fun aFolderThatIsStillThereButUnreadableKeepsItsOwnProblem() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("a", true); provider.add("a/file")
        val controller = NativeFilesController(this, { NativeFileRepository(provider) {} }, Dispatchers.Unconfined)
        controller.refresh(CanonicalStoragePath.parse("a")); yield()
        var reads = 0
        provider.afterQuery = { if (++reads == 2) throw java.io.IOException("Synthetic hiccup inside the folder") }
        controller.refreshQuietly(); yield()
        assertEquals("a", controller.state.value.path.relative)
        assertEquals(NativeFilesErrorKind.PROVIDER_UNAVAILABLE, controller.state.value.errorKind)
    }

    @Test fun goingBackShowsTheFolderAtOnceAndReadsItAgainBehindTheList() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("a", true); provider.add("a/inside")
        val controller = NativeFilesController(this, { NativeFileRepository(provider) {} })
        suspend fun settled() = withTimeout(5000) { controller.state.first { it.folder != null && !it.loading } }
        controller.refresh(); settled()
        controller.refresh(CanonicalStoragePath.parse("a")); assertTrue(controller.state.value.loading); settled()
        provider.add("b")
        controller.refresh(CanonicalStoragePath.parse(""))
        assertFalse("the list seen before is there at once", controller.state.value.loading)
        assertEquals(listOf("a"), names(controller))
        withTimeout(5000) { controller.state.first { it.folder!!.entries.size == 2 } }
        assertEquals(listOf("a", "b"), names(controller))
        // Pressing Refresh on the open folder still reads it in view.
        controller.refresh(); assertTrue(controller.state.value.loading); settled(); Unit
    }

    @Test fun aNewStorageFolderNeverShowsTheOldOnesList() = runBlocking {
        val old = TestNativeDocuments(); old.add("same", true); old.add("same/private")
        val new = TestNativeDocuments(); new.add("same", true); new.add("same/public")
        var source = old
        val controller = NativeFilesController(this, { NativeFileRepository(source) {} }, Dispatchers.Unconfined)
        controller.refresh(CanonicalStoragePath.parse("same")); yield()
        controller.refresh(CanonicalStoragePath.parse("")); yield()
        source = new; controller.reset(); yield()
        controller.refresh(CanonicalStoragePath.parse("same"))
        assertNull(controller.state.value.folder); yield()
        assertEquals(listOf("public"), names(controller))
    }

    @Test fun anActionSaysHowItEndedAndADeletedItemLeavesTheListAtOnce() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("a"); provider.add("b")
        val controller = NativeFilesController(this, { NativeFileRepository(provider) {} }, Dispatchers.Unconfined)
        controller.refresh(); yield()
        assertNull(controller.state.value.notice)
        controller.delete(controller.state.value.folder!!.entries.first().document); yield(); yield()
        val deleted = controller.state.value.notice!!
        assertTrue(deleted.done); assertEquals("Moved to the Bin", deleted.title); assertTrue(deleted.detail!!.contains("“a”"))
        assertEquals(listOf("b"), names(controller))
        controller.create("b"); yield(); yield()
        val refused = controller.state.value.notice!!
        assertFalse(refused.done); assertTrue(refused.id > deleted.id); assertTrue(refused.detail!!.contains("already exists"))
        assertNull("a refused action leaves the list on screen", controller.state.value.error)
        assertEquals(listOf("b"), names(controller))
    }

    @Test fun openingAFileAsksAboutThatFileOnly() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("a")
        val controller = NativeFilesController(this, { NativeFileRepository(provider) {} }, Dispatchers.Unconfined)
        controller.refresh(); yield()
        var listings = 0; provider.afterQuery = { listings++ }
        var opened: String? = null
        controller.open(controller.state.value.folder!!.entries.single()) { uri, _ -> opened = uri }; yield()
        assertTrue(opened!!.endsWith("id:a")); assertEquals(0, listings)
        provider.rows.remove("a")
        controller.open(controller.state.value.folder!!.entries.single()) { _, _ -> fail("a file that is gone was opened") }; yield()
        assertFalse(controller.state.value.notice!!.done)
        assertNotNull("the list stays", controller.state.value.folder)
    }
}
