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
}
