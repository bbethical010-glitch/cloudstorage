package com.pratham.cloudstorage

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.doublereceive.DoubleReceive
import io.ktor.serialization.gson.gson
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import io.ktor.server.application.install
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.junit.Assert.*
import org.junit.Test

class NodeAuthRoutesTest {
    private val password = "synthetic owner password"
    private fun owner() = MemoryPreferences().also { NodeSecurity.establishLocalOwner(it, "owner", password) }
    private fun ApplicationTestBuilder.auth(prefs: MemoryPreferences, clock: () -> Long = System::currentTimeMillis, allowed: Boolean = true) {
        application {
            install(DoubleReceive)
            install(ContentNegotiation) { gson() }
            routing { route("/api") { nodeAuthRoutes(prefs, { allowed }, clock) } }
        }
    }
    private suspend fun HttpResponse.json(): JsonObject = JsonParser.parseString(bodyAsText()).asJsonObject
    private suspend fun ApplicationTestBuilder.login(): String = client.post("/api/auth/login") {
        contentType(ContentType.Application.Json)
        setBody("""{"username":"owner","password":"$password"}""")
    }.also { assertEquals(HttpStatusCode.OK, it.status) }.json()["token"].asString

    @Test fun `remote signup cannot claim fresh reset or configured owner`() = testApplication {
        val prefs = MemoryPreferences()
        auth(prefs)
        repeat(3) { index ->
            if (index == 1) NodeSecurity.establishLocalOwner(prefs, "owner", password)
            if (index == 2) NodeSecurity.resetLocalOwner(prefs)
            val before = prefs.snapshot()
            val response = client.post("/api/auth/signup") { setBody("""{"username":"attacker","password":"attacker password"}""") }
            assertEquals(HttpStatusCode.Forbidden, response.status)
            assertEquals("LOCAL_OWNER_SETUP_REQUIRED", response.json()["error"].asString)
            assertEquals(before, prefs.snapshot())
        }
    }

    @Test fun `fresh owner cannot login before local establishment`() = testApplication {
        val prefs = MemoryPreferences()
        auth(prefs)
        assertTrue(client.get("/api/auth/status").json()["ownerSetupRequired"].asBoolean)
        assertEquals(HttpStatusCode.Locked, client.post("/api/auth/login") { setBody("{}") }.status)
        NodeSecurity.establishLocalOwner(prefs, "owner", password)
        assertFalse(client.get("/api/auth/status").json()["ownerSetupRequired"].asBoolean)
        val token = login()
        val me = client.get("/api/auth/me") { bearerAuth(token) }
        assertEquals(HttpStatusCode.OK, me.status)
        assertEquals("OWNER", me.json()["role"].asString)
        assertTrue(me.json()["permissions"].asJsonArray.any { it.asString == "DELETE" })
    }

    @Test fun `logout revokes only caller role session and is idempotent`() = testApplication {
        val prefs = owner()
        auth(prefs)
        val first = login()
        val second = NodeSecurity.issueRoleSessionForContext(prefs, "EDITOR", "editor")
        repeat(2) { assertEquals(HttpStatusCode.OK, client.post("/api/auth/logout") { bearerAuth(first) }.status) }
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/auth/me") { bearerAuth(first) }.status)
        val me = client.get("/api/auth/me") { header("X-Session-Token", second) }
        assertEquals(HttpStatusCode.OK, me.status)
        assertEquals("EDITOR", me.json()["role"].asString)
    }

    @Test fun `owner credentials remain reusable after logout and preference reload`() = testApplication {
        val prefs = owner()
        auth(prefs)
        val first = login()
        val credentials = prefs.snapshot().filterKeys { it.startsWith("password_") || it == "username" }
        assertEquals(HttpStatusCode.OK, client.post("/api/auth/logout") { bearerAuth(first) }.status)
        assertEquals(credentials, prefs.snapshot().filterKeys { it.startsWith("password_") || it == "username" })
        val next = login()
        assertNotEquals(first, next)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/auth/me") { bearerAuth(first) }.status)
        assertEquals(HttpStatusCode.OK, client.get("/api/auth/me") { bearerAuth(next) }.status)
        assertNotNull(NodeSecurity.login(MemoryPreferences(prefs.snapshot()), "owner", password))
    }

