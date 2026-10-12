package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class ProfileAuthorityTest {
    private val password = "synthetic owner password"

    private fun owner() = MemoryPreferences().also {
        NodeSecurity.establishLocalOwner(it, "owner", password)
    }

    @Test fun `invalid v3 records cannot be healed into a serving authority by migration`() {
        val prefs = owner()
        prefs.edit().putString(NodeSecurity.STATE_KEY,
            """{"version":3,"generation":"old","locallyConfirmed":true,"sessions":{"bad":{}},"invites":{}}""").commit()
        assertFalse(NodeSecurity.canServe(prefs))
        assertNull(NodeSecurity.login(prefs, "owner", password))
    }

    @Test fun `legacy credential metadata and staging names are denied even to owner`() {
        for (role in listOf("OWNER", "MANAGER", "EDITOR", "VIEWER")) {
            for (path in listOf(".profiles.json", "nested/.PROFILES.JSON", ".profiles.json.pending.123", ".NodeAuthSettings.xml", ".VaultCryptoSettings.pending.123")) {
                assertFalse("$role $path", StorageAccessPolicy.canAccess(role, "caller", path))
            }
        }
    }

    @Test fun `owner profile identity survives preference reload and login display name is not the identity`() {
        val prefs = owner()
        val firstToken = NodeSecurity.login(prefs, "owner", password)!!
        val first = (NodeSecurity.sessionStatus(prefs, firstToken) as NodeSecurity.SessionStatus.Valid).record
        val reloaded = MemoryPreferences(prefs.snapshot())
        val secondToken = NodeSecurity.login(reloaded, "owner", password)!!
        val second = (NodeSecurity.sessionStatus(reloaded, secondToken) as NodeSecurity.SessionStatus.Valid).record

        assertTrue(first.profileId.startsWith("profile_"))
        assertEquals(first.profileId, second.profileId)
        assertEquals("owner", second.displayName)
        assertNotEquals(first.tokenHash, second.tokenHash)
    }

    @Test fun `duplicate display names create isolated stable workspaces`() {
        val prefs = owner()
        val firstToken = NodeSecurity.issueRoleSessionForContext(prefs, "EDITOR", "same name")
        val secondToken = NodeSecurity.issueRoleSessionForContext(prefs, "EDITOR", "same name")
        val first = (NodeSecurity.sessionStatus(prefs, firstToken) as NodeSecurity.SessionStatus.Valid).record
        val second = (NodeSecurity.sessionStatus(prefs, secondToken) as NodeSecurity.SessionStatus.Valid).record

        assertNotEquals(first.profileId, second.profileId)
        val firstPath = "Private/${first.profileId}/file.txt"
        assertTrue(StorageAccessPolicy.canAccess(first.role, first.profileId, firstPath))
        assertFalse(StorageAccessPolicy.canAccess(second.role, second.profileId, firstPath))
    }

    @Test fun `profile rename preserves identity and immediately revokes old sessions`() {
        val prefs = owner()
        val token = NodeSecurity.issueRoleSessionForContext(prefs, "EDITOR", "before rename")
        val before = (NodeSecurity.sessionStatus(prefs, token) as NodeSecurity.SessionStatus.Valid).record

        val updated = NodeSecurity.updateProfile(prefs, before.profileId, "after rename")!!

        assertEquals(before.profileId, updated.profileId)
        assertEquals("after rename", updated.displayName)
        assertTrue(NodeSecurity.sessionStatus(prefs, token) is NodeSecurity.SessionStatus.Invalid)
        val path = "Workspace/${before.profileId}/file.txt"
        assertTrue(StorageAccessPolicy.canAccess("EDITOR", updated.profileId, path))
    }

    @Test fun `profile role and deletion revocation are immediate and owner cannot be deleted`() {
        val prefs = owner()
        val token = NodeSecurity.issueRoleSessionForContext(prefs, "MANAGER", "managed")
        val managed = (NodeSecurity.sessionStatus(prefs, token) as NodeSecurity.SessionStatus.Valid).record

        val changed = NodeSecurity.updateProfile(prefs, managed.profileId, role = "VIEWER")!!
        assertEquals("VIEWER", changed.role)
        assertTrue(NodeSecurity.sessionStatus(prefs, token) is NodeSecurity.SessionStatus.Invalid)
        assertTrue(NodeSecurity.deleteProfile(prefs, managed.profileId))
        assertFalse(NodeSecurity.listProfiles(prefs).any { it.profileId == managed.profileId })

        val ownerProfile = NodeSecurity.listProfiles(prefs).single { it.isOwner }
        try {
            NodeSecurity.deleteProfile(prefs, ownerProfile.profileId)
            fail("Owner profile must not be deleted")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun `concurrent profile mutations use revision compare and swap`() {
        val prefs = owner()
        val profile = NodeSecurity.createProfile(prefs, "Concurrent", "EDITOR", "concurrent profile password")
        val executor = Executors.newFixedThreadPool(2)
        try {
            val results = (1..2).map { index -> executor.submit(Callable {
                runCatching { NodeSecurity.updateProfile(prefs, profile.profileId, "Name $index", expectedRevision = profile.revision) }
                    .isSuccess
            }) }.map { it.get() }
            assertEquals(1, results.count { it })
            assertEquals(2L, NodeSecurity.listProfiles(prefs).single { it.profileId == profile.profileId }.revision)
        } finally { executor.shutdownNow() }
    }
}
