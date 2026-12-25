package com.pratham.cloudstorage

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.google.gson.Gson
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.parseQueryString
import io.ktor.utils.io.readAvailable
import org.webrtc.*
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID
import android.os.PowerManager

// ──────────────────────────────────────────────────────────────────────────────
// WebRTC Peer — Android-side P2P connection handler
//
// This class manages PeerConnections initiated by browser clients. When a
// browser sends an SDP offer via the relay signaling channel, this peer
// creates an answer, exchanges ICE candidates, and opens a DataChannel.
//
// All API requests (file listing, upload, download) flow over the DataChannel
// using a simple JSON + binary chunking protocol. File bytes are read from
// the Android ContentResolver and sent in 64KB chunks to prevent OOM.
//
// NAT Traversal: Uses Google's public STUN server (stun.l.google.com:19302)
// to discover the device's public IP and port mapping. This enables direct
// connectivity even when the Android device is behind a home router.
// ──────────────────────────────────────────────────────────────────────────────

private const val TAG = "WebRTCPeer"
/**
 * Whether a reply sent over the direct link is a file transfer the person should see in Activity. Other API replies
 * (a folder listing, search results, favourites) are streamed when large but are not listed as downloads.
 */
internal fun isUserFileTransfer(path: String): Boolean =
    path.startsWith("/api/download") || path.startsWith("/api/file-content") || path.startsWith("/api/stream")

/** What Activity calls a file sent over the direct link: the file's own name, not the last part of the address. */
internal fun sentFileName(path: String, query: String, headers: Headers): String =
    (if (path.substringBefore('?') == "/api/file-content") {
        val asked = parseQueryString(query.ifEmpty { path.substringAfter('?', "") })
        (asked["path"] ?: asked["relativePath"])?.trimEnd('/')?.substringAfterLast('/')?.ifBlank { null }
    } else null) ?: ContentDispositionHeader.fileName(headers[HttpHeaders.ContentDisposition]) ?: "File"

/**
 * The headers a browser gets over the direct link: all but the two that are about this phone's own connection. A download
 * that changes routes needs `Content-Range` and `X-File-Version` among them.
 */
internal fun directReplyHeaders(headers: Headers): Map<String, String> = buildMap {
    headers.forEach { name, values ->
        if (!name.equals("Transfer-Encoding", true) && !name.equals("Connection", true)) put(name, values.joinToString(", "))
    }
}

/** The parts of WebRTC's statistics that name the route, apart from its own classes so that they can be tested. */
internal class StatsEntry(val type: String, val members: Map<String, Any?>)

/** The candidate types at both ends of the pair in use, or null while there is none. */
internal fun selectedCandidateTypes(stats: Map<String, StatsEntry>): Pair<String?, String?>? {
    val chosen = stats.values.firstOrNull { it.type == "transport" }?.members?.get("selectedCandidatePairId") as? String
    val pair = stats[chosen] ?: stats.values.firstOrNull { it.type == "candidate-pair" && it.members["nominated"] == true && it.members["state"] == "succeeded" } ?: return null
    fun typeOf(end: String) = stats[pair.members[end] as? String]?.members?.get("candidateType") as? String
    return typeOf("localCandidateId") to typeOf("remoteCandidateId")
}

private const val CHUNK_SIZE = 16348 // 16,384 bytes (Safari MTU) - 36 bytes (Max Header) = 16,348 bytes

private suspend fun readBoundedInlineBody(channel: io.ktor.utils.io.ByteReadChannel): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (!channel.isClosedForRead) {
        val read = channel.readAvailable(buffer, 0, buffer.size)
        if (read == -1) break
        if (read > 0) {
            total += read
            if (total > 1L * 1024 * 1024) throw IllegalStateException("INLINE_RESPONSE_TOO_LARGE")
            output.write(buffer, 0, read)
        }
    }
    return output.toByteArray()
}

@OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
private val protocolDispatcher = kotlinx.coroutines.newSingleThreadContext("WebRTC-Protocol")

