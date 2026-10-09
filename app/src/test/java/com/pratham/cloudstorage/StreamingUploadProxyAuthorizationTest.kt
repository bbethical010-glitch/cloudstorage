package com.pratham.cloudstorage

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.engine.connector
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.doublereceive.DoubleReceive
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.testApplication
import io.ktor.serialization.gson.gson
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class StreamingUploadProxyAuthorizationTest {
    @Test fun `stream sequence gaps fail explicitly and never invoke a success response`() = runBlocking {
        val directory = java.nio.file.Files.createTempDirectory("stream-sequence-").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val failed = CompletableDeferred<String>()
            var succeeded = false
            val proxy = StreamingUploadProxySession(
                scope, io.ktor.client.HttpClient(io.ktor.client.engine.okhttp.OkHttp), "POST", "/api/mkdir", "",
                emptyMap(), 1, LocalForwardingPolicy.uploadFile(directory, java.util.UUID.randomUUID()),
                onResponse = { _, _, _ -> succeeded = true },
                onFailure = { failed.complete(it.message.orEmpty()) },
                log = { _, _ -> }
            )
            proxy.handlePacket(1, 0, byteArrayOf())
            proxy.handlePacket(0, 2, byteArrayOf(1))
            assertEquals("Sequence mismatch: expected 1, got 2", withTimeout(5_000) { failed.await() })
            assertFalse(succeeded)
        } finally {
            scope.cancel()
            directory.deleteRecursively()
        }
    }

    @Test fun `declared oversized stream fails before forwarding or publication`() = runBlocking {
        val directory = java.nio.file.Files.createTempDirectory("stream-limit-").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val failed = CompletableDeferred<String>()
            var succeeded = false
            val proxy = StreamingUploadProxySession(
                scope, io.ktor.client.HttpClient(io.ktor.client.engine.okhttp.OkHttp), "POST", "/api/mkdir", "",
                emptyMap(), 50L * 1024 * 1024 + 1, LocalForwardingPolicy.uploadFile(directory, java.util.UUID.randomUUID()),
                onResponse = { _, _, _ -> succeeded = true },
                onFailure = { failed.complete(it.message.orEmpty()) },
                log = { _, _ -> }
            )
            proxy.handlePacket(1, 0, byteArrayOf())
            assertEquals("STREAM_BODY_TOO_LARGE", withTimeout(5_000) { failed.await() })
            assertFalse(succeeded)
        } finally {
            scope.cancel()
            directory.deleteRecursively()
        }
    }

    @Test fun `actual binary upload proxy preserves session role denial and logout before storage`() = testApplication {
        environment { connector { host = "127.0.0.1"; port = DEFAULT_PORT } }
        val prefs = MemoryPreferences()
        NodeSecurity.establishLocalOwner(prefs, "owner", "synthetic owner password")
        val editor = NodeSecurity.issueRoleSessionForContext(prefs, "EDITOR", "editor")
        val viewer = NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "viewer")
        var entered = 0
        application {
            install(DoubleReceive)
            install(ContentNegotiation) { gson() }
            routing {
                nodeAuthorization(prefs)
                post("/api/mkdir") {
                    assertEquals("Common", call.receiveParameters()["path"])
                    entered++
                    call.respondText("authorized mutation")
                }
            }
        }
        startApplication()
        val directory = java.nio.file.Files.createTempDirectory("binary-forwarding-").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            suspend fun forward(token: String): Pair<Int, String> {
                val response = CompletableDeferred<Pair<Int, String>>()
                val logs = java.util.Collections.synchronizedList(mutableListOf<String>())
                val file = LocalForwardingPolicy.uploadFile(directory, java.util.UUID.randomUUID())
                val proxy = StreamingUploadProxySession(
                    scope, client, "POST", "/api/mkdir", "",
                    mapOf("Authorization" to "Bearer $token", "X-Peer-Id" to "spoofed-owner", "Content-Type" to "application/x-www-form-urlencoded"),
                    20, file,
                    onResponse = { status, _, bytes -> response.complete(status to bytes.toString(Charsets.UTF_8)) },
                    onFailure = { response.completeExceptionally(AssertionError("Proxy failed: ${logs.joinToString()}")) },
                    log = { _, message -> logs.add(message) } // Android logging I/O only.
                )
                proxy.handlePacket(1, 0, byteArrayOf())
                proxy.handlePacket(0, 1, "path=Common&name=new".toByteArray())
                proxy.handlePacket(2, 2, byteArrayOf())
                return withTimeout(10_000) { response.await() }
            }
            assertEquals(403, forward(viewer).first)
            assertEquals(0, entered)
            assertEquals(200 to "authorized mutation", forward(editor))
            assertEquals(1, entered)
            NodeSecurity.logout(prefs, editor)
            assertEquals(401, forward(editor).first)
            assertEquals(1, entered)
        } finally {
            scope.cancel()
            directory.deleteRecursively()
        }
    }
    @Test fun `offline PUT traverses actual buffered forwarding into byte checked host receipt`() = testApplication {
        environment { connector { host = "127.0.0.1"; port = DEFAULT_PORT } }
        val prefs = MemoryPreferences(); NodeSecurity.establishLocalOwner(prefs, "owner", "synthetic owner password")
        val token = NodeSecurity.login(prefs, "owner", "synthetic owner password")!!
        val files = mutableMapOf<String, ByteArray>()
        val storage = object : OfflineStorage {
            override fun entry(path: CanonicalStoragePath): ShareStorage.Entry? = when {
                path.relative.isEmpty() -> ShareStorage.Entry("root", "", true, 0, 0)
                path.relative in files -> ShareStorage.Entry(path.segments.last(), path.relative, false, files[path.relative]!!.size.toLong(), 0)
                else -> null
            }
            override fun children(path: CanonicalStoragePath) = emptyList<ShareStorage.Entry>()
            override fun input(path: CanonicalStoragePath) = files[path.relative]?.inputStream()
            override fun mkdir(path: CanonicalStoragePath) = false
            override fun rename(source: CanonicalStoragePath, destination: CanonicalStoragePath) = false
            override fun delete(path: CanonicalStoragePath) = false
            override fun stage(parent: CanonicalStoragePath, name: String): ShareStorage.PendingUpload {
                val output = java.io.ByteArrayOutputStream()
                return object : ShareStorage.PendingUpload {
                    override val output = output
                    override fun input() = output.toByteArray().inputStream()
                    override fun commit(): Boolean { files[parent.child(name).relative] = output.toByteArray(); return true }
                    override fun abort() { output.reset() }
                }
            }
        }
        application {
            install(ContentNegotiation) { gson() }
            routing { nodeAuthorization(prefs); route("/api") { nodeOfflineRoutes(prefs, storage, { "TEST" }, { true }, kotlinx.coroutines.sync.Mutex(), "root-original") } }
        }
        startApplication()
        val bytes = ByteArray(7 * 1024 * 1024 + 17) { (it % 251).toByte() }
        val hash = offlineHash(bytes); val fingerprint = offlineHash("Unicode ü.txt\n$hash\n${bytes.size}".toByteArray())
        val directory = java.nio.file.Files.createTempDirectory("offline-binary-forwarding-").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val response = CompletableDeferred<Pair<Int, String>>()
            val proxy = StreamingUploadProxySession(scope, client, "PUT", "/api/offline/actions/offline_f0/file",
                "path=Unicode%20%C3%BC.txt&sha256=$hash&size=${bytes.size}",
                mapOf("Authorization" to "Bearer $token", "X-Storage-Context" to "root-original", "X-Offline-Fingerprint" to fingerprint, "Content-Type" to "application/octet-stream"),
                bytes.size.toLong(), LocalForwardingPolicy.uploadFile(directory, java.util.UUID.randomUUID()),
                onResponse = { status, _, body -> response.complete(status to body.toString(Charsets.UTF_8)) },
                onFailure = { response.completeExceptionally(it) }, log = { _, _ -> })
            var sequence = 0L
            for (offset in bytes.indices step (64 * 1024)) proxy.handlePacket(0, sequence++, bytes.copyOfRange(offset, minOf(bytes.size, offset + 64 * 1024)))
            proxy.finish() // Relay stream-request-end invokes the same production boundary.
            val result = withTimeout(10000) { response.await() }
            assertEquals(200, result.first)
            val receipt = com.google.gson.JsonParser.parseString(result.second).asJsonObject
            assertEquals("COMPLETED", receipt["state"].asString); assertEquals(fingerprint, receipt["fingerprint"].asString)
            assertArrayEquals(bytes, files["Unicode ü.txt"])
        } finally { scope.cancel(); directory.deleteRecursively() }
    }
}
