package com.pratham.cloudstorage

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.cancel
import java.security.MessageDigest

private const val MSG_TYPE_DATA = 0
private const val MSG_TYPE_START = 1
private const val MSG_TYPE_END = 2
private const val MSG_TYPE_ACK = 3
private const val MSG_TYPE_ERROR = 4

private const val STREAMING_PROXY_TAG = "StreamingUploadProxy"
private const val MAX_STREAM_BYTES = 50L * 1024 * 1024
private const val MAX_RESPONSE_BYTES = 1L * 1024 * 1024

enum class UploadState {
    RECEIVING, // Receiving DATA chunks
    FINALIZING, // END_UPLOAD received, buffering/sending to Ktor
    EXTRACTING, // Background extraction in progress on local Ktor node
    COMPLETE,  // ACK received from Ktor and sent back to frontend
    FAILED     // Error occurred
}

/**
 * Bridges chunked transport packets into a single streaming POST against the
 * local Ktor node. The pipe is intentionally small, so writes naturally block
 * when the downstream reader falls behind instead of growing unbounded memory.
 */
class StreamingUploadProxySession(
    private val scope: CoroutineScope,
    private val localClient: HttpClient,
    private val method: String,
    private val path: String,
    private val query: String,
    private val headers: Map<String, String>,
    private val contentLength: Long,
    private val tempFile: java.io.File,
    private val onProgress: (Long) -> Unit = {},
    private val onResponse: suspend (status: Int, headers: Map<String, String>, body: ByteArray) -> Unit,
    private val onFailure: suspend (Throwable) -> Unit,
    private val onSignal: ((type: Int, payload: ByteArray) -> Unit)? = null,
    private val log: (String, String) -> Unit = { level, message ->
        when (level) {
            "ERROR" -> NodeLog.e(STREAMING_PROXY_TAG, message)
            "WARN" -> NodeLog.w(STREAMING_PROXY_TAG, message)
            else -> NodeLog.i(STREAMING_PROXY_TAG, message)
        }
    },
    port: Int = DEFAULT_PORT
) {
    private val targetUrl = LocalForwardingPolicy.url(path, query, port)
    private val forwardedHeaders = LocalForwardingPolicy.headers(headers)
    private val writeLock = Any()
    private var bytesReceived = 0L
    private var state = UploadState.RECEIVING
    private var nextExpectedSeq = 0L
    private var forwardStartedAt = 0L
    private val digest = MessageDigest.getInstance("SHA-256")
    private val expectedHash = TransferIntegrity.expectedHash(headers)
    private var fileOutput = java.io.FileOutputStream(tempFile)
    // Keeps the CPU awake on battery while the relay streams this body (released in cleanup).
    private val activityToken = NodeActivity.begin()

    init {
        log("INFO", "Scoped upload buffer initialized")
    }

    fun handlePacket(type: Int, sequence: Long, payload: ByteArray) {
        synchronized(writeLock) {
            if (state == UploadState.FAILED || state == UploadState.COMPLETE) return

            if (type == MSG_TYPE_START && contentLength > MAX_STREAM_BYTES) {
                fail("STREAM_BODY_TOO_LARGE")
                return
            }

            if (sequence != nextExpectedSeq) {
                val errorMsg = "Sequence mismatch: expected $nextExpectedSeq, got $sequence"
                log("ERROR", errorMsg)
                fail(errorMsg)
                return
            }
            nextExpectedSeq++

            when (type) {
                MSG_TYPE_DATA -> {
                    if (state != UploadState.RECEIVING) {
                        fail("Invalid state for DATA: $state")
                        return
                    }
                    writeChunk(payload)
                }
                MSG_TYPE_END -> {
                    if (state != UploadState.RECEIVING) {
                        fail("Invalid state for END: $state")
                        return
                    }
                    finish()
                }
                MSG_TYPE_START -> { /* Ignore duplicate START */ }
                else -> {
                    log("WARN", "Unexpected packet type: $type")
                }
            }
        }
    }

    private fun writeChunk(chunk: ByteArray) {
        try {
            if (bytesReceived + chunk.size > MAX_STREAM_BYTES ||
                (contentLength >= 0 && bytesReceived + chunk.size > contentLength)) {
                fail("STREAM_BODY_TOO_LARGE")
                return
            }
            fileOutput.write(chunk)
            digest.update(chunk)
            bytesReceived += chunk.size
            onProgress(bytesReceived)
        } catch (e: Exception) {
            log("ERROR", "Upload buffer write failed (${e::class.simpleName})")
            fail("UPLOAD_BUFFER_WRITE_FAILED")
        }
    }

    fun finish() {
        synchronized(writeLock) {
            if (contentLength >= 0 && bytesReceived != contentLength) {
                fail("UPLOAD_LENGTH_MISMATCH")
                return
            }
            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
            if (expectedHash != null && actualHash != expectedHash) {
                fail("UPLOAD_HASH_MISMATCH")
                return
            }
        }
        log("INFO", "All chunks received ($bytesReceived bytes). Starting extraction...")
        forwardStartedAt = System.nanoTime()
        state = UploadState.FINALIZING
        try {
            fileOutput.close()
        } catch (_: Exception) {}

        scope.launch(Dispatchers.IO) {
            try {
                localClient.prepareRequest(targetUrl) {
                    val methodStr = this@StreamingUploadProxySession.method
                    this.method = HttpMethod.parse(methodStr)
                    forwardedHeaders.forEach { (key, value) -> header(key, value) }

                    val contentType = this@StreamingUploadProxySession.headers.entries
                        .firstOrNull { it.key.equals("Content-Type", true) }
                        ?.value
                        ?.takeIf { it.isNotBlank() }
                        ?.let { ContentType.parse(it) }

                    setBody(object : OutgoingContent.WriteChannelContent() {
                        override val contentLength: Long = tempFile.length()
                        override val contentType: ContentType? = contentType

                        override suspend fun writeTo(channel: ByteWriteChannel) {
                            val buffer = ByteArray(128 * 1024)
                            tempFile.inputStream().use { input ->
                                while (true) {
                                    val bytesRead = withContext(Dispatchers.IO) { input.read(buffer) }
                                    if (bytesRead == -1) break
                                    channel.writeFully(buffer, 0, bytesRead)
                                    channel.flush()
                                }
                            }
                        }
                    })
                }.execute { statement ->
                    val responseHeaders = statement.headers.entries()
                        .filterNot { (key, _) ->
                            key.equals(HttpHeaders.TransferEncoding, true) ||
                                key.equals(HttpHeaders.Connection, true)
                        }
                        .associate { (key, values) -> key to values.joinToString(", ") }
                    val responseBody = readBoundedResponse(statement.bodyAsChannel())
                    val responseText = String(responseBody, Charsets.UTF_8)

                    if (statement.status.value !in 200..299) {
                        synchronized(writeLock) { state = UploadState.FAILED }
                        onResponse(statement.status.value, responseHeaders, responseBody)
                    } else if (responseText.contains("\"status\":\"extracting\"")) {
                        log("INFO", "Server acknowledged receipt, extraction starting in background...")
                        synchronized(writeLock) {
                            state = UploadState.EXTRACTING
                        }
                        
                        // Detect batchId to match with the extraction event
                        val batchId = extractBatchId(responseText)
                        if (batchId != null) {
                            scope.launch {
                                try {
                                    val event = ArchiveExtraction.events.first { it.batchId == batchId }
                                    if (event.success) {
                                        log("INFO", "Background extraction completed")
                                        synchronized(writeLock) { state = UploadState.COMPLETE }
                                        val finalBody = "{\"success\":true,\"status\":\"complete\",\"batchId\":\"$batchId\"}".toByteArray()
                                        onResponse(200, emptyMap(), finalBody)
                                        onSignal?.invoke(MSG_TYPE_ACK, finalBody)
                                    } else {
                                        log("ERROR", "Background extraction failed")
                                        fail("UPLOAD_EXTRACTION_FAILED")
                                    }
                                } catch (e: Exception) {
                                    log("ERROR", "Extraction event unavailable (${e::class.simpleName})")
                                    fail("UPLOAD_EXTRACTION_UNAVAILABLE")
                                }
                            }
                        } else {
                            // A background extraction response without an
                            // identity cannot be reconciled after a disconnect.
                            // Do not report it as a completed upload.
                            fail("UPLOAD_COMPLETION_UNCONFIRMED")
                        }
                    } else {
                        synchronized(writeLock) {
                            state = UploadState.COMPLETE
                        }
                        onResponse(statement.status.value, responseHeaders, responseBody)
                        onSignal?.invoke(MSG_TYPE_ACK, responseBody)
                    }
                }
            } catch (error: Throwable) {
                log("ERROR", "Upload forwarding failed (${error::class.simpleName})")
                fail("UPLOAD_FORWARDING_FAILED")
            } finally {
                cleanup()
            }
        }
    }

    private fun extractBatchId(json: String): String? {
        val regex = "\"batchId\"\\s*:\\s*\"([^\"]+)\"".toRegex()
        return regex.find(json)?.groupValues?.get(1)
    }

    private suspend fun readBoundedResponse(channel: io.ktor.utils.io.ByteReadChannel): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (!channel.isClosedForRead) {
            val read = channel.readAvailable(buffer, 0, buffer.size)
            if (read == -1) break
            if (read > 0) {
                total += read
                if (total > MAX_RESPONSE_BYTES) throw IllegalStateException("STREAM_RESPONSE_TOO_LARGE")
                output.write(buffer, 0, read)
            }
        }
        return output.toByteArray()
    }

    private fun fail(message: String) {
        synchronized(writeLock) {
            if (state == UploadState.FAILED || state == UploadState.COMPLETE) return
            state = UploadState.FAILED
            try { fileOutput.close() } catch (_: Exception) {}
        }
        scope.launch {
            onFailure(RuntimeException(message))
            onSignal?.invoke(MSG_TYPE_ERROR, message.toByteArray())
        }
        cleanup()
    }

    fun cancel(error: Throwable? = null) {
        fail(error?.message ?: "Session cancelled")
    }

    private fun cleanup() {
        activityToken.close()
        synchronized(writeLock) {
            try { fileOutput.close() } catch (_: Exception) {}
            if (tempFile.exists()) {
                tempFile.delete()
                val forwardMs = if (forwardStartedAt > 0) (System.nanoTime() - forwardStartedAt) / 1_000_000 else -1
                log("INFO", "Scoped upload buffer removed (local forward ${forwardMs}ms)")
            }
        }
    }

}
