package com.pratham.cloudstorage

import com.google.gson.Gson
import io.ktor.client.HttpClient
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

private const val TAG = "DirectPeers"

/**
 * Whether a reply sent over the direct link is a file transfer the person should see in Activity. Other API replies
 * (a folder listing, search results, favourites) are streamed when large but are not listed as downloads.
 */
internal fun isUserFileTransfer(path: String, query: String = ""): Boolean =
    (path.startsWith("/api/download") || path.startsWith("/api/file-content") || path.startsWith("/api/stream")) &&
        parseQueryString(query.ifEmpty { path.substringAfter('?', "") })[LOOKING] != "true"

/** The log goes into problem reports, so what a page sends is only written there if it looks like one of our codes. */
private fun codeOnly(text: String) = text.takeIf { Regex("[A-Za-z0-9_-]{1,40}").matches(it) } ?: "(other)"

/** What a browser may tell this device's server. Not whose address it has: the relay can say that, a page about itself can't. */
internal fun fromBrowser(headers: Map<String, String>): Map<String, String> =
    LocalForwardingPolicy.headers(headers).filterKeys { !it.equals("X-Forwarded-For", true) }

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
class StatsEntry(val type: String, val members: Map<String, Any?>)

/** The candidate types at both ends of the pair in use, or null while there is none. */
internal fun selectedCandidateTypes(stats: Map<String, StatsEntry>): Pair<String?, String?>? {
    val chosen = stats.values.firstOrNull { it.type == "transport" }?.members?.get("selectedCandidatePairId") as? String
    val pair = stats[chosen] ?: stats.values.firstOrNull { it.type == "candidate-pair" && it.members["nominated"] == true && it.members["state"] == "succeeded" } ?: return null
    fun typeOf(end: String) = stats[pair.members[end] as? String]?.members?.get("candidateType") as? String
    return typeOf("localCandidateId") to typeOf("remoteCandidateId")
}

private const val CHUNK_SIZE = 16348 // 16,384 bytes (Safari MTU) - 36 bytes (Max Header) = 16,348 bytes

/** The only thing that may be sent with PUT over a direct link: a part of a verified upload. */
private val UPLOAD_PART = Regex("/api/uploads/v1/[a-f0-9]{64}/chunk")
private const val MAX_PART_BYTES = 5L * 1024 * 1024
/** Of one device at the same time; it sends two. */
private const val MAX_PARTS = 8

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

/**
 * This device's direct connections to browsers. A browser sends an offer through the relay; this side answers it and
 * serves the browser's requests over two channels, "control" and "files", from its own server ([localPort]). Files are
 * passed on in small pieces, never held in memory as a whole.
 *
 * The connections themselves are the [engine]'s work: each app brings the WebRTC library of its system.
 */
