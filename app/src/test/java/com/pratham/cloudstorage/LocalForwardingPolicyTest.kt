package com.pratham.cloudstorage

import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.testApplication
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.gson.gson
import org.junit.Assert.*
import org.junit.Test
import java.net.URI

class LocalForwardingPolicyTest {
    @Test fun `identical client transfer IDs never share a cached upload buffer`() {
        val directory = java.nio.file.Files.createTempDirectory("forwarding-auth-").toFile()
        try {
            val id = java.util.UUID.randomUUID()
            val first = LocalForwardingPolicy.uploadFile(directory, id)
            first.writeText("first principal bytes")
            val second = LocalForwardingPolicy.uploadFile(directory, id)
            second.writeText("other principal bytes")
            assertEquals("first principal bytes", first.readText())
            assertNotEquals(first.canonicalPath, second.canonicalPath)
        } finally { directory.deleteRecursively() }
    }
    @Test fun `forwarding never targets a foreign host fragment static asset or ambiguous endpoint`() {
        for (path in listOf("https://evil.invalid/api/files", "//evil.invalid/api/files", "/api/../files", "/assets/key", "/api/files#fragment", "/api/\\files")) {
            try { LocalForwardingPolicy.url(path); fail(path) } catch (_: IllegalArgumentException) { }
        }
        try { LocalForwardingPolicy.url("/api/files?path=a", "path=b"); fail("Ambiguous query accepted") } catch (_: IllegalArgumentException) { }
        val target = URI(LocalForwardingPolicy.url("/api/file-content", "path=Common%2Fa.txt"))
        assertEquals("127.0.0.1", target.host)
        assertEquals("/api/file-content", target.path)
    }
    @Test fun `legacy upload streams are rejected before any forwarding buffer is created`() {
        for (path in listOf("/api/upload_chunk", "/api/upload_complete", "/api/folder_manifest", "/api/folder_complete", "/api/upload/archive", "/api/upload/archive/chunk", "/api/uploads/init", "/api/uploads/legacy/status")) {
            try { LocalForwardingPolicy.url(path); fail("Legacy upload path accepted: $path") }
            catch (error: IllegalArgumentException) { assertEquals("UPLOAD_CONTRACT_V1_REQUIRED", error.message) }
        }
        val v1 = URI(LocalForwardingPolicy.url("/api/uploads/v1/context"))
        assertEquals("/api/uploads/v1/context", v1.path)
    }
    @Test fun `relay and P2P header policy keeps credentials but discards identity and hop overrides`() {
        val headers = LocalForwardingPolicy.headers(mapOf("Authorization" to "Bearer synthetic", "X-Share-Access" to "synthetic-grant", "X-Session-Token" to "synthetic", "Host" to "evil", "X-Peer-Id" to "owner", "X-Actor-Name" to "owner", "Connection" to "keep-alive"))
        assertEquals(setOf("Authorization", "X-Share-Access", "X-Session-Token"), headers.keys)
        try { LocalForwardingPolicy.headers(mapOf("Authorization" to "Bearer a", "authorization" to "Bearer b")); fail("Duplicate auth accepted") } catch (_: IllegalArgumentException) { }
    }
    @Test fun `actual forwarded headers pass through production gate with role denial and session revocation`() = testApplication {
        val prefs = MemoryPreferences()
        NodeSecurity.establishLocalOwner(prefs, "owner", "synthetic owner password")
        val viewer = NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "guest")
        application {
            install(ContentNegotiation) { gson() }
            routing {
                nodeAuthorization(prefs)
                get("/api/files") { call.respond(HttpStatusCode.OK) }
                post("/api/delete") { call.respond(HttpStatusCode.OK) }
            }
        }
        val headers = LocalForwardingPolicy.headers(mapOf("Authorization" to "Bearer $viewer", "X-Peer-Id" to "owner"))
        val localTarget = URI(LocalForwardingPolicy.url("/api/files", "path=Common"))
        assertEquals(HttpStatusCode.OK, client.get(localTarget.rawPath + "?" + localTarget.rawQuery) { headers.forEach { (k,v) -> header(k,v) } }.status)
        assertEquals(HttpStatusCode.Forbidden, client.post("/api/delete?path=Common/file") { headers.forEach { (k,v) -> header(k,v) } }.status)
        NodeSecurity.logout(prefs, viewer)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/files?path=Common") { headers.forEach { (k,v) -> header(k,v) } }.status)
    }
    @Test fun `forwarded event credentials reject conflicts and share URLs reject injected origins`() {
        assertEquals("synthetic", LocalForwardingPolicy.sessionToken(mapOf("Authorization" to "Bearer synthetic", "X-Session-Token" to "synthetic")))
        assertNull(LocalForwardingPolicy.sessionToken(mapOf("Authorization" to "Bearer one", "X-Session-Token" to "two")))
        assertNull(LocalForwardingPolicy.sessionToken(mapOf("X-Peer-Id" to "owner")))
        assertEquals("https://relay.example", trustedShareOrigin("https://evil.example", "https://relay.example/path"))
        assertEquals("http://127.0.0.1:4175", trustedShareOrigin("http://127.0.0.1:4175", "https://relay.example"))
        assertEquals("https://relay.example", trustedShareOrigin("https://relay.example@evil.example", "https://relay.example"))
    }
    @Test fun `control resume path and peer must match issuing metadata request`() {
        val binding = DownloadControlBinding("peer-a", "/api/file-content?path=Common%2Ffile", mapOf("Authorization" to "Bearer synthetic"))
        assertTrue(binding.permits("peer-a", "/api/file-content?path=Common%2Ffile"))
        assertFalse(binding.permits("peer-b", binding.path))
        assertFalse(binding.permits("peer-a", "/api/file-content?path=Private%2Fother%2Ffile"))
    }
}
