package com.pratham.cloudstorage

import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.util.flattenEntries
import io.ktor.websocket.Frame
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close
import io.ktor.websocket.readText
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.TimeUnit
import java.io.File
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

/** What the tunnel needs from the device it runs on. */
class RelayTunnelHost(
    /** The accounts store ([NodeSecurity.PREFS_NAME]): the tunnel only runs for a confirmed local owner. */
    val authStore: KeyValueStore,
    val signChallenge: (AgentChallengeMaterial) -> AgentAuthMaterial,
    /** Private folder for uploads in flight. */
    val cacheDir: File,
    /** Milliseconds that only move forward, even when the device sleeps or its clock changes. */
    val elapsedMs: () -> Long,
    /** Direct connections for one relay session, sending their signals through the relay; null when not offered. */
    val openPeers: (sendSignal: suspend (String) -> Unit) -> PeerSignaling?,
    val onPing: (Long?) -> Unit = {},
    /** Where this device's own [nodeServer] listens. Requests carry sign-ins and files, so never a port that something else may hold. */
    val localPort: Int = DEFAULT_PORT,
    /** Counts what goes through the relay. */
    val traffic: RouteTraffic = RouteTraffic()
)

class RelayTunnelClient(
    private val host: RelayTunnelHost,
    val relayBaseUrl: String,
    val shareCode: String,
    private val onStatusChange: (TunnelStatus) -> Unit = {}
) {
    private val connectionExceptionHandler = CoroutineExceptionHandler { _, error ->
        // OkHttp may surface WebSocketReader failures from its child reader
        // coroutine rather than through webSocket { }. Never let a peer reset
        // become an uncaught exception that terminates ServerService/process.
        handleRelayConnectionFailure(error)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + connectionExceptionHandler)
    private val normalizedShareCode = shareCode.uppercase().trim()
    private val normalizedRelayBaseUrl = normalizeRelayBaseUrl(relayBaseUrl)
    private val relayWebSocketUrl = normalizedRelayBaseUrl.toWebSocketUrl(normalizedShareCode)

    private val _relayPingMs = MutableStateFlow<Long?>(null)
    val relayPingMs: StateFlow<Long?> = _relayPingMs.asStateFlow()

    init {
        RelayDiagnostics.recordUrls(
            rawBaseUrl = relayBaseUrl,
            normalizedBaseUrl = normalizedRelayBaseUrl,
            wsUrl = relayWebSocketUrl
        )
    }

    private val relayClient = HttpClient(OkHttp) {
        install(WebSockets) {
            maxFrameSize = 8 * 1024 * 1024L
        }
        engine {
            config {
                RelayConnectionPolicy.configure(this)
                eventListenerFactory { RelayNetworkDiagnostics(it) }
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
    private val downloads = RelayDownloads()

    // External sender set when WebSocket connection is active; allows ServerService to push heartbeat stats
    private var externalSender: (suspend (String) -> Unit)? = null

    /** This session's direct connections, if a relay session is active. */
    @Volatile var peers: PeerSignaling? = null
        private set

    fun start() {
        DebugEventLogger.log("RELAY_CLIENT_START")
        val authPrefs = host.authStore
        val ownerGeneration = NodeSecurity.ownerGeneration(authPrefs)
        if (ownerGeneration == null) {
            DebugEventLogger.log("RELAY_START_BLOCKED owner_not_ready")
            onStatusChange(TunnelStatus.Offline)
            return
        }
        if (relayWebSocketUrl.isBlank() || !isAllowedRelayBaseUrl(normalizedRelayBaseUrl)) {
            DebugEventLogger.log("RELAY_START_BLOCKED endpoint_policy origin=${DiagnosticRedactor.endpoint(normalizedRelayBaseUrl)}")
            NodeLog.e(TAG, "Relay endpoint rejected: HTTPS is required outside local development")
            onStatusChange(TunnelStatus.Error)
            return
        }

        scope.launch {
            onStatusChange(TunnelStatus.Connecting)
            var backoffMs = 1_000L
            var attemptCount = 0

            while (isActive && NodeSecurity.ownerGeneration(authPrefs) == ownerGeneration) {
                attemptCount++
                RelayDiagnostics.recordReconnectAttempt(attemptCount)
                try {
                    NodeLog.d("RelayDebug", "RELAY_CONNECT_ATTEMPT #$attemptCount")
                    DebugEventLogger.log("RELAY_CONNECT_ATTEMPT #$attemptCount origin=${DiagnosticRedactor.endpoint(normalizedRelayBaseUrl)}")

                    runRelayHealthCheck()
                    runDnsPreCheck()

                    DebugEventLogger.log("WEBSOCKET_UPGRADE_START route=agent-connect")
                    relayClient.webSocket(urlString = relayWebSocketUrl) {
                        NodeLog.d("RelayDebug", "RELAY_CONNECT_SUCCESS")
                        val socketOpenedAt = host.elapsedMs()
                        DebugEventLogger.log("WEBSOCKET_OPEN awaiting_agent_challenge")
                        val sendTextSafely: suspend (String) -> Unit = { payload ->
                            outgoingMutex.withLock {
                                outgoing.send(Frame.Text(payload))
                            }
                        }

                        backoffMs = 1_000L  // Reset on success
                        attemptCount = 0

                        DebugEventLogger.log("PEER_MANAGER_INIT_START")
                        val manager = host.openPeers { signalJson ->
                            outgoing.send(Frame.Text(signalJson))
                        }
                        peers = manager
                        DebugEventLogger.log("PEER_MANAGER_INIT_DONE")

                        var keepaliveJob: Job? = null
                        var challengeReceived = false
                        var frameCount = 0
                        val waitDiagnostic = launch {
                            delay(10_000)
                            if (!challengeReceived) DebugEventLogger.log("WEBSOCKET_WAITING_FOR_CHALLENGE elapsedMs=${host.elapsedMs() - socketOpenedAt} frames=$frameCount")
                        }
                        val controlRequests = RelayControlRequests(this, localNodeClient, port = host.localPort) { response ->
                            val text = relayGson.toJson(response)
                            sendTextSafely(text)
                            host.traffic.add(DataRoute.RELAY, text.length.toLong())
                        }

                        try {
                            for (frame in incoming) {
                                frameCount++
                                if (NodeSecurity.ownerGeneration(authPrefs) != ownerGeneration) {
                                    close(CloseReason(CloseReason.Codes.NORMAL, "Local owner changed"))
                                    break
                                }
                                when (frame) {
                                    is Frame.Text -> {
                                        val text = frame.readText()
                                        val envelope = text.toEnvelopeOrNull()
                                        if (frameCount == 1) {
                                            val type = envelope?.type?.takeIf { it in setOf("agent_challenge", "connected", "signal", "request", "error") } ?: "other_or_invalid"
                                            DebugEventLogger.log("WEBSOCKET_FIRST_FRAME text type=$type bytes=${frame.data.size} elapsedMs=${host.elapsedMs() - socketOpenedAt}")
                                        }
                                        when (envelope?.type) {
                                            "agent_challenge" -> {
                                                DebugEventLogger.log("AGENT_CHALLENGE_RECEIVED")
                                                challengeReceived = true
                                                try {
                                                    val challenge = AgentChallengeMaterial(
                                                        challengeId = envelope.challengeId ?: error("missing challenge id"),
                                                        nonce = envelope.nonce ?: error("missing challenge nonce"),
                                                        nodeId = envelope.nodeId ?: error("missing challenge node"),
                                                        relayOrigin = envelope.relayOrigin ?: error("missing relay origin"),
                                                        expiresAt = envelope.expiresAt ?: error("missing challenge expiry")
                                                    )
                                                    val auth = host.signChallenge(challenge)
                                                    DebugEventLogger.log("AGENT_CHALLENGE_SIGNED")
                                                    check(NodeSecurity.ownerGeneration(authPrefs) == ownerGeneration) { "Local owner changed" }
                                                    sendTextSafely(relayGson.toJson(auth))
                                                    DebugEventLogger.log("AGENT_AUTH_SENT awaiting_connected")
                                                } catch (error: Exception) {
                                                    DebugEventLogger.failure("AGENT_AUTH", error)
                                                    close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Agent authentication failed"))
                                                }
                                            }
                                            "signal" -> {
                                                // Fix 5: Wrap signaling in try-catch to prevent crashes
                                                try {
                                                    manager?.handleSignalingMessage(text)
                                                } catch (e: Exception) {
                                                    NodeLog.e(TAG, "Failed to handle signaling message (${e.javaClass.simpleName})")
                                                }
                                            }
                                            "request" -> {
                                                controlRequests.submit(envelope)
                                            }
                                            "streaming-request" -> {
                                                // Download streaming - forward request and stream response back
                                                downloads.launch(scope, envelope.requestId, envelope.flowWindowBytes) { credit ->
                                                    forwardStreamingToLocalNode(envelope, credit) { responseFrame ->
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
                                            "stream-request-abort" -> {
                                                val requestId = runCatching { UUID.fromString(envelope.requestId) }.getOrNull() ?: continue
                                                streamSessions.remove(requestId)?.cancel()
                                                downloads.cancel(requestId)
                                            }
                                            "stream-response-credit" -> {
                                                val requestId = runCatching { UUID.fromString(envelope.requestId) }.getOrNull() ?: continue
                                                downloads.credit(requestId, envelope.creditBytes ?: 0L)
                                            }
                                            "connected" -> {
                                                if (!challengeReceived) {
                                                    NodeLog.e(TAG, "RELAY_PROTOCOL_MISMATCH: connected without agent challenge")
                                                    DebugEventLogger.log("RELAY_PROTOCOL_MISMATCH: missing_agent_challenge")
                                                    RelayDiagnostics.recordException("RelayProtocolMismatch", "missing_agent_challenge")
                                                    close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Agent challenge required"))
                                                    continue
                                                }
                                                onStatusChange(TunnelStatus.Connected)
                                                DebugEventLogger.log("AGENT_CONNECTED authenticated=true")
                                                externalSender = sendTextSafely
                                                keepaliveJob = launch {
                                                    while (isActive && NodeSecurity.ownerGeneration(authPrefs) == ownerGeneration) {
                                                        delay(5_000)
                                                        if (NodeSecurity.ownerGeneration(authPrefs) != ownerGeneration) {
                                                            close(CloseReason(CloseReason.Codes.NORMAL, "Local owner changed"))
                                                            break
                                                        }
                                                        try {
                                                            DebugEventLogger.logRun("HEARTBEAT_SENT")
                                                            outgoing.send(Frame.Text("""{"type":"heartbeat"}"""))
                                                        } catch (_: Exception) {
                                                            break
                                                        }
                                                    }
                                                }
                                                try {
                                                    val json = relayGson.fromJson(text, Map::class.java)
                                                    val servers = json["iceServers"] as? List<Map<String, String>>
                                                    if (servers != null) {
                                                        manager?.updateIceServers(servers)
                                                    }
                                                } catch (e: Exception) {
                                                    NodeLog.e(TAG, "Failed to parse ICE servers from connected payload", e)
                                                }
                                            }
                                            else -> Unit
                                        }
                                    }
                                    is Frame.Binary -> {
                                        if (frameCount == 1) DebugEventLogger.log("WEBSOCKET_FIRST_FRAME binary bytes=${frame.data.size}")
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
                                                NodeLog.e(TAG, "Failed to parse binary START metadata", e)
                                            }
                                        } else {
                                            host.traffic.add(DataRoute.RELAY, chunk.size.toLong())
                                            streamSessions[requestId]?.handlePacket(type, seqNum, chunk)
                                        }
                                    }
                                    else -> Unit
                                }
                            }
                        } finally {
                            controlRequests.close()
                            waitDiagnostic.cancel()
                            DebugEventLogger.log("WEBSOCKET_SESSION_END frames=$frameCount challengeReceived=$challengeReceived elapsedMs=${host.elapsedMs() - socketOpenedAt}")
                            // Bounded observation only; never include the peer-supplied close text.
                            @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
                            val closeCode = if (closeReason.isCompleted) runCatching { closeReason.getCompleted()?.code }.getOrNull() else null
                            DebugEventLogger.log("WEBSOCKET_CLOSE code=${closeCode ?: "unavailable"}")
                            if (!challengeReceived) {
                                NodeLog.e(TAG, "RELAY_PROTOCOL_MISMATCH: relay closed before agent challenge")
                                DebugEventLogger.log("RELAY_PROTOCOL_MISMATCH: missing_agent_challenge")
                                RelayDiagnostics.recordException("RelayProtocolMismatch", "missing_agent_challenge")
                            }
                            NodeLog.d("RelayDebug", "RELAY_DISCONNECTED")
                            DebugEventLogger.log("RELAY_DISCONNECTED")
                            // Clear external sender when disconnected
                            externalSender = null
                            keepaliveJob?.cancel()
                            streamSessions.values.forEach { it.cancel() }
                            streamSessions.clear()
                            downloads.cancelAll()
                            manager?.destroy()
                            peers = null
                        }
                    }
                } catch (error: Throwable) {
                    handleRelayConnectionFailure(error)
                }

                if (isActive && NodeSecurity.ownerGeneration(authPrefs) == ownerGeneration) {
                    // First 3 disconnects: retry quickly (1s) to recover transient drops fast.
                    // After that: exponential backoff up to 30s. attemptCount was already
                    // bumped at the top of this loop iteration.
                    backoffMs = if (attemptCount <= 3) {
                        1_000L
                    } else {
                        (backoffMs * 2).coerceAtMost(30_000L)
                    }
                    NodeLog.d(TAG, "Relay backoff: attempt=$attemptCount delay=${backoffMs}ms")
                    DebugEventLogger.log("RELAY_BACKOFF attempt=$attemptCount delay=${backoffMs}ms")
                    delay(backoffMs)
                    // Fix 5: Use Reconnecting status on retry
                    onStatusChange(TunnelStatus.Reconnecting)
                }
            }
            onStatusChange(TunnelStatus.Offline)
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
        val headers = try {
            LocalForwardingPolicy.url(targetPath, query, host.localPort)
            LocalForwardingPolicy.headers(envelope.headers.orEmpty())
        } catch (error: IllegalArgumentException) {
            val legacy = error.message == "UPLOAD_CONTRACT_V1_REQUIRED"
            val body = "{\"error\":\"${if (legacy) "UPLOAD_CONTRACT_V1_REQUIRED" else "FORWARDING_POLICY_DENIED"}\"}".toByteArray()
            val response = RelayEnvelope(type = "response", requestId = requestId.toString(), status = if (legacy) 410 else 400,
                headers = emptyMap(), bodyBase64 = body.encodeBase64())
            outgoingMutex.withLock { outgoing.send(textWrapper(relayGson.toJson(response))) }
            return
        }
        val contentLength = envelope.contentLength ?: envelope.size ?: -1L

        streamSessions[requestId]?.cancel()
        val tempFile = LocalForwardingPolicy.uploadFile(host.cacheDir, requestId)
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
            },
            port = host.localPort
        )
    }

    fun stop() {
        DebugEventLogger.log("RELAY_CLIENT_STOP_REQUESTED")
        onStatusChange(TunnelStatus.Offline)
        peers?.destroy()
        peers = null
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
            NodeLog.w(TAG, "Failed to send heartbeat stats (${e.javaClass.simpleName})")
        }
    }

    private suspend fun forwardStreamingToLocalNode(request: RelayEnvelope, credit: DownloadCredit?, onFrame: suspend (Frame) -> Unit) {
        val targetPath = request.path?.takeIf { it.isNotBlank() } ?: "/"
        try {
            val targetUrl = LocalForwardingPolicy.url(targetPath, request.query.orEmpty(), host.localPort)
            val requestId = try { UUID.fromString(request.requestId) } catch (e: Exception) { null }
            
            localNodeClient.prepareRequest(targetUrl) {
                method = HttpMethod.parse(request.method ?: HttpMethod.Get.value)
                LocalForwardingPolicy.headers(request.headers.orEmpty()).forEach { (key, value) -> header(key, value) }
            }.execute { response ->
                val responseHeaders = response.headers.flattenEntries()
                    .filterNot { (key, _) -> isHopByHopHeader(key) }
                    .associate { (key, value) -> key to value }

                val startMsg = relayGson.toJson(mapOf(
                    "type" to "stream-response-start",
                    "requestId" to request.requestId,
                    "status" to response.status.value,
                    "headers" to responseHeaders,
                    // Only promised to a relay that offered a window; older ones never send credit.
                    "flowControl" to (credit != null)
                ))
                onFrame(Frame.Text(startMsg))

                val channel = response.bodyAsChannel()
                val buffer = ByteArray(65536)
                var seqNum = 0
                
                while (!channel.isClosedForRead) {
                    val bytesRead = channel.readAvailable(buffer, 0, buffer.size)
                    if (bytesRead > 0) {
                        credit?.take(bytesRead)
                        host.traffic.add(DataRoute.RELAY, bytesRead.toLong())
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
                
                // A broken read also leaves the loop above; only a body that really ended may be reported as complete.
                channel.closedCause?.let { throw it }
                val endMsg = relayGson.toJson(mapOf(
                    "type" to "stream-response-end",
                    "requestId" to request.requestId
                ))
                onFrame(Frame.Text(endMsg))
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
          catch (e: Exception) {
            NodeLog.e(TAG, "Streaming proxy failed (${e::class.simpleName})")
            DebugEventLogger.failure("LOCAL_NODE_STREAM", e)
            val errorMsg = relayGson.toJson(mapOf(
                "type" to "stream-response-error",
                "requestId" to request.requestId,
                "error" to "STREAM_FORWARDING_UNAVAILABLE"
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
        DebugEventLogger.failure("RELAY_CONNECTION", error)
        if (RelayConnectionPolicy.isRecoverableTransportFailure(error)) {
            NodeLog.w(TAG, "RELAY_TRANSPORT_RESET class=${error.javaClass.simpleName}")
            DebugEventLogger.log("RELAY_TRANSPORT_RESET class=${error.javaClass.simpleName}")
            RelayDiagnostics.recordException(error.javaClass.name, "connection_reset")
            onStatusChange(RelayConnectionPolicy.statusAfterRetryableFailure())
            return
        }
        when (error) {
            is UnknownHostException -> {
                NodeLog.e(TAG, "RELAY_UNKNOWN_HOST")
                DebugEventLogger.log("RELAY_UNKNOWN_HOST")
                RelayDiagnostics.recordException(error.javaClass.name, "network_failure")
                RelayDiagnostics.recordDnsFailure("network_failure")
            }
            is SSLHandshakeException -> {
                NodeLog.e(TAG, "RELAY_SSL_HANDSHAKE_FAILED")
                DebugEventLogger.log("RELAY_SSL_HANDSHAKE_FAILED")
                RelayDiagnostics.recordException(error.javaClass.name, "tls_failure")
            }
            is ConnectException -> {
                NodeLog.e(TAG, "RELAY_CONNECT_EXCEPTION")
                DebugEventLogger.log("RELAY_CONNECT_EXCEPTION")
                RelayDiagnostics.recordException(error.javaClass.name, "network_failure")
            }
            is SocketTimeoutException -> {
                NodeLog.e(TAG, "RELAY_SOCKET_TIMEOUT")
                DebugEventLogger.log("RELAY_SOCKET_TIMEOUT")
                RelayDiagnostics.recordException(error.javaClass.name, "timeout")
            }
            else -> {
                NodeLog.e("RelayDebug", "RELAY_EXCEPTION: ${error.javaClass.name}")
                DebugEventLogger.log("RELAY_EXCEPTION: ${error.javaClass.name}")
                RelayDiagnostics.recordException(error.javaClass.name, "connection_failure")
            }
        }
        NodeLog.w(TAG, "Relay signaling disconnected")
        // This failure is followed by the existing bounded retry loop. Do not
        // present a terminal error/toast during a recoverable cold-start timeout.
        onStatusChange(RelayConnectionPolicy.statusAfterRetryableFailure())
    }

    private suspend fun runDnsPreCheck() {
        val host = runCatching { java.net.URI(normalizedRelayBaseUrl).host.orEmpty() }
            .getOrDefault("")
        if (host.isBlank()) {
            NodeLog.w(TAG, "RELAY_DNS_SKIP: empty host")
            DebugEventLogger.log("RELAY_DNS_SKIP: empty host")
            return
        }
        RelayDiagnostics.recordDnsStart(host)
        try {
            val addresses = InetAddress.getAllByName(host)
            val list = addresses.map { "${it.hostAddress}/${it.javaClass.simpleName}" }
            NodeLog.i(TAG, "RELAY_DNS_OK host=$host addresses=$list")
            DebugEventLogger.log("RELAY_DNS_OK host=$host count=${list.size}")
            list.forEach { DebugEventLogger.log("RELAY_DNS_ADDRESS: $it") }
            RelayDiagnostics.recordDnsSuccess(list)
        } catch (e: UnknownHostException) {
            NodeLog.e(TAG, "RELAY_DNS_FAIL host=$host")
            DebugEventLogger.log("RELAY_DNS_FAIL host=$host")
            RelayDiagnostics.recordDnsFailure("dns_failure")
            // Re-throw so the surrounding catch categorizes it again as UnknownHost.
            throw e
        }
    }

    private suspend fun runRelayHealthCheck() {
        val healthUrl = "$normalizedRelayBaseUrl/health"
        DebugEventLogger.log("HEALTH_CHECK_START timeoutMs=${RelayConnectionPolicy.HEALTH_TIMEOUT_MS}")
        try {
            val startTime = host.elapsedMs()
            val response: HttpResponse = withTimeout(RelayConnectionPolicy.HEALTH_TIMEOUT_MS) {
                relayClient.get(healthUrl)
            }
            val latency = host.elapsedMs() - startTime
            val status = response.status.value
            if (status == 200) {
                _relayPingMs.value = latency
                host.onPing(latency)
            } else {
                _relayPingMs.value = null
                host.onPing(null)
            }
            NodeLog.i(TAG, "HEALTH_CHECK_SUCCESS url=$healthUrl status=$status latency=${latency}ms")
            DebugEventLogger.log("HEALTH_CHECK_SUCCESS url=$healthUrl status=$status latency=${latency}ms")
            RelayDiagnostics.recordHealthCheck(status, null)
        } catch (e: Throwable) {
            DebugEventLogger.failure("HEALTH_CHECK", e)
            _relayPingMs.value = null
            host.onPing(null)
            val cls = e.javaClass.name
            NodeLog.e(TAG, "HEALTH_CHECK_FAILED class=$cls")
            DebugEventLogger.log("HEALTH_CHECK_FAILED class=$cls")
            RelayDiagnostics.recordHealthCheck(null, "health_check_failed")
        }
    }
}

data class RelayEnvelope(
    val type: String,
    val requestId: String? = null,
    val challengeId: String? = null,
    val nonce: String? = null,
    val nodeId: String? = null,
    val relayOrigin: String? = null,
    val expiresAt: Long? = null,
    val method: String? = null,
    val path: String? = null,
    val query: String? = null,
    val headers: Map<String, String>? = null,
    val bodyBase64: String? = null,
    val contentLength: Long? = null,
    val size: Long? = null, // Alias for contentLength
    val status: Int? = null,
    val error: String? = null,
    /** In "streaming-request": how many bytes may be sent ahead of "stream-response-credit" ([creditBytes]). */
    val flowWindowBytes: Long? = null,
    val creditBytes: Long? = null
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

    return "$webSocketBase/agent/connect?nodeId=$shareCode"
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
