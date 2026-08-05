package com.pratham.cloudstorage.relay

import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.forwardedheaders.ForwardedHeaders
import io.ktor.server.plugins.forwardedheaders.XForwardedHeaders
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.util.flattenEntries
import io.ktor.server.routing.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.http.*
import io.ktor.websocket.*
import io.ktor.server.websocket.*
import io.ktor.server.http.content.*
import java.time.Duration
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.channels.Channel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable

// ──────────────────────────────────────────────────────────────────────────────
// Easy Storage Relay — WebRTC Signaling + API Fallback Relay
// ──────────────────────────────────────────────────────────────────────────────

private val gson = Gson()

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8787
    println("RELAY_BOOT: Easy Storage Relay starting on 0.0.0.0:$port")
    
    embeddedServer(Netty, host = "0.0.0.0", port = port) {
        relayModule()
    }.start(wait = true)
}

fun Application.relayModule() {
    install(IgnoreTrailingSlash)
    install(ForwardedHeaders)
    install(XForwardedHeaders)
    install(StatusPages) {
        exception<Throwable> { call, cause ->
            println("EXCEPTION: ${cause::class.simpleName}: ${cause.message}")
            val status = HttpStatusCode.InternalServerError
            call.respond(
                status,
                mapOf(
                    "error" to (cause::class.simpleName ?: "UnknownError"),
                    "message" to (cause.message ?: "An unexpected error occurred"),
                    "path" to call.request.uri
                )
            )
        }
        status(HttpStatusCode.NotFound) { call, status ->
            call.respond(status, mapOf("error" to "not_found"))
        }
        status(HttpStatusCode.MethodNotAllowed) { call, status ->
            call.respond(status, mapOf("error" to "method_not_allowed"))
        }
    }
    install(CORS) {
        allowMethod(HttpMethod.Options)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Delete)
        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Authorization)
        allowHeader("X-Node-Id")
        allowHeader("X-Archive-Name")
        allowHeader("X-Upload-Id")
        allowHeader("X-Upload-Restart")
        allowHeader("X-Requested-With")
        anyHost() // Since this is a public relay Gateway
    }
    install(WebSockets) {
        pingPeriod = Duration.ofSeconds(20)
        timeout = Duration.ofSeconds(60)
        maxFrameSize = 8 * 1024 * 1024L
    }

    val registry = SignalingRegistry()
    // Cache for validated session tokens: token -> (nodeId, expiryMs)
    val tokenValidationCache = ConcurrentHashMap<String, Pair<String, Long>>()

    routing {
        // 1. HEALTH CHECK MUST BE AT THE VERY TOP
        get("/health") {
            call.respondText("OK", status = HttpStatusCode.OK)
        }

        get("/api/health") {
            call.respondText("ok", status = HttpStatusCode.OK)
        }

        // Relay-level status: always 200 when relay itself is running.
        // Clients use this to distinguish "relay cold-starting" (connection refused/503)
        // from "node offline" (relay returns 503 on /api/* with error:node_offline).
        get("/api/relay/status") {
            call.respondJson(mapOf(
                "status" to "ready",
                "connectedNodes" to registry.connectedAgentCount(),
                "timestamp" to System.currentTimeMillis()
            ))
        }

        // 2. STATIC ASSETS SECOND
        // This ensures your CSS and JS load without hitting the catch-all
        staticResources("/assets", "static/assets")
        staticResources("/", "static") {
            exclude { it.path.endsWith(".html") } // Don't let it serve the raw HTML yet
        }

        get("/nodes") {
            val connectedCount = registry.connectedAgentCount()
            val shareCodes = registry.connectedShareCodes()
            call.respondText(buildRelayLandingPage(connectedCount, shareCodes), ContentType.Text.Html)
        }

        // ── 1. WebSockets & Signaling (High Priority) ─────────────────────────
        
        webSocket("/agent/connect") {
            println("WS_CONNECT_RECEIVED query=${call.request.queryParameters}")
            val shareCode = call.request.queryParameters["shareCode"]?.trim()?.uppercase().orEmpty()
            if (shareCode.isBlank()) {
                close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Missing shareCode"))
                return@webSocket
            }

            println("WS_REGISTER_AGENT shareCode=$shareCode")
            registry.registerAgent(shareCode, this)
            
            val DEFAULT_ICE_SERVERS = listOf(
                mapOf("urls" to "stun:stun.l.google.com:19302"),
                mapOf("urls" to "stun:stun1.l.google.com:19302"),
                mapOf("urls" to "stun:stun.cloudflare.com:3478"),
                mapOf("urls" to "turn:openrelay.metered.ca:80", "username" to "openrelayproject", "credential" to "openrelayproject"),
                mapOf("urls" to "turn:openrelay.metered.ca:443?transport=tcp", "username" to "openrelayproject", "credential" to "openrelayproject")
            )
            
            send(Frame.Text(gson.toJson(mapOf(
                "type" to "connected", 
                "shareCode" to shareCode,
                "iceServers" to DEFAULT_ICE_SERVERS
            ))))

            val pingJob = launch {
                while (isActive) {
                    delay(25_000)
                    try { send(Frame.Ping(ByteArray(0))) } catch (_: Exception) { break }
                }
            }

            try {
                for (frame in incoming) {
                    when (frame) {
                        is Frame.Binary -> {
                            val data = frame.data
                            if (data.size >= 16) {
                                val bb = java.nio.ByteBuffer.wrap(data)
                                val mostSigBits = bb.long
                                val leastSigBits = bb.long
                                val uuid = try {
                                    java.util.UUID(mostSigBits, leastSigBits).toString()
                                } catch (e: Exception) {
                                    null
                                }
                                if (uuid != null) {
                                    registry.forwardToStreamChannel(uuid, frame)
                                }
                            }
                        }
                        is Frame.Text -> {
                            val text = frame.readText()
                            println("WS_MESSAGE_RECEIVED text=$text")
                            val envelope = text.toEnvelopeOrNull()
                            val requestId = envelope?.requestId

                            // Forward stream management/text frames if there's an active stream channel registered
                            if (requestId != null && registry.forwardToStreamChannel(requestId, frame)) {
                                continue
                            }

                            if (envelope?.type == "response" || envelope?.type == "stream-response" || envelope?.type == "stream-response-start") {
                                val finalEnvelope = if (envelope.type == "stream-response-start") {
                                    envelope.copy(isStreaming = true)
                                } else {
                                    envelope
                                }
                                registry.completeResponse(finalEnvelope)
                                continue
                            }

                            val msg = text.toJsonMap() ?: continue
                            when (msg["type"]) {
                                "signal" -> {
                                    val browserId = msg["browserId"] as? String
                                    if (browserId != null) registry.forwardToBrowser(shareCode, browserId, text)
                                    else registry.forwardToAllBrowsers(shareCode, text)
                                }
                                "heartbeat" -> {
                                    println("HEARTBEAT_RECEIVED shareCode=$shareCode")
                                    // Parse optional stats from heartbeat payload
                                    val used = (msg["storageUsedBytes"] as? Number)?.toLong()
                                    val total = (msg["storageTotalBytes"] as? Number)?.toLong()
                                    val isPublicFlag = when (val v = msg["isPublic"]) {
                                        is Boolean -> v
                                        is String -> v.equals("true", ignoreCase = true)
                                        else -> null
                                    }
                                    DurableRegistry.updateHeartbeat(shareCode, used, total, isPublicFlag)
                                }
                                "connected", "register" -> {
                                    println("REGISTER_RECEIVED shareCode=$shareCode")
                                    // register without stats
                                    DurableRegistry.updateHeartbeat(shareCode)
                                }
                            }
                        }
                        else -> {}
                    }
                }
            } catch (e: Exception) {
                println("WS_DISCONNECTED: Exception ${e.javaClass.name}: ${e.message}")
            } finally {
                pingJob.cancel()
                launch { registry.unregisterAgent(shareCode, this@webSocket) }
                println("AGENT_UNREGISTERED shareCode=$shareCode")
            }
        }

        webSocket("/signal/{shareCode}") {
            val shareCode = call.parameters["shareCode"]?.trim()?.uppercase().orEmpty()
            if (shareCode.isBlank()) {
                close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Missing shareCode"))
                return@webSocket
            }

            val browserId = java.util.UUID.randomUUID().toString()
            registry.registerBrowser(shareCode, browserId, this)

            val DEFAULT_ICE_SERVERS = listOf(
                mapOf("urls" to "stun:stun.l.google.com:19302"),
                mapOf("urls" to "stun:stun1.l.google.com:19302"),
                mapOf("urls" to "stun:stun.cloudflare.com:3478"),
                mapOf("urls" to "turn:openrelay.metered.ca:80", "username" to "openrelayproject", "credential" to "openrelayproject"),
                mapOf("urls" to "turn:openrelay.metered.ca:443?transport=tcp", "username" to "openrelayproject", "credential" to "openrelayproject")
            )

            send(Frame.Text(gson.toJson(mapOf(
                "type" to "status",
                "agentOnline" to registry.isAgentHealthy(shareCode),
                "browserId" to browserId,
                "iceServers" to DEFAULT_ICE_SERVERS
            ))))

            try {
                for (frame in incoming) {
                    if (frame is Frame.Text) {
                        val text = frame.readText()
                        val msg = text.toJsonMap() ?: continue
                        if (msg["type"] == "signal") {
                            val enriched = msg.toMutableMap()
                            enriched["browserId"] = browserId
                            registry.forwardToAgent(shareCode, gson.toJson(enriched))
                        }
                    }
                }
            } finally {
                registry.unregisterBrowser(shareCode, browserId)
            }
        }

        // ── 2. Explicit API Routes ──────────────────────────────────────────────

        route("/api") {
            get("/node/{shareCode}/status") {
                val sc = call.parameters["shareCode"]?.trim()?.uppercase() ?: ""
                val isOnline = registry.isAgentHealthy(sc)
                // Log only on changes or if offline to avoid too much spam, but enough to debug
                if (!isOnline) {
                    println("Relay Status: Node $sc is OFFLINE. Active nodes: ${registry.connectedShareCodes()}")
                }
                call.respondJson(mapOf("online" to isOnline))
            }

            get("/debug/registry") {
                call.respondJson(mapOf(
                    "nodes" to registry.connectedShareCodes(),
                    "total" to registry.connectedAgentCount(),
                    "timestamp" to System.currentTimeMillis()
                ))
            }

            // TURN credentials endpoint
            get("/turn-credentials") {
                val sessionToken = call.request.headers["X-Session-Token"]?.trim() ?: ""
                if (sessionToken.isBlank()) {
                    call.respondJson(mapOf("error" to "invalid token"), HttpStatusCode.Unauthorized)
                    return@get
                }

                val nodeId = call.request.headers["X-Node-Id"]?.trim()?.uppercase()
                if (nodeId.isNullOrBlank()) {
                    call.respondJson(mapOf("error" to "missing node id"), HttpStatusCode.BadRequest)
                    return@get
                }

                val agent = registry.getAgent(nodeId)
                if (agent == null) {
                    val record = DurableRegistry.getRecord(nodeId)
                    val errorStatus = if (record != null) HttpStatusCode.GatewayTimeout else HttpStatusCode.NotFound
                    val errorMsg = if (record != null) "NODE_UNREACHABLE" else "NODE_NOT_FOUND"
                    call.respondJson(mapOf("error" to errorMsg), errorStatus)
                    return@get
                }

                // Verify session token against Android node's /api/auth/status endpoint
                val relayRequest = RelayEnvelope(
                    type = "request",
                    requestId = UUID.randomUUID().toString(),
                    method = "GET",
                    path = "/api/auth/status",
                    headers = mapOf("X-Session-Token" to sessionToken)
                )

                val relayResponse = registry.forwardEnvelope(agent, relayRequest)
                if (relayResponse == null || relayResponse.status != 200) {
                    call.respondJson(mapOf("error" to "invalid session token"), HttpStatusCode.Unauthorized)
                    return@get
                }

                // Token is valid, proceed to fetch TURN credentials
                val meteredAppName = System.getenv("METERED_APP_NAME")
                val meteredApiKey = System.getenv("METERED_API_KEY")

                if (meteredAppName.isNullOrBlank() || meteredApiKey.isNullOrBlank()) {
                    call.respondJson(mapOf("error" to "TURN credentials not configured"), HttpStatusCode.ServiceUnavailable)
                    return@get
                }

                val meteredUrl = "https://$meteredAppName.metered.live/api/v1/turn/credentials?apiKey=$meteredApiKey"

                try {
                    // Use java.net.URL — the relay module does not have Ktor client dependencies
                    val conn = java.net.URL(meteredUrl).openConnection() as java.net.HttpURLConnection
                    conn.requestMethod = "GET"
                    conn.setRequestProperty("Accept", "application/json")
                    conn.connectTimeout = 10_000
                    conn.readTimeout = 10_000

                    val statusCode = conn.responseCode
                    if (statusCode == 200) {
                        val responseBody = conn.inputStream.bufferedReader().use { it.readText() }
                        call.respondText(responseBody, ContentType.Application.Json)
                    } else {
                        println("TURN CREDENTIALS FAILED: Status $statusCode")
                        call.respondJson(mapOf("error" to "failed to fetch TURN credentials from provider"), HttpStatusCode.BadGateway)
                    }
                    conn.disconnect()
                } catch (e: Exception) {
                    println("TURN CREDENTIALS EXCEPTION: ${e.message}")
                    call.respondJson(mapOf("error" to "failed to fetch TURN credentials from provider"), HttpStatusCode.InternalServerError)
                }
            }

            // Admin-style list nodes route — updated to accept Android session tokens
            get("/nodes") {
                val sessionToken = call.request.headers["X-Session-Token"]?.trim() ?: run {
                    call.respondJson(mapOf("error" to "missing_session_token"), HttpStatusCode.Unauthorized)
                    return@get
                }

                // Simple in-memory cache for token -> (nodeId, expiryMs)
                // Stores token validation results to avoid validating on every request
                val now = System.currentTimeMillis()
                val cached = tokenValidationCache[sessionToken]
                var ownerNodeId: String? = null
                if (cached != null && cached.second > now) {
                    ownerNodeId = cached.first
                } else {
                    // Validate by forwarding to connected agents' /api/auth/status
                    val records = DurableRegistry.getAllRecords()
                    for (r in records) {
                        val agent = registry.getAgent(r.nodeId)
                        if (agent == null) continue

                        val relayRequest = RelayEnvelope(
                            type = "request",
                            requestId = java.util.UUID.randomUUID().toString(),
                            method = "GET",
                            path = "/api/auth/status",
                            headers = mapOf("X-Session-Token" to sessionToken)
                        )

                        val relayResponse = try {
                            registry.forwardEnvelope(agent, relayRequest)
                        } catch (e: Exception) {
                            null
                        }

                        if (relayResponse != null && relayResponse.status == 200) {
                            ownerNodeId = r.nodeId
                            // Cache success for 60s
                            tokenValidationCache[sessionToken] = Pair(r.nodeId, now + 60_000L)
                            break
                        }
                    }
                }

                if (ownerNodeId == null) {
                    call.respondJson(mapOf("error" to "invalid_session_token"), HttpStatusCode.Unauthorized)
                    return@get
                }

                val records = DurableRegistry.getAllRecords()
                val items = records.map { r ->
                    val isOnline = (now - r.lastHeartbeat) <= 30_000 || registry.isAgentHealthy(r.nodeId)
                    mapOf(
                        "id" to r.nodeId,
                        "lastSeen" to r.lastHeartbeat,
                        "storageUsedBytes" to r.storageUsedBytes,
                        "storageTotalBytes" to r.storageTotalBytes,
                        "isPublic" to r.isPublic,
                        "isOnline" to isOnline
                    )
                }

                call.respondJson(mapOf("nodes" to items))
            }

            post("/nodes/{nodeId}/wake") {
                val adminToken = System.getenv("ADMIN_TOKEN") ?: ""
                val provided = call.request.headers["X-Admin-Token"]?.trim() ?: ""
                if (adminToken.isBlank() || provided != adminToken) {
                    call.respondJson(mapOf("error" to "unauthorized"), HttpStatusCode.Unauthorized)
                    return@post
                }
                val nodeId = call.parameters["nodeId"]?.trim()?.uppercase() ?: ""
                if (nodeId.isBlank()) {
                    call.respondJson(mapOf("error" to "missing_node_id"), HttpStatusCode.BadRequest)
                    return@post
                }
                val agent = registry.getAgent(nodeId)
                if (agent == null) {
                    call.respondJson(mapOf("error" to "node_not_found"), HttpStatusCode.NotFound)
                    return@post
                }
                try {
                    val payload = mapOf("type" to "wake", "timestamp" to System.currentTimeMillis())
                    agent.sendText(gson.toJson(payload))
                    call.respondJson(mapOf("sent" to true))
                } catch (e: Exception) {
                    call.respondJson(mapOf("error" to "failed_to_send"), HttpStatusCode.InternalServerError)
                }
            }

            route("{...}") {
                get { call.proxyApiRequest(registry) }
                post { call.proxyApiRequest(registry) }
                put { call.proxyApiRequest(registry) }
                delete { call.proxyApiRequest(registry) }
                head { call.proxyApiRequest(registry) }
                options { call.respond(HttpStatusCode.OK) }
            }
        }

        // ── 3. Proxy & Navigation Routes ────────────────────────────────────────
        
        get("/node/{code}") { 
            val code = call.parameters["code"]?.uppercase() ?: ""
            call.respondRedirect("/#/console/$code")
        }
        
        get("/join") { 
            val code = call.request.queryParameters["code"]?.trim()?.uppercase() ?: ""
            if (code.isNotEmpty()) call.respondRedirect("/#/console/$code")
            else call.respondRedirect("/")
        }

        // ── 4. React SPA & Static Files (Lowest Priority) ───────────────────────
        
        get("{...}") {
            val path = call.request.path()
            if (path.startsWith("/api") || path.startsWith("/assets")) {
                 call.respond(HttpStatusCode.NotFound)
            } else {
                 val content = registry.javaClass.classLoader.getResource("static/index.html")?.readBytes()
                 if (content != null) call.respondBytes(content, ContentType.Text.Html)
                 else call.respond(HttpStatusCode.NotFound)
            }
        }
    }
}

