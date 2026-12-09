package com.pratham.cloudstorage

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

/** Requires an explicitly supplied, already-granted disposable SAF tree; never skips silently. */
class OfflineStorageInstrumentedTest {
    @Test fun exactProviderBytesNamesEmptyFilesAndIsolatedStages() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val uri = InstrumentationRegistry.getArguments().getString("s05_tree_uri")
        // Needs a manually granted disposable SAF tree; skipped (not failed) on CI/unprepared devices.
        org.junit.Assume.assumeTrue("Select/grant a disposable SAF tree in the host, then provide -e s05_tree_uri <tree-uri>", uri != null)
        val root = Uri.parse(uri!!)
        check(context.contentResolver.persistedUriPermissions.any { it.uri == root && it.isReadPermission && it.isWritePermission }) {
            "The canonical host must already hold read/write permission to the supplied disposable tree"
        }
        val storage = SafOfflineStorage(context, root)
        val folder = CanonicalStoragePath.parse("S05_test_${UUID.randomUUID()}")
        assertNull(storage.entry(folder)); assertTrue(storage.mkdir(folder))
        try {
            val path = folder.child("Unicode ü empty.txt")
            val empty = storage.stage(folder, path.segments.last()) ?: error("Provider could not stage")
            empty.output.close(); assertEquals(0, empty.input()!!.use { it.readBytes().size }); assertTrue(empty.commit())
            assertEquals(path.segments.last(), storage.entry(path)!!.name)
            assertEquals(0, storage.input(path)!!.use { it.readBytes().size })
            val bytes = ByteArray(140001) { (it % 251).toByte() }
            val first = storage.stage(folder, "exact bytes.txt") ?: error("First stage unavailable")
            val second = storage.stage(folder, "exact bytes.txt") ?: error("Independent stage unavailable")
            try {
                first.output.use { it.write(bytes) }; second.output.use { it.write(byteArrayOf(9)) }
                assertArrayEquals(bytes, first.input()!!.use { it.readBytes() })
                assertTrue(first.commit()); assertFalse(second.commit())
                assertArrayEquals(bytes, storage.input(folder.child("exact bytes.txt"))!!.use { it.readBytes() })
            } finally { second.abort() }
            val stopped = storage.stage(folder, "cancelled.txt") ?: error("Cancellation stage unavailable")
            stopped.output.use { it.write(byteArrayOf(1, 2)) }; stopped.abort()
            assertNull(storage.entry(folder.child("cancelled.txt")))
            assertEquals(setOf(path.segments.last(), "exact bytes.txt"), storage.children(folder).map { it.name }.toSet())
        } finally { assertTrue("Test-owned provider folder cleanup must succeed", storage.delete(folder)) }
    }
}
