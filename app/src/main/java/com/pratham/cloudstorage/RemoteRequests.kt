package com.pratham.cloudstorage

import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID

/** Actual native control request/response boundary. All buffers and outstanding requests are bounded. */
internal class RemoteRequests(
    private val send: (String) -> Boolean,
    private val timeoutMillis: Long = 120_000,
    private val maxBytes: Int = 8 * 1024 * 1024
) {
    data class Response(val status: Int, val body: ByteArray)
    private class Pending {
        val result = CompletableDeferred<Response>()
        val bytes = ByteArrayOutputStream()
        var status: Int? = null
        var size: Long = -1
    }
    private val pending = mutableMapOf<String, Pending>()
    private val gson = Gson()
    private var closed = false

    suspend fun request(path: String, method: String, headers: Map<String, String>, body: String? = null, query: String = ""): Response {
        LocalForwardingPolicy.url(path, query)
        val id = UUID.randomUUID().toString()
        val item = Pending()
        synchronized(this) {
            check(!closed) { "Remote connection is closed" }
            check(pending.size < 8) { "Too many pending remote requests" }
            pending[id] = item // Register before send: a synchronous response is valid.
        }
        try {
            val message = gson.toJson(mapOf("type" to "req", "id" to id, "method" to method,
                "path" to path, "query" to query, "headers" to headers, "body" to body))
            if (!send(message)) throw IOException("Remote channel rejected request")
            return withTimeout(timeoutMillis) { item.result.await() }
        } finally {
            synchronized(this) { pending.remove(id) }
            if (!item.result.isCompleted) {
                item.result.cancel()
                runCatching { send(gson.toJson(mapOf("type" to "download_error", "transferId" to id, "error" to "REQUEST_CANCELLED"))) }
            }
        }
    }

    @Synchronized fun text(message: JsonObject) {
        val id = (message["id"] ?: message["transferId"])?.asString ?: return
        val item = pending[id] ?: return
        try {
            when (message["type"]?.asString) {
                "res" -> {
                    check(item.status == null && item.bytes.size() == 0) { "Duplicate response" }
                    val encoded = message["body"]?.takeUnless { it.isJsonNull }?.asString.orEmpty()
                    require(encoded.length <= (maxBytes * 4L / 3 + 4)) { "Remote response too large" }
                    val body = Base64.getDecoder().decode(encoded)
                    require(body.size <= maxBytes)
                    val status = message["status"]?.asInt ?: error("Response status missing")
                    require(status in 100..599)
                    item.result.complete(Response(status, body))
                }
                "res-start" -> {
                    check(item.status == null) { "Duplicate stream start" }
                    val status = message["status"]?.asInt ?: error("Response status missing")
                    require(status in 200..299) { "Stream rejected" }
                    val size = message["size"]?.asLong ?: -1
                    require(size in -1..maxBytes.toLong() && (size < 0 || item.bytes.size() <= size)) { "Remote response too large" }
                    item.status = status
                    item.size = size
                }
                "download_complete" -> {
                    val status = item.status ?: error("Missing stream start")
                    val body = item.bytes.toByteArray()
                    check(item.size < 0 || body.size.toLong() == item.size) { "Incomplete remote response" }
                    val hash = MessageDigest.getInstance("SHA-256").digest(body).joinToString("") { "%02x".format(it) }
                    check(hash == message["sha256"]?.asString) { "Remote response hash mismatch" }
                    item.result.complete(Response(status, body))
                }
                "download_error" -> throw IOException("Remote response failed")
                "res-end" -> throw IOException("Unverified legacy remote response")
            }
        } catch (error: Exception) {
            item.result.completeExceptionally(IOException("Invalid remote response", error))
        }
    }

    @Synchronized fun binary(packet: ByteBuffer) {
        require(packet.remaining() in 25..(25 + 256 * 1024)) { "Invalid remote frame length" }
        val id = UUID(packet.long, packet.long).toString()
        val item = pending[id] ?: return
        if (item.result.isCompleted) return
        try {
            require(packet.get().toInt() == 0) { "Unexpected remote frame" }
            val offset = packet.long
            require(offset == item.bytes.size().toLong()) { "Out-of-order remote frame" }
            require(packet.remaining() <= maxBytes - item.bytes.size()) { "Remote response too large" }
            require(item.size < 0 || item.bytes.size() + packet.remaining() <= item.size) { "Remote response length exceeded" }
            val chunk = ByteArray(packet.remaining())
            packet.get(chunk)
            item.bytes.write(chunk)
            // Files and control are separate ordered channels: data may precede res-start.
            // It is bounded here and remains untrusted until status/length/hash all verify.
            if (!send(gson.toJson(mapOf("type" to "download_progress", "transferId" to id, "offset" to item.bytes.size())))) {
                throw IOException("Remote acknowledgement rejected")
            }
        } catch (error: Exception) {
            item.result.completeExceptionally(IOException("Invalid remote stream", error))
        }
    }

    @Synchronized fun close() {
        closed = true
        pending.values.forEach { it.result.completeExceptionally(IOException("Remote connection closed")) }
        pending.clear()
    }
}