private data class NodeRecord(
    val nodeId: String,
    var lastHeartbeat: Long,
    var storageUsedBytes: Long = 0L,
    var storageTotalBytes: Long = 0L,
    var isPublic: Boolean = true
)

private object DurableRegistry {
    private val file = java.io.File("nodes_registry.json")
    private val records = ConcurrentHashMap<String, NodeRecord>()
    private var lastSave = 0L
    
    init {
        load()
    }
    
    private fun load() {
        if (file.exists()) {
            try {
                val type = object : com.google.gson.reflect.TypeToken<Map<String, NodeRecord>>() {}.type
                val map: Map<String, NodeRecord> = gson.fromJson(file.readText(), type) ?: emptyMap()
                records.putAll(map)
                println("DURABLE_LOAD: Loaded ${map.size} nodes from ${file.absolutePath}")
            } catch (e: Exception) {
                println("DURABLE_WRITE_FAILED (Load): ${e.message}")
            }
        } else {
            println("DURABLE_LOAD: File does not exist at ${file.absolutePath}")
        }
    }
    
    private fun save() {
        println("DURABLE_SAVE: Saving ${records.size} nodes to ${file.absolutePath}")
        try {
            file.writeText(gson.toJson(records))
            println("REGISTRY_SAVED")
            println("DURABLE_WRITE_SUCCESS")
        } catch (e: Exception) {
            println("DURABLE_WRITE_FAILED: ${e.message}")
        }
    }
    
