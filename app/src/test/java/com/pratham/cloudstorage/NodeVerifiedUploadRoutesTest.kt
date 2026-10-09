package com.pratham.cloudstorage

import com.google.gson.JsonParser
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import io.ktor.serialization.gson.gson
import kotlinx.coroutines.sync.Mutex
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Actual routes plus production authority/journal; real local disk substitutes SAF. */
class NodeVerifiedUploadRoutesTest {
    @get:Rule val temporary = TemporaryFolder()
    private val prefs = MemoryPreferences()
    private val owner: String get() = NodeSecurity.login(prefs, "owner", "synthetic owner password")!!
    private var root = "stable-root"
    private var available = true
    private fun ApplicationTestBuilder.setup(storage: OfflineStorage) {
        NodeSecurity.establishLocalOwner(prefs, "owner", "synthetic owner password")
        val journal = temporary.newFolder()
        application {
            install(ContentNegotiation) { gson() }
            routing {
                nodeAuthorization(prefs, { available })
                route("/api") { nodeVerifiedUploadRoutes(prefs, VerifiedUploadStore(journal, storage), { "TEST_NODE" }, { root }, { available }, Mutex()) }
            }
        }
    }
    private suspend fun HttpResponse.json() = JsonParser.parseString(bodyAsText()).asJsonObject
    private fun body(bytes: ByteArray, filename: String = "exact ü.txt", target: String = "Common") =
        """{"version":1,"filename":"$filename","targetPath":"$target","totalSize":${bytes.size},"chunkSize":3,"totalChunks":${maxOf(1, (bytes.size + 2) / 3)},"sha256":"${offlineHash(bytes)}","fingerprint":"${"1".repeat(64)}"}"""
    @Test fun realHttpLifecycleRequiresEveryChunkAndReturnsOnlyVerifiedFinalProof() = testApplication {
        val storage = VerifiedUploadStoreTest.Storage(temporary.newFolder()); setup(storage); val token = owner
        val bytes = "abcdef".toByteArray()
        val init = client.post("/api/uploads/v1/init") { bearerAuth(token); contentType(ContentType.Application.Json); setBody(body(bytes)) }
        assertEquals(HttpStatusCode.OK, init.status); val id = init.json()["uploadId"].asString
        assertEquals(HttpStatusCode.Conflict, client.post("/api/uploads/v1/$id/complete") { bearerAuth(token) }.status)
        for (index in listOf(1, 0)) {
            val part = bytes.copyOfRange(index * 3, index * 3 + 3)
            val response = client.put("/api/uploads/v1/$id/chunk?chunkIndex=$index") {
                bearerAuth(token); header("X-Chunk-Sha256", offlineHash(part)); setBody(part)
            }
            assertEquals(HttpStatusCode.OK, response.status); assertEquals(index, response.json()["chunkIndex"].asInt)
        }
        assertNull(storage.entry(CanonicalStoragePath.parse("Common/exact ü.txt")))
        val final = client.post("/api/uploads/v1/$id/complete") { bearerAuth(token) }.json()
        assertEquals("COMPLETED", final["state"].asString); assertEquals(offlineHash(bytes), final["sha256"].asString)
        assertEquals(bytes.size.toLong(), final["bytesWritten"].asLong); assertEquals("Common/exact ü.txt", final["path"].asString)
        assertArrayEquals(bytes, storage.input(CanonicalStoragePath.parse(final["path"].asString))!!.use { it.readBytes() })
        assertEquals("COMPLETED", client.delete("/api/uploads/v1/$id") { bearerAuth(token) }.json()["state"].asString)
    }
    @Test fun rootEmptyFilesAndMalformedInputUseRealGuardsWithoutForgedPermissions() = testApplication {
        val storage = VerifiedUploadStoreTest.Storage(temporary.newFolder()); setup(storage); val token = owner
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/uploads/v1/context").status)
        val viewer = NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "viewer")
        assertEquals(HttpStatusCode.Forbidden, client.post("/api/uploads/v1/init") { bearerAuth(viewer); setBody(body(byteArrayOf())) }.status)
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/uploads/v1/init") { bearerAuth(token); setBody(body(byteArrayOf()).replace("\"version\":1", "\"version\":1,\"version\":1")) }.status)
        val init = client.post("/api/uploads/v1/init") { bearerAuth(token); setBody(body(byteArrayOf(), "empty.txt", "")) }.json()
        val id = init["uploadId"].asString
        assertEquals(HttpStatusCode.BadRequest, client.put("/api/uploads/v1/$id/chunk?chunkIndex=0&chunkIndex=0") { bearerAuth(token); header("X-Chunk-Sha256", offlineHash(byteArrayOf())); setBody(byteArrayOf()) }.status)
        assertEquals(HttpStatusCode.OK, client.put("/api/uploads/v1/$id/chunk?chunkIndex=0") { bearerAuth(token); header("X-Chunk-Sha256", offlineHash(byteArrayOf())); setBody(byteArrayOf()) }.status)
        assertEquals("COMPLETED", client.post("/api/uploads/v1/$id/complete") { bearerAuth(token) }.json()["state"].asString)
        assertEquals(0L, storage.entry(CanonicalStoragePath.parse("empty.txt"))!!.size)
    }
    @Test fun foreignSessionRootReplacementAndLogoutCannotAdoptPersistedUpload() = testApplication {
        val storage = VerifiedUploadStoreTest.Storage(temporary.newFolder()); setup(storage); val token = owner
        val id = client.post("/api/uploads/v1/init") { bearerAuth(token); setBody(body("abc".toByteArray())) }.json()["uploadId"].asString
        val other = NodeSecurity.issueRoleSessionForContext(prefs, "MANAGER", "manager")
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/uploads/v1/$id/status") { bearerAuth(other) }.status)
         root = "replacement-root"
         assertEquals(HttpStatusCode.Forbidden, client.get("/api/uploads/v1/$id/status") { bearerAuth(token) }.status)
         assertEquals(HttpStatusCode.Forbidden, client.post("/api/uploads/v1/init") {
             bearerAuth(token); header("X-Storage-Context", "stable-root"); setBody(body("new".toByteArray(), "stale-context.txt"))
         }.status)
         root = "stable-root"; available = false
        assertEquals(HttpStatusCode.ServiceUnavailable, client.get("/api/uploads/v1/$id/status") { bearerAuth(token) }.status)
        available = true; NodeSecurity.logout(prefs, token)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/uploads/v1/$id/status") { bearerAuth(token) }.status)
        assertTrue(storage.root.list()!!.isEmpty())
    }
}
