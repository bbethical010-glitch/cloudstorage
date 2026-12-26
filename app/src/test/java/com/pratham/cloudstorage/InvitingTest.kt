package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InvitingTest {
    private val link = "https://relay.example/node/" + "AB".repeat(32)
    private val accounts = MemoryPreferences().also { NodeSecurity.establishLocalOwner(it, "maya", "a long enough password") }

    @Test fun whoIsInvitedCanSignInWithWhatTheyAreTold() {
        val yes = invite(accounts, link, " Sara ", VaultRole.Viewer) as Invited.Yes
        assertEquals(Invitation.Read(link, "Sara", "maya"), Invitation.read(yes.message))
        assertFalse(yes.password in yes.message)
        assertNotNull(NodeSecurity.login(accounts, "Sara", yes.password)); assertNull(NodeSecurity.login(accounts, "Sara", "a long enough password"))
        assertEquals("VIEWER", NodeSecurity.listProfiles(accounts).single { it.displayName == "Sara" }.role)
    }

    @Test fun whatCantBeIsSaidAndMakesNobody() {
        invite(accounts, link, "Sara", VaultRole.Editor)
        assertTrue((invite(accounts, link, "sara", VaultRole.Editor) as Invited.No).why.contains("already in use"))
        assertTrue((invite(accounts, link, "Maya", VaultRole.Editor) as Invited.No).why.contains("already in use"))
        assertTrue((invite(accounts, null, "Tom", VaultRole.Editor) as Invited.No).why.contains("link isn't ready"))
        assertTrue((invite(MemoryPreferences(), link, "Tom", VaultRole.Editor) as Invited.No).why.contains("Finish setting up"))
        assertEquals(listOf("maya", "Sara"), NodeSecurity.listProfiles(accounts).map { it.displayName })
    }
}
