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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.sync.Mutex
import org.junit.Assert.*
import org.junit.Test

/** Real route/policy/session/receipt/revision code; only provider I/O is substituted. */
class NodeOfflineRoutesTest {
    private class Storage : OfflineStorage {
        val files = linkedMapOf("Common/a.txt" to "original".toByteArray())
        val directories = linkedSetOf("", "Common")
        val identities = mutableMapOf<String, String>()
        var mutations = 0
        var aborted = 0
        var failWrites = false
        var corruptStaging = false
        var onWrite: (() -> Unit)? = null
        var onEntry: (() -> Unit)? = null
        var inputOverride: (() -> java.io.InputStream)? = null
        var onBeforeMutation: (() -> Unit)? = null
        var failAbort = false
        override fun entry(path: CanonicalStoragePath): ShareStorage.Entry? {
            onEntry?.invoke()
            val bytes = files[path.relative]
            if (bytes == null && path.relative !in directories) return null
            return ShareStorage.Entry(path.segments.lastOrNull() ?: "root", path.relative, bytes == null, bytes?.size?.toLong() ?: 0, 0,
                identities[path.relative] ?: path.relative)
        }
        override fun children(path: CanonicalStoragePath) = (directories + files.keys).filter {
            it.isNotEmpty() && it.substringBeforeLast('/', "") == path.relative
        }.mapNotNull { entry(CanonicalStoragePath.parse(it)) }
        override fun input(path: CanonicalStoragePath) = inputOverride?.invoke() ?: files[path.relative]?.let(::ByteArrayInputStream)
        override fun mkdir(path: CanonicalStoragePath): Boolean {
            if (entry(path) != null) return false
            directories.add(path.relative); mutations++; return true
        }
        override fun rename(source: CanonicalStoragePath, destination: CanonicalStoragePath): Boolean {
            val bytes = files.remove(source.relative) ?: return false
            files[destination.relative] = bytes; mutations++; return true
        }
        override fun delete(path: CanonicalStoragePath): Boolean {
            if (entry(path) == null) return false
            files.keys.removeAll { it == path.relative || it.startsWith(path.relative + "/") }
            directories.removeAll { it == path.relative || it.startsWith(path.relative + "/") }
            mutations++; return true
        }
        override fun mkdir(path: CanonicalStoragePath, beforeMutation: () -> Unit): Boolean {
            onBeforeMutation?.invoke(); beforeMutation(); return mkdir(path)
        }
        override fun rename(source: CanonicalStoragePath, destination: CanonicalStoragePath, beforeMutation: () -> Unit): Boolean {
            onBeforeMutation?.invoke(); beforeMutation(); return rename(source, destination)
        }
        override fun delete(path: CanonicalStoragePath, beforeMutation: () -> Unit): Boolean {
            onBeforeMutation?.invoke(); beforeMutation(); return delete(path)
        }
        override fun stage(parent: CanonicalStoragePath, name: String): ShareStorage.PendingUpload {
            val bytes = object : ByteArrayOutputStream() {
                override fun write(buffer: ByteArray, offset: Int, length: Int) {
                    if (failWrites) throw java.io.IOException("Synthetic provider failure")
                    super.write(buffer, offset, length); onWrite?.invoke()
                }
            }
            return object : ShareStorage.PendingUpload {
                override val output = bytes
                override fun input() = ByteArrayInputStream(if (corruptStaging) byteArrayOf(1) else bytes.toByteArray())
                override fun commit(): Boolean {
                    if (entry(parent.child(name)) != null) return false
                    files[parent.child(name).relative] = bytes.toByteArray(); mutations++; return true
                }
                override fun abort() { aborted++; if (failAbort) throw java.io.IOException("Synthetic cleanup failure") }
            }
        }
    }
    private class Fixture {
        val prefs = MemoryPreferences()
        val storage = Storage()
        var rootAvailable = true
        val receipts = OfflineReceipts()
        val owner: String
        init {
            NodeSecurity.establishLocalOwner(prefs, "owner", "synthetic owner password")
            owner = NodeSecurity.login(prefs, "owner", "synthetic owner password")!!
        }
    }
    private fun ApplicationTestBuilder.setup(fixture: Fixture) {
        application {
            install(ContentNegotiation) { gson() }
            routing {
                nodeAuthorization(fixture.prefs, { fixture.rootAvailable })
                route("/api") { nodeOfflineRoutes(fixture.prefs, fixture.storage, { "TEST_NODE" }, { fixture.rootAvailable }, Mutex(), "root-incarnation", fixture.receipts) }
            }
        }
    }
    private suspend fun HttpResponse.json() = JsonParser.parseString(bodyAsText()).asJsonObject
    private fun HttpRequestBuilder.authority(fixture: Fixture, token: String = fixture.owner, context: String = "root-incarnation") {
        bearerAuth(token); header("X-Storage-Context", context)
    }
    private suspend fun io.ktor.client.HttpClient.mutate(f: Fixture, id: String, body: String, token: String = f.owner) = post("/api/offline/actions/$id") {
        authority(f, token); header("X-Offline-Fingerprint", offlineHash(body.toByteArray())); contentType(ContentType.Application.Json); setBody(body)
    }
    private suspend fun io.ktor.client.HttpClient.upload(f: Fixture, id: String, path: String, bytes: ByteArray, hash: String = offlineHash(bytes), size: Long = bytes.size.toLong(), token: String = f.owner) = put("/api/offline/actions/$id/file") {
        authority(f, token); parameter("path", path); parameter("sha256", hash); parameter("size", size)
        header("X-Offline-Fingerprint", offlineHash("$path\n$hash\n$size".toByteArray())); contentType(ContentType.Application.OctetStream); setBody(bytes)
    }
    @Test fun `context comes from authoritative session and missing revoked and wrong root requests do not mutate`() = testApplication {
        val f = Fixture(); setup(f)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/offline/context").status)
        val data = client.get("/api/offline/context") { bearerAuth(f.owner) }.json()
        val principal = StoragePrincipal((NodeSecurity.sessionStatus(f.prefs, f.owner) as NodeSecurity.SessionStatus.Valid).record)
        assertEquals(principal.profileId, data["profileId"].asString)
        assertEquals(principal.session.tokenHash, data["sessionHash"].asString)
        assertEquals("root-incarnation", data["storageId"].asString)
        assertFalse(data.toString().contains(f.owner))
        assertEquals(HttpStatusCode.Conflict, client.get("/api/offline/inspect?path=Common/a.txt") { authority(f, context = "old-root") }.status)
        f.rootAvailable = false
        assertEquals(HttpStatusCode.ServiceUnavailable, client.get("/api/offline/context") { bearerAuth(f.owner) }.status)
        f.rootAvailable = true; NodeSecurity.logout(f.prefs, f.owner)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/offline/context") { bearerAuth(f.owner) }.status)
        assertEquals(0, f.storage.mutations)
    }
    @Test fun `idempotent mkdir receipt is session scoped and immutable descriptors cannot replace work`() = testApplication {
        val f = Fixture(); setup(f)
        val body = """{"type":"mkdir","path":"Common","name":"new"}"""
        repeat(2) { assertEquals("COMPLETED", client.mutate(f, "mkdir-one", body).json()["state"].asString) }
        assertEquals(1, f.storage.mutations)
        assertEquals(HttpStatusCode.Conflict, client.mutate(f, "mkdir-one", body.replace("new", "different")).status)
        val other = NodeSecurity.issueRoleSessionForContext(f.prefs, "MANAGER", "owner")
        assertEquals(HttpStatusCode.NotFound, client.get("/api/offline/actions/mkdir-one") { authority(f, other) }.status)
        assertEquals(HttpStatusCode.Conflict, client.mutate(f, "other", body, other).status)
        assertEquals(1, f.storage.mutations)
    }
    @Test fun `actual byte checked staging preserves folder names empty files and repeated receipt without overwrite`() = testApplication {
        val f = Fixture(); setup(f)
        val bytes = ByteArray(140001) { (it % 251).toByte() }
        val path = "Common/folder/Unicode ü.txt"
        repeat(2) {
            val response = client.upload(f, "upload_f0", path, bytes)
            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(offlineHash(bytes), response.json()["sha256"].asString)
        }
        assertArrayEquals(bytes, f.storage.files[path])
        assertEquals(HttpStatusCode.OK, client.upload(f, "empty_f0", "Common/zero.txt", byteArrayOf()).status)
        assertEquals(0, f.storage.files["Common/zero.txt"]!!.size)
        assertEquals(HttpStatusCode.Conflict, client.upload(f, "other_f0", path, "overwrite".toByteArray()).status)
        assertArrayEquals(bytes, f.storage.files[path])
        assertEquals(HttpStatusCode.Conflict, client.upload(f, "upload_f0", "Common/other.txt", bytes).status)
    }
    @Test fun `wrong size hash provider write and stored-byte failures abort and retain uncertain receipt without retry`() = testApplication {
        val f = Fixture(); setup(f)
        val bytes = "exact bytes".toByteArray()
        assertEquals(HttpStatusCode.ServiceUnavailable, client.upload(f, "bad-size", "Common/bad-size", bytes, size = 1).status)
        assertEquals(HttpStatusCode.ServiceUnavailable, client.upload(f, "bad-hash", "Common/bad-hash", bytes, hash = "0".repeat(64)).status)
        f.storage.failWrites = true
        assertEquals(HttpStatusCode.ServiceUnavailable, client.upload(f, "write-fail", "Common/fail", bytes).status)
        f.storage.failWrites = false; f.storage.corruptStaging = true
        assertEquals(HttpStatusCode.ServiceUnavailable, client.upload(f, "corrupt", "Common/corrupt", bytes).status)
        f.storage.corruptStaging = false
        assertEquals(HttpStatusCode.ServiceUnavailable, client.upload(f, "corrupt", "Common/corrupt", bytes).status)
        assertEquals(4, f.storage.aborted)
        assertEquals(setOf("Common/a.txt"), f.storage.files.keys)
    }
    @Test fun `source content and provider replacement revisions forbid stale delete and rename`() = testApplication {
        val f = Fixture(); setup(f)
        val revision = client.get("/api/offline/inspect?path=Common/a.txt") { authority(f) }.json()["revision"].asString
        f.storage.files["Common/a.txt"] = "modified".toByteArray()
        val delete = """{"type":"delete","path":"Common/a.txt","sourceRevision":"$revision"}"""
        assertEquals(HttpStatusCode.Conflict, client.mutate(f, "delete-old", delete).status)
        f.storage.files["Common/a.txt"] = "original".toByteArray(); f.storage.identities["Common/a.txt"] = "replacement-document"
        assertEquals(HttpStatusCode.Conflict, client.mutate(f, "delete-replaced", delete).status)
        val fresh = client.get("/api/offline/inspect?path=Common/a.txt") { authority(f) }.json()["revision"].asString
        f.storage.files["Common/occupied"] = byteArrayOf(1)
        assertEquals(HttpStatusCode.Conflict, client.mutate(f, "rename-conflict", """{"type":"rename","path":"Common","oldName":"a.txt","newName":"occupied","sourceRevision":"$fresh"}""").status)
        assertEquals(0, f.storage.mutations)
        assertEquals(HttpStatusCode.OK, client.mutate(f, "delete-fresh", delete.replace(revision, fresh)).status)
        assertFalse(f.storage.files.containsKey("Common/a.txt"))
    }
    @Test fun `recursive forbidden trees role and internal scope cannot use offline routes as a bypass`() = testApplication {
        val f = Fixture(); setup(f)
        f.storage.directories.addAll(listOf("Common/Private", "Common/Private/other")); f.storage.files["Common/Private/other/secret"] = byteArrayOf(9)
        val editor = NodeSecurity.issueRoleSessionForContext(f.prefs, "EDITOR", "editor")
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/offline/inspect?path=Common") { authority(f, editor) }.status)
        val viewer = NodeSecurity.issueRoleSessionForContext(f.prefs, "VIEWER", "viewer")
        assertEquals(HttpStatusCode.Forbidden, client.mutate(f, "viewer-mkdir", """{"type":"mkdir","path":"Common","name":"new"}""", viewer).status)
        assertEquals(HttpStatusCode.Forbidden, client.upload(f, "viewer-upload", "Common/new", byteArrayOf(1), token = viewer).status)
        assertEquals(HttpStatusCode.Forbidden, client.upload(f, "internal", "Common/.partial_share_bad", byteArrayOf(1)).status)
        assertEquals(0, f.storage.mutations)
    }
    @Test fun `root or session loss during upload does not publish staged bytes`() = testApplication {
        val f = Fixture(); setup(f)
        f.storage.onWrite = { f.rootAvailable = false }
        assertEquals(HttpStatusCode.ServiceUnavailable, client.upload(f, "root-lost", "Common/root-lost", ByteArray(150000)).status)
        f.rootAvailable = true; f.storage.onWrite = { NodeSecurity.logout(f.prefs, f.owner) }
        assertEquals(HttpStatusCode.ServiceUnavailable, client.upload(f, "session-lost", "Common/session-lost", ByteArray(150000)).status)
        assertEquals(2, f.storage.aborted)
        assertEquals(setOf("Common/a.txt"), f.storage.files.keys)
    }
    @Test fun `cancel before dispatch creates a tombstone and receipt capacity never evicts retry safety`() = testApplication {
        val f = Fixture(); setup(f)
        assertEquals("CANCELLED", client.delete("/api/offline/actions/cancelled") { authority(f) }.json()["state"].asString)
        assertEquals(HttpStatusCode.Conflict, client.mutate(f, "cancelled", """{"type":"mkdir","path":"Common","name":"new"}""").status)
        assertEquals(0, f.storage.mutations)
        val receipts = OfflineReceipts(1)
        val (ticket, fresh) = receipts.begin("owner", "a", "f", "mkdir", "a")
        assertTrue(fresh); ticket.state = "COMPLETED"
        assertThrows(IllegalStateException::class.java) { receipts.begin("owner", "b", "f", "mkdir", "b") }
        assertFalse(receipts.begin("owner", "a", "f", "mkdir", "a").second)
        assertEquals("COMPLETED", receipts.get("owner", "a")!!.state)
    }
    @Test fun `strict duplicate fields traversal and mismatched descriptor are rejected before effects`() = testApplication {
        val f = Fixture(); setup(f)
        for (body in listOf("""{"type":"mkdir","type":"delete","path":"Common","name":"new"}""",
            """{"type":"mkdir","path":"../Common","name":"new"}""", """{"type":"mkdir","path":"Common","name":"../new"}""")) {
            assertEquals(HttpStatusCode.BadRequest, client.mutate(f, "invalid", body).status)
        }
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/offline/actions/fingerprint") {
            authority(f); header("X-Offline-Fingerprint", "0".repeat(64)); setBody("{}")
        }.status)
        assertEquals(0, f.storage.mutations)
    }
    @Test fun `in flight cancellation aborts staged bytes and completed receipt remains honest`() = testApplication {
        val f = Fixture(); setup(f)
        val ownerHash = (NodeSecurity.sessionStatus(f.prefs, f.owner) as NodeSecurity.SessionStatus.Valid).record.tokenHash
        f.storage.onWrite = { f.receipts.cancel(ownerHash, "cancel-flight") }
        val cancelled = client.upload(f, "cancel-flight", "Common/cancel-flight", ByteArray(150000))
        assertEquals(HttpStatusCode.Conflict, cancelled.status)
        assertEquals("CANCELLED", cancelled.json()["state"].asString)
        assertFalse(f.storage.files.containsKey("Common/cancel-flight")); assertEquals(1, f.storage.aborted)
        f.storage.onWrite = null
        assertEquals(HttpStatusCode.OK, client.upload(f, "already-committed", "Common/done", byteArrayOf(1)).status)
        assertEquals("COMPLETED", client.delete("/api/offline/actions/already-committed") { authority(f) }.json()["state"].asString)
        assertArrayEquals(byteArrayOf(1), f.storage.files["Common/done"])
    }
    @Test fun `directory revision includes new descendants even when provider timestamps do not change`() = testApplication {
        val f = Fixture(); setup(f)
        val revision = client.get("/api/offline/inspect?path=Common") { authority(f) }.json()["revision"].asString
        f.storage.files["Common/new-child"] = byteArrayOf(2)
        assertEquals(HttpStatusCode.Conflict, client.mutate(f, "stale-tree", """{"type":"delete","path":"Common","sourceRevision":"$revision"}""").status)
        assertTrue(f.storage.files.containsKey("Common/new-child")); assertEquals(0, f.storage.mutations)
    }
    @Test fun `authorized own workspace traversal is preserved while a foreign workspace is denied`() = testApplication {
        val f = Fixture(); setup(f)
        val editor = NodeSecurity.issueRoleSessionForContext(f.prefs, "EDITOR", "editor")
        val principal = StoragePrincipal((NodeSecurity.sessionStatus(f.prefs, editor) as NodeSecurity.SessionStatus.Valid).record)
        val path = "Private/${principal.profileId}/exact.txt"
        assertEquals(HttpStatusCode.OK, client.upload(f, "own-workspace", path, byteArrayOf(1, 2, 3), token = editor).status)
        assertArrayEquals(byteArrayOf(1, 2, 3), f.storage.files[path])
        assertEquals(HttpStatusCode.OK, client.get("/api/offline/inspect") { authority(f, editor); parameter("path", path) }.status)
        assertEquals(HttpStatusCode.Forbidden, client.upload(f, "foreign-workspace", "Private/other/secret", byteArrayOf(9), token = editor).status)
        assertFalse(f.storage.directories.contains("Private/other")); assertFalse(f.storage.files.containsKey("Private/other/secret"))
    }
    @Test fun `authority loss during provider metadata prevents staging and review response`() = testApplication {
        val f = Fixture(); setup(f)
        f.storage.onEntry = { f.rootAvailable = false }
        assertEquals(HttpStatusCode.ServiceUnavailable, client.upload(f, "metadata-loss", "root-file", byteArrayOf(1)).status)
        assertEquals(0, f.storage.mutations); assertEquals(0, f.storage.aborted)
        f.rootAvailable = true
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/offline/inspect?path=Common/a.txt") { authority(f) }.status)
        assertEquals(0, f.storage.mutations)
    }
    @Test fun `source review bounds actual provider bytes and reports a visible limit without mutation`() = testApplication {
        val f = Fixture(); setup(f)
        f.storage.inputOverride = { object : java.io.InputStream() {
            var remaining = 101L * 1024 * 1024
            override fun read(): Int = if (remaining-- > 0) 0 else -1
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (remaining <= 0) return -1
                val count = minOf(remaining, length.toLong()).toInt(); java.util.Arrays.fill(buffer, offset, offset + count, 0.toByte()); remaining -= count; return count
            }
        } }
        val response = client.get("/api/offline/inspect?path=Common/a.txt") { authority(f) }
        assertEquals(HttpStatusCode.PayloadTooLarge, response.status); assertEquals("SOURCE_REVIEW_LIMIT", response.json()["error"].asString)
        assertEquals(0, f.storage.mutations)
    }
    @Test fun `authority loss in the last destination lookup prevents publication`() = testApplication {
        val f = Fixture(); setup(f)
        var reads = 0
        f.storage.onEntry = { if (++reads == 2) f.rootAvailable = false }
        val response = client.upload(f, "last-lookup", "root-file", byteArrayOf(1))
        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertFalse(f.storage.files.containsKey("root-file")); assertEquals(1, f.storage.aborted)
    }
    @Test fun `late provider replacement or authority loss during mutation preparation is denied`() = testApplication {
        val f = Fixture(); setup(f)
        val revision = client.get("/api/offline/inspect?path=Common/a.txt") { authority(f) }.json()["revision"].asString
        f.storage.onBeforeMutation = { f.storage.identities["Common/a.txt"] = "late replacement" }
        assertEquals(HttpStatusCode.Conflict, client.mutate(f, "late-delete", """{"type":"delete","path":"Common/a.txt","sourceRevision":"$revision"}""").status)
        assertTrue(f.storage.files.containsKey("Common/a.txt")); assertEquals(0, f.storage.mutations)
        f.storage.onBeforeMutation = { f.rootAvailable = false }
        assertEquals(HttpStatusCode.ServiceUnavailable, client.mutate(f, "late-mkdir", """{"type":"mkdir","path":"Common","name":"new"}""").status)
        assertEquals(0, f.storage.mutations)
    }
    @Test fun `staged cleanup failure remains unconfirmed rather than a successful cancellation`() = testApplication {
        val f = Fixture(); setup(f)
        val ownerHash = (NodeSecurity.sessionStatus(f.prefs, f.owner) as NodeSecurity.SessionStatus.Valid).record.tokenHash
        f.storage.onWrite = { f.receipts.cancel(ownerHash, "cleanup-failure") }; f.storage.failAbort = true
        val response = client.upload(f, "cleanup-failure", "root-file", ByteArray(150000))
        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertEquals("NEEDS_REVIEW", response.json()["state"].asString)
        assertEquals(1, f.storage.aborted); assertFalse(f.storage.files.containsKey("root-file"))
    }
}
