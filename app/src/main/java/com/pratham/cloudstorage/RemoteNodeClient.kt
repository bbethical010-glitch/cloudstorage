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
    fun onDownloadCompleted(requestId: String, file: File)
    fun onDownloadFailed(requestId: String, error: String)
}

/**
 * RemoteNodeClient handles the outbound P2P connection to another Android node.
 * It initiates the WebRTC handshake via a signaling relay and manages the DataChannel.
 */
class RemoteNodeClient(
    private val context: Context,
    private val relayUrl: String,
    private val shareCode: String,
    private val username: String,
    private val password: String,
    private val downloadListener: DownloadListener? = null
) {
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

    private val _storageStats = MutableStateFlow<StorageStats?>(null)

    private val _p2pPingMs = MutableStateFlow<Long?>(null)
    val p2pPingMs = _p2pPingMs.asStateFlow()
    private val requestSendTimes = ConcurrentHashMap<String, Long>()

    interface UploadListener {
        fun onUploadStarted(transferId: String, fileName: String, totalBytes: Long)
        fun onUploadProgress(transferId: String, uploadedBytes: Long)
        fun onUploadCompleted(transferId: String)
        fun onUploadFailed(transferId: String, error: String)
    }
    
    var uploadListener: UploadListener? = null
    val storageStats = _storageStats.asStateFlow()

    private val _deleteResult = MutableStateFlow<Pair<Boolean, String?>?>(null)
    val deleteResult = _deleteResult.asStateFlow()

    private var peerConnection: PeerConnection? = null
    private var dataChannel: DataChannel? = null
    private var signalingWs: HttpClient? = null
    private var signalingJob: Job? = null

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

    private val iceServers = listOf(
        PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer(),
        PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80")
            .setUsername("openrelayproject")
            .setPassword("openrelayproject")
            .createIceServer(),
        PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443?transport=tcp")
            .setUsername("openrelayproject")
            .setPassword("openrelayproject")
            .createIceServer()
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
        
        signalingJob = scope.launch {
            try {
                val wsUrl = relayUrl.replace("https://", "wss://").replace("http://", "ws://") + 
                            "/signal/${shareCode.uppercase().trim()}"
                
                signalingWs = HttpClient(OkHttp) {
                    install(WebSockets)
                }

                signalingWs?.webSocket(wsUrl) {
                    Log.i(TAG, "Signaling WebSocket connected to $wsUrl")
                    initPeerConnection(this)
                    
                    for (frame in incoming) {
                        if (frame is Frame.Text) {
                            handleSignalingMessage(frame.readText(), this)
                        }
                    }
                }
            } catch (e: Exception) {
                if (e !is CancellationException) {
                    Log.e(TAG, "Signaling error", e)
                    _connectionStatus.value = RemoteConnectionStatus.ERROR
                }
            }
        }
    }

    private suspend fun initPeerConnection(session: io.ktor.websocket.WebSocketSession) {
        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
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
                        _connectionStatus.value = RemoteConnectionStatus.DISCONNECTED
                        disconnect()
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
        dataChannel = peerConnection?.createDataChannel("files", dcInit)
        setupDataChannel(dataChannel)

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

    private fun handleSignalingMessage(json: String, session: io.ktor.websocket.WebSocketSession) {
        try {
            val msg = gson.fromJson(json, Map::class.java) as? Map<*, *> ?: return
            val signal = msg["signal"] as? Map<*, *> ?: return
            val type = signal["type"] as? String ?: return

            when (type) {
                "answer" -> {
                    val sdp = signal["sdp"] as? String ?: return
                    peerConnection?.setRemoteDescription(object : SdpObserver {
                        override fun onSetSuccess() {}
                        override fun onSetFailure(e: String) { Log.e(TAG, "Remote SDP set failure: $e") }
                        override fun onCreateSuccess(p0: SessionDescription?) {}
                        override fun onCreateFailure(p0: String?) {}
                    }, SessionDescription(SessionDescription.Type.ANSWER, sdp))
                }
                "ice" -> {
                    val candidate = signal["candidate"] as? String ?: return
                    val sdpMid = signal["sdpMid"] as? String ?: return
                    val sdpMLineIndex = (signal["sdpMLineIndex"] as? Double)?.toInt() ?: return
                    peerConnection?.addIceCandidate(IceCandidate(sdpMid, sdpMLineIndex, candidate))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to handle signaling message", e)
        }
    }

    private fun setupDataChannel(dc: DataChannel?) {
        dc?.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(p0: Long) {}
            override fun onStateChange() {
                val state = dc.state()
                Log.i(TAG, "DataChannel State: $state")
                if (state == DataChannel.State.OPEN) {
                    // DataChannel is open — perform auth handshake before doing anything else
                    performAuthHandshake()
                }
            }

            override fun onMessage(buffer: DataChannel.Buffer) {
                if (buffer.binary) {
                    handleBinaryPacket(buffer.data)
                } else {
                    val text = Charsets.UTF_8.decode(buffer.data).toString()
                    handleTextResponse(text)
                }
            }
        })
    }

    /**
     * Performs a POST /api/auth/login handshake over the DataChannel.
     * On success, stores the session token and transitions to CONNECTED.
     * On failure, emits an error and transitions to ERROR.
     */
    private fun performAuthHandshake() {
        val dc = dataChannel ?: return
        if (dc.state() != DataChannel.State.OPEN) return

        _connectionStatus.value = RemoteConnectionStatus.AUTHENTICATING
        _error.value = null

        val requestId = UUID.randomUUID().toString()
        authRequestId = requestId
        pendingRequests[requestId] = "auth"

        // Build the JSON body for /api/auth/login
        val bodyJson = gson.toJson(mapOf("username" to username, "password" to password))
        val bodyB64 = Base64.getEncoder().encodeToString(bodyJson.toByteArray(Charsets.UTF_8))

        val msg = mapOf(
            "type" to "req",
            "id" to requestId,
            "method" to "POST",
            "path" to "/api/auth/login",
            "headers" to mapOf("Content-Type" to "application/json"),
            "body" to bodyB64
        )

        Log.i(TAG, "Sending auth handshake request: $requestId")
        val buf = ByteBuffer.wrap(gson.toJson(msg).toByteArray(Charsets.UTF_8))
        dc.send(DataChannel.Buffer(buf, false))
    }

    private suspend fun requestAwait(
        path: String,
        method: String,
        type: String,
        headers: Map<String, String> = emptyMap(),
        bodyBase64: String? = null
    ): AwaitedResponse {
        val dc = dataChannel ?: throw java.io.IOException("Data channel is not open")
        if (dc.state() != DataChannel.State.OPEN) throw java.io.IOException("Data channel is not open")
        while (dc.bufferedAmount() > 512 * 1024) {
            delay(50)
            if (dataChannel?.state() != DataChannel.State.OPEN) throw java.io.IOException("Connection lost during upload")
        }
        val requestId = UUID.randomUUID().toString()
        val waiter = CompletableDeferred<AwaitedResponse>()
        pendingResponseWaiters[requestId] = waiter
        try {
            sendRequest(path, method, type, headers, bodyBase64, requestId)
            return withTimeout(120_000L) { waiter.await() }
        } finally {
            pendingResponseWaiters.remove(requestId)
            pendingRequests.remove(requestId)
        }
    }

    private fun handleTextResponse(json: String) {
        try {
            val msg = gson.fromJson(json, Map::class.java) as? Map<*, *> ?: return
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
                        val fileName = contentDisp?.substringAfter("filename=")?.trim('"') ?: "downloaded_file"
                        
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
                        downloadListener?.onDownloadCompleted(id, file)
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
    fun sendRequest(
        path: String, 
        method: String = "GET", 
        type: String = "files", 
        headers: Map<String, String> = emptyMap(),
        bodyBase64: String? = null,
        requestId: String = UUID.randomUUID().toString()
    ) {
        val dc = dataChannel ?: return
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
        scope.coroutineContext.cancelChildren()
        signalingJob?.cancel()
        signalingWs?.close()
        dataChannel?.unregisterObserver()
        dataChannel?.dispose()
        peerConnection?.dispose()
        _connectionStatus.value = RemoteConnectionStatus.IDLE
        activeStreams.values.forEach { 
            try { it.close() } catch (e: Exception) {}
        }
        activeStreams.clear()
        streamFiles.clear()
        cancelledUploads.clear()
        Log.i(TAG, "Disconnected and cleaned up")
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
        uploadListener?.onUploadStarted(transferId, fileName, totalSize)
        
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
                val init = requestAwait("/api/uploads/v1/init", "POST", "upload_init", requestHeaders + ("Content-Type" to "application/json"),
                    Base64.getEncoder().encodeToString(initBody.toByteArray(Charsets.UTF_8)))
                if (init.status !in 200..299) throw java.io.IOException("Upload initialization rejected with status ${init.status}")
                val initBodyMap = gson.fromJson(String(init.body, Charsets.UTF_8), Map::class.java) as? Map<*, *>
                    ?: throw java.io.IOException("Upload initialization was malformed")
                val uploadId = initBodyMap["uploadId"] as? String
                if (uploadId == null || !uploadId.matches(Regex("[a-f0-9]{64}")) || initBodyMap["fingerprint"] as? String != fingerprint) throw java.io.IOException("Upload identity was not verified")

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
                        val response = requestAwait("/api/uploads/v1/$uploadId/chunk?chunkIndex=$chunkIndex", "PUT", "upload_chunk",
                            requestHeaders + mapOf("Content-Type" to "application/octet-stream", "X-Chunk-Sha256" to chunkHash),
                            Base64.getEncoder().encodeToString(actualBytes))
                        if (response.status !in 200..299) throw java.io.IOException("Chunk $chunkIndex outcome was unconfirmed (HTTP ${response.status})")
                        val acknowledgement = gson.fromJson(String(response.body, Charsets.UTF_8), Map::class.java) as? Map<*, *>
                        if ((acknowledgement?.get("chunkIndex") as? Double)?.toInt() != chunkIndex) throw java.io.IOException("Chunk acknowledgement was mismatched")
                        totalSent += expected
                        uploadListener?.onUploadProgress(transferId, totalSent)
                    }
                } ?: throw java.io.IOException("Source file unavailable")

                val complete = requestAwait("/api/uploads/v1/$uploadId/complete", "POST", "upload_complete", requestHeaders)
                if (complete.status !in 200..299) throw java.io.IOException("Upload finalization was unconfirmed (HTTP ${complete.status})")
                val proof = gson.fromJson(String(complete.body, Charsets.UTF_8), Map::class.java) as? Map<*, *>
                    ?: throw java.io.IOException("Upload final proof was malformed")
                val proofBytes = (proof["bytesWritten"] as? Double)?.toLong()
                if (proof["state"] != "COMPLETED" || proof["fingerprint"] != fingerprint || proof["path"] != canonicalDestination ||
                    proof["sha256"] != sourceHash || proofBytes != totalSize) throw java.io.IOException("Upload final-file proof was invalid")
                uploadListener?.onUploadCompleted(transferId)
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
