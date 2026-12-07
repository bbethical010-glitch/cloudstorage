package com.pratham.cloudstorage

import io.ktor.server.application.*
import io.ktor.server.engine.connector
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest
import java.util.UUID

/**
 * Day 2 (S08): the app side of a relay upload. The relay sends a v1 chunk as START, 64 KiB DATA
 * packets and END; StreamingUploadProxySession must reassemble the exact bytes, verify the
 * declared hash, forward them once to the local node, and release its wake-lock work token.
 */
class StreamingUploadReassemblyTest {
    private val packet = 64 * 1024
    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun send(proxy: StreamingUploadProxySession, body: ByteArray) {
        var seq = 0L
        proxy.handlePacket(1, seq++, byteArrayOf())
        var offset = 0
        while (offset < body.size) {
            val end = minOf(offset + packet, body.size)
            proxy.handlePacket(0, seq++, body.copyOfRange(offset, end))
            offset = end
        }
        proxy.handlePacket(2, seq, byteArrayOf())
    }

    @Test fun `a 5 MiB chunk is reassembled from 64 KiB packets and forwarded byte for byte`() = testApplication {
        environment { connector { host = "127.0.0.1"; port = DEFAULT_PORT } }
        val received = CompletableDeferred<ByteArray>()
        var calls = 0
        application {
            routing {
                put("/api/uploads/v1/{id}/chunk") {
                    calls++
                    val bytes = call.receive<ByteArray>()
                    received.complete(bytes)
                    call.respondText("""{"chunkIndex":0}""", io.ktor.http.ContentType.Application.Json)
                }
            }
        }
        startApplication()
        val directory = java.nio.file.Files.createTempDirectory("reassembly-").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val body = ByteArray(5 * 1024 * 1024 + 17) { (it * 31 + 7).toByte() }
        val workBefore = NodeActivity.tracker.activeCount()
        try {
            val response = CompletableDeferred<Int>()
            val tempFile = LocalForwardingPolicy.uploadFile(directory, UUID.randomUUID())
            val proxy = StreamingUploadProxySession(
                scope, client, "PUT", "/api/uploads/v1/${"a".repeat(64)}/chunk", "chunkIndex=0",
                mapOf("Content-Type" to "application/octet-stream", "X-Content-SHA256" to sha256(body)),
                body.size.toLong(), tempFile,
                onResponse = { status, _, _ -> response.complete(status) },
                onFailure = { response.completeExceptionally(it) },
                log = { _, _ -> },
            )
            assertEquals("an open relay stream counts as node work", workBefore + 1, NodeActivity.tracker.activeCount())
            send(proxy, body)
            assertEquals(200, withTimeout(15_000) { response.await() })
            val forwarded = withTimeout(5_000) { received.await() }
            assertEquals(body.size, forwarded.size)
            assertEquals(sha256(body), sha256(forwarded))
            assertEquals(1, calls)
            withTimeout(5_000) { while (tempFile.exists()) delay(20) }
            assertEquals("work token released after forwarding", workBefore, NodeActivity.tracker.activeCount())
        } finally {
            scope.cancel()
            directory.deleteRecursively()
        }
    }

    @Test fun `a hash mismatch fails before anything reaches the node and releases the work token`() = runBlocking {
        val directory = java.nio.file.Files.createTempDirectory("reassembly-mismatch-").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val body = ByteArray(3 * packet + 5) { it.toByte() }
        val workBefore = NodeActivity.tracker.activeCount()
        try {
            val failure = CompletableDeferred<String>()
            var forwarded = false
            val proxy = StreamingUploadProxySession(
                scope, io.ktor.client.HttpClient(io.ktor.client.engine.okhttp.OkHttp), "PUT",
                "/api/uploads/v1/${"b".repeat(64)}/chunk", "chunkIndex=0",
                mapOf("X-Content-SHA256" to "0".repeat(64)), body.size.toLong(),
                LocalForwardingPolicy.uploadFile(directory, UUID.randomUUID()),
                onResponse = { _, _, _ -> forwarded = true },
                onFailure = { failure.complete(it.message.orEmpty()) },
                log = { _, _ -> },
            )
            send(proxy, body)
            assertEquals("UPLOAD_HASH_MISMATCH", withTimeout(5_000) { failure.await() })
            assertFalse(forwarded)
            assertEquals(workBefore, NodeActivity.tracker.activeCount())
        } finally {
            scope.cancel()
            directory.deleteRecursively()
        }
    }

    @Test fun `out of order packets fail the stream instead of corrupting it`() = runBlocking {
        val directory = java.nio.file.Files.createTempDirectory("reassembly-order-").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val failure = CompletableDeferred<String>()
            val proxy = StreamingUploadProxySession(
                scope, io.ktor.client.HttpClient(io.ktor.client.engine.okhttp.OkHttp), "PUT",
                "/api/uploads/v1/${"c".repeat(64)}/chunk", "chunkIndex=0", emptyMap(), 2L * packet,
                LocalForwardingPolicy.uploadFile(directory, UUID.randomUUID()),
                onResponse = { _, _, _ -> }, onFailure = { failure.complete(it.message.orEmpty()) }, log = { _, _ -> },
            )
            proxy.handlePacket(1, 0, byteArrayOf())
            proxy.handlePacket(0, 2, ByteArray(packet))
            assertEquals("Sequence mismatch: expected 1, got 2", withTimeout(5_000) { failure.await() })
        } finally {
            scope.cancel()
            directory.deleteRecursively()
        }
    }
}
