package com.pratham.cloudstorage

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.*
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "RemoteNodeClient"

interface DownloadListener {
    fun onDownloadStarted(requestId: String, fileName: String, totalBytes: Long)
    fun onDownloadProgress(requestId: String, downloadedBytes: Long)
    fun onDownloadCompleted(requestId: String, file: File, expectedSha256: String? = null)
    fun onDownloadFailed(requestId: String, error: String)
}

/**
 * RemoteNodeClient handles the outbound P2P connection to another Android node.
 * It initiates the WebRTC handshake via a signaling relay and manages the DataChannel.
 */
class RemoteNodeClient(
    private val context: Context,
    relayUrl: String,
    shareCode: String,
    username: String,
    password: String,
    private val downloadListener: DownloadListener? = null
) {
    private val relayUrl = RemoteClientContract.create(shareCode, relayUrl, username, password).relayBaseUrl
    private val shareCode = normalizeNodeId(shareCode)!!
    private val username = username.trim()
    private var password = password
    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _connectionStatus = MutableStateFlow(RemoteConnectionStatus.IDLE)
    val connectionStatus = _connectionStatus.asStateFlow()

    private var sessionToken: String? = null
    private var authRequestId: String? = null

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _remoteFiles = MutableStateFlow<List<RemoteFile>>(emptyList())
    val remoteFiles = _remoteFiles.asStateFlow()
    private val _remotePath = MutableStateFlow("")
    val remotePath = _remotePath.asStateFlow()
    private val _remoteLoading = MutableStateFlow(false)
    val remoteLoading = _remoteLoading.asStateFlow()
    private val _remoteLoaded = MutableStateFlow(false)
    val remoteLoaded = _remoteLoaded.asStateFlow()

    private val _storageStats = MutableStateFlow<StorageStats?>(null)

    private val _p2pPingMs = MutableStateFlow<Long?>(null)
    val p2pPingMs = _p2pPingMs.asStateFlow()
    private val requestSendTimes = ConcurrentHashMap<String, Long>()

    interface UploadListener {
        fun onUploadStarted(transferId: String, fileName: String, totalBytes: Long, expectedSha256: String? = null)
        fun onUploadProgress(transferId: String, uploadedBytes: Long)
        fun onUploadCompleted(transferId: String, actualBytes: Long? = null, actualSha256: String? = null)
        fun onUploadFailed(transferId: String, error: String)
    }
    
    var uploadListener: UploadListener? = null
    val storageStats = _storageStats.asStateFlow()

    private val _deleteResult = MutableStateFlow<Pair<Boolean, String?>?>(null)
    val deleteResult = _deleteResult.asStateFlow()

    private var peerConnection: PeerConnection? = null
    private var controlChannel: DataChannel? = null
    private var fileChannel: DataChannel? = null
    private var responseBoundary: RemoteRequests? = null
    private var signalingWs: HttpClient? = null
    private var signalingJob: Job? = null
    private var connectTimeout: Job? = null
    @Volatile private var closed = false
    private val queuedIce = java.util.concurrent.CopyOnWriteArrayList<IceCandidate>()

    // Tracking pending requests and their binary streams
    private val pendingRequests = ConcurrentHashMap<String, String>() // reqId -> type ("files", "download")
    private data class AwaitedResponse(val status: Int, val body: ByteArray)
    private val pendingResponseWaiters = ConcurrentHashMap<String, CompletableDeferred<AwaitedResponse>>()
    private val activeStreams = ConcurrentHashMap<String, FileOutputStream>()
    private val streamFiles = ConcurrentHashMap<String, File>()
    private val accumulatedBytes = ConcurrentHashMap<String, Long>()
    private val totalBytesMap = ConcurrentHashMap<String, Long>()
    private val cancelledUploads = ConcurrentHashMap.newKeySet<String>()
    private val is25ByteHeaderMap = ConcurrentHashMap<String, Boolean>()

    private val fallbackIceServers = listOf(
        PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer()
    )

    companion object {
        private var isInitialized = false
        private val initLock = Any()

        fun initializeWebRTC(context: Context) {
            synchronized(initLock) {
                if (!isInitialized) {
                    val options = PeerConnectionFactory.InitializationOptions.builder(context)
                        .createInitializationOptions()
                    PeerConnectionFactory.initialize(options)
                    isInitialized = true
                    Log.i(TAG, "WebRTC initialized globally")
                }
            }
        }
    }

    private val factory: PeerConnectionFactory by lazy {
        initializeWebRTC(context)
        PeerConnectionFactory.builder().createPeerConnectionFactory()
    }

    /**
     * Connects to the remote node via signaling relay.
     */
    fun connect() {
        if (_connectionStatus.value == RemoteConnectionStatus.CONNECTING || 
            _connectionStatus.value == RemoteConnectionStatus.CONNECTED) return

        _connectionStatus.value = RemoteConnectionStatus.CONNECTING
        connectTimeout = scope.launch {
            delay(60_000)
            if (_connectionStatus.value != RemoteConnectionStatus.CONNECTED) failConnection("Remote connection timed out. Check the node and try again.")
        }
        
        signalingJob = scope.launch {
            try {
                val wsUrl = relayUrl.replace("https://", "wss://").replace("http://", "ws://") + 
                            "/signal/${shareCode.uppercase().trim()}"
                
                signalingWs = HttpClient(OkHttp) {
                    install(WebSockets)
                }

                signalingWs?.webSocket(wsUrl) {
                    for (frame in incoming) {
                        if (frame is Frame.Text) {
                            val text = frame.readText()
                            val message = gson.fromJson(text, com.google.gson.JsonObject::class.java)
                            if (message["type"]?.asString == "status") {
                                if (message["agentOnline"]?.asBoolean == true && peerConnection == null) {
                                    initPeerConnection(this, parseIceServers(message["iceServers"]))
                                }
                                else if (message["agentOnline"]?.asBoolean == false) {
                                    failConnection("Remote node is offline")
                                    break
                                }
                            } else handleSignalingMessage(text, this)
                        }
                    }
                }
                if (!closed) failConnection("Remote signaling disconnected")
            } catch (e: Exception) {
                if (e !is CancellationException) {
                    DebugEventLogger.failure("REMOTE_SIGNALING", e)
                    failConnection("Remote signaling failed (${e.javaClass.simpleName})")
                }
            }
        }
    }

    private suspend fun initPeerConnection(
        session: io.ktor.websocket.WebSocketSession,
        configuredIceServers: List<PeerConnection.IceServer>?
    ) {
        val rtcConfig = PeerConnection.RTCConfiguration(configuredIceServers ?: fallbackIceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }

        peerConnection = factory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onIceCandidate(candidate: IceCandidate) {
                val msg = mapOf(
                    "type" to "signal",
                    "signal" to mapOf(
                        "type" to "ice",
                        "candidate" to candidate.sdp,
                        "sdpMid" to candidate.sdpMid,
                        "sdpMLineIndex" to candidate.sdpMLineIndex
                    )
                )
                scope.launch {
                    try {
                        session.outgoing.send(Frame.Text(gson.toJson(msg)))
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to send ICE candidate", e)
                    }
                }
            }

            override fun onDataChannel(dc: DataChannel) {
                Log.i(TAG, "DataChannel received: ${dc.label()}")
                if (dc.label() == "control") {
                    controlChannel = dc
                    setupControlChannel(dc)
                } else if (dc.label() == "files") {
                    fileChannel = dc
                    setupFilesChannel(dc)
                }
            }

            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                Log.i(TAG, "ICE Connection State: $state")
                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED -> {
                        // ICE connected, but don't set CONNECTED yet — wait for auth handshake
                        Log.i(TAG, "ICE connected, starting auth handshake...")
                    }
                    PeerConnection.IceConnectionState.DISCONNECTED,
                    PeerConnection.IceConnectionState.FAILED -> {
                        scope.launch { failConnection("Remote peer disconnected") }
                    }
                    else -> {}
                }
            }

            override fun onSignalingChange(p0: PeerConnection.SignalingState) {}
            override fun onIceConnectionReceivingChange(p0: Boolean) {}
            override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState) {}
            override fun onConnectionChange(state: PeerConnection.PeerConnectionState) {
                // Don't auto-set CONNECTED here — auth handshake controls the transition
                Log.i(TAG, "PeerConnection State: $state")
            }
            override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
            override fun onAddStream(p0: MediaStream?) {}
            override fun onRemoveStream(p0: MediaStream?) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(p0: RtpReceiver?, p1: Array<out MediaStream>?) {}
        })

        val dcInit = DataChannel.Init().apply { ordered = true }
        controlChannel = peerConnection?.createDataChannel("control", dcInit)
        fileChannel = peerConnection?.createDataChannel("files", dcInit)
        setupControlChannel(controlChannel)
        setupFilesChannel(fileChannel)

        peerConnection?.createOffer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription) {
                peerConnection?.setLocalDescription(object : SdpObserver {
                    override fun onSetSuccess() {
                        val msg = mapOf(
                            "type" to "signal",
                            "signal" to mapOf("type" to "offer", "sdp" to desc.description)
                        )
                        scope.launch { 
                            try {
                                session.outgoing.send(Frame.Text(gson.toJson(msg)))
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to send Offer", e)
                            }
                        }
                    }
                    override fun onSetFailure(e: String) { Log.e(TAG, "Local SDP set failure: $e") }
                    override fun onCreateSuccess(p0: SessionDescription?) {}
                    override fun onCreateFailure(p0: String?) {}
                }, desc)
            }
            override fun onCreateFailure(e: String) { Log.e(TAG, "Offer creation failure: $e") }
            override fun onSetSuccess() {}
            override fun onSetFailure(p0: String?) {}
        }, MediaConstraints())
    }

    private fun parseIceServers(value: com.google.gson.JsonElement?): List<PeerConnection.IceServer>? {
        val array = value as? com.google.gson.JsonArray ?: return null
        val parsed = array.mapNotNull { element ->
            runCatching {
                val server = element.asJsonObject
                val urls = server["urls"]?.asString?.trim() ?: return@runCatching null
                require(urls.startsWith("stun:") || urls.startsWith("turn:"))
                val builder = PeerConnection.IceServer.builder(urls)
                server["username"]?.asString?.let { builder.setUsername(it) }
                server["credential"]?.asString?.let { builder.setPassword(it) }
                builder.createIceServer()
            }.getOrNull()
        }
        return parsed.takeIf { it.isNotEmpty() }
    }

    private fun handleSignalingMessage(json: String, session: io.ktor.websocket.WebSocketSession) {
        try {
            val msg = gson.fromJson(json, Map::class.java) as? Map<*, *> ?: return
            val signal = msg["signal"] as? Map<*, *> ?: return
            val type = signal["type"] as? String ?: return

            when (type) {
                "answer" -> {
                    val sdp = signal["sdp"] as? String ?: return
                    peerConnection?.setRemoteDescription(object : SdpObserver {
                        override fun onSetSuccess() {
                            queuedIce.toList().forEach { peerConnection?.addIceCandidate(it) }
                            queuedIce.clear()
                        }
                        override fun onSetFailure(e: String) { Log.e(TAG, "Remote SDP set failure: $e") }
                        override fun onCreateSuccess(p0: SessionDescription?) {}
                        override fun onCreateFailure(p0: String?) {}
                    }, SessionDescription(SessionDescription.Type.ANSWER, sdp))
                }
                "ice" -> {
                    val candidate = signal["candidate"] as? String ?: return
                    val sdpMid = signal["sdpMid"] as? String ?: return
                    val sdpMLineIndex = (signal["sdpMLineIndex"] as? Double)?.toInt() ?: return
                    val ice = IceCandidate(sdpMid, sdpMLineIndex, candidate)
                    if (peerConnection?.remoteDescription == null) queuedIce.add(ice)
                    else peerConnection?.addIceCandidate(ice)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to handle signaling message", e)
        }
    }

    private fun setupControlChannel(dc: DataChannel?) {
        if (dc != null) {
            responseBoundary = RemoteRequests(send = { payload ->
                !closed && dc.state() == DataChannel.State.OPEN && dc.bufferedAmount() < 1024 * 1024 &&
                    dc.send(DataChannel.Buffer(ByteBuffer.wrap(payload.toByteArray(Charsets.UTF_8)), false))
            })
        }
        dc?.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(p0: Long) {}
            override fun onStateChange() {
                val state = dc.state()
                Log.i(TAG, "DataChannel State: $state")
                if (state == DataChannel.State.OPEN) {
                    maybeAuthenticate()
                } else if (state == DataChannel.State.CLOSED && !closed) {
                    scope.launch { failConnection("Remote control channel closed") }
                }
            }

            override fun onMessage(buffer: DataChannel.Buffer) {
                if (!buffer.binary) {
                    val text = Charsets.UTF_8.decode(buffer.data).toString()
                    try { responseBoundary?.text(gson.fromJson(text, com.google.gson.JsonObject::class.java)) }
                    catch (_: Exception) { scope.launch { failConnection("Malformed remote response") } }
                }
            }
        })
    }

    private fun setupFilesChannel(dc: DataChannel?) {
        dc?.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(p0: Long) {}
            override fun onStateChange() {
                if (dc.state() == DataChannel.State.OPEN) maybeAuthenticate()
                else if (dc.state() == DataChannel.State.CLOSED && !closed) scope.launch { failConnection("Remote files channel closed") }
            }

            override fun onMessage(buffer: DataChannel.Buffer) {
                if (buffer.binary) {
                    try { responseBoundary?.binary(buffer.data) }
                    catch (_: Exception) { scope.launch { failConnection("Malformed remote frame") } }
                }
            }
        })
    }

    /**
     * Performs a POST /api/auth/login handshake over the DataChannel.
     * On success, stores the session token and transitions to CONNECTED.
     * On failure, emits an error and transitions to ERROR.
     */
    @Synchronized private fun maybeAuthenticate() {
        if (closed || controlChannel?.state() != DataChannel.State.OPEN || fileChannel?.state() != DataChannel.State.OPEN ||
            _connectionStatus.value != RemoteConnectionStatus.CONNECTING) return
        _connectionStatus.value = RemoteConnectionStatus.AUTHENTICATING
        _error.value = null
        val bodyJson = gson.toJson(mapOf("username" to username, "password" to password))
        password = ""
        val bodyB64 = Base64.getEncoder().encodeToString(bodyJson.toByteArray(Charsets.UTF_8))
        scope.launch {
            try {
                val response = responseBoundary!!.request("/api/auth/login", "POST", mapOf("Content-Type" to "application/json"), bodyB64)
                check(response.status == 200) { "Remote sign-in rejected (HTTP ${response.status})" }
                val identity = gson.fromJson(String(response.body, Charsets.UTF_8), com.google.gson.JsonObject::class.java)
                val token = identity["token"]?.asString ?: error("Remote session missing")
                check(token.isNotBlank() && identity["role"]?.asString in setOf("OWNER", "MANAGER", "EDITOR", "VIEWER")) { "Invalid remote identity" }
                ensureActive()
                if (closed) return@launch
                sessionToken = token
                connectTimeout?.cancel()
                _connectionStatus.value = RemoteConnectionStatus.CONNECTED
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { DebugEventLogger.failure("REMOTE_SIGN_IN", error); failConnection(error.message ?: "Remote authentication failed") }
        }
    }

    private suspend fun requestAwait(
        path: String,
        method: String,
        type: String,
        query: String = "",
        headers: Map<String, String> = emptyMap(),
        bodyBase64: String? = null
    ): AwaitedResponse {
        val dc = controlChannel ?: throw java.io.IOException("Control data channel is not open")
        if (dc.state() != DataChannel.State.OPEN) throw java.io.IOException("Data channel is not open")
        withTimeout(30_000) {
            while (dc.bufferedAmount() > 512 * 1024) {
                delay(50)
                if (controlChannel?.state() != DataChannel.State.OPEN) throw java.io.IOException("Connection lost during upload")
            }
        }
        val token = sessionToken ?: throw java.io.IOException("Remote session is not authenticated")
        val response = (responseBoundary ?: error("Remote connection unavailable")).request(path, method,
            headers + ("Authorization" to "Bearer $token"), bodyBase64, query)
        if (response.status in setOf(401, 410)) failConnection("Remote session expired. Reconnect to sign in.")
        return AwaitedResponse(response.status, response.body)
    }

    private fun handleTextResponse(json: String) {
        try {
            val msg = gson.fromJson(json, Map::class.java) as? Map<*, *> ?: return
            responseBoundary?.let { boundary ->
                runCatching {
                    val objectMessage = gson.fromJson(json, com.google.gson.JsonObject::class.java)
                    boundary.text(objectMessage)
                }
            }
            val type = msg["type"] as? String ?: return
            val id = msg["id"] as? String ?: return
            val status = (msg["status"] as? Double)?.toInt() ?: 200

            val sendTime = requestSendTimes.remove(id)
            if (sendTime != null) {
                _p2pPingMs.value = System.currentTimeMillis() - sendTime
            }

            when (type) {
                "res" -> {
                    val reqType = pendingRequests.remove(id)
                    val waiter = pendingResponseWaiters.remove(id)
                    if (waiter != null) {
                        val body = (msg["body"] as? String)?.let { encoded -> runCatching { Base64.getDecoder().decode(encoded) }.getOrNull() } ?: ByteArray(0)
                        waiter.complete(AwaitedResponse(status, body))
                        return
                    }

                    // --- Auth response handling ---
                    if (reqType == "auth") {
                        if (status == 200) {
                            // Parse the token from the response body
                            val bodyB64 = msg["body"] as? String
                            if (bodyB64 != null) {
                                try {
                                    val bodyJson = String(Base64.getDecoder().decode(bodyB64))
                                    val bodyMap = gson.fromJson(bodyJson, Map::class.java) as? Map<*, *>
                                    val token = bodyMap?.get("token") as? String
                                    if (!token.isNullOrBlank()) {
                                        sessionToken = token
                                        _connectionStatus.value = RemoteConnectionStatus.CONNECTED
                                        _error.value = null
                                        Log.i(TAG, "Auth handshake succeeded, session token stored")
                                    } else {
                                        Log.e(TAG, "Auth response missing token")
                                        _error.value = "Authentication failed: No token received"
                                        _connectionStatus.value = RemoteConnectionStatus.ERROR
                                    }
                                } catch (e: Exception) {
                                    Log.e(TAG, "Failed to parse auth response", e)
                                    _error.value = "Authentication failed: Invalid response"
                                    _connectionStatus.value = RemoteConnectionStatus.ERROR
                                }
                            } else {
                                _error.value = "Authentication failed: Empty response"
                                _connectionStatus.value = RemoteConnectionStatus.ERROR
                            }
                        } else if (status == 401) {
                            _error.value = "Incorrect password"
                            _connectionStatus.value = RemoteConnectionStatus.ERROR
                            Log.w(TAG, "Auth handshake rejected: 401 Unauthorized")
                        } else if (status == 404) {
                            _error.value = "No account on remote node"
                            _connectionStatus.value = RemoteConnectionStatus.ERROR
                            Log.w(TAG, "Auth handshake rejected: 404 No account")
                        } else {
                            _error.value = "Authentication failed (HTTP $status)"
                            _connectionStatus.value = RemoteConnectionStatus.ERROR
                            Log.w(TAG, "Auth handshake failed with status $status")
                        }
                        return
                    }

                    // --- Non-auth responses: check status codes ---
                    if (status == 401) {
                        Log.w(TAG, "Request $id rejected: 401 Unauthorized. Token may have expired.")
                        _error.value = "Session expired. Please reconnect."
                        _connectionStatus.value = RemoteConnectionStatus.ERROR
                        return
                    }
                    if (status !in 200..299) {
                        Log.w(TAG, "Request $id returned error status: $status")
                        if (reqType?.startsWith("upload_complete:") == true) {
                            val transferId = reqType.substringAfter("upload_complete:")
                            uploadListener?.onUploadFailed(transferId, "Upload completion rejected with status $status")
                        }
                        return
                    }

                    // --- Upload complete response ---
                    if (reqType?.startsWith("upload_complete:") == true) {
                        val transferId = reqType.substringAfter("upload_complete:")
                        uploadListener?.onUploadCompleted(transferId)
                    }

                    // --- Successful files response ---
                    if (reqType == "files") {
                        val bodyB64 = msg["body"] as? String
                        if (bodyB64 != null) {
                            val bodyJson = String(Base64.getDecoder().decode(bodyB64))
                            val typeToken = object : TypeToken<List<Map<String, Any>>>() {}.type
                            val files: List<Map<String, Any>> = gson.fromJson(bodyJson, typeToken)
                            _remoteFiles.value = files.map { mapToRemoteFile(it) }
                        }
                    }

                    // --- Storage stats response ---
                    if (reqType == "storage") {
                        val bodyB64 = msg["body"] as? String
                        if (bodyB64 != null) {
                            try {
                                val bodyJson = String(Base64.getDecoder().decode(bodyB64))
                                val bodyMap = gson.fromJson(bodyJson, Map::class.java) as? Map<*, *>
                                val total = (bodyMap?.get("total") as? Double)?.toLong() ?: 0L
                                val used = (bodyMap?.get("used") as? Double)?.toLong() ?: 0L
                                val free = (bodyMap?.get("free") as? Double)?.toLong() ?: 0L
                                _storageStats.value = StorageStats(total, used, free)
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to parse storage stats", e)
                            }
                        }
                    }

                    // --- Delete response ---
                    if (reqType == "delete") {
                        _deleteResult.value = Pair(true, null)
                    }
                }
                "res-start" -> {
                    // Check status for streaming responses
                    if (status !in 200..299) {
                        Log.w(TAG, "Streaming request $id returned error status: $status")
                        pendingRequests.remove(id)
                        return
                    }

                    val reqType = pendingRequests[id]
                    if (reqType == "download") {
                        val headers = msg["headers"] as? Map<*, *>
                        val size = (msg["size"] as? Double)?.toLong() ?: -1L
                        val contentDisp = headers?.get("Content-Disposition") as? String
                        val fileName = ContentDispositionHeader.fileName(contentDisp) ?: "downloaded_file"
                        
                        totalBytesMap[id] = size
                        accumulatedBytes[id] = 0L
                        is25ByteHeaderMap[id] = true
                        val file = File(context.cacheDir, "remote_dl_${id}_${fileName}")
                        streamFiles[id] = file
                        activeStreams[id] = FileOutputStream(file)
                        
                        downloadListener?.onDownloadStarted(id, fileName, size)
                    }
                }
                "res-end", "download_complete" -> {
                    pendingRequests.remove(id)
                    is25ByteHeaderMap.remove(id)
                    activeStreams.remove(id)?.close()
                    streamFiles.remove(id)?.let { file ->
                        val expectedHash = (msg["sha256"] as? String)?.takeIf { TransferIntegrity.normalizeHash(it) != null }
                        downloadListener?.onDownloadCompleted(id, file, expectedHash)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to handle text response", e)
        }
    }

    private fun handleBinaryPacket(data: ByteBuffer) {
        if (data.remaining() >= 21) {
            val mark = data.position()
            val msb = data.long
            val lsb = data.long
            val type = data.get().toInt()
            
            if (type in 0..4) {
                val id = java.util.UUID(msb, lsb).toString()
                if (type == 2) { // MSG_TYPE_END
                    val seq = data.int
                    pendingRequests.remove(id)
                    is25ByteHeaderMap.remove(id)
                    activeStreams.remove(id)?.close()
                    streamFiles.remove(id)?.let { file ->
                        downloadListener?.onDownloadCompleted(id, file)
                    }
                    return
                } else if (type == 0) { // MSG_TYPE_DATA
                    val is25Byte = is25ByteHeaderMap[id] == true
                    var chunkOffset: Long? = null
                    if (is25Byte && mark + 25 <= data.limit()) {
                        chunkOffset = data.long // consume 8-byte offset if 25-byte header
                    } else if (mark + 21 <= data.limit()) {
                        val seq = data.int // consume 4-byte seq if 21-byte header
                    }
                    
                    val fos = activeStreams[id]
                    if (fos != null) {
                        val remaining = data.remaining()
                        val chunk = ByteArray(remaining)
                        data.get(chunk)
                        synchronized(fos) {
                            if (chunkOffset != null) {
                                fos.channel.position(chunkOffset)
                                fos.channel.write(ByteBuffer.wrap(chunk))
                            } else {
                                fos.write(chunk)
                            }
                        }
                        
                        val current = (accumulatedBytes[id] ?: 0L) + remaining
                        accumulatedBytes[id] = current
                        downloadListener?.onDownloadProgress(id, current)
                    }
                    return
                }
            }
            data.position(mark) // Revert if not recognized standard header
        }
        
        if (data.remaining() < 36) return // Legacy 36-byte header
        
        val idBytes = ByteArray(36)
        data.get(idBytes)
        val id = String(idBytes, Charsets.UTF_8).trim()
        
        val fos = activeStreams[id]
        if (fos != null) {
            val remaining = data.remaining()
            val chunk = ByteArray(remaining)
            data.get(chunk)
            fos.write(chunk)
            
            val current = (accumulatedBytes[id] ?: 0L) + remaining
            accumulatedBytes[id] = current
            downloadListener?.onDownloadProgress(id, current)
        }
    }

    private fun mapToRemoteFile(map: Map<String, Any>): RemoteFile {
        return RemoteFile(
            id = map["id"] as? String ?: "",
            name = map["name"] as? String ?: "",
            path = map["path"] as? String ?: "",
            isDirectory = map["isDirectory"] as? Boolean ?: false,
            size = (map["size"] as? Double)?.toLong() ?: 0L,
            lastModified = (map["lastModified"] as? Double)?.toLong() ?: 0L,
            mimeType = map["mimeType"] as? String
        )
    }

    /**
     * Sends a request over the DataChannel with backpressure support.
     */
    suspend fun listFiles(path: String = ""): List<RemoteFile> {
        val canonical = CanonicalStoragePath.parse(path)
        _remoteFiles.value = emptyList()
        _remoteLoaded.value = false
        _remoteLoading.value = true
        _error.value = null
        try {
            val mapped = mutableListOf<RemoteFile>()
            var more: Boolean
            do {
                val query = "path=${java.net.URLEncoder.encode(canonical.relative, Charsets.UTF_8.name())}&offset=${mapped.size}&limit=${RemoteListing.PAGE_SIZE}"
                val response = requestAwait("/api/files", "GET", "files", query = query)
                check(response.status == 200) { "Remote listing rejected (HTTP ${response.status})" }
                val page = RemoteListing.parse(response.body, canonical, mapped.size)
                mapped.addAll(page.items)
                require(mapped.size <= RemoteListing.MAX_ENTRIES && mapped.map { it.path }.distinct().size == mapped.size) { "Remote folder changed during listing; refresh" }
                more = page.hasMore
            } while (more)
            currentCoroutineContext().ensureActive()
            check(!closed)
            _remotePath.value = canonical.relative
            _remoteFiles.value = mapped
            _remoteLoaded.value = true
            return mapped
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            DebugEventLogger.failure("REMOTE_LISTING", error)
            _error.value = error.message ?: "Remote listing failed"
            throw error
        } finally {
            _remoteLoading.value = false
        }
    }

    fun sendRequest(
        path: String, 
        method: String = "GET", 
        type: String = "files", 
        headers: Map<String, String> = emptyMap(),
        bodyBase64: String? = null,
        requestId: String = UUID.randomUUID().toString(),
        query: String = ""
    ) {
        val dc = controlChannel ?: return
        if (dc.state() != DataChannel.State.OPEN) return

        // 1MB backpressure limit
        if (dc.bufferedAmount() > 1024 * 1024) {
            Log.w(TAG, "DataChannel buffer full (${dc.bufferedAmount()} bytes), dropping request: $path")
            _error.value = "DataChannel buffer full, request dropped: $path"
            return
        }

        pendingRequests[requestId] = type
        requestSendTimes[requestId] = System.currentTimeMillis()

        // Inject session token and actor name into headers
        val authHeaders = headers.toMutableMap()
        val token = sessionToken
        if (token != null && !authHeaders.containsKey("Authorization")) {
            authHeaders["Authorization"] = "Bearer $token"
        }
        authHeaders["X-Actor-Name"] = username.ifBlank { "Unknown User" }
        
        val msg = mutableMapOf<String, Any>(
            "type" to "req",
            "id" to requestId,
            "method" to method,
            "path" to path,
            "headers" to authHeaders
        )
        if (query.isNotBlank()) msg["query"] = query
        if (bodyBase64 != null) {
            msg["body"] = bodyBase64
        }
        
        val buf = ByteBuffer.wrap(gson.toJson(msg).toByteArray(Charsets.UTF_8))
        dc.send(DataChannel.Buffer(buf, false))
    }

    /**
     * Disconnects and cleans up resources.
     */
    fun disconnect() {
        if (closed) return
        closed = true
        password = ""
        sessionToken = null
        scope.coroutineContext.cancelChildren()
        signalingJob?.cancel()
        signalingWs?.close()
        controlChannel?.unregisterObserver()
        controlChannel?.dispose()
        fileChannel?.unregisterObserver()
        fileChannel?.dispose()
        responseBoundary?.close()
        responseBoundary = null
        _remoteLoading.value = false
        _remotePath.value = ""
        _remoteFiles.value = emptyList()
        _remoteLoaded.value = false
        peerConnection?.dispose()
        if (peerConnection != null) factory.dispose()
        peerConnection = null
        controlChannel = null
        fileChannel = null
        queuedIce.clear()
        _remoteLoaded.value = false
        _p2pPingMs.value = null
        _connectionStatus.value = RemoteConnectionStatus.IDLE
        activeStreams.values.forEach { 
            try { it.close() } catch (e: Exception) {}
        }
        activeStreams.clear()
        streamFiles.clear()
        cancelledUploads.clear()
        Log.i(TAG, "Disconnected and cleaned up")
    }

    private fun failConnection(message: String) {
        if (closed) return
        DebugEventLogger.log("REMOTE_CONNECTION_FAILED was=${_connectionStatus.value}")
        disconnect()
        _error.value = message
        _connectionStatus.value = RemoteConnectionStatus.ERROR
    }

    fun cancelUpload(transferId: String) {
        cancelledUploads.add(transferId)
    }

    fun uploadFile(uri: android.net.Uri, fileName: String, targetPath: String = "", context: android.content.Context) {
        val cr = context.contentResolver
        val transferId = UUID.randomUUID().toString()
        val fileDescriptor = try { cr.openFileDescriptor(uri, "r") ?: throw java.io.IOException("Source file unavailable") }
        catch (error: Exception) {
            uploadListener?.onUploadFailed(transferId, error.message ?: "Source file unavailable")
            return
        }
        val totalSize = fileDescriptor.statSize
        fileDescriptor.close()
        if (totalSize < 0L) {
            uploadListener?.onUploadFailed(transferId, "Source size is unavailable")
            return
        }
        val chunkSize = 64 * 1024L // Keep JSON/Base64 DataChannel requests below Android frame limits.
        val totalChunks = maxOf(1, kotlin.math.ceil(totalSize.toDouble() / chunkSize).toInt())
        scope.launch {
            try {
                val contextResponse = requestAwait("/api/uploads/v1/context", "GET", "upload_context")
                if (contextResponse.status !in 200..299) throw java.io.IOException("Upload context rejected with status ${contextResponse.status}")
                val contextBody = gson.fromJson(String(contextResponse.body, Charsets.UTF_8), Map::class.java) as? Map<*, *>
                    ?: throw java.io.IOException("Upload context was malformed")
                val permissions = (contextBody["permissions"] as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                val storageId = contextBody["storageId"] as? String
                val expiresAt = (contextBody["expiresAt"] as? Double)?.toLong()
                if ((contextBody["version"] as? Double)?.toInt() != 1 || storageId.isNullOrBlank() || !permissions.contains("UPLOAD") ||
                    expiresAt == null || expiresAt <= System.currentTimeMillis()) throw java.io.IOException("Upload context was invalid")

                val canonicalDestination = CanonicalStoragePath.parse(targetPath).child(fileName).relative
                val sourceSha = MessageDigest.getInstance("SHA-256")
                cr.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) { val count = input.read(buffer); if (count < 0) break; sourceSha.update(buffer, 0, count) }
                } ?: throw java.io.IOException("Source file unavailable")
                val sourceHash = sourceSha.digest().joinToString("") { "%02x".format(it) }
                val fingerprint = offlineHash(gson.toJson(mapOf("path" to canonicalDestination, "size" to totalSize, "sha256" to sourceHash)).toByteArray())
                val requestHeaders = mapOf("X-Storage-Context" to storageId)
                val initBody = gson.toJson(mapOf("version" to 1, "filename" to fileName, "targetPath" to CanonicalStoragePath.parse(targetPath).relative,
                    "totalSize" to totalSize, "totalChunks" to totalChunks, "chunkSize" to chunkSize, "sha256" to sourceHash, "fingerprint" to fingerprint))
                val init = requestAwait(
                    "/api/uploads/v1/init", "POST", "upload_init",
                    headers = requestHeaders + ("Content-Type" to "application/json"),
                    bodyBase64 = Base64.getEncoder().encodeToString(initBody.toByteArray(Charsets.UTF_8))
                )
                if (init.status !in 200..299) throw java.io.IOException("Upload initialization rejected with status ${init.status}")
                val initBodyMap = gson.fromJson(String(init.body, Charsets.UTF_8), Map::class.java) as? Map<*, *>
                    ?: throw java.io.IOException("Upload initialization was malformed")
                val uploadId = initBodyMap["uploadId"] as? String
                if (uploadId == null || !uploadId.matches(Regex("[a-f0-9]{64}")) || initBodyMap["fingerprint"] as? String != fingerprint) throw java.io.IOException("Upload identity was not verified")

                // Do not publish a transfer row while the request is still only
                // a local file/hash preparation.  The v1 init response is the
                // first authoritative acceptance of the remote operation.
                uploadListener?.onUploadStarted(transferId, fileName, totalSize, sourceHash)

                cr.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(chunkSize.toInt())
                    var totalSent = 0L
                    for (chunkIndex in 0 until totalChunks) {
                        if (cancelledUploads.remove(transferId)) throw CancellationException("Cancelled by user")
                        val expected = if (totalSize == 0L) 0 else minOf(chunkSize, totalSize - totalSent).toInt()
                        var filled = 0
                        while (filled < expected) {
                            val count = input.read(buffer, filled, expected - filled)
                            if (count < 0) throw java.io.IOException("Source changed during upload")
                            filled += count
                        }
                        val actualBytes = buffer.copyOf(expected)
                        val chunkHash = MessageDigest.getInstance("SHA-256").digest(actualBytes).joinToString("") { "%02x".format(it) }
                        val response = requestAwait(
                            "/api/uploads/v1/$uploadId/chunk", "PUT", "upload_chunk",
                            query = "chunkIndex=$chunkIndex",
                            headers = requestHeaders + mapOf("Content-Type" to "application/octet-stream", "X-Chunk-Sha256" to chunkHash),
                            bodyBase64 = Base64.getEncoder().encodeToString(actualBytes)
                        )
                        if (response.status !in 200..299) throw java.io.IOException("Chunk $chunkIndex outcome was unconfirmed (HTTP ${response.status})")
                        val acknowledgement = gson.fromJson(String(response.body, Charsets.UTF_8), Map::class.java) as? Map<*, *>
                        if ((acknowledgement?.get("chunkIndex") as? Double)?.toInt() != chunkIndex) throw java.io.IOException("Chunk acknowledgement was mismatched")
                        totalSent += expected
                        uploadListener?.onUploadProgress(transferId, totalSent)
                    }
                } ?: throw java.io.IOException("Source file unavailable")

                // A large publish can outlive the request deadline (RemoteRequests waits 120 s); its
                // timeout is a CancellationException, which must not read as "Cancelled by user".
                val complete = try {
                    requestAwait("/api/uploads/v1/$uploadId/complete", "POST", "upload_complete", headers = requestHeaders)
                } catch (_: TimeoutCancellationException) { null }
                val proof = if (complete == null || complete.status == 504) {
                    UploadPublication.await {
                        val status = requestAwait("/api/uploads/v1/$uploadId/status", "GET", "upload_status", headers = requestHeaders)
                        status.status to String(status.body, Charsets.UTF_8)
                    }
                } else {
                    if (complete.status !in 200..299) throw java.io.IOException("Upload finalization was unconfirmed (HTTP ${complete.status})")
                    gson.fromJson(String(complete.body, Charsets.UTF_8), Map::class.java) as? Map<*, *>
                        ?: throw java.io.IOException("Upload final proof was malformed")
                }
                val proofBytes = (proof["bytesWritten"] as? Double)?.toLong()
                if (proof["state"] != "COMPLETED" || proof["fingerprint"] != fingerprint || proof["path"] != canonicalDestination ||
                    proof["sha256"] != sourceHash || proofBytes != totalSize) throw java.io.IOException("Upload final-file proof was invalid")
                uploadListener?.onUploadCompleted(transferId, proofBytes, sourceHash)
            } catch (e: Exception) {
                if (e is CancellationException) uploadListener?.onUploadFailed(transferId, "Cancelled by user")
                else {
                    Log.e(TAG, "Upload failed", e)
                    uploadListener?.onUploadFailed(transferId, e.message ?: "Upload failed")
                }
            }
        }
    }

    fun getActiveStreamCount(): Int {
        return activeStreams.size + (uploadListener?.let { if (totalBytesMap.isNotEmpty()) 1 else 0 } ?: 0)
    }
}