class WebRTCPeer(
    private val context: Context,
    private val rootUri: Uri,
    private val onSignal: suspend (String) -> Unit, // Callback to send signaling messages via relay WS
    private val onPeerConnected: (String) -> Unit = {},    // Callback when a DataChannel opens for a browserId
    private val onPeerDisconnected: (String) -> Unit = {}  // Callback when a peer ICE state disconnects/fails
) {
    private val gson = Gson()
    private val factory: PeerConnectionFactory
    // The relay client can tear the peer down from two threads at once (service stop on the main
    // thread and the tunnel session's finally block). PeerConnectionFactory.dispose() is not safe to
    // run concurrently: two callers can both pass its null check and free the native factory twice,
    // which aborts the process (SIGILL in nativeFreeFactory). Only the first destroy() does any work.
    private val destroyed = java.util.concurrent.atomic.AtomicBoolean(false)
    private val peerConnections = ConcurrentHashMap<String, PeerConnection>()
    private val dataChannels = ConcurrentHashMap<String, DataChannel>()
    private val controlChannels = ConcurrentHashMap<String, DataChannel>()
    private val downloadSessions = ConcurrentHashMap<UUID, StreamingDownloadSession>()
    private val downloadControls = ConcurrentHashMap<UUID, DownloadControlBinding>()
    private val browserSessionHashes = ConcurrentHashMap<String, String>()
    private fun bindBrowserSession(browserId: String, headers: Map<String, String>) {
        val prefs = context.nodeAuthStore()
        val session = (NodeSecurity.sessionStatus(prefs, LocalForwardingPolicy.sessionToken(headers)) as? NodeSecurity.SessionStatus.Valid)?.record
        if (session == null) browserSessionHashes.remove(browserId) else browserSessionHashes[browserId] = session.tokenHash
    }
    private val peerChunkSizes = ConcurrentHashMap<String, Int>()

    /** Counts each connection's bytes as direct or TURN, whichever it really uses. */
    private val peerRoutes = ConcurrentHashMap<String, PeerRoute>()
    private fun count(browserId: String, bytes: Long) { peerRoutes[browserId]?.add(bytes) }

    /**
     * Asks WebRTC which pair of addresses is in use. Only from its own callbacks: closing a connection waits for them,
     * so the connection can't be freed in the middle. The answer comes later.
     */
    private fun refreshRoute(browserId: String) {
        val pc = peerConnections[browserId] ?: return
        val route = peerRoutes[browserId] ?: return
        try {
            pc.getStats { report ->
                selectedCandidateTypes(report.statsMap.mapValues { (_, item) -> StatsEntry(item.type, item.members) })?.let { (local, remote) ->
                    PeerRoute.of(local, remote)?.let {
                        route.known(it)
                        Log.i(TAG, "[ROUTE] $browserId uses $it ($local, $remote)")
                    }
                }
            }
        } catch (e: IllegalStateException) {
            Log.w(TAG, "The connection closed before its route was known")
        }
    }

    // Fix 5: Class-level scope for signaling operations (replaces runBlocking)
    private val signalingScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Fix 5: Per-peer scopes for structured concurrency (replaces GlobalScope)
    private val peerScopes = ConcurrentHashMap<String, CoroutineScope>()
    // Fix 5: Track ICE restart attempts per peer
    private val iceRestartAttempted = ConcurrentHashMap<String, Boolean>()

    // HTTP client to forward DataChannel requests to the local Ktor server
    private val localClient = HttpClient(io.ktor.client.engine.okhttp.OkHttp) { 
        expectSuccess = false 
        engine {
            config {
                readTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS)
                writeTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS)
                connectTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS)
            }
        }
    }

    // Phase 4: Dynamic ICE servers injected by the Relay Server
    private var currentIceServers: List<PeerConnection.IceServer> = listOf(
        PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
    )

    fun updateIceServers(serversJson: List<Map<String, String>>) {
        val servers = mutableListOf<PeerConnection.IceServer>()
        for (server in serversJson) {
            val url = server["urls"] ?: continue
            val builder = PeerConnection.IceServer.builder(url)
            server["username"]?.let { builder.setUsername(it) }
            server["credential"]?.let { builder.setPassword(it) }
            servers.add(builder.createIceServer())
        }
        if (servers.isNotEmpty()) {
            currentIceServers = servers
            Log.i(TAG, "Updated ICE servers from Relay: ${servers.size} servers")
        }
    }
    companion object {
        private var isInitialized = false

        @Synchronized
        fun initializeGlobal(context: Context) {
            if (!isInitialized) {
                val options = PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                    .setFieldTrials("")
                    .createInitializationOptions()
                PeerConnectionFactory.initialize(options)
                isInitialized = true
                Log.i(TAG, "WebRTC global native library initialized")
            }
        }
    }

    init {
        // Initialize the WebRTC library safely (once per process)
        initializeGlobal(context)

        factory = PeerConnectionFactory.builder()
            .setOptions(PeerConnectionFactory.Options())
            .createPeerConnectionFactory()

        Log.i(TAG, "WebRTC PeerConnectionFactory instantiated")
    }

    /**
     * Handle an incoming signaling message from the relay WebSocket.
     * Expected format: {"type":"signal","browserId":"...","signal":{...}}
     */
    fun handleSignalingMessage(json: String) {
        try {
            val msg = gson.fromJson(json, Map::class.java) as? Map<*, *> ?: return
            val browserId = msg["browserId"] as? String ?: return
            val signalMap = msg["signal"] as? Map<*, *> ?: return
            val signalType = signalMap["type"] as? String ?: return

            if (signalType == "offer") {
                // The relay attaches freshly minted TURN credentials to each offer, because the
                // credentials from the tunnel's "connected" message expire while the tunnel lives on.
                parseOfferIceServers(msg["iceServers"])?.let { updateIceServers(it) }
            }

            when (signalType) {
                "SESSION_RESET" -> {
                    Log.i(TAG, "[SIGNAL_DEBUG] SESSION_RESET from $browserId")
                    cleanup(browserId)
                    onPeerDisconnected(browserId)
                }
                "offer" -> handleOffer(browserId, signalMap)
                "ice" -> handleIceCandidate(browserId, signalMap)
                else -> Log.w(TAG, "[SIGNAL_DEBUG] Unknown signal type: $signalType")
            }
        } catch (e: Exception) {
            Log.e(TAG, "[SIGNAL_DEBUG] Failed to parse signaling message", e)
        }
    }

    private fun handleOffer(browserId: String, signalMap: Map<*, *>) {
        val sdp = signalMap["sdp"] as? String ?: return
        Log.i(TAG, "[SIGNAL_DEBUG] OFFER_RECEIVED from $browserId")
        var pc = peerConnections[browserId]
        if (pc == null) {
            // Fix 5: Create a per-peer scope
            val peerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            peerScopes[browserId] = peerScope
            iceRestartAttempted[browserId] = false
            peerRoutes[browserId] = PeerRoute(context.routeTraffic())

            // Create a new PeerConnection for this browser
            val rtcConfig = PeerConnection.RTCConfiguration(currentIceServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            }

            pc = factory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
                override fun onIceCandidate(candidate: IceCandidate) {
                    // Send each ICE candidate to the browser via the relay signaling channel
                    val msg = mapOf(
                        "type" to "signal",
                        "browserId" to browserId,
                        "signal" to mapOf(
                            "type" to "ice",
                            "candidate" to candidate.sdp,
                            "sdpMid" to candidate.sdpMid,
                            "sdpMLineIndex" to candidate.sdpMLineIndex
                        )
                    )
                    // Fix 5: Use coroutine launch instead of runBlocking to prevent ANR
                    signalingScope.launch {
                        try { onSignal(gson.toJson(msg)) }
                        catch (e: Exception) { Log.e(TAG, "Failed to send ICE candidate: ${e.message}") }
                    }
                    Log.i(TAG, "[SIGNAL_DEBUG] ICE_SENT to $browserId")
                }

                override fun onDataChannel(dc: DataChannel) {
                    Log.i(TAG, "[DC_DEBUG] DATA_CHANNEL_OPEN: ${dc.label()}")
                    if (dc.label() == "control") {
                        controlChannels[browserId] = dc
                        setupControlChannel(browserId, dc)
                    } else {
                        dataChannels[browserId] = dc
                        setupDataChannel(browserId, dc)
                        onPeerConnected(browserId)
                    }
                }

                override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                    Log.i(TAG, "[ICE_DEBUG] ICE connection state for $browserId: $state")
                    when (state) {
                        PeerConnection.IceConnectionState.FAILED -> {
                            // Fix 5: Attempt ICE restart before giving up
                            val alreadyAttempted = iceRestartAttempted.getOrDefault(browserId, false)
                            if (!alreadyAttempted) {
                                iceRestartAttempted[browserId] = true
                                Log.w(TAG, "ICE failed for $browserId, attempting restart")
                                peerConnections[browserId]?.restartIce()
                                // Give ICE restart 5 seconds to recover
                                signalingScope.launch {
                                    delay(5000)
                                    val currentPc = peerConnections[browserId]
                                    if (currentPc != null &&
                                        currentPc.iceConnectionState() == PeerConnection.IceConnectionState.FAILED) {
                                        Log.e(TAG, "ICE restart failed for $browserId, cleaning up")
                                        onPeerDisconnected(browserId)
                                        cleanup(browserId)
                                    }
                                }
                            } else {
                                Log.e(TAG, "ICE restart already attempted for $browserId, cleaning up")
                                onPeerDisconnected(browserId)
                                cleanup(browserId)
                            }
                        }
                        PeerConnection.IceConnectionState.DISCONNECTED -> {
                            // Don't immediately clean up on DISCONNECTED — it may recover
                            Log.w(TAG, "ICE disconnected for $browserId, waiting for recovery")
                            signalingScope.launch {
                                delay(10_000) // Wait 10s for potential recovery
                                val currentPc = peerConnections[browserId]
                                if (currentPc != null &&
                                    currentPc.iceConnectionState() == PeerConnection.IceConnectionState.DISCONNECTED) {
                                    Log.e(TAG, "ICE did not recover for $browserId after 10s")
                                    onPeerDisconnected(browserId)
                                    cleanup(browserId)
                                }
                            }
                        }
                        PeerConnection.IceConnectionState.CONNECTED,
                        PeerConnection.IceConnectionState.COMPLETED -> {
                            // Reset ICE restart flag on successful connection
                            iceRestartAttempted[browserId] = false
                            refreshRoute(browserId)
                        }
                        else -> {}
                    }
                }

                override fun onSelectedCandidatePairChanged(event: CandidatePairChangeEvent) {
                    refreshRoute(browserId)
                }

                override fun onSignalingChange(state: PeerConnection.SignalingState) {
                    Log.i(TAG, "[SIGNAL_DEBUG] Signaling state for $browserId: $state")
                }
                override fun onIceConnectionReceivingChange(receiving: Boolean) {}
                override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
                    Log.i(TAG, "[ICE_DEBUG] ICE gathering state for $browserId: $state")
                }
                override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
                    Log.i(TAG, "[ICE_DEBUG] PeerConnection state for $browserId: $newState")
                }
                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
                override fun onAddStream(stream: MediaStream) {}
                override fun onRemoveStream(stream: MediaStream) {}
                override fun onRenegotiationNeeded() {}
                override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {}
            }) ?: run {
                Log.e(TAG, "Failed to create PeerConnection for $browserId")
                return
            }

            peerConnections[browserId] = pc
        } else {
            Log.i(TAG, "[SIGNAL_DEBUG] Reusing existing PeerConnection for ICE restart on $browserId")
        }

        // Set the remote SDP offer
        val sessionDesc = SessionDescription(SessionDescription.Type.OFFER, sdp)
        pc.setRemoteDescription(object : SdpObserver {
            override fun onSetSuccess() {
                Log.i(TAG, "[SIGNAL_DEBUG] Remote description (offer) set successfully for $browserId")
                // Create an SDP answer
                pc.createAnswer(object : SdpObserver {
                    override fun onCreateSuccess(answer: SessionDescription) {
                        pc.setLocalDescription(SimpleSdpObserver(), answer)

                        // Send the answer back to the browser via relay
                        val msg = mapOf(
                            "type" to "signal",
                            "browserId" to browserId,
                            "signal" to mapOf(
                                "type" to "answer",
                                "sdp" to answer.description
                            )
                        )
                        // Fix 5: Use coroutine launch instead of runBlocking
                        signalingScope.launch {
                            try { onSignal(gson.toJson(msg)) }
                            catch (e: Exception) { Log.e(TAG, "Failed to send answer: ${e.message}") }
                        }
                        Log.i(TAG, "[SIGNAL_DEBUG] ANSWER_SENT to $browserId")
                    }
                    override fun onCreateFailure(error: String) {
                        Log.e(TAG, "[SIGNAL_DEBUG] Failed to create answer: $error")
                    }
                    override fun onSetSuccess() {}
                    override fun onSetFailure(error: String) {}
                }, MediaConstraints())
            }
            override fun onSetFailure(error: String) {
                Log.e(TAG, "[SIGNAL_DEBUG] Failed to set remote description: $error")
            }
            override fun onCreateSuccess(desc: SessionDescription) {}
            override fun onCreateFailure(error: String) {}
        }, sessionDesc)
    }

    private fun handleIceCandidate(browserId: String, signalMap: Map<*, *>) {
        val candidate = signalMap["candidate"] as? String ?: return
        val sdpMid = signalMap["sdpMid"] as? String ?: return
        val sdpMLineIndex = (signalMap["sdpMLineIndex"] as? Double)?.toInt() ?: return

        peerConnections[browserId]?.addIceCandidate(
            IceCandidate(sdpMid, sdpMLineIndex, candidate)
        )
    }

    private fun setupControlChannel(browserId: String, dc: DataChannel) {
        dc.registerObserver(object : DataChannel.Observer {
            override fun onMessage(buffer: DataChannel.Buffer) {
                if (!buffer.binary) {
                    try {
                        val text = Charset.forName("UTF-8").decode(buffer.data).toString()
                        handleControlTextMessage(browserId, dc, text)
                    } catch (e: Exception) {
                        Log.e(TAG, "[DC_CONTROL] message error", e)
                    }
                }
            }
            override fun onBufferedAmountChange(amount: Long) {}
            override fun onStateChange() {}
        })
    }

    private fun handleControlTextMessage(browserId: String, dc: DataChannel, text: String) {
        val msg = gson.fromJson(text, Map::class.java) as? Map<*, *> ?: return
        val type = msg["type"] as? String ?: return

        when (type) {
            "handshake" -> {
                val maxChunkSize = (msg["maxChunkSize"] as? Double)?.toInt()
                if (maxChunkSize != null && maxChunkSize > 0) {
                    // Phase 3: Update chunk size dynamically based on browser handshake
                    // Cap it to 65536 to prevent excessive memory and fragmentation issues
                    val negotiated = minOf(maxChunkSize, 65536)
                    peerChunkSizes[browserId] = negotiated
                    Log.i(TAG, "[P2P] Negotiated MTU for $browserId: $negotiated bytes")
                }
            }
            "heartbeat" -> {
                sendText(dc, gson.toJson(mapOf("type" to "heartbeat_ack", "ts" to msg["ts"])))
            }
            "req" -> {
                val scope = peerScopes[browserId] ?: signalingScope
                scope.launch(Dispatchers.IO) {
                    forwardRequestToLocalServer(browserId, dc, msg)
                }
            }
            "download_start_request" -> {
                val path = msg["path"] as? String ?: return
                val transferIdStr = msg["transferId"] as? String ?: return
                val transferId = try { UUID.fromString(transferIdStr) } catch (e: Exception) { return }
                val scope = peerScopes[browserId] ?: signalingScope
                scope.launch(Dispatchers.IO) {
                    val headers = (msg["headers"] as? Map<*, *>)?.entries?.associate { it.key.toString() to it.value.toString() }.orEmpty()
                    handleDownloadStartRequest(browserId, dc, transferId, path, headers)
                }
            }
            "resume" -> {
                val transferIdStr = msg["transferId"] as? String ?: return
                val transferId = try { UUID.fromString(transferIdStr) } catch (e: Exception) { return }
                val offset = (msg["offset"] as? Double)?.toLong() ?: 0L
                val path = msg["path"] as? String ?: return
                val scope = peerScopes[browserId] ?: signalingScope
                scope.launch(Dispatchers.IO) {
                    val binding = downloadControls[transferId]
                    if (binding?.permits(browserId, path) == true) startDownloadStreaming(browserId, transferId, path, offset, binding.headers)
                    else sendText(dc, gson.toJson(mapOf("type" to "download_error", "transferId" to transferId.toString(), "error" to "DOWNLOAD_NOT_OWNED")))
                }
            }
            "download_progress" -> {
                val transferIdStr = msg["transferId"] as? String ?: return
                val transferId = try { UUID.fromString(transferIdStr) } catch (e: Exception) { return }
                val offset = (msg["offset"] as? Double)?.toLong() ?: 0L
                if (downloadControls[transferId]?.browserId == browserId) downloadSessions[transferId]?.updateAckedOffset(offset)
            }
            "download_error" -> {
                val transferIdStr = msg["transferId"] as? String ?: return
                val transferId = try { UUID.fromString(transferIdStr) } catch (e: Exception) { return }
                val error = msg["error"] as? String ?: "Unknown error"
                Log.e(TAG, "Download error reported by browser for $transferId: $error")
                if (downloadControls[transferId]?.browserId == browserId) {
                    downloadSessions.remove(transferId)?.cancel()
                    downloadControls.remove(transferId)
                }
            }
        }
    }

    private suspend fun handleDownloadStartRequest(browserId: String, controlDc: DataChannel, transferId: UUID, path: String, headers: Map<String, String>) {
        try {
            val safeHeaders = LocalForwardingPolicy.headers(headers)
            bindBrowserSession(browserId, safeHeaders)
            val url = LocalForwardingPolicy.url(path)
            require(NodeRoutePolicy.rule("GET", java.net.URI(path).rawPath) != null)
            require(downloadControls[transferId] == null) { "Transfer ID already exists" }
            localClient.prepareRequest(url) {
                this.method = HttpMethod.Get
                safeHeaders.forEach { (key, value) -> header(key, value) }
            }.execute { statement ->
                if (statement.status.value !in 200..299) {
                    sendText(controlDc, gson.toJson(mapOf("type" to "download_error", "transferId" to transferId.toString(), "status" to statement.status.value, "error" to "DOWNLOAD_DENIED")))
                    return@execute
                }
                require(downloadControls.putIfAbsent(transferId, DownloadControlBinding(browserId, path, safeHeaders)) == null) { "Transfer ID already exists" }
                val responseHeaders = mutableMapOf<String, String>()
                statement.headers.forEach { name, values ->
                    responseHeaders[name] = values.joinToString(", ")
                }
                val contentLength = statement.headers["Content-Length"]?.toLongOrNull() ?: -1L
                
                var fileName = "download.bin"
                responseHeaders["Content-Disposition"]?.let { disp ->
                    ContentDispositionHeader.fileName(disp)?.let { fileName = it }
                } ?: run {
                    fileName = path.substringAfterLast("/").substringBefore("?")
                }

                // Send download_start to control channel
                val activeChunkSize = peerChunkSizes[browserId] ?: CHUNK_SIZE
                val startMsg = gson.toJson(mapOf(
                    "type" to "download_start",
                    "transferId" to transferId.toString(),
                    "fileName" to fileName,
                    "fileSize" to contentLength,
                    "chunkSize" to activeChunkSize,
                    "path" to path
                ))
                sendText(controlDc, startMsg)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
          catch (e: Exception) {
            Log.e(TAG, "Download metadata failed (${e::class.simpleName})")
            val errorMsg = gson.toJson(mapOf(
                "type" to "download_error",
                "transferId" to transferId.toString(),
                "error" to "DOWNLOAD_METADATA_UNAVAILABLE"
            ))
            sendText(controlDc, errorMsg)
        }
    }

    private suspend fun startDownloadStreaming(browserId: String, transferId: UUID, path: String, offset: Long, headers: Map<String, String>) {
        if (downloadControls[transferId]?.permits(browserId, path) != true) return
        downloadSessions[transferId]?.cancel(report = false)
        
        val controlDc = controlChannels[browserId] ?: return
        val binaryDc = dataChannels[browserId] ?: return

        var trackedSession: StreamingDownloadSession? = null
        try {
            require(offset >= 0 && downloadControls[transferId]?.permits(browserId, path) == true)
            val url = LocalForwardingPolicy.url(path)
            localClient.prepareRequest(url) {
                this.method = HttpMethod.Get
                LocalForwardingPolicy.headers(headers).forEach { (key, value) -> header(key, value) }
                header(io.ktor.http.HttpHeaders.Range, "bytes=$offset-")
            }.execute { statement ->
                if (statement.status.value !in 200..299) {
                    downloadControls.remove(transferId)
                    sendText(controlDc, gson.toJson(mapOf("type" to "download_error", "transferId" to transferId.toString(), "status" to statement.status.value, "error" to "DOWNLOAD_DENIED")))
                    return@execute
                }
                val responseHeaders = mutableMapOf<String, String>()
                statement.headers.forEach { name, values ->
                    responseHeaders[name] = values.joinToString(", ")
                }
                
                var fileName = "download.bin"
                responseHeaders["Content-Disposition"]?.let { disp ->
                    ContentDispositionHeader.fileName(disp)?.let { fileName = it }
                } ?: run {
                    fileName = path.substringAfterLast("/").substringBefore("?")
                }
                
                val totalLength = statement.headers["Content-Length"]?.toLongOrNull() ?: -1L
                val channel = statement.bodyAsChannel()

                val activeChunkSize = peerChunkSizes[browserId] ?: CHUNK_SIZE

                val session = StreamingDownloadSession(
                    context = context,
                    scope = CoroutineScope(Dispatchers.IO),
                    controlDc = controlDc,
                    binaryDc = binaryDc,
                    transferId = transferId,
                    fileName = fileName,
                    channel = channel,
                    startOffset = offset,
                    totalSize = if (totalLength >= 0) totalLength + offset else -1L,
                    chunkSize = activeChunkSize,
                    onSent = { count(browserId, it) },
                    onProgress = { currentOffset ->
                        TransferManager.updateProgress(transferId.toString(), currentOffset)
                    },
                     onComplete = { actualBytes, actualSha256 ->
                         downloadSessions.remove(transferId)
                         downloadControls.remove(transferId)
                         TransferManager.completeTransferVerified(transferId.toString(), 200, actualBytes, actualSha256)
                    },
                    onFailure = { cancelled ->
                        downloadSessions.remove(transferId)
                        downloadControls.remove(transferId)
                        finishTrackedDownload(transferId.toString(), cancelled)
                    }
                )
                downloadSessions[transferId] = session
                trackedSession = session
                
                TransferManager.startTransfer(
                    transferId.toString(),
                    fileName,
                    if (totalLength >= 0) totalLength + offset else -1L,
                    isDownload = true,
                    source = TransferSource.HOST_WEBRTC,
                    cancel = { session.stop() }
                )
                TransferManager.bindCancellation(transferId.toString()) { session.stop() }

                session.start()
            }
        } catch (cancelled: CancellationException) {
            if (trackedSession == null) finishTrackedDownload(transferId.toString(), true)
            throw cancelled
        }
          catch (e: Exception) {
            Log.e(TAG, "Download stream failed (${e::class.simpleName})")
            if (trackedSession == null) finishTrackedDownload(transferId.toString(), false)
            val errorMsg = gson.toJson(mapOf(
                "type" to "download_error",
                "transferId" to transferId.toString(),
                "error" to "DOWNLOAD_STREAM_UNAVAILABLE"
            ))
            sendText(controlDc, errorMsg)
        }
    }

    /**
     * Set up the DataChannel to handle incoming API requests from the browser.
     * Each request is a JSON message; responses may be JSON (small) or chunked binary (large).
     */
    private fun setupDataChannel(browserId: String, dc: DataChannel) {
        dc.registerObserver(object : DataChannel.Observer {
            private val uploadSessions = ConcurrentHashMap<UUID, StreamingUploadProxySession>()

            override fun onMessage(buffer: DataChannel.Buffer) {
                try {
                    if (buffer.binary) {
                        handleBinaryChunk(browserId, dc, buffer.data)
                    } else {
                        Log.w(TAG, "Received unexpected text message on binary 'files' channel")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "[DC_DEBUG] DataChannel message error (isBinary=${buffer.binary})", e)
                }
            }

            private fun handleBinaryChunk(browserId: String, dc: DataChannel, data: ByteBuffer) {
                if (data.remaining() < 21) return // 16 (UUID) + 1 (Type) + 4 (Seq)
                
                val rawBuffer = ByteArray(data.remaining())
                try {
                    data.get(rawBuffer)
                } catch (e: java.nio.BufferUnderflowException) {
                    Log.e(TAG, "Malformed binary chunk from WebRTC, dropping", e)
                    return
                }

                val scope = peerScopes[browserId] ?: signalingScope
                scope.launch(protocolDispatcher) {
                    val buffer = ByteBuffer.wrap(rawBuffer)
                    val uuidBytes = ByteArray(16)
                    buffer.get(uuidBytes)
                    val uuidBuf = ByteBuffer.wrap(uuidBytes)
                    val uploadId = UUID(uuidBuf.long, uuidBuf.long)

                    val type = buffer.get().toInt()
                    val seqNum = buffer.int.toLong() and 0xFFFFFFFFL // Network Byte Order (Big Endian)
                    
                    val payload = ByteArray(buffer.remaining())
                    buffer.get(payload)

                    if (type == 1) { // MSG_TYPE_START
                        val meta = gson.fromJson(String(payload, Charsets.UTF_8), Map::class.java) ?: return@launch
                        val fileName = meta["fileName"] as? String ?: "stream.bin"
                        val fileSize = (meta["contentLength"] as? Double)?.toLong() ?: -1L
                        val path = meta["path"] as? String ?: "/api/upload/archive"
                        val query = meta["query"] as? String ?: ""
                        val headers = try {
                            LocalForwardingPolicy.url(path, query)
                            (meta["headers"] as? Map<*, *>)?.mapNotNull { (k, v) ->
                                val key = k as? String ?: return@mapNotNull null
                                val value = v as? String ?: ""
                                key to value
                            }?.toMap()?.let(LocalForwardingPolicy::headers) ?: emptyMap()
                        } catch (error: IllegalArgumentException) {
                            sendUploadError(dc, uploadId, 4, error.message ?: "FORWARDING_POLICY_DENIED")
                            return@launch
                        }

                        TransferManager.startTransfer(uploadId.toString(), fileName, fileSize, isDownload = false, source = TransferSource.HOST_WEBRTC,
                            expectedSha256 = TransferIntegrity.expectedHash(headers))
                        
                        uploadSessions[uploadId]?.cancel()
                        val tempFile = LocalForwardingPolicy.uploadFile(context.cacheDir, uploadId)
                        val uploadScope = peerScopes[browserId] ?: signalingScope
                        uploadSessions[uploadId] = StreamingUploadProxySession(
                            scope = uploadScope,
                            localClient = localClient,
                            method = "POST",
                            path = path,
                            query = query,
                            headers = headers,
                            contentLength = fileSize,
                            tempFile = tempFile,
                            onProgress = { TransferManager.updateProgress(uploadId.toString(), it) },
                             onResponse = { status, _, responseBody ->
                                 val respText = String(responseBody, Charsets.UTF_8)
                                  if (!respText.contains("\"status\":\"extracting\"")) {
                                       uploadSessions.remove(uploadId)
                                       val proof = runCatching { gson.fromJson(respText, com.google.gson.JsonObject::class.java) }.getOrNull()
                                       val proofState = proof?.get("state")?.asString
                                       val proofBytes = proof?.get("bytesWritten")?.asLong
                                       val proofHash = proof?.get("sha256")?.asString
                                       if (status in 200..299 && proofState == "COMPLETED" && proofBytes != null && proofHash != null) {
                                           TransferManager.completeTransferVerified(uploadId.toString(), status, proofBytes, proofHash)
                                       } else if (status in 200..299) {
                                           // A transport-level 2xx is not final-file proof for a legacy/raw endpoint.
                                           TransferManager.finish(uploadId.toString(), TransferStatus.NEEDS_REVIEW)
                                       } else {
                                           TransferManager.finish(uploadId.toString(), TransferStatus.FAILED)
                                       }
                                  }
                             },
                              onFailure = { uploadSessions.remove(uploadId); TransferManager.completeTransfer(uploadId.toString(), false) },
                            onSignal = { ackType: Int, ackPayload: ByteArray ->
                                val packet = ByteBuffer.allocate(16 + 1 + 4 + ackPayload.size)
                                
                                val outUuid = ByteBuffer.allocate(16)
                                outUuid.putLong(uploadId.mostSignificantBits)
                                outUuid.putLong(uploadId.leastSignificantBits)
                                packet.put(outUuid.array())
                                
                                packet.put(ackType.toByte())
                                packet.putInt(0)
                                packet.put(ackPayload)
                                packet.flip()
                                sendBinary(dc, packet)
                            }
                        )
                    }
                    
                    count(browserId, payload.size.toLong())
                    uploadSessions[uploadId]?.handlePacket(type, seqNum, payload)
                }
            }

            override fun onBufferedAmountChange(amount: Long) {}
            override fun onStateChange() {
                Log.i(TAG, "[DC_DEBUG] DataChannel state: ${dc.state()}")
                if (dc.state() == DataChannel.State.CLOSED) {
                    uploadSessions.values.forEach { it.cancel(RuntimeException("DataChannel closed prematurely")) }
                    uploadSessions.clear()
                }
            }
        })
    }

    /**
     * Forward an API request received over the DataChannel to the local Ktor server
     * and stream the response back over the DataChannel using chunked binary protocol.
     *
     * This is the core of the P2P architecture — the browser's request goes:
     * Browser DataChannel → this method → localhost:8080 → ContentResolver → response chunks → DataChannel → Browser
     *
     * Memory safety: Large files are streamed in 64KB chunks. We never hold
     * the entire file in memory, preventing OOM on the Android device.
     */
    private suspend fun forwardRequestToLocalServer(browserId: String, dc: DataChannel, request: Map<*, *>) {
        val reqId = request["id"] as? String ?: return
        val method = request["method"] as? String ?: "GET"
        val path = request["path"] as? String ?: "/"
        val query = request["query"] as? String ?: ""
        val headers = (request["headers"] as? Map<*, *>)?.mapNotNull { (k, v) ->
            val key = k as? String ?: return@mapNotNull null
            val value = v as? String ?: return@mapNotNull null
            key to value
        }?.toMap() ?: emptyMap()

        var legacyTransferStarted = false
        try {
            val url = LocalForwardingPolicy.url(path, query)
            bindBrowserSession(browserId, headers)
            localClient.prepareRequest(url) {
                this.method = HttpMethod.parse(method)
                LocalForwardingPolicy.headers(headers).forEach { (k, v) -> header(k, v) }
                header(LocalForwardingPolicy.DIRECT_REQUEST, reqId)
                // If there's a body in the request (for POST/PUT), decode and set it
                val bodyB64 = request["body"] as? String
                if (!bodyB64.isNullOrBlank()) {
                    val bodyBytes = java.util.Base64.getDecoder().decode(bodyB64)
                    val ct = headers.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value
                    if (ct != null) {
                        setBody(ByteArrayContent(bodyBytes, ContentType.parse(ct)))
                    } else {
                        setBody(bodyBytes)
                    }
                }
            }.execute { statement ->
                val responseHeaders = directReplyHeaders(statement.headers)

                val contentLength = statement.headers["Content-Length"]?.toLongOrNull() ?: -1L
                val isLargeResponse = contentLength > CHUNK_SIZE || contentLength == -1L
                val isDownload = path.startsWith("/api/download")
                // Only file transfers belong in Activity. Other replies (a folder listing, search results…) are still
                // streamed when large, but are not shown to the person as downloads (they appeared as "files",
                // marked Interrupted, before the browser acknowledged streamed replies).
                val userTransfer = isUserFileTransfer(path)
                val streamResponse = statement.status.value in 200..299 && (isDownload || (isLargeResponse && method.equals("GET", true)))

                if (streamResponse) {
                    // ── Chunked streaming response ──────────────────────────
                    // Send response header
                    val startMsg = gson.toJson(mapOf(
                        "type" to "res-start",
                        "id" to reqId,
                        "status" to statement.status.value,
                        "headers" to responseHeaders,
                        "size" to contentLength
                    ))
                    sendText(dc, startMsg)

                    // Stream the body in 64KB chunks
                    val channel = statement.bodyAsChannel()
                    val requestId = try { java.util.UUID.fromString(reqId) } catch (e: Exception) { null }
                    
                    val fileName = sentFileName(path, query, statement.headers)
                    
                    val filesDc = dataChannels[browserId] ?: dc

                    if (requestId != null) {
                        val binding = DownloadControlBinding(browserId, path, LocalForwardingPolicy.headers(headers))
                        val prior = downloadControls.putIfAbsent(requestId, binding)
                        if (prior != null) {
                            sendText(dc, gson.toJson(mapOf("type" to "download_error", "transferId" to reqId, "error" to "TRANSFER_ALREADY_OWNED")))
                            return@execute
                        }
                        val session = StreamingDownloadSession(
                            context = context,
                            scope = CoroutineScope(Dispatchers.IO),
                            controlDc = dc,
                            binaryDc = filesDc,
                            transferId = requestId,
                            fileName = fileName,
                            channel = channel,
                            startOffset = 0L,
                            totalSize = contentLength,
                            chunkSize = CHUNK_SIZE,
                            onSent = { count(browserId, it) },
                            onProgress = { totalSent -> if (userTransfer) TransferManager.updateProgress(reqId, totalSent) },
                             onComplete = { actualBytes, actualSha256 ->
                                 downloadSessions.remove(requestId); downloadControls.remove(requestId)
                                 if (userTransfer) TransferManager.completeTransferVerified(reqId, statement.status.value, actualBytes, actualSha256)
                            },
                            onFailure = { cancelled ->
                                downloadSessions.remove(requestId); downloadControls.remove(requestId)
                                if (userTransfer) finishTrackedDownload(reqId, cancelled)
                            }
                        )
                        downloadSessions[requestId] = session
                        if (userTransfer) TransferManager.startTransfer(reqId, fileName, contentLength, isDownload = true,
                            source = TransferSource.HOST_WEBRTC, cancel = { session.stop() })
                        session.start()
                    } else {
                        // Fallback logic for legacy string IDs (non-UUID)
                        if (userTransfer) TransferManager.startTransfer(reqId, fileName, contentLength, isDownload = true, source = TransferSource.HOST_WEBRTC)
                        legacyTransferStarted = userTransfer
                        val readBuffer = ByteArray(CHUNK_SIZE)
                        val digest = java.security.MessageDigest.getInstance("SHA-256")
                        var totalSent = 0L
                        while (!channel.isClosedForRead) {
                            val bytesRead = channel.readAvailable(readBuffer, 0, CHUNK_SIZE)
                            if (bytesRead > 0) {
                                val legacyIdBytes = reqId.padEnd(36, ' ').toByteArray(Charsets.UTF_8).sliceArray(0 until 36)
                                val packet = ByteBuffer.allocate(36 + bytesRead)
                                 packet.put(legacyIdBytes)
                                 packet.put(readBuffer, 0, bytesRead)
                                 packet.flip()
                                 sendBinary(filesDc, packet)
                                 count(browserId, bytesRead.toLong())
                                 digest.update(readBuffer, 0, bytesRead)
                                
                                totalSent += bytesRead
                                if (userTransfer) TransferManager.updateProgress(reqId, totalSent)
                            } else if (bytesRead == -1) {
                                break
                            }
                        }
                        channel.closedCause?.let { throw it }
                        if (contentLength >= 0 && totalSent != contentLength) throw java.io.IOException("Download length mismatch")
                        sendText(dc, gson.toJson(mapOf("type" to "res-end", "id" to reqId)))
                         val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                         if (userTransfer) TransferManager.completeTransferVerified(reqId, statement.status.value, totalSent, actualHash)
                    }
                } else {
                    // ── Small response — send as single JSON message ────────
                    val bodyChannel = statement.bodyAsChannel()
                    val bodyBytes = readBoundedInlineBody(bodyChannel)
                    val bodyB64 = if (bodyBytes.isNotEmpty())
                        java.util.Base64.getEncoder().encodeToString(bodyBytes) else null

                    val resMsg = gson.toJson(mapOf(
                        "type" to "res",
                        "id" to reqId,
                        "status" to statement.status.value,
                        "headers" to responseHeaders,
                        "body" to bodyB64
                    ))
                    sendText(dc, resMsg)
                    count(browserId, resMsg.length.toLong())
                    // The last few kilobytes of a download that changed its route; any other reply this small isn't listed.
                    if (statement.status.value == 206) TransferManager.finishRest(reqId, bodyBytes.size.toLong())
                }
            }
        } catch (cancelled: CancellationException) {
            if (legacyTransferStarted) finishTrackedDownload(reqId, true)
            throw cancelled
        }
          catch (e: Exception) {
            Log.e(TAG, "Local server request failed (${e::class.simpleName})")
            if (legacyTransferStarted) finishTrackedDownload(reqId, false)
            val errMsg = gson.toJson(mapOf(
                "type" to "res",
                "id" to reqId,
                "status" to 502,
                "headers" to mapOf("Content-Type" to "text/plain"),
                "body" to java.util.Base64.getEncoder().encodeToString(
                    "P2P_PROXY_UNAVAILABLE".toByteArray()
                )
            ))
            sendText(dc, errMsg)
        }
    }

    /**
     * Handle a completed file upload — forward the accumulated body to the local server.
     */
    private suspend fun forwardUploadToLocalServer(dc: DataChannel, request: Map<*, *>, body: ByteArray) {
        val reqId = request["id"] as? String ?: return
        val path = request["path"] as? String ?: "/api/upload"
        val query = request["query"] as? String ?: ""
        val headers = (request["headers"] as? Map<*, *>)?.mapNotNull { (k, v) ->
            val key = k as? String ?: return@mapNotNull null
            val value = v as? String ?: return@mapNotNull null
            key to value
        }?.toMap() ?: emptyMap()

        try {
            val url = LocalForwardingPolicy.url(path, query)
            localClient.prepareRequest(url) {
                this.method = HttpMethod.Post
                LocalForwardingPolicy.headers(headers).forEach { (k, v) -> header(k, v) }
                val ct = headers.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value
                if (ct != null) {
                    setBody(ByteArrayContent(body, ContentType.parse(ct)))
                } else {
                    setBody(body)
                }
            }.execute { statement ->
                val bodyChannel = statement.bodyAsChannel()
                val resBytes = readBoundedInlineBody(bodyChannel)
                val bodyB64 = if (resBytes.isNotEmpty())
                    java.util.Base64.getEncoder().encodeToString(resBytes) else null

                val resMsg = gson.toJson(mapOf(
                    "type" to "res",
                    "id" to reqId,
                    "status" to statement.status.value,
                    "body" to bodyB64
                ))
                sendText(dc, resMsg)
            }
        } catch (e: Exception) {
            val errMsg = gson.toJson(mapOf(
                "type" to "res",
                "id" to reqId,
                "status" to 502,
                "body" to java.util.Base64.getEncoder().encodeToString(
                    "UPLOAD_FORWARDING_UNAVAILABLE".toByteArray()
                )
            ))
            sendText(dc, errMsg)
        }
    }

    // ── DataChannel send helpers ─────────────────────────────────────────────

    private fun sendText(dc: DataChannel, text: String) {
        val buf = ByteBuffer.wrap(text.toByteArray(Charsets.UTF_8))
        dc.send(DataChannel.Buffer(buf, false))
    }

    private fun sendBinary(dc: DataChannel, data: ByteBuffer) {
        dc.send(DataChannel.Buffer(data, true))
    }

    private fun sendUploadError(dc: DataChannel, uploadId: UUID, type: Int, message: String) {
        val body = message.toByteArray(Charsets.UTF_8)
        val uuid = ByteBuffer.allocate(16).apply {
            putLong(uploadId.mostSignificantBits); putLong(uploadId.leastSignificantBits)
        }.array()
        val packet = ByteBuffer.allocate(16 + 1 + 4 + body.size)
        packet.put(uuid); packet.put(type.toByte()); packet.putInt(0); packet.put(body); packet.flip()
        sendBinary(dc, packet)
    }

    // ── Broadcast to all connected peers ────────────────────────────────────

    /**
     * Broadcast a JSON event to all connected browser DataChannels.
     * Used for push notifications like file_changed and activity events.
     */
    fun broadcastEvent(event: Map<String, Any?>, roles: Set<String>, paths: List<String>?) {
        val prefs = context.nodeAuthStore()
        val json = gson.toJson(event)
        dataChannels.forEach { (browserId, dc) ->
            try {
                val session = browserSessionHashes[browserId]?.let { NodeSecurity.sessionByHash(prefs, it) }
                if (session != null && ScopedEventPolicy.permits(session, paths, roles) && dc.state() == DataChannel.State.OPEN) {
                    sendText(dc, json)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to broadcast event to peer", e)
            }
        }
    }

    // ── Peer introspection ────────────────────────────────────────────────

    /**
     * Returns the set of currently connected browser IDs.
     */
    fun getConnectedPeerIds(): Set<String> = dataChannels.keys.toSet()

    // ── Cleanup ─────────────────────────────────────────────────────────────

    private fun cleanup(browserId: String) {
        try {
            dataChannels.remove(browserId)?.let { dc ->
                dc.close()
                dc.dispose()
            }
            controlChannels.remove(browserId)?.let { dc ->
                dc.close()
                dc.dispose()
            }
            peerConnections.remove(browserId)?.let { pc ->
                pc.close()
                pc.dispose()
            }
            peerScopes.remove(browserId)?.cancel()
            browserSessionHashes.remove(browserId)
            downloadControls.entries.filter { it.value.browserId == browserId }.forEach { (id, _) ->
                downloadSessions.remove(id)?.cancel()
                downloadControls.remove(id)
            }
            iceRestartAttempted.remove(browserId)
            peerRoutes.remove(browserId)?.closed()
            Log.i(TAG, "Cleaned up P2P connection for browser $browserId")
        } catch (e: Exception) {
            Log.e(TAG, "Error during WebRTCPeer cleanup for $browserId", e)
        }
    }

    fun destroy() {
        if (!destroyed.compareAndSet(false, true)) return
        try {
            dataChannels.values.forEach { 
                it.close()
                it.dispose()
            }
            controlChannels.values.forEach { 
                it.close()
                it.dispose()
            }
            peerConnections.values.forEach { 
                it.close()
                it.dispose()
            }
            peerConnections.clear()
            downloadSessions.values.forEach { it.cancel() }
            downloadSessions.clear()
            downloadControls.clear()
            browserSessionHashes.clear()
            dataChannels.clear()
            controlChannels.clear()
            // Fix 5: Cancel all scopes
            peerScopes.values.forEach { it.cancel() }
            peerScopes.clear()
            iceRestartAttempted.clear()
            peerRoutes.values.forEach { it.closed() }
            peerRoutes.clear()
            signalingScope.cancel()
            localClient.close()
            factory.dispose()
            Log.i(TAG, "WebRTCPeer destroyed")
        } catch (e: Exception) {
            Log.e(TAG, "Error during WebRTCPeer destroy", e)
        }
    }
}

/** Simple SDP observer that just logs failures */
private class SimpleSdpObserver : SdpObserver {
    override fun onCreateSuccess(desc: SessionDescription) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(error: String) {
        Log.e("WebRTCPeer", "SDP create failure: $error")
    }
    override fun onSetFailure(error: String) {
        Log.e("WebRTCPeer", "SDP set failure: $error")
    }
}

class StreamingDownloadSession(
    private val context: Context,
    private val scope: CoroutineScope,
    private val controlDc: DataChannel,
    private val binaryDc: DataChannel,
    private val transferId: UUID,
    private val fileName: String,
    private val channel: io.ktor.utils.io.ByteReadChannel,
    private val startOffset: Long,
    private val totalSize: Long,
    private val chunkSize: Int,
    private val onSent: (Long) -> Unit = {},
    private val onProgress: (Long) -> Unit,
    private val onComplete: (actualBytes: Long, actualSha256: String) -> Unit,
    private val onFailure: (cancelled: Boolean) -> Unit = {}
) {
    private val finished = java.util.concurrent.atomic.AtomicBoolean()
    @Volatile private var runningJob: Job? = null
    @Volatile private var currentOffset = startOffset
    @Volatile private var lastAckNanos = System.nanoTime()
    @Volatile
    private var ackedOffset = startOffset
    
    private val digest = java.security.MessageDigest.getInstance("SHA-256")
    private var wakeLock: PowerManager.WakeLock? = null

    fun updateAckedOffset(offset: Long) {
        if (offset > ackedOffset && offset <= currentOffset) {
            ackedOffset = offset
            lastAckNanos = System.nanoTime()
        }
    }

    suspend fun start() {
        if (finished.get()) return
        runningJob = kotlinx.coroutines.currentCoroutineContext()[Job]
        // Acquire wake lock
        try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Enablit::HostDownloadWakeLock")
            wakeLock?.acquire(30 * 60 * 1000L) // 30 mins limit
        } catch (e: Exception) {
            Log.e("StreamingDownload", "Failed to acquire wake lock", e)
        }

        val readBuffer = ByteArray(chunkSize)
        try {
                while (!channel.isClosedForRead) {
                    if (binaryDc.state() != DataChannel.State.OPEN) throw java.io.IOException("DataChannel closed")
                    if (currentOffset > ackedOffset && System.nanoTime() - lastAckNanos > 30_000_000_000L)
                        throw java.io.IOException("Download acknowledgement timeout")
                    // 1. Check sliding window (up to 64 unacked chunks of 16KB = 1MB in flight)
                    val unackedBytes = (currentOffset - ackedOffset)
                    val unackedChunks = unackedBytes / chunkSize
                    if (unackedChunks >= (64 * (16348 / chunkSize).coerceAtLeast(1))) {
                        delay(20)
                        continue
                    }

                    // 2. Check bufferedAmount backpressure (pause > 4MB, resume < 1MB)
                    if (binaryDc.bufferedAmount() > 4 * 1024 * 1024) {
                        kotlinx.coroutines.withTimeout(30_000) {
                            while (binaryDc.bufferedAmount() > 1 * 1024 * 1024) {
                                if (binaryDc.state() != DataChannel.State.OPEN) throw java.io.IOException("DataChannel closed")
                                delay(50)
                            }
                        }
                    }

                    val bytesRead = channel.readAvailable(readBuffer, 0, chunkSize)
                    if (bytesRead > 0) {
                        // Update SHA-256 on the fly
                        digest.update(readBuffer, 0, bytesRead)

                        val packet = ByteBuffer.allocate(25 + bytesRead)
                        // Put transfer ID (16 bytes)
                        packet.putLong(transferId.mostSignificantBits)
                        packet.putLong(transferId.leastSignificantBits)
                        // Put frame type (1 byte: 0 = MSG_TYPE_DATA)
                        packet.put(0.toByte())
                        // Put offset (8 bytes)
                        packet.putLong(currentOffset)
                        // Put payload
                        packet.put(readBuffer, 0, bytesRead)
                        packet.flip()

                        currentOffset += bytesRead // Reserve the sent range before a synchronous receiver ACK.
                        try {
                            if (!binaryDc.send(DataChannel.Buffer(packet, true))) throw java.io.IOException("DataChannel rejected frame")
                        } catch (e: Exception) {
                            Log.e("StreamingDownload", "Failed to send chunk", e)
                            throw java.io.IOException("DataChannel send failed", e)
                        }

                        onSent(bytesRead.toLong())
                        onProgress(currentOffset)

                    } else if (bytesRead == -1) {
                        break
                    }
                }

                channel.closedCause?.let { throw it }
                if (totalSize >= 0 && currentOffset != totalSize) throw java.io.IOException("Download length mismatch")
                // A disconnected/absent receiver cannot leave a completed-byte job pending forever.
                kotlinx.coroutines.withTimeout(30_000) {
                    while (ackedOffset < currentOffset) delay(50)
                }

                // Send download_complete on control channel
                val sha256Hex = digest.digest().joinToString("") { "%02x".format(it) }
                val completeMsg = mapOf(
                    "type" to "download_complete",
                    "transferId" to transferId.toString(),
                    "sha256" to sha256Hex
                )
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (!sendControlText(Gson().toJson(completeMsg))) throw java.io.IOException("Completion signal rejected")
                
                if (finished.compareAndSet(false, true)) onComplete(currentOffset, sha256Hex)
            } catch (e: kotlinx.coroutines.CancellationException) {
                Log.i("StreamingDownload", "Download cancelled")
                if (finished.compareAndSet(false, true)) onFailure(true)
                throw e
            } catch (e: Exception) {
                Log.e("StreamingDownload", "Error in download streaming", e)
                if (finished.compareAndSet(false, true)) {
                    onFailure(false)
                    handleError("DOWNLOAD_STREAM_FAILED")
                }
            } finally {
                releaseResources()
            }
    }

    private fun handleError(error: String) {
        val errorMsg = mapOf(
            "type" to "download_error",
            "transferId" to transferId.toString(),
            "error" to error
        )
        sendControlText(Gson().toJson(errorMsg))
    }

    private fun sendControlText(text: String): Boolean {
        return try {
            val buf = ByteBuffer.wrap(text.toByteArray(Charsets.UTF_8))
            controlDc.send(DataChannel.Buffer(buf, false))
        } catch (e: Exception) {
            Log.e("StreamingDownload", "Failed to send control message (${e::class.simpleName})")
            false
        }
    }

    private fun releaseResources() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (e: Exception) {}
        channel.cancel(kotlinx.coroutines.CancellationException("Streaming finished or stopped"))
        scope.cancel()
    }

    /** Stopped by the person here. Without a word the browser would take the silence for a broken link and ask for the rest. */
    fun stop() {
        handleError(TransferTracker.STOPPED)
        cancel()
    }

    fun cancel(report: Boolean = true) {
        if (finished.compareAndSet(false, true) && report) onFailure(true)
        runningJob?.cancel()
        releaseResources()
    }
}

private fun finishTrackedDownload(id: String, cancelled: Boolean) {
    val requested = TransferManager.snapshot.value.items.singleOrNull { it.id == id }?.status == TransferStatus.CANCEL_REQUESTED
    TransferManager.finish(id, if (!cancelled) TransferStatus.FAILED else if (requested) TransferStatus.CANCELLED else TransferStatus.INTERRUPTED)
}

/** String-only ICE entries from an offer's `iceServers`, or null when absent or malformed. */
internal fun parseOfferIceServers(value: Any?): List<Map<String, String>>? {
    val list = value as? List<*> ?: return null
    val servers: List<Map<String, String>> = list.mapNotNull { entry ->
        val map = entry as? Map<*, *> ?: return@mapNotNull null
        val urls = map["urls"] as? String ?: return@mapNotNull null
        buildMap<String, String> {
            put("urls", urls)
            (map["username"] as? String)?.let { put("username", it) }
            (map["credential"] as? String)?.let { put("credential", it) }
        }
    }
    return servers.takeIf { it.isNotEmpty() }
}
