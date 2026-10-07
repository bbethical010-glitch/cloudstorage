package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test

class StorageAccessPolicyTest {
    @Test fun `relative leading slash and backslash paths have identical scope`() {
        for (path in listOf("Private/other/file.txt", "/Private/other/file.txt", "\\Private\\other\\file.txt", "Workspace/other/file.txt")) {
            assertFalse(path, StorageAccessPolicy.canAccess("EDITOR", "caller", path))
        }
        for (path in listOf("Private/caller/file.txt", "/Private/caller/file.txt", "Workspace\\caller\\file.txt")) {
            assertTrue(path, StorageAccessPolicy.canAccess("EDITOR", "caller", path))
        }
    }

    @Test fun `reserved parent directories never reveal other private workspaces`() {
        for (path in listOf("Private", "/private/", "Workspace", "//Workspace//")) {
            assertFalse(path, StorageAccessPolicy.canAccess("VIEWER", "caller", path))
        }
    }

    @Test fun `traversal absolute URI control characters and internal state fail closed for every role`() {
        for (role in listOf("VIEWER", "EDITOR", "MANAGER", "OWNER")) {
            for (path in listOf("../outside", "common/../../Private/caller", "content://provider/document/secret", "file:///etc/passwd", "C:\\secret", "common/\u0000name", ".Trash/private.txt", ".VaultCryptoSettings/keys")) {
                assertFalse("$role $path", StorageAccessPolicy.canAccess(role, "caller", path))
            }
        }
    }

    @Test fun `workspace identity uses complete path segments not prefixes`() {
        assertFalse(StorageAccessPolicy.canAccess("MANAGER", "caller", "/Workspace/caller-sibling/file"))
        assertTrue(StorageAccessPolicy.canAccess("MANAGER", "caller", "/Workspace/caller/file"))
        assertTrue(StorageAccessPolicy.canAccess("OWNER", "owner", "/Workspace/other/file"))
        assertTrue(StorageAccessPolicy.canAccess("VIEWER", "caller", "common/script..py"))
    }

    @Test fun `share containment is segment safe after canonicalization`() {
        val scope = CanonicalStoragePath.parse("/Shared/docs")
        assertTrue(CanonicalStoragePath.parse("Shared/docs/a.txt").isWithin(scope))
        assertTrue(CanonicalStoragePath.parse("\\Shared\\docs\\a.txt").isWithin(scope))
        assertFalse(CanonicalStoragePath.parse("Shared/docs-sibling/a.txt").isWithin(scope))
        assertFalse(CanonicalStoragePath.parse("Shared/other/a.txt").isWithin(scope))
        try {
            CanonicalStoragePath.parse("Shared/docs/../other/a.txt")
            fail("Traversal must be rejected before scope comparison")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun `same display name cannot claim another sessions workspace`() {
        val prefs = MemoryPreferences()
        NodeSecurity.establishLocalOwner(prefs, "owner", "synthetic owner password")
        val first = NodeSecurity.issueRoleSessionForContext(prefs, "EDITOR", "same name")
        val second = NodeSecurity.issueRoleSessionForContext(prefs, "EDITOR", "same name")
        val a = (NodeSecurity.sessionStatus(prefs, first) as NodeSecurity.SessionStatus.Valid).record
        val b = (NodeSecurity.sessionStatus(prefs, second) as NodeSecurity.SessionStatus.Valid).record
        assertNotEquals(StorageAccessPolicy.profileId(a), StorageAccessPolicy.profileId(b))
        val path = "Private/${StorageAccessPolicy.profileId(a)}/file.txt"
        assertTrue(StorageAccessPolicy.canAccess(a.role, StorageAccessPolicy.profileId(a), path))
        assertFalse(StorageAccessPolicy.canAccess(b.role, StorageAccessPolicy.profileId(b), path))
    }

    @Test fun `unknown roles and unauthenticated principals never authorize storage`() {
        assertFalse(StorageAccessPolicy.canAccess("", "guest", "common/file"))
        assertFalse(StorageAccessPolicy.canAccess("spoofed-owner", "guest", "common/file"))
    }

    @Test fun `nested private namespaces cannot bypass the principal boundary`() {
        for (role in listOf("VIEWER", "EDITOR", "MANAGER")) {
            for (path in listOf("Common/Private/other/secret", "Public/Workspace/other/secret", "Private/caller/Workspace/other/secret", "Common/Private")) {
                assertFalse("$role $path", StorageAccessPolicy.canAccess(role, "caller", path))
            }
            assertTrue(StorageAccessPolicy.canAccess(role, "caller", "Common/Private/caller/ok"))
            assertTrue(StorageAccessPolicy.canAccess(role, "caller", "Common/Private-not-a-namespace/ok"))
        }
        assertTrue(StorageAccessPolicy.canAccess("OWNER", "owner", "Common/Private/other/secret"))
    }
}