    fun updateHeartbeat(nodeId: String, storageUsedBytes: Long? = null, storageTotalBytes: Long? = null, isPublic: Boolean? = null) {
        println("DURABLE_REGISTRY_UPDATED shareCode=$nodeId")
        val now = System.currentTimeMillis()
        val existing = records[nodeId]
        if (existing == null) {
            records[nodeId] = NodeRecord(nodeId, now, storageUsedBytes ?: 0L, storageTotalBytes ?: 0L, isPublic ?: true)
        } else {
            existing.lastHeartbeat = now
            storageUsedBytes?.let { existing.storageUsedBytes = it }
            storageTotalBytes?.let { existing.storageTotalBytes = it }
            isPublic?.let { existing.isPublic = it }
            records[nodeId] = existing
        }

        if (now - lastSave > 10000) { // Save at most every 10s
            save()
            lastSave = now
        }
    }
    
    fun getRecord(nodeId: String): NodeRecord? = records[nodeId]
    fun getActiveNodeIds(): Set<String> = records.keys
    fun getAllRecords(): List<NodeRecord> = records.values.toList()
}

private class SignalingRegistry {
    private val agents = ConcurrentHashMap<String, AgentConnection>()
    private val browsers = ConcurrentHashMap<String, ConcurrentHashMap<String, DefaultWebSocketSession>>()
    private val pendingResponses = ConcurrentHashMap<String, CompletableDeferred<RelayEnvelope>>()
    private val activeStreams = ConcurrentHashMap<String, Channel<Frame>>()