    @Test fun `verify preserves role token and original expiry without new session`() = testApplication {
        val prefs = owner()
        var now = 10_000L
        auth(prefs, { now })
        val token = NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "guest", now = now)
        val snapshot = prefs.snapshot()
        now += 1_000L
        val verify = client.post("/api/auth/verify") { setBody("""{"token":"$token","username":"owner"}""") }
        assertEquals(HttpStatusCode.OK, verify.status)
        assertEquals("VIEWER", verify.json()["role"].asString)
        assertEquals(token, verify.json()["token"].asString)
        assertEquals(10_000L + NodeSecurity.SESSION_TTL_MS, verify.json()["expiresAt"].asLong)
        assertEquals(snapshot, prefs.snapshot())
        now = 10_000L + NodeSecurity.SESSION_TTL_MS
        assertEquals(HttpStatusCode.Gone, client.post("/api/auth/verify") { setBody("""{"token":"$token"}""") }.status)
        assertEquals(HttpStatusCode.Gone, client.get("/api/auth/me") { bearerAuth(token) }.status)
    }

    @Test fun `invalid token cannot fall back to valid owner credentials`() = testApplication {
        auth(owner())
        assertEquals(HttpStatusCode.Unauthorized, client.post("/api/auth/verify") {
            setBody("""{"token":"revoked","username":"owner","password":"$password"}""")
        }.status)
    }

    @Test fun `missing conflicting malformed or duplicate headers cannot authenticate`() = testApplication {
        val prefs = owner()
        auth(prefs)
        val token = login()
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/auth/me").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/auth/me") { header("Authorization", token) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/auth/me") { bearerAuth(token); header("X-Session-Token", "other") }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/auth/me") { header("Authorization", "Bearer $token"); header("Authorization", "Bearer $token") }.status)
        assertEquals(HttpStatusCode.OK, client.get("/api/auth/me") { bearerAuth(token); header("X-Session-Token", token) }.status)
        client.post("/api/auth/logout") { bearerAuth(token); header("X-Session-Token", "other") }
        assertEquals(HttpStatusCode.OK, client.get("/api/auth/me") { bearerAuth(token) }.status)
    }

    @Test fun `malformed duplicate typed and oversized auth bodies fail without echo`() = testApplication {
        auth(owner())
        for (body in listOf("{username:'owner'}", "[]", "{} trailing", """{"username":"owner","username":"other"}""", """{"password":123}""")) {
            val response = client.post("/api/auth/login") { setBody(body) }
            assertEquals(HttpStatusCode.BadRequest, response.status)
            assertEquals("INVALID_AUTH_REQUEST", response.json()["error"].asString)
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, client.post("/api/auth/login") { setBody("x".repeat(16_385)) }.status)
    }

    @Test fun `failed credential login is denied and verify credential login succeeds`() = testApplication {
        auth(owner())
        assertEquals(HttpStatusCode.Unauthorized, client.post("/api/auth/login") { setBody("""{"username":"owner","password":"wrong"}""") }.status)
        val response = client.post("/api/auth/verify") { setBody("""{"username":"owner","password":"$password"}""") }
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("OWNER", response.json()["role"].asString)
    }

    @Test fun `rate denial has no credential or invite mutation`() = testApplication {
        val prefs = owner()
        auth(prefs, allowed = false)
        val snapshot = prefs.snapshot()
        for (path in listOf("signup", "login", "verify", "redeem-invite")) {
            val response = client.post("/api/auth/$path") { setBody("{}") }
            assertEquals(HttpStatusCode.TooManyRequests, response.status)
            assertEquals("60", response.headers["Retry-After"])
        }
        assertEquals(snapshot, prefs.snapshot())
    }

    @Test fun `only owner manages invitations and invalid role is rejected`() = testApplication {
        val prefs = owner()
        auth(prefs)
        val ownerToken = login()
        val viewerToken = NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "guest")
        for (token in listOf<String?>(null, viewerToken)) {
            val expected = if (token == null) HttpStatusCode.Unauthorized else HttpStatusCode.Forbidden
            assertEquals(expected, client.post("/api/auth/create-invite") { token?.let { bearerAuth(it) }; setBody("{}") }.status)
            assertEquals(expected, client.get("/api/auth/invites") { token?.let { bearerAuth(it) } }.status)
            assertEquals(expected, client.delete("/api/auth/invites/unknown") { token?.let { bearerAuth(it) } }.status)
        }
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/auth/create-invite") { bearerAuth(ownerToken); setBody("""{"role":"superuser"}""") }.status)
        val created = client.post("/api/auth/create-invite") { bearerAuth(ownerToken); setBody("""{"role":"MANAGER"}""") }.json()
        val code = created["code"].asString
        assertEquals(code, created["inviteCode"].asString)
        val preview = client.get("/api/auth/invite/$code")
        assertEquals(HttpStatusCode.OK, preview.status)
        assertEquals("MANAGER", preview.json()["role"].asString)
        assertFalse(preview.json().has("token"))
        val missingPassword = client.post("/api/auth/redeem-invite") { setBody("""{"inviteCode":"$code","displayName":"manager"}""") }
        assertEquals(HttpStatusCode.Unauthorized, missingPassword.status)
        assertEquals("AUTH_FAILED", missingPassword.json()["error"].asString)
        val redeemed = client.post("/api/auth/redeem-invite") {
            setBody("""{"inviteCode":"$code","displayName":"manager","username":"owner","password":"$password"}""")
        }
        assertEquals(HttpStatusCode.OK, redeemed.status)
        assertEquals("MANAGER", redeemed.json()["role"].asString)
        val used = client.post("/api/auth/redeem-invite") {
            setBody("""{"inviteCode":"$code","username":"owner","password":"$password"}""")
        }
        assertEquals(HttpStatusCode.Unauthorized, used.status)
        assertEquals("INVITE_ALREADY_USED", used.json()["error"].asString)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/auth/invite/$code").status)
        assertEquals(HttpStatusCode.Unauthorized, client.post("/api/auth/redeem-invite") {
            setBody("""{"inviteCode":"$code","username":"owner","password":"wrong password"}""")
        }.status)
        assertEquals(HttpStatusCode.OK, client.delete("/api/auth/invites/$code") { bearerAuth(ownerToken) }.status)
    }

    @Test fun `reset and replacement invalidate all role sessions and invites over HTTP`() = testApplication {
        val prefs = owner()
        auth(prefs)
        val token = login()
        val viewer = NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "guest")
        val invite = NodeSecurity.createInvite(prefs, "MANAGER")
        NodeSecurity.resetLocalOwner(prefs)
        NodeSecurity.establishLocalOwner(prefs, "owner", "replacement synthetic password")
        for (old in listOf(token, viewer)) assertEquals(HttpStatusCode.Unauthorized, client.get("/api/auth/me") { bearerAuth(old) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.post("/api/auth/redeem-invite") {
            setBody("""{"inviteCode":"${invite.code}","username":"owner","password":"$password"}""")
        }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.post("/api/auth/login") { setBody("""{"username":"owner","password":"$password"}""") }.status)
    }

    @Test fun `concurrent HTTP redemption of single use invite issues exactly one token`() = testApplication {
        val prefs = owner()
        auth(prefs)
        val invite = NodeSecurity.createInvite(prefs, "MANAGER")
        val responses = coroutineScope {
            (1..8).map { async {
                client.post("/api/auth/redeem-invite") {
                    setBody("""{"inviteCode":"${invite.code}","username":"owner","password":"$password"}""")
                }
            } }.awaitAll()
        }
        assertEquals(1, responses.count { it.status == HttpStatusCode.OK })
        assertEquals(7, responses.count { it.status == HttpStatusCode.Unauthorized })
    }

    @Test fun `storage failure fails closed without secret details and reset recovers`() = testApplication {
        val prefs = owner()
        auth(prefs)
        val token = login()
        prefs.failCommitAfterMemoryUpdate = true
        val response = client.post("/api/auth/logout") { bearerAuth(token) }
        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertEquals("AUTH_STORAGE_UNAVAILABLE", response.json()["error"].asString)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/auth/me") { bearerAuth(token) }.status)
        prefs.failCommitAfterMemoryUpdate = false
        NodeSecurity.resetLocalOwner(prefs)
        NodeSecurity.establishLocalOwner(prefs, "owner", password)
        assertNotNull(login())
    }

    @Test fun `authentication responses never permit caching`() = testApplication {
        auth(owner())
        val token = login()
        for (response in listOf(client.get("/api/auth/status"), client.get("/api/auth/me") { bearerAuth(token) }, client.get("/api/auth/me"))) {
            assertEquals("no-store", response.headers["Cache-Control"])
        }
    }

    @Test fun `profiles endpoint exposes stable metadata and owner-only mutations`() = testApplication {
        val prefs = owner()
        auth(prefs)
        val ownerToken = login()

        val created = client.post("/api/profiles") {
            bearerAuth(ownerToken)
            contentType(ContentType.Application.Json)
            setBody("""{"displayName":"same name","role":"EDITOR","password":"synthetic member password"}""")
        }
        assertEquals(HttpStatusCode.Created, created.status)
        val profileId = created.json()["profileId"].asString
        assertTrue(profileId.startsWith("profile_"))

        val listed = client.get("/api/profiles") { bearerAuth(ownerToken) }
        assertEquals(HttpStatusCode.OK, listed.status)
        assertTrue(listed.json()["profiles"].asJsonArray.any { it.asJsonObject["profileId"].asString == profileId })

        val renamed = client.patch("/api/profiles/$profileId") {
            bearerAuth(ownerToken)
            contentType(ContentType.Application.Json)
            setBody("""{"displayName":"renamed","revision":1}""")
        }
        assertEquals(HttpStatusCode.OK, renamed.status)
        assertEquals(profileId, renamed.json()["profileId"].asString)
        assertEquals("renamed", renamed.json()["displayName"].asString)

        val deleted = client.delete("/api/profiles/$profileId?revision=2") { bearerAuth(ownerToken) }
        assertEquals(HttpStatusCode.OK, deleted.status)
        assertTrue(deleted.json()["success"].asBoolean)
    }

    @Test fun `profiles endpoint denies viewer mutation and rejects owner role creation`() = testApplication {
        val prefs = owner()
        auth(prefs)
        val ownerToken = login()
        val viewerToken = NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "viewer")

        assertEquals(HttpStatusCode.Forbidden, client.post("/api/profiles") {
            bearerAuth(viewerToken)
            setBody("""{"displayName":"blocked","role":"EDITOR"}""")
        }.status)
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/profiles") {
            bearerAuth(ownerToken)
            setBody("""{"displayName":"second owner","role":"OWNER"}""")
        }.status)
    }

    @Test fun `Android-created usernames sign in through browser verify with exact role and capabilities`() = testApplication {
        val prefs = owner()
        val manager = ProfileManager(prefs)
        val generation = manager.ownerGeneration()
        for ((name, role) in listOf("alice" to "VIEWER", "bob" to "EDITOR", "carol" to "MANAGER")) {
            manager.locally(generation) { create(name, role, "$name test password") }
        }
        auth(prefs)
        for ((name, role) in listOf("alice" to "VIEWER", "bob" to "EDITOR", "carol" to "MANAGER")) {
            val response = client.post("/api/auth/verify") {
                setBody("""{"username":"$name","password":"$name test password"}""")
            }
            assertEquals(HttpStatusCode.OK, response.status)
            val token = response.json()["token"].asString
            val me = client.get("/api/auth/me") { bearerAuth(token) }.json()
            assertEquals(role, me["role"].asString)
            val permissions = me["permissions"].asJsonArray.map { it.asString }.toSet()
            assertEquals(role != "VIEWER", "UPLOAD" in permissions)
            assertEquals(role == "MANAGER", "RENAME" in permissions)
            assertEquals(role == "MANAGER", "DELETE" in permissions)
            assertEquals(HttpStatusCode.Forbidden, client.post("/api/profiles") {
                bearerAuth(token)
                setBody("""{"displayName":"intruder","role":"MANAGER","password":"not permitted"}""")
            }.status)
        }
    }

    @Test fun `credentialed profile signs in by id across rename password change and restart`() = testApplication {
        val prefs = owner()
        auth(prefs)
        val ownerToken = login()
        val created = client.post("/api/profiles") {
            bearerAuth(ownerToken)
            setBody("""{"displayName":"Member","role":"EDITOR","password":"member synthetic password"}""")
        }.json()
        val id = created["profileId"].asString
        val signedIn = client.post("/api/auth/login") {
            setBody("""{"username":"$id","password":"member synthetic password"}""")
        }
        assertEquals(HttpStatusCode.OK, signedIn.status)
        val token = signedIn.json()["token"].asString
        assertEquals(id, client.get("/api/auth/me") { bearerAuth(token) }.json()["profileId"].asString)
        val revision = created["revision"].asLong
        val changed = client.patch("/api/profiles/$id") {
            bearerAuth(ownerToken)
            setBody("""{"displayName":"Renamed","role":"VIEWER","password":"replacement member password","revision":"$revision"}""")
        }
        assertEquals(HttpStatusCode.OK, changed.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/auth/me") { bearerAuth(token) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.post("/api/auth/login") {
            setBody("""{"username":"$id","password":"member synthetic password"}""")
        }.status)
        val reload = MemoryPreferences(prefs.snapshot())
        val next = NodeSecurity.login(reload, id, "replacement member password")!!
        val record = (NodeSecurity.sessionStatus(reload, next) as NodeSecurity.SessionStatus.Valid).record
        assertEquals(id, record.profileId)
        assertEquals("VIEWER", record.role)
        assertEquals("Renamed", record.displayName)
        assertFalse(changed.bodyAsText().contains("password"))
        assertFalse(prefs.getString(NodeSecurity.STATE_KEY, "")!!.contains("replacement member password"))
    }
}
