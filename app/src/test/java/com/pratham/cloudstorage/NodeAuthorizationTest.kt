package com.pratham.cloudstorage

import com.google.gson.JsonParser
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.doublereceive.DoubleReceive
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.gson.gson
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.testApplication
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream

class NodeAuthorizationTest {
    private fun fixture(): Pair<MemoryPreferences, String> {
        val prefs = MemoryPreferences()
        NodeSecurity.establishLocalOwner(prefs, "owner", "synthetic owner password")
        return prefs to NodeSecurity.issueRoleSessionForContext(prefs, "EDITOR", "editor")
    }
    @Test fun `central gate denies forged peer role unknown routes and every restricted control`() = testApplication {
        val (prefs, editor) = fixture()
        var entered = 0
        application {
            install(DoubleReceive)
            install(ContentNegotiation) { gson() }
            routing {
                nodeAuthorization(prefs)
                post("/api/node/public") { entered++; call.respond(HttpStatusCode.OK) }
                get("/api/peers") { entered++; call.respond(HttpStatusCode.OK) }
                get("/api/unknown") { entered++; call.respond(HttpStatusCode.OK) }
                get("/api") { entered++; call.respond(HttpStatusCode.OK) }
                post("/api/auth/verify-suffix") { entered++; call.respond(HttpStatusCode.OK) }
            }
        }
        assertEquals(HttpStatusCode.Unauthorized, client.post("/api/node/public") { header("X-Peer-Id", "owner-peer"); setBody("{}") }.status)
        assertEquals(HttpStatusCode.Forbidden, client.post("/api/node/public") { bearerAuth(editor); setBody("{}") }.status)
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/peers") { bearerAuth(editor) }.status)
        assertEquals(HttpStatusCode.NotFound, client.get("/api/unknown") { bearerAuth(editor) }.status)
        assertEquals(HttpStatusCode.NotFound, client.get("/api") { bearerAuth(editor) }.status)
        assertEquals(HttpStatusCode.NotFound, client.post("/api/auth/verify-suffix").status)
        assertEquals(0, entered)
    }
    @Test fun `HTTP scope gate rejects all manifest bulk form and final target paths before mutation`() = testApplication {
        val (prefs, editor) = fixture()
        var entered = 0
        application {
            install(DoubleReceive)
            install(ContentNegotiation) { gson() }
            routing {
                nodeAuthorization(prefs)
                post("/api/folder_manifest") { entered++; call.respond(HttpStatusCode.OK) }
                post("/api/bulk_action") { entered++; call.respond(HttpStatusCode.OK) }
                post("/api/mkdir") { entered++; call.respond(HttpStatusCode.OK) }
                post("/api/uploads/init") { entered++; call.respond(HttpStatusCode.OK) }
                post("/api/upload/archive") { entered++; call.respond(HttpStatusCode.OK) }
            }
        }
        assertEquals(HttpStatusCode.Forbidden, client.post("/api/folder_manifest?path=/") { bearerAuth(editor); setBody("""[{"relativePath":"Private/other/file"}]""") }.status)
        assertEquals(HttpStatusCode.Forbidden, client.post("/api/bulk_action") { bearerAuth(editor); setBody("""{"action":"move","items":[{"path":"Common","name":"ok"}],"destinationPath":"Private/other"}""") }.status)
        assertEquals(HttpStatusCode.Forbidden, client.post("/api/mkdir") { bearerAuth(editor); contentType(ContentType.Application.FormUrlEncoded); setBody("path=Private%2Fother&name=folder") }.status)
        assertEquals(HttpStatusCode.Forbidden, client.post("/api/uploads/init") { bearerAuth(editor); setBody("""{"targetPath":"/","filename":".Profiles"}""") }.status)
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/upload/archive?targetPath=Common") { bearerAuth(editor); header("X-Target-Path", "Private%2Fother"); setBody("not a tar") }.status)
        assertEquals(0, entered)
        assertEquals(HttpStatusCode.OK, client.post("/api/mkdir") { bearerAuth(editor); contentType(ContentType.Application.FormUrlEncoded); setBody("path=Common&name=ok") }.status)
        assertEquals(1, entered)
    }
    @Test fun `ambiguous and malformed authorization input is rejected`() {
        for (json in listOf("{path:'Private/other'}", "{\"path\":\"Common\",\"path\":\"Private/other\"}", "{} trailing")) {
            try { strictAuthorizationJson(json); fail("Invalid JSON accepted") } catch (_: Exception) { }
        }
        try { NodeRequestPaths.paths("/api/files", mapOf("path" to listOf("Common", "Private/other"))); fail("Duplicate path accepted") } catch (_: IllegalArgumentException) { }
    }

