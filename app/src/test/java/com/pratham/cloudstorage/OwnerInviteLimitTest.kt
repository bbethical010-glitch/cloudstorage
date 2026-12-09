package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test

/**
 * S15: there is exactly one OWNER (the local owner). createProfile/updateProfile already refuse to grant
 * OWNER; invitations must not be a side door (an OWNER invite used to create a second owner-role profile).
 */
class OwnerInviteLimitTest {
    private val password = "synthetic owner password"
    private fun owner() = MemoryPreferences().also { NodeSecurity.establishLocalOwner(it, "owner", password) }

    @Test fun `an OWNER invitation cannot be created`() {
        val prefs = owner()
        val failure = runCatching { NodeSecurity.createInvite(prefs, "OWNER") }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(NodeSecurity.listInvites(prefs).isEmpty())
    }

    @Test fun `manager remains the highest invitable role and is single use`() {
        val prefs = owner()
        val invite = NodeSecurity.createInvite(prefs, "MANAGER")
        assertEquals("MANAGER", invite.role)
        assertEquals(1, invite.redemptionLimit)
    }

    @Test fun `no profile other than the local owner ever holds OWNER`() {
        val prefs = owner()
        for (role in listOf("VIEWER", "EDITOR", "MANAGER")) NodeSecurity.createInvite(prefs, role)
        assertEquals(1, NodeSecurity.listProfiles(prefs).count { it.role == "OWNER" })
    }
}