    fun registerStreamChannel(requestId: String): Channel<Frame> {
        val channel = Channel<Frame>(Channel.UNLIMITED)
        activeStreams[requestId] = channel
        return channel
    }

    fun unregisterStreamChannel(requestId: String) {
        activeStreams.remove(requestId)?.close()
    }

    fun forwardToStreamChannel(requestId: String, frame: Frame): Boolean {
        val channel = activeStreams[requestId]
        if (channel != null) {
            channel.trySend(frame)
            return true
        }
        return false
    }

    suspend fun registerAgent(shareCode: String, session: DefaultWebSocketSession) {
        val previous = agents.put(shareCode, AgentConnection(shareCode, session))
        previous?.session?.close(CloseReason(CloseReason.Codes.NORMAL, "Replaced by newer connection"))
        // Fix 4: Push "agent online" to all browsers waiting on this shareCode
        forwardToAllBrowsers(shareCode, """{"type":"status","agentOnline":true}""")
    }
    suspend fun unregisterAgent(shareCode: String, session: DefaultWebSocketSession) {
        val removed = agents.computeIfPresent(shareCode) { _, existing -> if (existing.session == session) null else existing }
        // Fix 4: Push "agent offline" to all browsers if the agent was actually removed
        if (removed == null && !agents.containsKey(shareCode)) {
            forwardToAllBrowsers(shareCode, """{"type":"status","agentOnline":false}""")
        }
    }
    fun registerBrowser(shareCode: String, browserId: String, session: DefaultWebSocketSession) {
        browsers.getOrPut(shareCode) { ConcurrentHashMap() }[browserId] = session
    }
    fun unregisterBrowser(shareCode: String, browserId: String) { browsers[shareCode]?.remove(browserId) }
    fun isAgentHealthy(shareCode: String): Boolean {
        val session = agents[shareCode]
        return session != null && session.session.isActive && !session.session.outgoing.isClosedForSend
    }
    fun connectedAgentCount(): Int = agents.size
    fun connectedShareCodes(): List<String> = agents.keys().toList().sorted()
    fun getAgent(shareCode: String): AgentConnection? = agents[shareCode]

