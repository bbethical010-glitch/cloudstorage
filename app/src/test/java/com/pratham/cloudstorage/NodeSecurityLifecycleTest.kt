package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest
import java.util.Base64

class NodeSecurityLifecycleTest {
    @Test fun `incomplete credential state is not an account`() {
        val prefs = MemoryPreferences(mapOf("password_hash" to "broken"))
        assertFalse(NodeSecurity.hasAccount(prefs))
    }

    @Test fun `legacy owner credentials require local confirmation before serving`() {
        val legacyHash = Base64.getEncoder().encodeToString(
            MessageDigest.getInstance("SHA-256").digest("legacy-password".toByteArray())
        )
        val prefs = MemoryPreferences(mapOf("username" to "owner", "password_hash" to legacyHash))
        NodeSecurity.prepare(prefs)
        assertTrue(NodeSecurity.hasAccount(prefs))
        assertFalse(NodeSecurity.canServe(prefs))
        NodeSecurity.establishLocalOwner(prefs, "owner", "legacy-password")
        assertTrue(NodeSecurity.canServe(prefs))
        assertEquals(2, prefs.getInt("password_hash_version", 0))
    }

    @Test fun `replacing a password removes legacy role sessions`() {
        val prefs = MemoryPreferences(mapOf("role_sessions" to "stale-session-state"))
        NodeSecurity.storePassword(prefs, "owner", "test-owner-password")
        assertFalse(prefs.contains("role_sessions"))
    }

    @Test fun `owner setup issues a session and logout revokes only that session`() {
        val prefs = MemoryPreferences()
        NodeSecurity.establishLocalOwner(prefs, "owner", "correct horse battery staple")
        val first = NodeSecurity.login(prefs, "owner", "correct horse battery staple")!!
        val second = NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "guest")
        assertTrue(NodeSecurity.sessionStatus(prefs, first) is NodeSecurity.SessionStatus.Valid)
        assertTrue(NodeSecurity.sessionStatus(prefs, second) is NodeSecurity.SessionStatus.Valid)
        assertTrue(NodeSecurity.logout(prefs, first))
        assertTrue(NodeSecurity.sessionStatus(prefs, first) is NodeSecurity.SessionStatus.Invalid)
        assertTrue(NodeSecurity.sessionStatus(prefs, second) is NodeSecurity.SessionStatus.Valid)
    }

    @Test fun `role session reauthentication does not elevate its role`() {
        val prefs = MemoryPreferences()
        NodeSecurity.establishLocalOwner(prefs, "owner", "correct horse battery staple")
        val token = NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "guest")
        val status = NodeSecurity.sessionStatus(prefs, token)
        assertTrue(status is NodeSecurity.SessionStatus.Valid)
        assertEquals("VIEWER", (status as NodeSecurity.SessionStatus.Valid).record.role)
    }

    @Test fun `expired sessions are not accepted and reset revokes every role session`() {
        val prefs = MemoryPreferences()
        NodeSecurity.establishLocalOwner(prefs, "owner", "correct horse battery staple")
        val token = NodeSecurity.issueRoleSessionForContext(prefs, "OWNER", "owner", now = 1000L)
        assertTrue(NodeSecurity.sessionStatus(prefs, token, now = 1000L + NodeSecurity.SESSION_TTL_MS + 1) is NodeSecurity.SessionStatus.Expired)
        val active = NodeSecurity.issueRoleSessionForContext(prefs, "OWNER", "owner")
        NodeSecurity.clearSession(prefs)
        assertTrue(NodeSecurity.sessionStatus(prefs, active) is NodeSecurity.SessionStatus.Invalid)
        assertEquals(0, NodeSecurity.sessionCount(prefs))
    }

    @Test fun `owner reset removes credentials and prevents serving`() {
        val prefs = MemoryPreferences()
        NodeSecurity.establishLocalOwner(prefs, "owner", "correct horse battery staple")
        NodeSecurity.resetLocalOwner(prefs)
        assertFalse(NodeSecurity.hasAccount(prefs))
        assertFalse(NodeSecurity.canServe(prefs))
    }

    @Test fun `invites persist across preference-backed reads and enforce redemption limits`() {
        val prefs = MemoryPreferences()
        NodeSecurity.establishLocalOwner(prefs, "owner", "correct horse battery staple")
        val invite = NodeSecurity.createInvite(prefs, "MANAGER", expiryHours = 24, now = 1_000L)
        assertEquals(invite.code, NodeSecurity.listInvites(prefs, now = 2_000L).single().code)
        assertNotNull(NodeSecurity.redeemInvite(prefs, invite.code, "manager", "owner", "correct horse battery staple", now = 3_000L))
        assertNull(NodeSecurity.redeemInvite(prefs, invite.code, "second", "owner", "correct horse battery staple", now = 4_000L))
    }

    @Test fun `password replacement revokes active sessions and invites atomically`() {
        val prefs = MemoryPreferences()
        NodeSecurity.establishLocalOwner(prefs, "owner", "correct horse battery staple")
        val session = NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "guest")
        val invite = NodeSecurity.createInvite(prefs, "VIEWER")
        NodeSecurity.replaceLocalPassword(prefs, "correct horse battery staple", "new correct horse battery staple")
        assertTrue(NodeSecurity.canServe(prefs))
        assertTrue(NodeSecurity.sessionStatus(prefs, session) is NodeSecurity.SessionStatus.Invalid)
        assertNull(NodeSecurity.findInvite(prefs, invite.code))
        assertNotNull(NodeSecurity.login(prefs, "owner", "new correct horse battery staple"))
        assertNull(NodeSecurity.login(prefs, "owner", "correct horse battery staple"))
    }

    @Test fun `clearing all sessions removes the legacy role store too`() {
        val prefs = MemoryPreferences(mapOf("role_sessions" to "stale-session-state"))
        NodeSecurity.clearSession(prefs)
        assertFalse(prefs.contains("role_sessions"))
    }
}
