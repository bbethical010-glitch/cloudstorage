package com.pratham.cloudstorage

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The fixture was written by the app's code from before this module existed (1.18, all values synthetic). Reading it
 * here stands in for a phone update: the owner, people, sessions, invitations and share links must all still work.
 */
class StoredDataSurvivesUpdateTest {
    private val fixture: JsonObject = JsonParser.parseString(
        javaClass.getResourceAsStream("/store-written-by-app-1.18.json")!!.reader().readText()).asJsonObject
    private val now = fixture["now"].asLong
    private fun text(key: String) = fixture[key].asString
    private fun store(name: String) = MemoryStore(fixture[name].asJsonObject.entrySet().associate { (key, entry) ->
        val value = entry.asJsonObject["value"].asString
        key to when (val type = entry.asJsonObject["type"].asString) {
            "String" -> value
            "Int" -> value.toInt()
            "Boolean" -> value.toBoolean()
            else -> error("Unexpected type $type")
        }
    })
    private fun valid(store: KeyValueStore, token: String) =
        assertIs<NodeSecurity.SessionStatus.Valid>(NodeSecurity.sessionStatus(store, token, now)).record

    @Test fun ownerPeopleSessionsAndInvitationsStillWork() {
        val store = store("nodeAuthSettings")
        assertTrue(NodeSecurity.canServe(store))
        assertEquals(text("generation"), NodeSecurity.ownerGeneration(store))
        assertEquals("OWNER", valid(store, text("ownerToken")).role)
        assertEquals(text("aliceProfileId"), valid(store, text("aliceToken")).profileId)
        assertEquals("VIEWER", assertNotNull(NodeSecurity.findInvite(store, text("inviteCode"))).role)
        assertEquals(listOf("alice", "owner"), NodeSecurity.listProfiles(store).map { it.displayName }.sorted())
        assertNotNull(NodeSecurity.login(store, "owner", "synthetic owner password", now))
        assertNotNull(NodeSecurity.login(store, "alice", "synthetic alice password", now))
        assertNull(NodeSecurity.login(store, "owner", "some other password", now))
    }

    @Test fun passwordProtectedShareLinksStillOpen() {
        val shares = PublicShareAccess({ text("generation") }, { now },
            persistence = PublicShareAccess.SharedPreferencesPersistence(store("cloudStorageApp")), authorityId = { "fixture-authority" })
        val token = text("shareToken")
        assertIs<PublicShareAccess.Result.Denied>(shares.authorize(token, PublicShareAccess.Operation.LIST, "Shared/docs"))
        assertIs<PublicShareAccess.Result.Denied>(shares.unlock(token, "some other password"))
        val grant = assertIs<PublicShareAccess.Result.Allowed<PublicShareAccess.Grant>>(shares.unlock(token, "synthetic share password")).value
        assertIs<PublicShareAccess.Result.Allowed<*>>(shares.authorize(token, PublicShareAccess.Operation.LIST, "Shared/docs", grant.accessToken))
    }

    /** Android hands out a new wrapper each time; a store that failed to save must stay untrusted through all of them. */
    @Test fun aFailedSaveIsRememberedAcrossWrappers() {
        val inner = store("nodeAuthSettings")
        assertTrue(NodeSecurity.canServe(WrappedStore(inner)))
        inner.failCommit = true
        assertFailsWith<IOException> { NodeSecurity.createProfile(WrappedStore(inner), "bob", "VIEWER", "synthetic bob password", now) }
        inner.failCommit = false
        assertFalse(NodeSecurity.canServe(WrappedStore(inner)))
        assertTrue(NodeSecurity.canServe(WrappedStore(store("nodeAuthSettings"))))
    }
}