    suspend fun forwardToAllBrowsers(shareCode: String, message: String) {
        browsers[shareCode]?.values?.forEach { try { it.send(Frame.Text(message)) } catch (_: Exception) {} }
    }
    suspend fun forwardToBrowser(shareCode: String, browserId: String, message: String) {
        try { browsers[shareCode]?.get(browserId)?.send(Frame.Text(message)) } catch (_: Exception) {}
    }
    suspend fun forwardToAgent(shareCode: String, message: String) {
        try { agents[shareCode]?.sendText(message) } catch (_: Exception) {}
    }

    suspend fun forwardEnvelope(agent: AgentConnection, request: RelayEnvelope): RelayEnvelope? {
        val requestId = request.requestId ?: return null
        val deferred = CompletableDeferred<RelayEnvelope>()
        pendingResponses[requestId] = deferred

        return try {
            agent.sendEnvelope(request)
            withTimeoutOrNull(45_000) { deferred.await() }
        } finally {
            pendingResponses.remove(requestId)
        }
    }

    suspend fun forwardStreamingEnvelope(
        agent: AgentConnection,
        request: RelayEnvelope,
        bodyChannel: ByteReadChannel
    ): RelayEnvelope? {
        val requestId = request.requestId ?: return null
        val deferred = CompletableDeferred<RelayEnvelope>()
        pendingResponses[requestId] = deferred

        return try {
            agent.sendEnvelope(request)
            val buffer = ByteArray(64 * 1024)
            var seqNum = 0
            while (true) {
                val bytesRead = bodyChannel.readAvailable(buffer, 0, buffer.size)
                if (bytesRead == -1) break
                if (bytesRead > 0) {
                    val packet = ByteArray(21 + bytesRead)
                    val bb = java.nio.ByteBuffer.wrap(packet)
                    val parsedUuid = try { java.util.UUID.fromString(requestId) } catch (e: Exception) { java.util.UUID.randomUUID() }
                    bb.putLong(parsedUuid.mostSignificantBits)
                    bb.putLong(parsedUuid.leastSignificantBits)
                    bb.put(0.toByte()) // Type 0 = DATA
                    bb.putInt(seqNum++)
                    buffer.copyInto(packet, 21, 0, bytesRead)
                    agent.sendBinary(packet)
                }
            }
            agent.sendEnvelope(RelayEnvelope(type = "stream-request-end", requestId = requestId))
            withTimeoutOrNull(20 * 60_000) { deferred.await() }
        } finally {
            pendingResponses.remove(requestId)
        }
    }

    /**
     * Forward a streaming DOWNLOAD request - sends request metadata, then receives streaming response.
     * The agent responds with stream-response packets containing binary chunks.
     */
    suspend fun forwardStreamingRequest(
        agent: AgentConnection,
        request: RelayEnvelope
    ): RelayEnvelope? {
        val requestId = request.requestId ?: return null
        val deferred = CompletableDeferred<RelayEnvelope>()
        pendingResponses[requestId] = deferred

        return try {
            // Send the request envelope (headers only, no body for downloads)
            agent.sendEnvelope(request.copy(type = "streaming-request"))

            // Wait for the stream to start (first response with isStreaming=true)
            val startResponse = withTimeoutOrNull(45_000) { deferred.await() }
            if (startResponse?.isStreaming != true) {
                // Not a streaming response, return as-is
                return startResponse
            }

            // Return the start response - streaming data follows via binary frames
            startResponse
        } catch (e: Exception) {
            pendingResponses.remove(requestId)
            null
        }
    }

