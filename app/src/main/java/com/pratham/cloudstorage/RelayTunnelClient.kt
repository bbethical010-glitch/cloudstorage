package com.pratham.cloudstorage

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.util.flattenEntries
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.utils.io.core.readBytes
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.TimeUnit
import java.util.UUID
import java.nio.ByteBuffer
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.net.InetAddress
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import java.net.ConnectException
import java.net.SocketTimeoutException
import kotlinx.coroutines.withTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse

// ──────────────────────────────────────────────────────────────────────────────
// Relay Tunnel Client — signaling + relay API fallback
//
// The primary happy path is WebRTC. When the browser cannot reach the Android
// node directly yet, the relay can still proxy /api/* requests over this same
// WebSocket and the client forwards them to the local Ktor node.
// ──────────────────────────────────────────────────────────────────────────────

enum class TunnelStatus {
    Offline,
    Connecting,
    Reconnecting,  // Fix 5: Granular status for reconnection attempts
    Connected,
    Error
}

private val relayGson = Gson()

class RelayTunnelClient(
    private val context: Context,
    val relayBaseUrl: String,
    val shareCode: String,
    private val rootUri: Uri,
    private val onStatusChange: (TunnelStatus) -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val normalizedShareCode = shareCode.uppercase().trim()
    private val normalizedRelayBaseUrl = normalizeRelayBaseUrl(relayBaseUrl)
    private val relayWebSocketUrl = relayBaseUrl.toWebSocketUrl(normalizedShareCode)

    private val _relayPingMs = MutableStateFlow<Long?>(null)
    val relayPingMs: StateFlow<Long?> = _relayPingMs.asStateFlow()

    init {
        DebugEventLogger.log("Raw RELAY_BASE_URL: $relayBaseUrl")
        DebugEventLogger.log("Normalized RELAY_BASE_URL: $normalizedRelayBaseUrl")
        DebugEventLogger.log("Share code used (raw): $shareCode")
        DebugEventLogger.log("Share code used (normalized): $normalizedShareCode")
        DebugEventLogger.log("Final WebSocket URL: $relayWebSocketUrl")
        RelayDiagnostics.recordUrls(
            rawBaseUrl = relayBaseUrl,
            normalizedBaseUrl = normalizedRelayBaseUrl,
            wsUrl = relayWebSocketUrl,
            shareCode = normalizedShareCode
        )
    }

    private val relayClient = HttpClient(OkHttp) {
        install(WebSockets) {
            maxFrameSize = 8 * 1024 * 1024L
        }
        engine {
            config {
                pingInterval(15, TimeUnit.SECONDS)
                retryOnConnectionFailure(true)
            }
        }
        expectSuccess = false
    }

    private val localNodeClient = HttpClient(OkHttp) {
        expectSuccess = false
        engine {
            config {
                readTimeout(0, TimeUnit.MILLISECONDS)
                writeTimeout(0, TimeUnit.MILLISECONDS)
                connectTimeout(30, TimeUnit.SECONDS)
            }
        }
    }
    private val outgoingMutex = Mutex()
    private val streamSessions = ConcurrentHashMap<UUID, StreamingUploadProxySession>()

    // External sender set when WebSocket connection is active; allows ServerService to push heartbeat stats
    private var externalSender: (suspend (String) -> Unit)? = null

    private var peerManager: PeerManager? = null
        private set

    fun start() {
        DebugEventLogger.log("RELAY_CLIENT_START")
        if (relayWebSocketUrl.isBlank()) return

        scope.launch {
            onStatusChange(TunnelStatus.Connecting)
            var backoffMs = 1_000L
            var attemptCount = 0

            while (isActive) {
                attemptCount++
                RelayDiagnostics.recordReconnectAttempt(attemptCount)
                try {
                    Log.d("RelayDebug", "RELAY_CONNECT_ATTEMPT #$attemptCount: $relayWebSocketUrl")
                    DebugEventLogger.log("RELAY_CONNECT_ATTEMPT #$attemptCount: $relayWebSocketUrl")

                    runRelayHealthCheck()
                    runDnsPreCheck()

                    relayClient.webSocket(urlString = relayWebSocketUrl) {
                        Log.d("RelayDebug", "RELAY_CONNECT_SUCCESS")
                        DebugEventLogger.log("RELAY_CONNECT_SUCCESS")
                        val sendTextSafely: suspend (String) -> Unit = { payload ->
                            outgoingMutex.withLock {
                                outgoing.send(Frame.Text(payload))
                            }
                        }

                        Log.i(TAG, "Relay signaling connected for $shareCode")
                        onStatusChange(TunnelStatus.Connected)
                        backoffMs = 1_000L  // Reset on success
                        attemptCount = 0

                        val manager = PeerManager(context, rootUri) { signalJson ->
                            outgoing.send(Frame.Text(signalJson))
                        }
                        peerManager = manager

                        // Fix 4: Wait for local Ktor server to be ready before registering
                        var localReady = false
                        for (attempt in 1..25) { // 25 attempts × 200ms = 5s max
                            try {
                                val url = java.net.URL("http://127.0.0.1:${DEFAULT_PORT}/api/status")
                                val conn = url.openConnection() as java.net.HttpURLConnection
                                conn.connectTimeout = 500
                                conn.readTimeout = 500
                                conn.requestMethod = "GET"
                                if (conn.responseCode == 200) {
                                    localReady = true
                                    conn.disconnect()
                                    break
                                }
                                conn.disconnect()
                            } catch (e: Exception) {
                                // Server not ready yet
                            }
                            delay(200)
                        }
                        if (!localReady) {
                            Log.w(TAG, "Local server not ready after 5s, registering anyway")
                        } else {
                            Log.i(TAG, "Local server confirmed ready")
                        }

                        val payload = """{"type":"register","nodeId":"$shareCode"}"""
                        Log.d("RelayDebug", "REGISTER_SENT")
                        DebugEventLogger.log("REGISTER_SENT")
                        outgoing.send(Frame.Text(payload))

                        // Expose a safe sender to other components while connection is active
                        externalSender = sendTextSafely

                        val keepaliveJob = launch {
                            while (isActive) {
                                delay(5_000)
                                try {
                                    Log.d("RelayDebug", "HEARTBEAT_SENT")
                                    DebugEventLogger.log("HEARTBEAT_SENT")
                                    outgoing.send(Frame.Text("""{"type":"heartbeat"}"""))
                                } catch (_: Exception) {
                                    break
                                }
                            }
                        }

                        try {
                            for (frame in incoming) {
                                when (frame) {
                                    is Frame.Text -> {
                                        val text = frame.readText()
                                        Log.d("RelayDebug", "Received relay message: $text")
                                        val envelope = text.toEnvelopeOrNull()
                                        when (envelope?.type) {
                                            "signal" -> {
                                                // Fix 5: Wrap signaling in try-catch to prevent crashes
                                                try {
                                                    manager.handleSignalingMessage(text)
                                                } catch (e: Exception) {
                                                    Log.e(TAG, "Failed to handle signaling message: ${e.message}", e)
                                                }
                                            }
                                            "request" -> {
                                                val response = forwardToLocalNode(envelope)
                                                sendTextSafely(relayGson.toJson(response))
                                            }
                                            "streaming-request" -> {
                                                // Download streaming - forward request and stream response back
                                                scope.launch {
                                                    forwardStreamingToLocalNode(envelope) { responseFrame ->
                                                        when (responseFrame) {
                                                            is Frame.Text -> sendTextSafely(responseFrame.readText())
                                                            is Frame.Binary -> {
                                                                outgoingMutex.withLock {
                                                                    outgoing.send(responseFrame)
                                                                }
                                                            }
                                                            else -> {}
                                                        }
                                                    }
                                                }
                                            }
                                            "stream-request-start" -> {
                                                val requestIdStr = envelope.requestId ?: continue
                                                val requestId = try { UUID.fromString(requestIdStr) } catch(_: Exception) { continue }
                                                initializeRelaySession(requestId, envelope, { Frame.Text(it) }, { Frame.Binary(true, it) })
                                            }
                                            "stream-request-end" -> {
                                                val requestIdStr = envelope.requestId ?: continue
                                                val requestId = try { UUID.fromString(requestIdStr) } catch(_: Exception) { continue }
                                                streamSessions.remove(requestId)?.finish()
                                            }
                                            "connected" -> {
                                                Log.i(TAG, "Relay confirmed registration for $shareCode")
                                                try {
                                                    val json = relayGson.fromJson(text, Map::class.java)
                                                    val servers = json["iceServers"] as? List<Map<String, String>>
                                                    if (servers != null) {
                                                        manager.updateIceServers(servers)
                                                    }
                                                } catch (e: Exception) {
                                                    Log.e(TAG, "Failed to parse ICE servers from connected payload", e)
                                                }
                                            }
                                            else -> Log.d(TAG, "Unknown relay frame type: ${envelope?.type}")
                                        }
                                    }
                                    is Frame.Binary -> {
                                        val payload = frame.data
                                        if (payload.size < 21) continue // 16 (UUID) + 1 (Type) + 4 (Seq)
                                        
                                        val bb = ByteBuffer.wrap(payload)
                                        val requestId = UUID(bb.long, bb.long)
                                        val type = payload[16].toInt()
                                        val seqNum = bb.getInt(17).toLong() and 0xFFFFFFFFL
                                        val chunk = payload.copyOfRange(21, payload.size)
                                        
                                        if (type == 1) { // MSG_TYPE_START
                                            try {
                                                val meta = relayGson.fromJson(chunk.decodeToString(), RelayEnvelope::class.java)
                                                initializeRelaySession(requestId, meta, { Frame.Text(it) }, { Frame.Binary(true, it) })
                                            } catch (e: Exception) {
                                                Log.e(TAG, "Failed to parse binary START metadata", e)
                                            }
                                        } else {
                                            streamSessions[requestId]?.handlePacket(type, seqNum, chunk)
                                        }
                                    }
                                    else -> Unit
                                }
                            }
                        } finally {
                            Log.d("RelayDebug", "RELAY_DISCONNECTED")
                            DebugEventLogger.log("RELAY_DISCONNECTED")
                            // Clear external sender when disconnected
                            externalSender = null
                            keepaliveJob.cancel()
                            streamSessions.values.forEach { it.cancel() }
                            streamSessions.clear()
                            manager.destroy()
                            peerManager = null
                        }
                    }
                } catch (error: Throwable) {
                    handleRelayConnectionFailure(error)
                }

                if (isActive) {
                    // First 3 disconnects: retry quickly (1s) to recover transient drops fast.
                    // After that: exponential backoff up to 30s. attemptCount was already
                    // bumped at the top of this loop iteration.
                    backoffMs = if (attemptCount <= 3) {
                        1_000L
                    } else {
                        (backoffMs * 2).coerceAtMost(30_000L)
                    }
                    Log.d(TAG, "Relay backoff: attempt=$attemptCount delay=${backoffMs}ms")
                    DebugEventLogger.log("RELAY_BACKOFF attempt=$attemptCount delay=${backoffMs}ms")
                    delay(backoffMs)
                    // Fix 5: Use Reconnecting status on retry
                    onStatusChange(TunnelStatus.Reconnecting)
                }
            }
        }
    }

    private suspend fun io.ktor.websocket.WebSocketSession.initializeRelaySession(
        requestId: UUID,
        envelope: RelayEnvelope,
        textWrapper: (String) -> Frame,
        binaryWrapper: (ByteArray) -> Frame
    ) {
        val targetPath = envelope.path ?: "/api/upload/archive"
        val query = envelope.query.orEmpty()
        val method = envelope.method ?: HttpMethod.Post.value
        val headers = envelope.headers.orEmpty()
        val contentLength = envelope.contentLength ?: envelope.size ?: -1L

        val tempFile = java.io.File(context.cacheDir, "upload_relay_${requestId}.tar")
        streamSessions[requestId]?.cancel()
        streamSessions[requestId] = StreamingUploadProxySession(
            scope = scope,
            localClient = localNodeClient,
            method = method,
            path = targetPath,
            query = query,
            headers = headers,
            contentLength = contentLength,
            tempFile = tempFile,
            onResponse = { status, responseHeaders, body -> 
                streamSessions.remove(requestId)
                val respEnvelope = RelayEnvelope(
                    type = "response",
                    requestId = requestId.toString(),
                    status = status,
                    headers = responseHeaders,
                    bodyBase64 = body.encodeBase64()
                )
                scope.launch {
                    outgoingMutex.withLock {
                        outgoing.send(textWrapper(relayGson.toJson(respEnvelope)))
                    }
                }
            },
            onFailure = { error ->
                streamSessions.remove(requestId)
                val errEnvelope = RelayEnvelope(
                    type = "response",
                    requestId = requestId.toString(),
                    status = 500,
                    headers = mapOf(io.ktor.http.HttpHeaders.ContentType to "application/json"),
                    bodyBase64 = "{\"error\":\"${error.message ?: "Unknown error"}\"}".toByteArray().encodeBase64()
                )
                scope.launch {
                    outgoingMutex.withLock {
                        outgoing.send(textWrapper(relayGson.toJson(errEnvelope)))
                    }
                }
            },
            onSignal = { ackType, ackPayload ->
                val packet = ByteArray(16 + 1 + 4 + ackPayload.size)
                val bb = ByteBuffer.wrap(packet)
                bb.putLong(requestId.mostSignificantBits)
                bb.putLong(requestId.leastSignificantBits)
                bb.put(ackType.toByte())
                bb.putInt(0) // Seq number for ACKs
                bb.put(ackPayload)
                
                scope.launch {
                    outgoingMutex.withLock {
                        outgoing.send(binaryWrapper(packet))
                    }
                }
            }
        )
    }

    fun stop() {
        onStatusChange(TunnelStatus.Offline)
        peerManager?.destroy()
        peerManager = null
        scope.cancel()
    }

    /**
     * Send heartbeat stats to the relay if the WebSocket is connected. This is used by ServerService
     * to inform the relay about storage usage and public visibility changes.
     */
    suspend fun sendHeartbeatStats(storageUsedBytes: Long, storageTotalBytes: Long, isPublic: Boolean) {
        val sender = externalSender ?: return
        try {
            val payload = relayGson.toJson(mapOf(
                "type" to "heartbeat",
                "storageUsedBytes" to storageUsedBytes,
                "storageTotalBytes" to storageTotalBytes,
                "isPublic" to isPublic
            ))
            sender(payload)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to send heartbeat stats: ${e.message}")
        }
    }

        relayClient.close()
        localNodeClient.close()
    }

    /**
     * Returns the current PeerManager instance, if a relay session is active.
     * Used by ServerService to observe connected peers.
     */
    fun getPeerManager(): PeerManager? = peerManager

    private suspend fun forwardToLocalNode(request: RelayEnvelope): RelayEnvelope {
        val targetPath = request.path?.takeIf { it.isNotBlank() } ?: "/"
        val querySuffix = request.query?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()
        val targetUrl = "http://127.0.0.1:$DEFAULT_PORT$targetPath$querySuffix"

        return try {
            val statement = localNodeClient.prepareRequest(targetUrl) {
                method = HttpMethod.parse(request.method ?: HttpMethod.Get.value)
                request.headers.orEmpty().forEach { (key, value) ->
                    if (!isHopByHopHeader(key) &&
                        !key.equals(HttpHeaders.Host, ignoreCase = true) &&
                        !key.equals("X-Node-Id", ignoreCase = true)
                    ) {
                        header(key, value.replace(Regex("[^\t\u0020-\u007E]"), " "))
                    }
                }

                request.bodyBase64.decodeBase64()?.let { body ->
                    if (body.isNotEmpty()) {
                        val ct = request.headers.orEmpty().entries
                            .firstOrNull { it.key.equals(HttpHeaders.ContentType, ignoreCase = true) }?.value
                        if (ct != null) {
                            setBody(io.ktor.http.content.ByteArrayContent(body, io.ktor.http.ContentType.parse(ct)))
                        } else {
                            setBody(body)
                        }
                    }
                }
            }.execute()

            val responseBody = statement.bodyAsChannel().readRemaining().readBytes()
            RelayEnvelope(
                type = "response",
                requestId = request.requestId,
                status = statement.status.value,
                headers = statement.headers.flattenEntries()
                    .filterNot { (key, _) ->
                        isHopByHopHeader(key) || key.equals(HttpHeaders.ContentLength, ignoreCase = true)
                    }
                    .associate { (key, value) -> key to value },
                bodyBase64 = responseBody.encodeBase64()
            )
        } catch (error: Exception) {
            Log.e(TAG, "Local node proxy failed: ${error.message}", error)
            RelayEnvelope(
                type = "response",
                requestId = request.requestId,
                status = 502,
                headers = mapOf(HttpHeaders.ContentType to "application/json; charset=utf-8"),
                bodyBase64 = """{"error":"local_node_unreachable"}""".encodeToByteArray().encodeBase64(),
                error = error.message
            )
        }
    }

    private suspend fun forwardStreamingToLocalNode(request: RelayEnvelope, onFrame: suspend (Frame) -> Unit) {
        val targetPath = request.path?.takeIf { it.isNotBlank() } ?: "/"
        val querySuffix = request.query?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()
        val targetUrl = "http://127.0.0.1:$DEFAULT_PORT$targetPath$querySuffix"

        try {
            val requestId = try { UUID.fromString(request.requestId) } catch (e: Exception) { null }
            
            localNodeClient.prepareRequest(targetUrl) {
                method = HttpMethod.parse(request.method ?: HttpMethod.Get.value)
                request.headers.orEmpty().forEach { (key, value) ->
                    if (!isHopByHopHeader(key) &&
                        !key.equals(HttpHeaders.Host, ignoreCase = true) &&
                        !key.equals("X-Node-Id", ignoreCase = true)
                    ) {
                        header(key, value)
                    }
                }
            }.execute { response ->
                val responseHeaders = response.headers.flattenEntries()
                    .filterNot { (key, _) -> isHopByHopHeader(key) }
                    .associate { (key, value) -> key to value }

                val startMsg = relayGson.toJson(mapOf(
                    "type" to "stream-response-start",
                    "requestId" to request.requestId,
                    "status" to response.status.value,
                    "headers" to responseHeaders
                ))
                onFrame(Frame.Text(startMsg))

                val channel = response.bodyAsChannel()
                val buffer = ByteArray(65536)
                var seqNum = 0
                
                while (!channel.isClosedForRead) {
                    val bytesRead = channel.readAvailable(buffer, 0, buffer.size)
                    if (bytesRead > 0) {
                        if (requestId != null) {
                            // Binary Protocol: [16 bytes UUID][1 byte TYPE][4 byte Seq][binary data]
                            val packet = ByteArray(16 + 1 + 4 + bytesRead)
                            val bb = ByteBuffer.wrap(packet)
                            bb.putLong(requestId.mostSignificantBits)
                            bb.putLong(requestId.leastSignificantBits)
                            bb.put(0.toByte()) // MSG_TYPE_DATA
                            bb.putInt(seqNum++)
                            bb.put(buffer, 0, bytesRead)
                            onFrame(Frame.Binary(true, packet))
                        } else {
                            // Fallback for missing UUID (should not happen)
                            onFrame(Frame.Binary(true, buffer.copyOfRange(0, bytesRead)))
                        }
                    } else if (bytesRead == -1) {
                        break
                    }
                }
                
                val endMsg = relayGson.toJson(mapOf(
                    "type" to "stream-response-end",
                    "requestId" to request.requestId
                ))
                onFrame(Frame.Text(endMsg))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Streaming proxy failed", e)
            val errorMsg = relayGson.toJson(mapOf(
                "type" to "stream-response-error",
                "requestId" to request.requestId,
                "error" to (e.message ?: "Streaming proxy failed")
            ))
            onFrame(Frame.Text(errorMsg))
        }
    }

    companion object {
        private const val TAG = "RelayTunnelClient"
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Diagnostics helpers — verbose logging + state holder updates for the
    // network stack that gets us to the relay. Intentionally narrow: do not
    // touch auth/sessions/registry/heartbeat code.
    // ──────────────────────────────────────────────────────────────────────────

    private fun handleRelayConnectionFailure(error: Throwable) {
        when (error) {
            is UnknownHostException -> {
                Log.e(TAG, "RELAY_UNKNOWN_HOST: ${error.message}", error)
                DebugEventLogger.log("RELAY_UNKNOWN_HOST: ${error.message}")
                RelayDiagnostics.recordException(error.javaClass.name, error.message.orEmpty())
                RelayDiagnostics.recordDnsFailure(error.message.orEmpty())
            }
            is SSLHandshakeException -> {
                Log.e(TAG, "RELAY_SSL_HANDSHAKE_FAILED: ${error.message}", error)
                DebugEventLogger.log("RELAY_SSL_HANDSHAKE_FAILED: ${error.message}")
                RelayDiagnostics.recordException(error.javaClass.name, error.message.orEmpty())
            }
            is ConnectException -> {
                Log.e(TAG, "RELAY_CONNECT_EXCEPTION: ${error.message}", error)
                DebugEventLogger.log("RELAY_CONNECT_EXCEPTION: ${error.message}")
                RelayDiagnostics.recordException(error.javaClass.name, error.message.orEmpty())
            }
            is SocketTimeoutException -> {
                Log.e(TAG, "RELAY_SOCKET_TIMEOUT: ${error.message}", error)
                DebugEventLogger.log("RELAY_SOCKET_TIMEOUT: ${error.message}")
                RelayDiagnostics.recordException(error.javaClass.name, error.message.orEmpty())
            }
            else -> {
                Log.e("RelayDebug", "RELAY_EXCEPTION: ${error.javaClass.name}: ${error.message}", error)
                DebugEventLogger.log("RELAY_EXCEPTION: ${error.javaClass.name}: ${error.message}")
                RelayDiagnostics.recordException(error.javaClass.name, error.message.orEmpty())
            }
        }
        Log.w(TAG, "Relay signaling disconnected for $shareCode: ${error.message}")
        onStatusChange(TunnelStatus.Error)
    }

    private suspend fun runDnsPreCheck() {
        val host = runCatching { android.net.Uri.parse(normalizedRelayBaseUrl).host.orEmpty() }
            .getOrDefault("")
        if (host.isBlank()) {
            Log.w(TAG, "RELAY_DNS_SKIP: empty host in $normalizedRelayBaseUrl")
            DebugEventLogger.log("RELAY_DNS_SKIP: empty host")
            return
        }
        RelayDiagnostics.recordDnsStart(host)
        try {
            val addresses = InetAddress.getAllByName(host)
            val list = addresses.map { "${it.hostAddress}/${it.javaClass.simpleName}" }
            Log.i(TAG, "RELAY_DNS_OK host=$host addresses=$list")
            DebugEventLogger.log("RELAY_DNS_OK host=$host count=${list.size}")
            list.forEach { DebugEventLogger.log("RELAY_DNS_ADDRESS: $it") }
            RelayDiagnostics.recordDnsSuccess(list)
        } catch (e: UnknownHostException) {
            Log.e(TAG, "RELAY_DNS_FAIL host=$host message=${e.message}", e)
            DebugEventLogger.log("RELAY_DNS_FAIL host=$host message=${e.message}")
            RelayDiagnostics.recordDnsFailure(e.message.orEmpty())
            // Re-throw so the surrounding catch categorizes it again as UnknownHost.
            throw e
        }
    }

    private suspend fun runRelayHealthCheck() {
        val healthUrl = "$normalizedRelayBaseUrl/health"
        try {
            val startTime = android.os.SystemClock.elapsedRealtime()
            val response: HttpResponse = withTimeout(8_000) {
                relayClient.get(healthUrl)
            }
            val latency = android.os.SystemClock.elapsedRealtime() - startTime
            val status = response.status.value
            if (status == 200) {
                _relayPingMs.value = latency
                ServerService.relayPingMsFlow.value = latency
            } else {
                _relayPingMs.value = null
                ServerService.relayPingMsFlow.value = null
            }
            Log.i(TAG, "HEALTH_CHECK_SUCCESS url=$healthUrl status=$status latency=${latency}ms")
            DebugEventLogger.log("HEALTH_CHECK_SUCCESS url=$healthUrl status=$status latency=${latency}ms")
            RelayDiagnostics.recordHealthCheck(status, null)
        } catch (e: Throwable) {
            _relayPingMs.value = null
            ServerService.relayPingMsFlow.value = null
            val cls = e.javaClass.name
            val msg = e.message.orEmpty()
            Log.e(TAG, "HEALTH_CHECK_FAILED url=$healthUrl class=$cls message=$msg", e)
            DebugEventLogger.log("HEALTH_CHECK_FAILED url=$healthUrl class=$cls message=$msg")
            RelayDiagnostics.recordHealthCheck(null, "$cls: $msg")
        }
    }
}

private data class RelayEnvelope(
    val type: String,
    val requestId: String? = null,
    val method: String? = null,
    val path: String? = null,
    val query: String? = null,
    val headers: Map<String, String>? = null,
    val bodyBase64: String? = null,
    val contentLength: Long? = null,
    val size: Long? = null, // Alias for contentLength
    val status: Int? = null,
    val error: String? = null
)

private fun String.toEnvelopeOrNull(): RelayEnvelope? {
    return try {
        relayGson.fromJson(this, RelayEnvelope::class.java)
    } catch (_: JsonSyntaxException) {
        null
    }
}

private fun String.toWebSocketUrl(shareCode: String): String {
    val normalized = normalizeRelayBaseUrl(this)
    if (normalized.isBlank()) return ""

    val webSocketBase = when {
        normalized.startsWith("https://") -> normalized.replaceFirst("https://", "wss://")
        normalized.startsWith("http://") -> normalized.replaceFirst("http://", "ws://")
        else -> "wss://$normalized"
    }

    return "$webSocketBase/agent/connect?shareCode=$shareCode"
}

private fun String?.decodeBase64(): ByteArray? {
    if (this.isNullOrBlank()) return null
    return try {
        Base64.getDecoder().decode(this)
    } catch (_: Exception) {
        null
    }
}

private fun ByteArray?.encodeBase64(): String? {
    if (this == null || isEmpty()) return null
    return Base64.getEncoder().encodeToString(this)
}

private fun isHopByHopHeader(name: String): Boolean {
    return name.equals(HttpHeaders.Connection, ignoreCase = true) ||
        name.equals("Keep-Alive", ignoreCase = true) ||
        name.equals(HttpHeaders.ProxyAuthenticate, ignoreCase = true) ||
        name.equals(HttpHeaders.ProxyAuthorization, ignoreCase = true) ||
        name.equals(HttpHeaders.TE, ignoreCase = true) ||
        name.equals(HttpHeaders.Trailer, ignoreCase = true) ||
        name.equals(HttpHeaders.TransferEncoding, ignoreCase = true) ||
        name.equals(HttpHeaders.Upgrade, ignoreCase = true)
}
