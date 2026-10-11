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
}