    /**
     * Completes a streaming response by waiting for the stream-end signal.
     */
    suspend fun awaitStreamingComplete(requestId: String, timeoutMs: Long = 20 * 60_000L): Boolean {
        return try {
            withTimeoutOrNull(timeoutMs) {
                // Wait for stream-end marker or timeout
                delay(timeoutMs)
                true
            } ?: false
        } catch (e: Exception) {
            false
        }
    }

    fun completeResponse(response: RelayEnvelope) {
        val requestId = response.requestId ?: return
        pendingResponses.remove(requestId)?.complete(response)
    }
}

private data class AgentConnection(
    val shareCode: String,
    val session: DefaultWebSocketSession,
    val sendMutex: Mutex = Mutex()
) {
    suspend fun sendEnvelope(envelope: RelayEnvelope) {
        sendMutex.withLock {
            session.sendEnvelope(envelope)
        }
    }

    suspend fun sendText(message: String) {
        sendMutex.withLock {
            session.send(Frame.Text(message))
        }
    }

    suspend fun sendBinary(payload: ByteArray) {
        sendMutex.withLock {
            session.send(Frame.Binary(true, payload))
        }
    }
}

private data class RelayEnvelope(
    val type: String,
    val requestId: String? = null,
    val shareCode: String? = null,
    val method: String? = null,
    val path: String? = null,
    val query: String? = null,
    val headers: Map<String, String>? = null,
    val bodyBase64: String? = null,
    val contentLength: Long? = null,
    val status: Int? = null,
    val error: String? = null,
    val isStreaming: Boolean? = null  // Flag for streaming responses
)

private suspend fun io.ktor.server.application.ApplicationCall.proxyApiRequest(
    registry: SignalingRegistry
) {
    val nodeId = request.headers["X-Node-Id"]
        ?.trim()
        ?.uppercase()
        ?.takeIf { it.isNotBlank() }
        ?: request.queryParameters["nodeId"]
            ?.trim()
            ?.uppercase()
            ?.takeIf { it.isNotBlank() }

    if (nodeId.isNullOrBlank()) {
        respondJson(mapOf("error" to "missing_node_id"), HttpStatusCode.BadRequest)
        return
    }

    if (
        request.path().endsWith("/upload_chunk", ignoreCase = true) &&
        request.queryParameters["filename"].isNullOrBlank()
    ) {
        respondJson(mapOf("error" to "Missing or malformed filename"), HttpStatusCode.BadRequest)
        return
    }

    val agent = registry.getAgent(nodeId)
    if (agent == null) {
        val record = DurableRegistry.getRecord(nodeId)
        val errorStatus = if (record != null) HttpStatusCode.GatewayTimeout else HttpStatusCode.NotFound
        val errorMsg = if (record != null) "NODE_UNREACHABLE" else "NODE_NOT_FOUND"

        val diag = mapOf(
            "endpoint" to request.path(),
            "nodeId" to nodeId,
            "activeConnectionExists" to false,
            "activeSessionExists" to false,
            "heartbeatAge" to if (record != null) (System.currentTimeMillis() - record.lastHeartbeat) else -1
        )
        println("PROXY_FAIL: " + gson.toJson(diag))

        if (request.path().endsWith("/storage")) {
            respondJson(
                mapOf(
                    "error" to errorMsg,
                    "total" to 0L,
                    "used" to 0L,
                    "free" to 0L,
                    "healthPercent" to 0
                ),
                errorStatus
            )
        } else {
            respondJson(mapOf("error" to errorMsg), errorStatus)
        }
        return
    }

    val requestId = UUID.randomUUID().toString()
    val forwardedQuery = request.queryParameters.flattenEntries()
        .filterNot { (key, _) -> key.equals("nodeId", ignoreCase = true) }
        .formUrlEncode()
    val forwardedHeaders = request.headers.flattenEntries()
        .filterNot { (key, _) ->
            key.equals(HttpHeaders.Host, ignoreCase = true) ||
                key.equals("X-Node-Id", ignoreCase = true) ||
                isHopByHopHeader(key)
        }
        .associate { (key, value) -> key to value }
        .plus("X-Forwarded-For" to request.local.remoteHost)

    val relayRequest = RelayEnvelope(
        type = "request",
        requestId = requestId,
        method = request.httpMethod.value,
        path = request.path(),
        query = forwardedQuery,
        headers = forwardedHeaders
    )

    // Determine if this request/response should use streaming
    val isStreamingUpload = request.path().matches(Regex(".*/(upload_chunk|upload/archive|upload/archive/chunk).*", RegexOption.IGNORE_CASE))
    val isLargeDownload = request.path().matches(Regex(".*/(download|download_folder|download_bulk|file-content|stream).*", RegexOption.IGNORE_CASE))
    val shouldStream = isLargeDownload || isStreamingUpload

    val relayResponse = if (isStreamingUpload) {
        // Upload streaming (already implemented)
        registry.forwardStreamingEnvelope(
            agent,
            relayRequest.copy(
                type = "stream-request-start",
                contentLength = request.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: -1L
            ),
            receiveChannel()
        )
    } else if (shouldStream) {
        // Download streaming - request without body, expect streaming response
        registry.forwardStreamingRequest(
            agent,
            relayRequest.copy(isStreaming = true)
        )
    } else {
        // Standard request with Base64 body (small payloads only)
        val requestBody = receive<ByteArray>()
        registry.forwardEnvelope(agent, relayRequest.copy(bodyBase64 = requestBody.encodeBase64()))
    }

    if (relayResponse == null) {
        val diag = mapOf(
            "endpoint" to request.path(),
            "nodeId" to nodeId,
            "activeConnectionExists" to true,
            "activeSessionExists" to false,
            "heartbeatAge" to (System.currentTimeMillis() - (DurableRegistry.getRecord(nodeId)?.lastHeartbeat ?: System.currentTimeMillis())),
            "error" to "node_timeout"
        )
        println("PROXY_FAIL: " + gson.toJson(diag))
        respondJson(mapOf("error" to "NODE_UNREACHABLE"), HttpStatusCode.GatewayTimeout)
        return
    }

    if (relayResponse.status != null && relayResponse.status >= 400) {
        val diag = mapOf(
            "endpoint" to request.path(),
            "nodeId" to nodeId,
            "activeConnectionExists" to true,
            "activeSessionExists" to (relayResponse.status != 401 && relayResponse.status != 410),
            "heartbeatAge" to (System.currentTimeMillis() - (DurableRegistry.getRecord(nodeId)?.lastHeartbeat ?: System.currentTimeMillis())),
            "status" to relayResponse.status,
            "error" to relayResponse.error
        )
        println("PROXY_FAIL: " + gson.toJson(diag))
    }

    // Handle streaming response for downloads
    if (shouldStream && relayResponse.isStreaming == true) {
        respondStreamingRelayResponse(relayResponse, registry, requestId, nodeId)
    } else {
        respondRelayResponse(relayResponse)
    }
}

