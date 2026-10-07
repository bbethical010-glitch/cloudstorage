package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test

class SessionMediaTokenTest {
    @Test fun `preview capability cannot outlive logout expiry reset or password replacement`() {
        val prefs = MemoryPreferences()
        NodeSecurity.establishLocalOwner(prefs, "owner", "synthetic owner password")
        val token = NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "guest", now = 10_000L)
        val media = SessionMediaToken("file.txt", 50_000L, NodeSecurity.hashToken(token))
        assertTrue(media.isValid(prefs, "file.txt", 20_000L))
        assertFalse(media.isValid(prefs, "other.txt", 20_000L))
        assertFalse(media.isValid(prefs, "file.txt", 50_000L))
        NodeSecurity.logout(prefs, token)
        assertFalse(media.isValid(prefs, "file.txt", 20_000L))

        val owner = NodeSecurity.login(prefs, "owner", "synthetic owner password", now = 10_000L)!!
        val ownerMedia = SessionMediaToken("file.txt", Long.MAX_VALUE, NodeSecurity.hashToken(owner))
        assertFalse(ownerMedia.isValid(prefs, "file.txt", 10_000L + NodeSecurity.SESSION_TTL_MS))
        NodeSecurity.replaceLocalPassword(prefs, "synthetic owner password", "replacement owner password")
        assertFalse(ownerMedia.isValid(prefs, "file.txt", 20_000L))
        NodeSecurity.resetLocalOwner(prefs)
        assertFalse(ownerMedia.isValid(prefs, "file.txt", 20_000L))
    }
}
