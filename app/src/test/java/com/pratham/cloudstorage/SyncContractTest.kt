package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test

class SyncContractTest {
    private fun fp(hash: String, size: Long = 1) = SyncFingerprint(hash, size)

    @Test fun `new and source changed files plan verified copies`() {
        val old = mapOf("same.txt" to SyncSnapshotRecord(fp("old-source"), fp("old-dest")))
        val source = mapOf("same.txt" to fp("new-source"), "new.txt" to fp("new-file"))
        val destination = mapOf("same.txt" to fp("old-dest"))

        val plan = SyncPlanner.plan(source, destination, old)

        assertEquals(listOf(SyncOperation(SyncOperationType.COPY, "new.txt"), SyncOperation(SyncOperationType.COPY, "same.txt")), plan.operations.sortedBy { it.path })
        assertFalse(plan.isConflict)
    }

    @Test fun `destination drift is a conflict and never overwritten`() {
        val old = mapOf("file.txt" to SyncSnapshotRecord(fp("source-v1"), fp("dest-v1")))
        val plan = SyncPlanner.plan(mapOf("file.txt" to fp("source-v2")), mapOf("file.txt" to fp("dest-v2")), old)

        assertTrue(plan.isConflict)
        assertEquals(listOf("file.txt"), plan.conflicts)
        assertTrue(plan.operations.isEmpty())
    }

    @Test fun `source deletion removes only an unchanged published destination`() {
        val old = mapOf("gone.txt" to SyncSnapshotRecord(fp("source-v1"), fp("dest-v1")))
        val safe = SyncPlanner.plan(emptyMap(), mapOf("gone.txt" to fp("dest-v1")), old)
        val conflict = SyncPlanner.plan(emptyMap(), mapOf("gone.txt" to fp("dest-edited")), old)

        assertEquals(listOf(SyncOperation(SyncOperationType.DELETE, "gone.txt")), safe.operations)
        assertTrue(conflict.isConflict)
        assertTrue(conflict.operations.isEmpty())
    }

    @Test fun `destination-only files are retained and identical content is a no-op`() {
        val plan = SyncPlanner.plan(
            mapOf("same.txt" to fp("same")),
            mapOf("same.txt" to fp("same"), "manual.txt" to fp("manual")),
            mapOf("same.txt" to SyncSnapshotRecord(fp("same"), fp("same")))
        )

        assertFalse(plan.isConflict)
        assertTrue(plan.operations.isEmpty())
        assertEquals(2, plan.decisions.count { it.type == SyncDecisionType.NOOP })
    }
}