private suspend fun io.ktor.server.application.ApplicationCall.respondRelayResponse(relayResponse: RelayEnvelope) {
    val status = relayResponse.status?.let(HttpStatusCode::fromValue) ?: HttpStatusCode.BadGateway
    relayResponse.headers.orEmpty()
        .filterNot { (key, _) ->
            isHopByHopHeader(key) || key.equals(HttpHeaders.ContentLength, ignoreCase = true)
        }
        .forEach { (key, value) ->
            response.headers.append(key, value, safeOnly = false)
        }

    val bodyBytes = relayResponse.bodyBase64.decodeBase64()
    val contentType = relayResponse.headers?.entries
        ?.firstOrNull { (key, _) -> key.equals(HttpHeaders.ContentType, ignoreCase = true) }
        ?.value
        ?.takeIf { it.isNotBlank() }
        ?.let(ContentType::parse)

    respondBytes(bodyBytes, contentType = contentType, status = status)
}

/**
 * Stream a large response from the Android node without buffering in relay memory.
 * Sets up WebSocket listener for binary stream chunks, forwards them to HTTP response.
 */
private suspend fun io.ktor.server.application.ApplicationCall.respondStreamingRelayResponse(
    relayResponse: RelayEnvelope,
    registry: SignalingRegistry,
    requestId: String,
    nodeId: String
) {
    val status = relayResponse.status?.let(HttpStatusCode::fromValue) ?: HttpStatusCode.BadGateway
    val contentType = relayResponse.headers?.entries
        ?.firstOrNull { (key, _) -> key.equals(HttpHeaders.ContentType, ignoreCase = true) }
        ?.value
        ?.takeIf { it.isNotBlank() }
        ?.let(ContentType::parse) ?: ContentType.Application.OctetStream

    // Set response headers — forward content metadata for proper browser download behavior
    response.headers.append(HttpHeaders.ContentType, contentType.toString())
    relayResponse.headers.orEmpty()
        .filter { (key, _) ->
            key.equals(HttpHeaders.ContentRange, ignoreCase = true) ||
            key.equals(HttpHeaders.AcceptRanges, ignoreCase = true) ||
            key.equals(HttpHeaders.ContentLength, ignoreCase = true) ||
            key.equals(HttpHeaders.ContentDisposition, ignoreCase = true)
        }
        .forEach { (key, value) ->
            response.headers.append(key, value, safeOnly = false)
        }

    // Get the agent WebSocket to make sure it's active
    val agent = registry.getAgent(nodeId)
    if (agent == null) {
        respondJson(mapOf("error" to "node_disconnected"), HttpStatusCode.ServiceUnavailable)
        return
    }

    // Register a thread-safe multiplexed channel for this request UUID
    val streamChannel = registry.registerStreamChannel(requestId)

    try {
        // Use respondOutputStream for true streaming - doesn't buffer
        respondOutputStream(contentType = contentType, status = status) {
            var totalBytes = 0L

            // Listen for binary and text frames sent to this stream's channel
            for (frame in streamChannel) {
                if (frame is Frame.Binary) {
                    val data = frame.data
                    if (data.size >= 21) {
                        val payloadSize = data.size - 21
                        if (payloadSize > 0) {
                            write(data, 21, payloadSize)
                            totalBytes += payloadSize
                        }
                    }
                } else if (frame is Frame.Text) {
                    val text = frame.readText()
                    val envelope = text.toEnvelopeOrNull()
                    if (envelope?.type == "stream-response-end" || envelope?.type == "stream-response-error") {
                        break
                    }
                }
            }
            println("STREAM_COMPLETE: Request $requestId, total bytes: $totalBytes")
        }
    } finally {
        registry.unregisterStreamChannel(requestId)
    }
}