    @Test fun `bulk download query JSON has the same strict contract as write bodies`() {
        for (items in listOf("[{path:'Common',name:'ok'}]", "[{\"path\":\"Common\",\"path\":\"Private/other\",\"name\":\"secret\"}]")) {
            try {
                NodeRequestPaths.paths("/api/download_bulk", mapOf("items" to listOf(items)))
                fail("Non-strict bulk query was accepted")
            } catch (_: Exception) { }
        }
    }
    @Test fun `complete method role classifier denies unknown methods and preserves declared roles`() {
        val roles = listOf("VIEWER", "EDITOR", "MANAGER", "OWNER")
        for (role in roles) {
            val session = SecuritySession("hash", role, 1, 2, "guest", "generation")
            assertTrue(NodeRoutePolicy.permits(NodeRoutePolicy.rule("GET", "/api/files")!!, session))
            assertEquals(role != "VIEWER", NodeRoutePolicy.permits(NodeRoutePolicy.rule("PUT", "/api/uploads/id/chunk")!!, session))
            assertEquals(role in setOf("MANAGER", "OWNER"), NodeRoutePolicy.permits(NodeRoutePolicy.rule("POST", "/api/delete")!!, session))
            assertEquals(role == "OWNER", NodeRoutePolicy.permits(NodeRoutePolicy.rule("GET", "/audit")!!, session))
        }
        assertNull(NodeRoutePolicy.rule("TRACE", "/api/files"))
        assertNull(NodeRoutePolicy.rule("POST", "/api/files"))
        assertNull(NodeRoutePolicy.rule("GET", "/api/auth/verify/anything"))
    }
    @Test fun `every retained method family uses the declared role gate`() {
        val public = listOf("GET /api/status", "GET /api/health", "GET /api/guest/files", "GET /api/share/token/files", "GET /api/share/token/download", "POST /api/share/token/unlock", "POST /api/share/token/upload")
        val browse = listOf("GET /api/files", "GET /api/search", "GET /api/storage", "GET /api/vault/metadata", "GET /api/file-content", "GET /api/media/token", "GET /api/download", "GET /api/download-folder", "GET /api/download_folder", "GET /api/download_bulk")
        val writes = listOf("POST /api/folder", "POST /api/mkdir", "POST /api/folder_manifest", "POST /api/folder_complete", "POST /api/upload/archive", "POST /api/upload/archive/chunk", "POST /api/upload_chunk", "POST /api/upload_complete", "POST /api/uploads/init", "PUT /api/uploads/id/chunk", "GET /api/uploads/id/status", "DELETE /api/uploads/id")
        val managers = listOf("POST /api/rename", "POST /api/bulk_action", "GET /api/shares", "POST /api/shares", "DELETE /api/shares/id", "GET /api/peers", "GET /api/activity", "GET /api/profiles", "POST /api/delete", "DELETE /api/delete", "POST /api/folder_delete")
        val owners = listOf("PUT /api/vault/metadata", "POST /api/profiles", "PATCH /api/profiles/id", "DELETE /api/profiles/id", "GET /api/trash", "GET /api/sync/folders", "POST /api/sync/folders", "DELETE /api/sync/folders", "GET /api/sync/status", "POST /api/sync/trigger", "POST /api/node/public", "POST /api/peers/role", "GET /audit", "GET /audit/export", "GET /analytics/summary", "GET /api/audit", "GET /api/audit/export", "GET /api/analytics/summary")
        for (role in listOf("VIEWER", "EDITOR", "MANAGER", "OWNER")) {
            val session = SecuritySession("hash", role, 1, 2, "same display", "generation")
            for ((routes, expected) in listOf(public to true, browse to true, writes to (role != "VIEWER"), managers to (role in setOf("OWNER", "MANAGER")), owners to (role == "OWNER"))) {
                for (route in routes) {
                    val (method, path) = route.split(' ', limit = 2)
                    val rule = NodeRoutePolicy.rule(method, path) ?: throw AssertionError("Unclassified $route")
                    assertEquals("$role $route", expected, NodeRoutePolicy.permits(rule, session))
                    if (method == "GET") assertEquals(rule, NodeRoutePolicy.rule("HEAD", path))
                    if (!rule.public) assertFalse(NodeRoutePolicy.permits(rule, null))
                }
            }
        }
    }
    @Test fun `root replacement denies handlers and recovers only on current root`() = testApplication {
        val (prefs, token) = fixture(); var rootCurrent = false; var entered = 0
        application { install(ContentNegotiation) { gson() }; routing { nodeAuthorization(prefs, rootAvailable = { rootCurrent }); get("/api/files") { entered++; call.respond(HttpStatusCode.OK) } } }
        assertEquals(HttpStatusCode.ServiceUnavailable, client.get("/api/files") { bearerAuth(token) }.status)
        assertEquals(0, entered)
        rootCurrent = true
        assertEquals(HttpStatusCode.OK, client.get("/api/files") { bearerAuth(token) }.status)
        assertEquals(1, entered)
    }
    @Test fun `events use session role and paths not peer names and unknown scope is owner only`() {
        val manager = SecuritySession("one", "MANAGER", 1, 2, "owner display", "generation")
        val profile = StorageAccessPolicy.profileId(manager)
        val roles = setOf("OWNER", "MANAGER")
        assertTrue(ScopedEventPolicy.permits(manager, listOf("Common/a", "Private/$profile/file"), roles))
        assertFalse(ScopedEventPolicy.permits(manager, listOf("Common/a", "Private/other/file"), roles))
        assertFalse(ScopedEventPolicy.permits(manager, null, roles))
        assertFalse(ScopedEventPolicy.permits(manager.copy(role = "VIEWER"), emptyList(), roles))
        assertTrue(ScopedEventPolicy.permits(manager.copy(role = "OWNER"), null, roles))
    }
    @Test fun `JSON depth and alternate content paths are bounded and unambiguous`() {
        try { strictAuthorizationJson("[".repeat(66) + "0" + "]".repeat(66)); fail("Depth limit ignored") } catch (_: IllegalArgumentException) { }
        try { NodeRequestPaths.paths("/api/file-content", mapOf("path" to listOf("Common/a"), "relativePath" to listOf("Private/other/a"))); fail("Conflicting content aliases") } catch (_: IllegalArgumentException) { }
        val rename = NodeRequestPaths.paths("/api/rename", emptyMap(), mapOf("path" to listOf("/Common"), "id" to listOf("old"), "newName" to listOf("new")))
        assertEquals(listOf("Common/old", "Common/new"), rename)
        assertEquals(listOf("Private/other/folder"), NodeRequestPaths.paths("/api/folder_delete", emptyMap(), mapOf("path" to listOf("Private/other"), "name" to listOf("folder"))))
        assertEquals(listOf("Common/source", "Common/backup"), NodeRequestPaths.paths("/api/sync/folders", emptyMap(), json = JsonParser.parseString("{\"path\":\"Common/source\",\"destinationPath\":\"Common/backup\"}")))
    }
    data class Node(val name: String, val children: List<Node>? = null)
    @Test fun `recursive archive filters private members and mutation preflight denies entire tree`() {
        val root = Node("root", listOf(Node("Common", listOf(Node("ok"))), Node("Private", listOf(Node("other", listOf(Node("secret")))))))
        val children: (Node) -> List<Node> = { it.children.orEmpty() }
        val directory: (Node) -> Boolean = { it.children != null }
        val allowed: (String) -> Boolean = { StorageAccessPolicy.canAccess("EDITOR", "caller", it) }
        val visible = AuthorizedStorageTree.visible(root, CanonicalStoragePath.parse(""), children, { it.name }, directory, allowed)
        assertEquals(listOf("", "Common", "Common/ok"), visible.map { it.second.relative })
        try { AuthorizedStorageTree.requireComplete(root, CanonicalStoragePath.parse(""), children, { it.name }, directory, allowed); fail("Mixed tree must be denied before deletion") } catch (_: StorageDeniedException) { }
    }
    @Test fun `archive member preflight rejects cross user traversal sibling and symlink`() {
        val allowed: (String) -> Boolean = { StorageAccessPolicy.canAccess("EDITOR", "caller", it) }
        for (name in listOf("Private/other/secret", "../escape", "content://provider/secret")) {
            val tar = tar(name)
            try { AuthorizedTarArchive.validate(tar, CanonicalStoragePath.parse(""), allowed); fail("Unauthorized tar entry accepted: $name") } catch (_: Exception) { } finally { tar.delete() }
        }
        val good = tar("good.txt")
        try { AuthorizedTarArchive.validate(good, CanonicalStoragePath.parse("Common"), allowed) } finally { good.delete() }
        val link = tar("link", true)
        try { AuthorizedTarArchive.validate(link, CanonicalStoragePath.parse("Common"), allowed); fail("Symlink accepted") } catch (_: IllegalArgumentException) { } finally { link.delete() }
    }
    private fun tar(name: String, link: Boolean = false): File {
        val file = File.createTempFile("auth-test-", ".tar")
        TarArchiveOutputStream(file.outputStream()).use { out ->
            val entry = if (link) TarArchiveEntry(name, org.apache.commons.compress.archivers.tar.TarConstants.LF_SYMLINK) else TarArchiveEntry(name)
            entry.size = 0; if (link) entry.linkName = "../escape"
            out.putArchiveEntry(entry); out.closeArchiveEntry()
        }
        return file
    }
    @Test fun `upload work ID never authorizes another session or destination or root`() {
        val (prefs, token) = fixture()
        val principal = StoragePrincipal((NodeSecurity.sessionStatus(prefs, token) as NodeSecurity.SessionStatus.Valid).record)
        val target = CanonicalStoragePath.parse("Common/file")
        val binding = StorageWorkBinding(principal.session.tokenHash, principal.session.generation, "root-a", target)
        assertTrue(binding.permits(principal, "root-a", target))
        assertFalse(binding.permits(principal, "root-b", target))
        assertFalse(binding.permits(principal, "root-a", CanonicalStoragePath.parse("Common/other")))
        val another = NodeSecurity.issueRoleSessionForContext(prefs, "EDITOR", "editor")
        val other = StoragePrincipal((NodeSecurity.sessionStatus(prefs, another) as NodeSecurity.SessionStatus.Valid).record)
        assertFalse(binding.permits(other, "root-a", target))
    }
}