class DirectPeers(
    private val engine: DirectEngine,
    private val authStore: KeyValueStore,
    /** Private folder for uploads in flight. */
    private val cacheDir: java.io.File,
    private val localPort: Int,
    private val traffic: RouteTraffic,
    private val onSignal: suspend (String) -> Unit, // Sends a message to the browser, through the relay
    /** Keeps the device awake while a file is sent, until the result is called. */
    private val keepAwake: () -> (() -> Unit) = { {} },
    private val onPeerConnected: (String) -> Unit = {},
    private val onPeerDisconnected: (String) -> Unit = {}
) : PeerSignaling {
    private val gson = Gson()
    // The relay client can tear this down from two threads at once (service stop on the main thread and the tunnel
    // session's finally block). Closing the engine twice at a time would free its native part twice, which aborts the
    // process (SIGILL in nativeFreeFactory). Only the first destroy() does any work.
    private val destroyed = java.util.concurrent.atomic.AtomicBoolean(false)
    private val links = ConcurrentHashMap<String, DirectLink>()
    private val dataChannels = ConcurrentHashMap<String, DirectChannel>()
    private val controlChannels = ConcurrentHashMap<String, DirectChannel>()
    private val downloadSessions = ConcurrentHashMap<UUID, StreamingDownloadSession>()
    private val downloadControls = ConcurrentHashMap<UUID, DownloadControlBinding>()
    private val browserSessionHashes = ConcurrentHashMap<String, String>()
    private fun bindBrowserSession(browserId: String, headers: Map<String, String>) {
        val session = (NodeSecurity.sessionStatus(authStore, LocalForwardingPolicy.sessionToken(headers)) as? NodeSecurity.SessionStatus.Valid)?.record
        if (session == null) browserSessionHashes.remove(browserId) else browserSessionHashes[browserId] = session.tokenHash
    }
    private val peerChunkSizes = ConcurrentHashMap<String, Int>()

    /** Counts each connection's bytes as direct or TURN, whichever it really uses. */
    private val peerRoutes = ConcurrentHashMap<String, PeerRoute>()
    private fun count(browserId: String, bytes: Long) { peerRoutes[browserId]?.add(bytes) }

    /**
     * Asks which pair of addresses is in use. Only from the link's own callbacks: closing a connection waits for them,
     * so the connection can't be freed in the middle. The answer comes later.
     */
    private fun refreshRoute(browserId: String) {
        val link = links[browserId] ?: return
        val route = peerRoutes[browserId] ?: return
        try {
            link.stats { stats ->
                selectedCandidateTypes(stats)?.let { (local, remote) ->
                    PeerRoute.of(local, remote)?.let {
                        route.known(it)
                        NodeLog.i(TAG, "[ROUTE] $browserId uses $it ($local, $remote)")
                    }
                }
            }
        } catch (e: IllegalStateException) {
            NodeLog.w(TAG, "The connection closed before its route was known")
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

    /** Helps two devices find each other's address. The relay sends the ones to use, with TURN when there is any. */
    @Volatile private var iceServers: List<Map<String, String>> = listOf(mapOf("urls" to "stun:stun.l.google.com:19302"))

    override fun updateIceServers(servers: List<Map<String, String>>) {
        servers.filter { !it["urls"].isNullOrBlank() }.takeIf { it.isNotEmpty() }?.let {
            iceServers = it
            NodeLog.i(TAG, "Updated ICE servers from Relay: ${it.size} servers")
        }
    }

    /**
     * Handle an incoming signaling message from the relay WebSocket.
     * Expected format: {"type":"signal","browserId":"...","signal":{...}}
     */
    override fun handleSignalingMessage(json: String) {
        if (destroyed.get()) return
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
                    NodeLog.i(TAG, "[SIGNAL_DEBUG] SESSION_RESET from $browserId")
                    cleanup(browserId)
                    onPeerDisconnected(browserId)
                }
                "offer" -> handleOffer(browserId, signalMap)
                "ice" -> handleIceCandidate(browserId, signalMap)
                else -> NodeLog.w(TAG, "[SIGNAL_DEBUG] Unknown signal type: ${codeOnly(signalType)}")
            }
        } catch (e: Exception) {
            NodeLog.e(TAG, "[SIGNAL_DEBUG] Failed to parse signaling message", e)
        }
    }

    /**
     * Held while a connection is made, asked for something or closed, so that none is made while everything is being closed:
     * it would outlive the library. Never taken in the library's own callbacks: closing waits for those.
     */
    private val making = Any()

    private fun handleOffer(browserId: String, signalMap: Map<*, *>) = synchronized(making) {
        if (destroyed.get()) return
        val sdp = signalMap["sdp"] as? String ?: return
        NodeLog.i(TAG, "[SIGNAL_DEBUG] OFFER_RECEIVED from $browserId")
        val link = links[browserId]?.also { NodeLog.i(TAG, "[SIGNAL_DEBUG] Reusing existing connection for ICE restart on $browserId") }
            ?: open(browserId) ?: return
        link.answer(sdp, onAnswer = { answer ->
            signal(browserId, mapOf("type" to "answer", "sdp" to answer))
            NodeLog.i(TAG, "[SIGNAL_DEBUG] ANSWER_SENT to $browserId")
        }, onFailure = { NodeLog.e(TAG, "[SIGNAL_DEBUG] The offer could not be answered: $it") })
    }

    private fun signal(browserId: String, what: Map<String, Any?>) {
        // Launched, not waited for: this is called from the connection's own thread.
        signalingScope.launch {
            try { onSignal(gson.toJson(mapOf("type" to "signal", "browserId" to browserId, "signal" to what))) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (e: Exception) { NodeLog.e(TAG, "Failed to send a signal: ${e.message}") }
        }
    }

    private fun open(browserId: String): DirectLink? {
        peerScopes[browserId] = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        iceRestartAttempted[browserId] = false
        peerRoutes[browserId] = PeerRoute(traffic)
        val link = engine.open(iceServers, object : DirectLinkEvents {
            override fun candidate(mid: String?, line: Int, sdp: String) =
                signal(browserId, mapOf("type" to "ice", "candidate" to sdp, "sdpMid" to mid, "sdpMLineIndex" to line))

            override fun channel(channel: DirectChannel) {
                NodeLog.i(TAG, "[DC_DEBUG] DATA_CHANNEL_OPEN: ${channel.label}")
                if (channel.label == "control") {
                    controlChannels[browserId] = channel
                    setupControlChannel(browserId, channel)
                } else {
                    dataChannels[browserId] = channel
                    setupDataChannel(browserId, channel)
                    onPeerConnected(browserId)
                }
            }

            override fun state(state: DirectLinkState) {
                NodeLog.i(TAG, "[ICE_DEBUG] ICE connection state for $browserId: $state")
                when (state) {
                    DirectLinkState.FAILED -> if (iceRestartAttempted.put(browserId, true) != true) {
                        NodeLog.i(TAG, "ICE failed for $browserId, attempting restart")
                        links[browserId]?.restartIce()
                        endUnlessBetter(browserId, DirectLinkState.FAILED, 5_000)
                    } else {
                        NodeLog.i(TAG, "ICE restart already attempted for $browserId, cleaning up")
                        // Not from here: this is the connection's own thread, which closing it waits for.
                        signalingScope.launch { end(browserId) }
                    }
                    // It may recover.
                    DirectLinkState.DISCONNECTED -> endUnlessBetter(browserId, DirectLinkState.DISCONNECTED, 10_000)
                    DirectLinkState.CONNECTED -> {
                        iceRestartAttempted[browserId] = false
                        refreshRoute(browserId)
                    }
                    DirectLinkState.OTHER -> {}
                }
            }

            override fun routeChanged() = refreshRoute(browserId)
        })
        if (link == null) NodeLog.e(TAG, "Failed to create a connection for $browserId") else links[browserId] = link
        return link
    }

    private fun endUnlessBetter(browserId: String, still: DirectLinkState, afterMs: Long) {
        val link = links[browserId]
        signalingScope.launch {
            delay(afterMs)
            if (link != null && synchronized(making) { links[browserId] === link && link.state == still }) {
                NodeLog.i(TAG, "ICE did not recover for $browserId ($still)")
                end(browserId)
            }
        }
    }

    private fun end(browserId: String) { onPeerDisconnected(browserId); cleanup(browserId) }

    private fun handleIceCandidate(browserId: String, signalMap: Map<*, *>) {
        val candidate = signalMap["candidate"] as? String ?: return
        val sdpMid = signalMap["sdpMid"] as? String ?: return
        val sdpMLineIndex = (signalMap["sdpMLineIndex"] as? Double)?.toInt() ?: return

        synchronized(making) { links[browserId]?.addCandidate(sdpMid, sdpMLineIndex, candidate) }
    }

    private fun setupControlChannel(browserId: String, dc: DirectChannel) = dc.listen(object : DirectChannelEvents {
        override fun text(text: String) {
            try { handleControlTextMessage(browserId, dc, text) } catch (e: Exception) { NodeLog.e(TAG, "[DC_CONTROL] message error", e) }
        }
    })

    private fun handleControlTextMessage(browserId: String, dc: DirectChannel, text: String) {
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
                    NodeLog.i(TAG, "[P2P] Negotiated MTU for $browserId: $negotiated bytes")
                }
                // Another device with Enablit, or the web page, asks what this one can do.
                if (msg["answer"] == true) sendText(dc, gson.toJson(mapOf("type" to "handshake_ack", "parts" to true)))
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
                NodeLog.e(TAG, "Download error reported by browser for $transferId: ${codeOnly(error)}")
                if (downloadControls[transferId]?.browserId == browserId) {
                    downloadSessions.remove(transferId)?.cancel()
                    downloadControls.remove(transferId)
                }
            }
        }
    }

    private suspend fun handleDownloadStartRequest(browserId: String, controlDc: DirectChannel, transferId: UUID, path: String, headers: Map<String, String>) {
        try {
            val safeHeaders = fromBrowser(headers)
            bindBrowserSession(browserId, safeHeaders)
            val url = LocalForwardingPolicy.url(path, port = localPort)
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
            NodeLog.e(TAG, "Download metadata failed (${e::class.simpleName})")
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
            val url = LocalForwardingPolicy.url(path, port = localPort)
            localClient.prepareRequest(url) {
                this.method = HttpMethod.Get
                fromBrowser(headers).forEach { (key, value) -> header(key, value) }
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
                    keepAwake = keepAwake,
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
            NodeLog.e(TAG, "Download stream failed (${e::class.simpleName})")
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
    private fun setupDataChannel(browserId: String, dc: DirectChannel) {
        dc.listen(object : DirectChannelEvents {
            private val uploadSessions = ConcurrentHashMap<UUID, StreamingUploadProxySession>()

            override fun text(text: String) = NodeLog.w(TAG, "Received unexpected text message on binary 'files' channel")

            override fun binary(data: ByteBuffer) {
                try { handleBinaryChunk(browserId, dc, data) } catch (e: Exception) { NodeLog.e(TAG, "[DC_DEBUG] message error", e) }
            }

            private fun handleBinaryChunk(browserId: String, dc: DirectChannel, data: ByteBuffer) {
                if (data.remaining() < 21) return // 16 (UUID) + 1 (Type) + 4 (Seq)
                
                val rawBuffer = ByteArray(data.remaining())
                try {
                    data.get(rawBuffer)
                } catch (e: java.nio.BufferUnderflowException) {
                    NodeLog.e(TAG, "Malformed binary chunk from WebRTC, dropping", e)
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
                        val part = meta["method"] == "PUT"
                        if (part && (!UPLOAD_PART.matches(path) || fileSize !in 0..MAX_PART_BYTES || uploadSessions.size >= MAX_PARTS)) {
                            answerPart(browserId, uploadId, 400, "{\"error\":\"PART_REFUSED\"}".toByteArray())
                            return@launch
                        }
                        val headers = try {
                            LocalForwardingPolicy.url(path, query)
                            (meta["headers"] as? Map<*, *>)?.mapNotNull { (k, v) ->
                                val key = k as? String ?: return@mapNotNull null
                                val value = v as? String ?: ""
                                key to value
                            }?.toMap()?.let(::fromBrowser) ?: emptyMap()
                        } catch (error: IllegalArgumentException) {
                            if (part) answerPart(browserId, uploadId, 400, "{\"error\":\"PART_REFUSED\"}".toByteArray()) else sendUploadError(dc, uploadId, 4, error.message ?: "FORWARDING_POLICY_DENIED")
                            return@launch
                        }

                        if (part) {
                            // A part of a verified upload, which has its own entry in Activity and checks the part itself.
                            uploadSessions[uploadId] = StreamingUploadProxySession(
                                scope = peerScopes[browserId] ?: signalingScope, localClient = localClient, method = "PUT", path = path, query = query, headers = headers,
                                contentLength = fileSize, tempFile = LocalForwardingPolicy.uploadFile(cacheDir, uploadId), port = localPort,
                                onResponse = { status, _, body -> uploadSessions.remove(uploadId); answerPart(browserId, uploadId, status, body) },
                                onFailure = { uploadSessions.remove(uploadId); answerPart(browserId, uploadId, 502, ByteArray(0)) }
                            ).also { it.handlePacket(type, seqNum, payload) }
                            return@launch
                        }
                        TransferManager.startTransfer(uploadId.toString(), fileName, fileSize, isDownload = false, source = TransferSource.HOST_WEBRTC,
                            expectedSha256 = TransferIntegrity.expectedHash(headers))
                        
                        uploadSessions[uploadId]?.cancel()
                        val tempFile = LocalForwardingPolicy.uploadFile(cacheDir, uploadId)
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
                            },
                            port = localPort
                        )
                    }
                    
                    count(browserId, payload.size.toLong())
                    uploadSessions[uploadId]?.handlePacket(type, seqNum, payload)
                }
            }

            override fun closed() {
                NodeLog.i(TAG, "[DC_DEBUG] DataChannel closed")
                uploadSessions.values.forEach { it.cancel(RuntimeException("DataChannel closed prematurely")) }
                uploadSessions.clear()
            }
        })
    }

    /**
     * Forward an API request received over the DataChannel to the local Ktor server
     * and stream the response back over the DataChannel using chunked binary protocol.
     *
     * This is the core of the P2P architecture — the browser's request goes:
     * Browser DataChannel → this method → this device's own server → response chunks → DataChannel → Browser
     *
     * Memory safety: Large files are streamed in 64KB chunks. We never hold
     * the entire file in memory, preventing OOM.
     */
    private suspend fun forwardRequestToLocalServer(browserId: String, dc: DirectChannel, request: Map<*, *>) {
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
            val url = LocalForwardingPolicy.url(path, query, localPort)
            bindBrowserSession(browserId, headers)
            localClient.prepareRequest(url) {
                this.method = HttpMethod.parse(method)
                fromBrowser(headers).forEach { (k, v) -> header(k, v) }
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
                val userTransfer = isUserFileTransfer(path, query)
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
                        val binding = DownloadControlBinding(browserId, path, fromBrowser(headers))
                        val prior = downloadControls.putIfAbsent(requestId, binding)
                        if (prior != null) {
                            sendText(dc, gson.toJson(mapOf("type" to "download_error", "transferId" to reqId, "error" to "TRANSFER_ALREADY_OWNED")))
                            return@execute
                        }
                        val session = StreamingDownloadSession(
                            keepAwake = keepAwake,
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
            NodeLog.e(TAG, "Local server request failed (${e::class.simpleName})")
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

    // ── DataChannel send helpers ─────────────────────────────────────────────

    private fun sendText(dc: DirectChannel, text: String) {
        val buf = ByteBuffer.wrap(text.toByteArray(Charsets.UTF_8))
        dc.send(buf, binary = false)
    }

    private fun sendBinary(dc: DirectChannel, data: ByteBuffer) {
        dc.send(data, binary = true)
    }

    /** Tells the device that sent a part of a file how that went, the way a small reply is told. */
    private fun answerPart(browserId: String, id: UUID, status: Int, body: ByteArray) {
        val control = controlChannels[browserId] ?: return
        sendText(control, gson.toJson(mapOf("type" to "res", "id" to id.toString(), "status" to status, "headers" to emptyMap<String, String>(), "body" to java.util.Base64.getEncoder().encodeToString(body))))
    }

    private fun sendUploadError(dc: DirectChannel, uploadId: UUID, type: Int, message: String) {
        val body = message.toByteArray(Charsets.UTF_8)
        val uuid = ByteBuffer.allocate(16).apply {
            putLong(uploadId.mostSignificantBits); putLong(uploadId.leastSignificantBits)
        }.array()
        val packet = ByteBuffer.allocate(16 + 1 + 4 + body.size)
        packet.put(uuid); packet.put(type.toByte()); packet.putInt(0); packet.put(body); packet.flip()
        sendBinary(dc, packet)
    }

    // ── Broadcast to all connected peers ────────────────────────────────────

    /** Tells the open pages of the owner and managers what just happened here, as far as they may know about it. */
    fun announce(event: ActivityEvent) = broadcastEvent(
        mapOf("type" to "push", "event" to "activity", "action" to event.action, "fileName" to event.fileName, "actor" to event.actor,
            "timestamp" to event.timestamp, "details" to event.details),
        roles = setOf("OWNER", "MANAGER"), paths = event.authorizationPaths
    )

    /**
     * Broadcast a JSON event to all connected browser DataChannels.
     * Used for push notifications like file_changed and activity events.
     */
    fun broadcastEvent(event: Map<String, Any?>, roles: Set<String>, paths: List<String>?) {
        val json = gson.toJson(event)
        dataChannels.forEach { (browserId, dc) ->
            try {
                val session = browserSessionHashes[browserId]?.let { NodeSecurity.sessionByHash(authStore, it) }
                if (session != null && ScopedEventPolicy.permits(session, paths, roles) && dc.isOpen) {
                    sendText(dc, json)
                }
            } catch (e: Exception) {
                NodeLog.w(TAG, "Failed to broadcast event to peer", e)
            }
        }
    }

    // ── Peer introspection ────────────────────────────────────────────────

    /**
     * Returns the set of currently connected browser IDs.
     */
    fun getConnectedPeerIds(): Set<String> = dataChannels.keys.toSet()

    // ── Cleanup ─────────────────────────────────────────────────────────────

    private fun cleanup(browserId: String) = synchronized(making) {
        try {
            dataChannels.remove(browserId)?.close()
            controlChannels.remove(browserId)?.close()
            links.remove(browserId)?.close()
            peerScopes.remove(browserId)?.cancel()
            browserSessionHashes.remove(browserId)
            downloadControls.entries.filter { it.value.browserId == browserId }.forEach { (id, _) ->
                downloadSessions.remove(id)?.cancel()
                downloadControls.remove(id)
            }
            iceRestartAttempted.remove(browserId)
            peerRoutes.remove(browserId)?.closed()
            NodeLog.i(TAG, "Cleaned up P2P connection for browser $browserId")
        } catch (e: Exception) {
            NodeLog.e(TAG, "Error during cleanup for $browserId", e)
        }
    }

    override fun destroy() = synchronized(making) {
        if (!destroyed.compareAndSet(false, true)) return
        try {
            dataChannels.values.forEach { it.close() }
            controlChannels.values.forEach { it.close() }
            links.values.forEach { it.close() }
            links.clear()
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
            engine.close()
            NodeLog.i(TAG, "Direct connections closed")
        } catch (e: Exception) {
            NodeLog.e(TAG, "Error while closing the direct connections", e)
        }
    }
}

internal class StreamingDownloadSession(
    private val keepAwake: () -> (() -> Unit),
    private val scope: CoroutineScope,
    private val controlDc: DirectChannel,
    private val binaryDc: DirectChannel,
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
    @Volatile private var letSleep: (() -> Unit)? = null

    fun updateAckedOffset(offset: Long) {
        if (offset > ackedOffset && offset <= currentOffset) {
            ackedOffset = offset
            lastAckNanos = System.nanoTime()
        }
    }

    suspend fun start() {
        if (finished.get()) return
        runningJob = kotlinx.coroutines.currentCoroutineContext()[Job]
        letSleep = try { keepAwake() } catch (e: Exception) { NodeLog.e("StreamingDownload", "The device could not be kept awake", e); null }

        val readBuffer = ByteArray(chunkSize)
        try {
                while (!channel.isClosedForRead) {
                    if (!binaryDc.isOpen) throw java.io.IOException("DataChannel closed")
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
                    if (binaryDc.buffered > 4 * 1024 * 1024) {
                        kotlinx.coroutines.withTimeout(30_000) {
                            while (binaryDc.buffered > 1 * 1024 * 1024) {
                                if (!binaryDc.isOpen) throw java.io.IOException("DataChannel closed")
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
                            if (!binaryDc.send(packet, binary = true)) throw java.io.IOException("DataChannel rejected frame")
                        } catch (e: Exception) {
                            NodeLog.e("StreamingDownload", "Failed to send chunk", e)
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
                NodeLog.i("StreamingDownload", "Download cancelled")
                if (finished.compareAndSet(false, true)) onFailure(true)
                throw e
            } catch (e: Exception) {
                NodeLog.e("StreamingDownload", "Error in download streaming", e)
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
            controlDc.send(buf, binary = false)
        } catch (e: Exception) {
            NodeLog.e("StreamingDownload", "Failed to send control message (${e::class.simpleName})")
            false
        }
    }

    private fun releaseResources() {
        letSleep?.also { letSleep = null }?.let { release -> runCatching(release).onFailure { NodeLog.w("StreamingDownload", "Could not let the device sleep again", it) } }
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