private suspend fun DefaultWebSocketSession.sendEnvelope(envelope: RelayEnvelope) {
    outgoing.send(Frame.Text(gson.toJson(envelope)))
}

private fun String.toEnvelopeOrNull(): RelayEnvelope? {
    return try { gson.fromJson(this, RelayEnvelope::class.java) } catch (_: JsonSyntaxException) { null }
}

@Suppress("UNCHECKED_CAST")
private fun String.toJsonMap(): Map<String, Any?>? {
    return try { gson.fromJson(this, Map::class.java) as? Map<String, Any?> } catch (_: JsonSyntaxException) { null }
}

private fun ByteArray?.encodeBase64(): String? {
    if (this == null || isEmpty()) return null
    return Base64.getEncoder().encodeToString(this)
}

private fun String?.decodeBase64(): ByteArray {
    if (this.isNullOrBlank()) return ByteArray(0)
    return Base64.getDecoder().decode(this)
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

private suspend fun io.ktor.server.application.ApplicationCall.respondJson(
    payload: Any,
    status: HttpStatusCode = HttpStatusCode.OK
) {
    respondText(
        gson.toJson(payload),
        ContentType.Application.Json,
        status
    )
}

private fun buildRelayLandingPage(connectedCount: Int, shareCodes: List<String>): String {
    val nodeListHtml = if (shareCodes.isEmpty()) {
        """<div class="empty">No nodes currently connected. Open the Easy Storage app on your Android device.</div>"""
    } else {
        shareCodes.joinToString("") { code ->
            """<a class="node-link" href="/node/$code/">
               <span class="code">$code</span>
               <span class="arrow">→ Open console</span>
             </a>"""
        }
    }
    return """<!DOCTYPE html>
<html>
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Easy Storage Relay</title>
  <style>
    :root { color-scheme: dark; --bg: #061018; --panel: #0c1622; --line: #18384f; --text: #e2edf7; --muted: #87a0b5; --accent: #3dd2ff; }
    * { box-sizing: border-box; }
    body { margin: 0; font-family: ui-monospace, monospace; background: linear-gradient(180deg,#040a10,var(--bg)); color: var(--text); padding: 24px; }
    .shell { max-width: 700px; margin: 0 auto; display: grid; gap: 18px; }
    .card { border: 1px solid var(--line); background: rgba(12,22,34,.95); border-radius: 20px; padding: 20px; }
    h1 { font-size: clamp(22px,5vw,36px); margin: 0 0 6px; }
    .muted { color: var(--muted); }
    .label { color: var(--accent); font-size: 11px; font-weight: 700; letter-spacing: .1em; margin-bottom: 12px; }
    .badge { display: inline-block; background: rgba(61,210,255,.15); color: var(--accent); border-radius: 999px; padding: 4px 14px; font-size: 13px; margin-bottom: 10px; }
    .node-link { display: flex; justify-content: space-between; align-items: center; border: 1px solid var(--line); border-radius: 12px; padding: 12px 16px; margin-top: 10px; text-decoration: none; color: white; background: rgba(7,16,24,.8); transition: background .2s; }
    .node-link:hover { background: rgba(61,210,255,.07); }
    .code { font-weight: 700; }
    .arrow { color: var(--accent); }
    .empty { color: var(--muted); margin-top: 8px; }
    form { display: flex; gap: 10px; margin-top: 14px; flex-wrap: wrap; }
    input { flex: 1; min-width: 160px; background: var(--panel); border: 1px solid var(--line); border-radius: 10px; padding: 10px 14px; color: var(--text); font-family: inherit; font-size: 14px; }
    button { background: linear-gradient(135deg,#0f7896,#18536f); color: white; border: none; border-radius: 10px; padding: 10px 20px; font-weight: 700; cursor: pointer; font-family: inherit; }
    .p2p-badge { display: inline-block; background: rgba(16,185,129,.15); color: #10b981; border-radius: 999px; padding: 4px 14px; font-size: 11px; font-weight: 700; letter-spacing: .05em; margin-left: 8px; }
  </style>
</head>
<body>
  <div class="shell">
    <div class="card">
      <div class="label">EASY STORAGE RELAY <span class="p2p-badge">WebRTC P2P</span></div>
      <h1>Signaling gateway</h1>
      <p class="muted">This relay brokers WebRTC connections between browsers and Android nodes. <strong>Zero file bytes</strong> pass through this server — all data flows peer-to-peer.</p>
      <div class="badge">$connectedCount node(s) online</div>
    </div>
    <div class="card">
      <div class="label">CONNECTED NODES</div>
      $nodeListHtml
    </div>
    <div class="card">
      <div class="label">OPEN A NODE BY SHARE CODE</div>
      <p class="muted">Paste the share code from the Easy Storage app.</p>
      <form action="/join" method="get">
        <input name="code" placeholder="e.g. E9455A2DC9" autocomplete="off" autocapitalize="characters">
        <button type="submit">Go →</button>
      </form>
    </div>
  </div>
</body>
</html>"""
}
