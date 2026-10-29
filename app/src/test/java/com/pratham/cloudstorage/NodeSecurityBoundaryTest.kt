package com.pratham.cloudstorage

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Exercises production authority; only preference I/O and the clock are controlled. */
class NodeSecurityBoundaryTest {
    private val password = "test owner password"
    private fun owner() = MemoryPreferences().also { NodeSecurity.establishLocalOwner(it, "owner", password) }

    @Test fun `local owner setup commits credentials and empty session state once`() {
        val prefs = MemoryPreferences()
        NodeSecurity.establishLocalOwner(prefs, "owner", password)
        assertEquals(1, prefs.commitCount)
        assertEquals(0, NodeSecurity.sessionCount(prefs))
    }

    @Test fun `reusing a role token cannot elevate role or extend expiry`() {
        val prefs = owner()
        val token = NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "guest", now = 10_000L)
        val snapshot = prefs.snapshot()
        try {
            NodeSecurity.issueRoleSessionForContext(prefs, "OWNER", "owner", token, now = 20_000L)
            fail("Role token must not be elevated")
        } catch (_: IllegalArgumentException) { }
        assertEquals(snapshot, prefs.snapshot())
        assertEquals(token, NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "guest", token, now = 20_000L))
        assertEquals(snapshot, prefs.snapshot())
    }

    @Test fun `revoked tokens cannot be reissued`() {
        val prefs = owner()
        val token = NodeSecurity.login(prefs, "owner", password)!!
        NodeSecurity.logout(prefs, token)
        try {
            NodeSecurity.issueRoleSessionForContext(prefs, "OWNER", "owner", token)
            fail("Revoked token must remain revoked")
        } catch (_: IllegalArgumentException) { }
        assertTrue(NodeSecurity.sessionStatus(prefs, token) is NodeSecurity.SessionStatus.Invalid)
    }

    @Test fun `corrupt persisted record disables serving until deliberate local reset`() {
        val prefs = owner()
        val token = NodeSecurity.login(prefs, "owner", password)!!
        val state = JsonParser.parseString(prefs.getString(NodeSecurity.STATE_KEY, null)).asJsonObject
        state.getAsJsonObject("sessions").getAsJsonObject(NodeSecurity.hashToken(token)).addProperty("generation", "foreign-generation")
        prefs.edit().putString(NodeSecurity.STATE_KEY, state.toString()).commit()
        assertFalse(NodeSecurity.canServe(prefs))
        assertNull(NodeSecurity.login(prefs, "owner", password))
        NodeSecurity.resetLocalOwner(prefs)
        NodeSecurity.establishLocalOwner(prefs, "replacement", "replacement owner password")
        assertTrue(NodeSecurity.canServe(prefs))
        assertTrue(NodeSecurity.sessionStatus(prefs, token) is NodeSecurity.SessionStatus.Invalid)
    }

    @Test fun `persistence failure after memory update fails closed until reset`() {
        val prefs = owner()
        val token = NodeSecurity.login(prefs, "owner", password)!!
        prefs.failCommitAfterMemoryUpdate = true
        try {
            NodeSecurity.logout(prefs, token)
            fail("Failed persistence must be surfaced")
        } catch (_: java.io.IOException) { }
        assertFalse(NodeSecurity.canServe(prefs))
        assertTrue(NodeSecurity.sessionStatus(prefs, token) is NodeSecurity.SessionStatus.Invalid)
        prefs.failCommitAfterMemoryUpdate = false
        NodeSecurity.resetLocalOwner(prefs)
        NodeSecurity.establishLocalOwner(prefs, "owner", password)
        assertTrue(NodeSecurity.canServe(prefs))
    }

    @Test fun `preference reload preserves role expiry and invite redemption state`() {
        val prefs = owner()
        val token = NodeSecurity.issueRoleSessionForContext(prefs, "EDITOR", "editor", now = 10_000L)
        val invite = NodeSecurity.createInvite(prefs, "MANAGER", now = 10_000L)
        assertNotNull(NodeSecurity.redeemInvite(prefs, invite.code, "manager", "owner", password, now = 20_000L))
        val reload = MemoryPreferences(prefs.snapshot())
        val status = NodeSecurity.sessionStatus(reload, token, now = 30_000L) as NodeSecurity.SessionStatus.Valid
        assertEquals("EDITOR", status.record.role)
        assertEquals(10_000L + NodeSecurity.SESSION_TTL_MS, status.record.expiresAt)
        assertNull(NodeSecurity.redeemInvite(reload, invite.code, "another", "owner", password, now = 30_000L))
    }

    @Test fun `thirty day invite does not disable owner login or logout after reload`() {
        val prefs = owner()
        val original = NodeSecurity.login(prefs, "owner", password)!!
        val invite = NodeSecurity.createInvite(prefs, "EDITOR", expiryHours = 720)
        val reloaded = MemoryPreferences(prefs.snapshot())
        assertTrue("Creating a supported 30-day link must not invalidate authentication state", NodeSecurity.canServe(reloaded))
        assertEquals(invite, NodeSecurity.findInvite(reloaded, invite.code))
        assertTrue(NodeSecurity.logout(reloaded, original))
        assertNotNull(NodeSecurity.login(reloaded, "owner", password))
    }

    @Test fun `maximum invite lifetime survives reload but corrupt overlong lifetime fails closed`() {
        val prefs = owner()
        val invite = NodeSecurity.createInvite(prefs, "VIEWER", expiryHours = 8760)
        val reloaded = MemoryPreferences(prefs.snapshot())
        val redeemed = NodeSecurity.redeemInvite(reloaded, invite.code, "guest", "owner", password)
        assertEquals("VIEWER", redeemed?.second)
        val state = JsonParser.parseString(reloaded.getString(NodeSecurity.STATE_KEY, null)).asJsonObject
        state.getAsJsonObject("invites").getAsJsonObject(invite.code).addProperty("expiresAt", invite.expiresAt + 1)
        reloaded.edit().putString(NodeSecurity.STATE_KEY, state.toString()).commit()
        assertFalse(NodeSecurity.canServe(reloaded))
        assertNull(NodeSecurity.login(reloaded, "owner", password))
    }

    @Test fun `single use invite concurrent redemption succeeds exactly once`() {
        val prefs = owner()
        val invite = NodeSecurity.createInvite(prefs, "MANAGER")
        val executor = Executors.newFixedThreadPool(8)
        val barrier = CyclicBarrier(8)
        try {
            val results = (1..8).map { executor.submit(Callable {
                barrier.await(10, TimeUnit.SECONDS)
            NodeSecurity.redeemInvite(prefs, invite.code, "guest", "owner", password)
            }) }.map { it.get(15, TimeUnit.SECONDS) }
            assertEquals(1, results.count { it != null })
        } finally { executor.shutdownNow() }
    }

    @Test fun `password replacement racing login cannot retain old authenticated tokens`() {
        val prefs = owner()
        val executor = Executors.newFixedThreadPool(2)
        val barrier = CyclicBarrier(2)
        try {
            val login = executor.submit(Callable {
                barrier.await(10, TimeUnit.SECONDS)
                NodeSecurity.login(prefs, "owner", password)
            })
            val replacement = executor.submit(Callable {
                barrier.await(10, TimeUnit.SECONDS)
                NodeSecurity.replaceLocalPassword(prefs, password, "new test owner password")
            })
            val token = login.get(15, TimeUnit.SECONDS)
            replacement.get(15, TimeUnit.SECONDS)
            if (token != null) assertTrue(NodeSecurity.sessionStatus(prefs, token) is NodeSecurity.SessionStatus.Invalid)
            assertNull(NodeSecurity.login(prefs, "owner", password))
            assertNotNull(NodeSecurity.login(prefs, "owner", "new test owner password"))
        } finally { executor.shutdownNow() }
    }

    @Test fun `owner mutation cannot use a revoked authorization snapshot`() {
        val prefs = owner()
        val token = NodeSecurity.login(prefs, "owner", password)!!
        NodeSecurity.replaceLocalPassword(prefs, password, "new test owner password")
        val invite = NodeSecurity.withSession(prefs, token, "OWNER") {
            NodeSecurity.createInvite(prefs, "OWNER")
        }
        assertNull(invite)
        assertTrue(NodeSecurity.listInvites(prefs).isEmpty())
    }

    @Test fun `stale startup callback is rejected after reset or password replacement`() {
        val prefs = owner()
        val generation = NodeSecurity.ownerGeneration(prefs)!!
        NodeSecurity.replaceLocalPassword(prefs, password, "new test owner password")
        var started = false
        assertFalse(NodeSecurity.withOwnerGeneration(prefs, generation) { started = true })
        assertFalse(started)
        val newGeneration = NodeSecurity.ownerGeneration(prefs)!!
        assertTrue(NodeSecurity.withOwnerGeneration(prefs, newGeneration) { started = true })
        NodeSecurity.resetLocalOwner(prefs)
        assertFalse(NodeSecurity.withOwnerGeneration(prefs, newGeneration) { fail("Reset node must not start") })
    }
}
