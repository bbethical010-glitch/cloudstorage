package com.pratham.cloudstorage.relay

import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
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
import io.ktor.server.netty.NettyApplicationCall
import io.ktor.server.response.*
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.http.*
import io.ktor.websocket.*
import io.ktor.server.websocket.*
import io.ktor.server.http.content.*
import java.time.Duration
import java.security.KeyFactory
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.channels.ChannelResult
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedSendChannelException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable

// ──────────────────────────────────────────────────────────────────────────────
// Enablit Relay — WebRTC Signaling + API Fallback Relay
// ──────────────────────────────────────────────────────────────────────────────

private val gson = Gson()
private const val AGENT_NODE_ID_PATTERN = "[A-F0-9]{64}"
private val NODE_ID_REGEX = Regex(AGENT_NODE_ID_PATTERN)
private const val AGENT_CHALLENGE_TTL_MILLIS = 30_000L
/** Frames queued for a phone that does not pace its downloads (app versions before flow control). */
private const val STREAM_UNPACED_FRAMES = 8
internal const val STREAM_MAX_PAYLOAD_BYTES = 256 * 1024
/** One upload request. Downloads have no total limit: they pass through and are never collected here. */
private const val STREAM_MAX_UPLOAD_BYTES = 50L * 1024 * 1024
/** How much of one download may be on its way from the phone or waiting here, without the browser having taken it. */
private const val STREAM_WINDOW_BYTES = 1024L * 1024
private const val STREAM_MIN_WINDOW_BYTES = 64L * 1024
/**
 * Shared by the downloads running from one phone at once. The phone's WebSocket library closes the whole connection
 * when 16 MiB wait to be sent, so many small windows must not add up to that. It is also the most [UploadPacer] ever
 * lets the phone have on its way, however fast its upload is.
 */
internal const val STREAM_WINDOW_BUDGET_BYTES = 2L * 1024 * 1024
/** With the budget above, windows plus one 64 KiB overshoot each stay near 11 MiB at most. */
private const val STREAM_MAX_DOWNLOADS_PER_PHONE = 32
/** Keeps a phone from filling the relay's memory with tiny frames that stay within the window. */
internal const val STREAM_WINDOW_FRAMES = 8 * 1024
private const val STREAM_BACKPRESSURE_TIMEOUT_MILLIS = 10_000L
/** A browser that takes nothing for this long has gone away. Proxies in front of the relay pause for well over 10 s. */
private const val RESPONSE_STALL_TIMEOUT_SECONDS = 120
private const val STREAM_IDLE_TIMEOUT_MILLIS = 30_000L

private class StreamProtocolException(message: String) : Exception(message)

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8787
    println("RELAY_BOOT: Enablit Relay starting on 0.0.0.0:$port")
    
    relayServer("0.0.0.0", port).start(wait = true)
}

internal fun relayServer(host: String, port: Int) = embeddedServer(Netty, host = host, port = port, configure = {
    // Netty's default of 10 s cut off every download whose reader paused for longer than that.
    responseWriteTimeoutSeconds = RESPONSE_STALL_TIMEOUT_SECONDS
}) {
    relayModule()
}

fun Application.relayModule() {
    relayModule(fetchTurnCredentials = ::fetchMeteredTurnCredentials)
}

internal fun Application.relayModule(
    fetchTurnCredentials: suspend () -> String,
    sessionValidationTimeoutMillis: Long = 5_000L,
    relayConfig: RelayConfig? = null,
    controlLink: ControlPlaneLink? = null
) {
    require(sessionValidationTimeoutMillis > 0)
    val config = relayConfig ?: RelayConfig.fromEnvironment()
    val metrics = RelayMetrics()
    DurableRegistry.configure(config, metrics)
    install(IgnoreTrailingSlash)
    install(ForwardedHeaders)
    install(XForwardedHeaders)
    install(StatusPages) {
        exception<Throwable> { call, cause ->
            if (cause is CancellationException) throw cause
            println("EXCEPTION: ${cause::class.simpleName ?: "UnknownError"}")
            // respondJson, not respond(map): the relay installs no content negotiation, so a map can't be sent
            // and Ktor would answer an empty 406 instead.
            call.respondJson(
                mapOf(
                    "error" to (cause::class.simpleName ?: "UnknownError"),
                    "message" to "An unexpected error occurred",
                    "path" to call.request.path()
                ),
                HttpStatusCode.InternalServerError
            )
        }
        // No status(404/405) pages here: they also caught the phone's own 404/405 answers passing through and, being
        // unsendable maps, turned them into empty 406s (an older app's missing route, "not found", "not in the
        // Bin" all arrived as 406). The relay's own not-found answers already use respondJson.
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
        allowHeader("X-Session-Token")
        allowHeader("X-Share-Access")
        allowHeader("X-Storage-Context")
        allowHeader("X-Offline-Fingerprint")
        allowHeader("X-Target-Path")
        allowHeader("X-Batch-Id")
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

    intercept(io.ktor.server.application.ApplicationCallPipeline.Plugins) { RelayWebSafety.apply(call) }

    val registry = SignalingRegistry(config, metrics)
    val control = controlLink ?: ControlPlaneLink(config.controlApi)
    control.start(this)

    fun readinessReasons(): List<String> = buildList {
        if (config.requireTurn && !config.turnConfigured) add("turn_not_configured")
        if (!DurableRegistry.persistenceHealthy()) add("registry_persistence_unavailable")
    }

    routing {
        // 1. HEALTH CHECK MUST BE AT THE VERY TOP
        get("/health") {
            call.respondText("OK", status = HttpStatusCode.OK)
        }

        get("/health/live") {
            call.respondJson(mapOf("status" to "live", "timestamp" to System.currentTimeMillis()))
        }

        get("/health/ready") {
            val reasons = readinessReasons()
            call.respondJson(
                mapOf(
                    "status" to if (reasons.isEmpty()) "ready" else "degraded",
                    "ready" to reasons.isEmpty(),
                    "reasons" to reasons,
                    "topology" to config.topology
                ),
                if (reasons.isEmpty()) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable
            )
        }

        get("/api/health") {
            call.respondText("ok", status = HttpStatusCode.OK)
        }

        get("/api/relay/status") {
            val reasons = readinessReasons()
            call.respondJson(mapOf(
                "status" to if (reasons.isEmpty()) "ready" else "degraded",
                "ready" to reasons.isEmpty(),
                "degradedReasons" to reasons,
                "topology" to config.topology,
                "connectedNodes" to registry.connectedAgentCount(),
                "connectedBrowsers" to registry.connectedBrowserCount(),
                "pendingRequests" to registry.pendingRequestCount(),
                "activeStreams" to registry.activeStreamCount(),
                "timestamp" to System.currentTimeMillis()
            ))
        }

        get("/metrics") {
            call.respondText(
                metrics.render(
                    connectedAgents = registry.connectedAgentCount(),
                    connectedBrowsers = registry.connectedBrowserCount(),
                    pendingRequests = registry.pendingRequestCount(),
                    activeStreams = registry.activeStreamCount(),
                    persistenceHealthy = DurableRegistry.persistenceHealthy(),
                    turnConfigured = config.turnConfigured
                ),
                ContentType.Text.Plain
            )
        }

        // 2. STATIC ASSETS SECOND
        staticResources("/assets", "static/assets") {
            // Their names carry a hash of their content, so a browser never has to ask for the same one twice.
            cacheControl { listOf(ImmutableAsset) }
        }
        get("/") { RelayWebSafety.respondConsole(call) }
        get("/favicon.svg") { RelayWebSafety.respondIcon(call) }

        get("/nodes") {
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respondText(buildRelayLandingPage(), ContentType.Text.Html)
        }

        // ── 1. WebSockets & Signaling (High Priority) ─────────────────────────
        
        webSocket("/agent/connect") {
            val requestedNodeId = (call.request.queryParameters["nodeId"]
                ?: call.request.queryParameters["shareCode"])
                ?.trim()?.uppercase().orEmpty()
            if (!requestedNodeId.matches(Regex(AGENT_NODE_ID_PATTERN))) {
                close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Invalid node identity"))
                return@webSocket
            }

            val challenge = AgentChallenge(
                challengeId = UUID.randomUUID().toString(),
                nonce = randomNonce(),
                nodeId = requestedNodeId,
                relayOrigin = config.relayOrigin,
                expiresAt = System.currentTimeMillis() + AGENT_CHALLENGE_TTL_MILLIS
            )
            send(Frame.Text(gson.toJson(challenge)))

            val pingJob = launch {
                while (isActive) {
                    delay(25_000)
                    try { send(Frame.Ping(ByteArray(0))) } catch (_: Exception) { break }
                }
            }

            var authenticatedAgent: AgentConnection? = null
            try {
                val authFrame = withTimeout(AGENT_CHALLENGE_TTL_MILLIS) {
                    incoming.receiveCatching().getOrNull()
                }
                val auth = (authFrame as? Frame.Text)?.readText()?.toAgentAuthOrNull()
                val publicKey = auth?.let { verifyAgentAuth(challenge, it) }
                if (publicKey == null) {
                    close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Agent authentication failed"))
                    return@webSocket
                }

                authenticatedAgent = try {
                    registry.registerAgent(requestedNodeId, this)
                } catch (_: RelayCapacityExceeded) {
                    close(CloseReason(CloseReason.Codes.TRY_AGAIN_LATER, "relay_capacity"))
                    return@webSocket
                }
                control.nodeOnline(requestedNodeId)
                send(Frame.Text(gson.toJson(mapOf(
                    "type" to "connected",
                    "shareCode" to requestedNodeId,
                    "iceServers" to config.mintedIceServers(requestedNodeId)
                ))))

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
                                    registry.forwardToStreamChannel(authenticatedAgent, uuid, frame)
                                }
                            }
                        }
                        is Frame.Text -> {
                            val text = frame.readText()
                            val envelope = text.toEnvelopeOrNull()
                            val requestId = envelope?.requestId

                            // Forward stream management/text frames if there's an active stream channel registered
                            if (envelope?.type != "stream-response-start" &&
                                requestId != null && registry.forwardToStreamChannel(authenticatedAgent, requestId, frame)) {
                                continue
                            }

                            if (envelope?.type == "response" || envelope?.type == "stream-response" || envelope?.type == "stream-response-start") {
                                val finalEnvelope = if (envelope.type == "stream-response-start") {
                                    envelope.copy(isStreaming = true)
                                } else {
                                    envelope
                                }
                                registry.completeResponse(authenticatedAgent, finalEnvelope)
                                continue
                            }

                            val msg = text.toJsonMap() ?: continue
                            when (msg["type"]) {
                                "signal" -> {
                                    val browserId = msg["browserId"] as? String
                                    if (browserId != null) registry.forwardToBrowser(requestedNodeId, browserId, text)
                                    else registry.forwardToAllBrowsers(requestedNodeId, text)
                                }
                                "heartbeat" -> {
                                    // Parse optional stats from heartbeat payload
                                    val used = (msg["storageUsedBytes"] as? Number)?.toLong()
                                    val total = (msg["storageTotalBytes"] as? Number)?.toLong()
                                    val isPublicFlag = when (val v = msg["isPublic"]) {
                                        is Boolean -> v
                                        is String -> v.equals("true", ignoreCase = true)
                                        else -> null
                                    }
                                    DurableRegistry.updateHeartbeat(requestedNodeId, used, total, isPublicFlag)
                                }
                                "connected", "register" -> {
                                    // register without stats
                                    DurableRegistry.updateHeartbeat(requestedNodeId)
                                }
                            }
                        }
                        else -> {}
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                println("WS_DISCONNECTED: ${e.javaClass.simpleName ?: "unknown"}")
            } finally {
                pingJob.cancel()
                authenticatedAgent?.let {
                    registry.unregisterAgent(it)
                    // A replacement connection for the same node keeps it online.
                    if (registry.getAgent(requestedNodeId) == null) control.nodeOffline(requestedNodeId)
                }
            }
        }

        webSocket("/signal/{shareCode}") {
            val shareCode = call.parameters["shareCode"]?.trim()?.uppercase().orEmpty()
            if (!NODE_ID_REGEX.matches(shareCode)) {
                close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Invalid node identity"))
                return@webSocket
            }
            control.denial(shareCode, "")?.let { denial ->
                close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, denial.error))
                return@webSocket
            }

            val browserId = java.util.UUID.randomUUID().toString()
            if (!registry.registerBrowser(shareCode, browserId, this)) {
                close(CloseReason(CloseReason.Codes.TRY_AGAIN_LATER, "relay_capacity"))
                return@webSocket
            }

            send(Frame.Text(gson.toJson(mapOf(
                "type" to "status",
                "agentOnline" to registry.isAgentHealthy(shareCode),
                "browserId" to browserId,
                // Browser signaling is intentionally public for share links. Only
                // publish STUN here; the authenticated /api/turn-credentials route
                // is the browser's source for TURN credentials.
                "iceServers" to config.publicIceServers
            ))))

            try {
                for (frame in incoming) {
                    if (frame is Frame.Text) {
                        val text = frame.readText()
                        val msg = text.toJsonMap() ?: continue
                        if (msg["type"] == "signal") {
                            val enriched = msg.toMutableMap()
                            enriched["browserId"] = browserId
                            // The phone's tunnel outlives any one TURN credential: hand it fresh ones
                            // with each offer. This goes only to the agent socket, never to the browser.
                            if (config.turnSecret != null && (msg["signal"] as? Map<*, *>)?.get("type") == "offer") {
                                enriched["iceServers"] = config.mintedIceServers(shareCode)
                            }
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
                if (!NODE_ID_REGEX.matches(sc)) {
                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_node_id"))
                    return@get
                }
                val isOnline = registry.isAgentHealthy(sc)
                // Log only on changes or if offline to avoid too much spam, but enough to debug
                if (!isOnline) {
                    println("Relay Status: node offline")
                }
                call.respondJson(mapOf("online" to isOnline))
            }

            get("/debug/registry") {
                val agent = call.requireNodeSession(registry, setOf("OWNER"), sessionValidationTimeoutMillis)
                    ?: return@get
                call.respondJson(mapOf(
                    "nodes" to listOf(agent.shareCode),
                    "total" to 1,
                    "timestamp" to System.currentTimeMillis()
                ))
            }

            // TURN credentials endpoint
            get("/turn-credentials") {
                val agent = call.requireNodeSession(registry, SESSION_ROLES, sessionValidationTimeoutMillis) ?: return@get
                try {
                    val credentials = if (config.turnSecret != null) {
                        gson.toJson(config.mintedIceServers(agent.shareCode))
                    } else if (config.staticTurnConfigured) {
                        gson.toJson(config.iceServers)
                    } else {
                        fetchTurnCredentials()
                    }
                    call.respondText(validateTurnCredentialsJson(credentials), ContentType.Application.Json)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: TurnCredentialsUnavailable) {
                    metrics.providerFailure()
                    call.respondJson(mapOf("error" to e.errorCode), e.status)
                } catch (e: Exception) {
                    // Provider exceptions can contain the API-key-bearing URL.
                    metrics.providerFailure()
                    call.respondJson(mapOf("error" to "turn_provider_unavailable"), HttpStatusCode.BadGateway)
                }
            }

            // Sessions are node-local: never fan a bearer token out across the registry.
            get("/nodes") {
                val agent = call.requireNodeSession(registry, setOf("MANAGER", "OWNER"), sessionValidationTimeoutMillis)
                    ?: return@get
                val record = DurableRegistry.getRecord(agent.shareCode)
                call.respondJson(mapOf("nodes" to listOf(mapOf(
                    "id" to agent.shareCode,
                    "lastSeen" to (record?.lastHeartbeat ?: 0L),
                    "storageUsedBytes" to (record?.storageUsedBytes ?: 0L),
                    "storageTotalBytes" to (record?.storageTotalBytes ?: 0L),
                    "isPublic" to (record?.isPublic ?: false),
                    "isOnline" to registry.isAgentHealthy(agent.shareCode)
                ))))
            }

            post("/nodes/{nodeId}/wake") {
                val adminToken = System.getenv("ADMIN_TOKEN") ?: ""
                val provided = call.request.headers["X-Admin-Token"]?.trim() ?: ""
                if (!adminTokenMatches(adminToken, provided)) {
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
                get { call.proxyApiRequest(registry, config, metrics, control) }
                post { call.proxyApiRequest(registry, config, metrics, control) }
                put { call.proxyApiRequest(registry, config, metrics, control) }
                delete { call.proxyApiRequest(registry, config, metrics, control) }
                head { call.proxyApiRequest(registry, config, metrics, control) }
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

        // ── 4. Everything else (Lowest Priority) ────────────────────────────────

        get("{...}") { RelayWebSafety.respondNotFound(call) }
    }
}

private object ImmutableAsset : CacheControl(null) {
    override fun toString() = "public, max-age=31536000, immutable"
}

private val SESSION_ROLES = setOf("VIEWER", "EDITOR", "MANAGER", "OWNER")

/** Validate only with the selected node; a public account-existence response is never proof. */
private suspend fun io.ktor.server.application.ApplicationCall.requireNodeSession(
    registry: SignalingRegistry,
    allowedRoles: Set<String>,
    timeoutMillis: Long
): AgentConnection? {
    response.header(HttpHeaders.CacheControl, "no-store")
    val token = request.headers.sessionTokenOrNull()
    if (token == null) {
        response.header(HttpHeaders.WWWAuthenticate, "Bearer")
        respondJson(mapOf("error" to "invalid_session_token"), HttpStatusCode.Unauthorized)
        return null
    }

    val nodeHeaders = request.headers.getAll("X-Node-Id").orEmpty()
    val nodeId = nodeHeaders.singleOrNull()?.trim()?.uppercase(Locale.ROOT)
    val queryNodes = request.queryParameters.getAll("nodeId")
    if (nodeId == null || !nodeId.matches(Regex("[A-Z0-9_-]{1,128}")) ||
        (queryNodes != null && (queryNodes.size != 1 || queryNodes.single().trim().uppercase(Locale.ROOT) != nodeId))) {
        respondJson(mapOf("error" to "invalid_node_id"), HttpStatusCode.BadRequest)
        return null
    }

    val agent = registry.getAgent(nodeId)
    if (agent == null || !registry.isAgentHealthy(nodeId)) {
        // Do not distinguish a previously registered private node from an unknown one.
        respondJson(mapOf("error" to "session_validation_unavailable"), HttpStatusCode.ServiceUnavailable)
        return null
    }

    val result = try {
        withTimeoutOrNull(timeoutMillis) {
            registry.forwardEnvelope(agent, RelayEnvelope(
                type = "request",
                requestId = UUID.randomUUID().toString(),
                method = "GET",
                path = "/api/auth/me",
                // Never forward caller-selected roles/peer IDs or credentials to other nodes.
                headers = mapOf(HttpHeaders.Authorization to "Bearer $token", "X-Session-Token" to token)
            ))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    if (result == null || registry.getAgent(nodeId) !== agent || !registry.isAgentHealthy(nodeId)) {
        respondJson(mapOf("error" to "session_validation_unavailable"), HttpStatusCode.ServiceUnavailable)
        return null
    }
    if (result.status in setOf(401, 403, 410)) {
        response.header(HttpHeaders.WWWAuthenticate, "Bearer")
        respondJson(mapOf("error" to "invalid_session_token"), HttpStatusCode.Unauthorized)
        return null
    }

    val role = result.validatedRoleOrNull()
    if (role == null) {
        respondJson(mapOf("error" to "invalid_session_validation_response"), HttpStatusCode.BadGateway)
        return null
    }
    if (role !in allowedRoles) {
        respondJson(mapOf("error" to "permission_denied"), HttpStatusCode.Forbidden)
        return null
    }
    // No positive cache: the next request must observe revocation/expiry/role changes at the node.
    return agent
}

private fun Headers.sessionTokenOrNull(): String? {
    val authorization = getAll(HttpHeaders.Authorization).orEmpty()
    val sessions = getAll("X-Session-Token").orEmpty()
    if (authorization.size > 1 || sessions.size > 1) return null
    val bearer = authorization.singleOrNull()?.let {
        Regex("Bearer ([^\\s]+)", RegexOption.IGNORE_CASE).matchEntire(it.trim())?.groupValues?.get(1)
            ?: return null
    }
    val session = sessions.singleOrNull()?.trim()
    if (bearer != null && session != null && bearer != session) return null
    val token = bearer ?: session ?: return null
    return token.takeIf { it.length in 1..4096 && it.all { char -> char in '!'..'~' && char != ',' } }
}

private fun RelayEnvelope.validatedRoleOrNull(): String? {
    if (type != "response" || status != 200 || error != null || isStreaming == true) return null
    val encoded = bodyBase64?.takeIf { it.length in 1..16_384 } ?: return null
    return try {
        val body = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(Base64.getDecoder().decode(encoded)))
        // Gson's JsonParser silently enables lenient syntax and collapses duplicate keys.
        // Read this security boundary strictly, including the entire document and UTF-8.
        JsonReader(java.io.StringReader(body.toString())).use { reader ->
            reader.isLenient = false
            reader.beginObject()
            val fields = mutableSetOf<String>()
            var role: String? = null
            var profile: String? = null
            var canBrowse = false
            while (reader.hasNext()) {
                val field = reader.nextName()
                if (!fields.add(field)) return null
                when (field) {
                    "role", "profileId" -> {
                        if (reader.peek() != JsonToken.STRING) return null
                        val value = reader.nextString()
                        if (field == "role") role = value else profile = value
                    }
                    "permissions" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            if (reader.peek() != JsonToken.STRING) return null
                            if (reader.nextString() == "BROWSE") canBrowse = true
                        }
                        reader.endArray()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            if (reader.peek() != JsonToken.END_DOCUMENT || role !in SESSION_ROLES || profile.isNullOrBlank() || !canBrowse) null else role
        }
    } catch (_: java.io.IOException) {
        null
    } catch (_: RuntimeException) {
        null
    }
}

private object DurableRegistry {
    private val lock = Any()
    private var store: NodeRegistryStore? = null

    fun configure(newConfig: RelayConfig, metrics: RelayMetrics) {
        synchronized(lock) {
            store?.close()
            store = NodeRegistryStore(newConfig, metrics)
        }
    }

    fun updateHeartbeat(nodeId: String, storageUsedBytes: Long? = null, storageTotalBytes: Long? = null, isPublic: Boolean? = null) {
        synchronized(lock) {
            store?.updateHeartbeat(nodeId, storageUsedBytes, storageTotalBytes, isPublic)
            store?.maintain()
        }
    }

    fun getRecord(nodeId: String): NodeRegistryStore.NodeRecord? = synchronized(lock) { store?.getRecord(nodeId) }
    fun persistenceHealthy(): Boolean = synchronized(lock) { store?.persistenceHealthy() == true }
}

private class SignalingRegistry(
    private val config: RelayConfig,
    private val metrics: RelayMetrics
) {
    private val agents = ConcurrentHashMap<String, AgentConnection>()
    private val browsers = ConcurrentHashMap<String, ConcurrentHashMap<String, DefaultWebSocketSession>>()
    private val pendingResponses = ConcurrentHashMap<String, PendingResponse>()
    private val activeStreams = ConcurrentHashMap<String, ActiveStream>()

    fun registerStream(requestId: String, agent: AgentConnection, admitted: Boolean = false): ActiveStream {
        if (!activeStreams.containsKey(requestId) && activeStreams.size >= config.maxActiveStreams) {
            metrics.capacityReject()
            throw RelayCapacityExceeded("active_streams")
        }
        val fromThisPhone = activeStreams.values.count { it.agent.session === agent.session } + 1
        if (fromThisPhone > STREAM_MAX_DOWNLOADS_PER_PHONE) {
            metrics.capacityReject()
            throw RelayCapacityExceeded("downloads_per_phone")
        }
        val window = (STREAM_WINDOW_BUDGET_BYTES / fromThisPhone).coerceIn(STREAM_MIN_WINDOW_BYTES, STREAM_WINDOW_BYTES)
        activeStreams.remove(requestId)?.close(StreamProtocolException("STREAM_REQUEST_REPLACED"))
        val stream = ActiveStream(requestId, agent, agent.pacer.open(requestId, window, admitted))
        activeStreams.put(requestId, stream)?.close(StreamProtocolException("STREAM_REQUEST_REPLACED"))
        return stream
    }

    fun unregisterStream(requestId: String) {
        activeStreams.remove(requestId)?.close()
    }

    /** The browser is gone or the stream failed: without this the phone would send the rest of the file to nobody. */
    suspend fun abortStream(stream: ActiveStream) {
        if (!activeStreams.remove(stream.requestId, stream)) return
        stream.close()
        tellAgentToStop(stream.agent, stream.requestId)
    }

    private suspend fun tellAgentToStop(agent: AgentConnection, requestId: String) {
        withContext(NonCancellable) {
            runCatching {
                withTimeout(STREAM_BACKPRESSURE_TIMEOUT_MILLIS) {
                    agent.sendEnvelope(RelayEnvelope(type = "stream-request-abort", requestId = requestId))
                }
            }
        }
    }

    fun getStream(requestId: String, agent: AgentConnection): ActiveStream? =
        activeStreams[requestId]?.takeIf { it.agent.session === agent.session }

    suspend fun forwardToStreamChannel(agent: AgentConnection?, requestId: String, frame: Frame): Boolean {
        val stream = activeStreams[requestId]
        if (stream == null || stream.agent.session !== agent?.session) return false

        try {
            when (frame) {
                is Frame.Binary -> {
                    stream.validateBinary(frame.data)?.let { throw StreamProtocolException(it) }
                }
                is Frame.Text -> {
                    val envelope = frame.readText().toEnvelopeOrNull()
                    when (envelope?.type) {
                        "stream-response-error" -> throw StreamProtocolException(envelope.error ?: "STREAM_RESPONSE_ERROR")
                        "stream-response-end" -> stream.validateComplete()?.let { throw StreamProtocolException(it) }
                        else -> return true // Nothing else belongs to a download; queueing it would only take memory.
                    }
                }
                else -> Unit
            }

            stream.enqueue(frame)
            // Bytes that arrived free room on the phone's upload. Not awaited: this loop also reads the phone's pings.
            if (frame is Frame.Binary) stream.agent.session.launch { runCatching { stream.agent.sendCredits() } }

            if (frame is Frame.Text && frame.readText().toEnvelopeOrNull()?.type == "stream-response-end") {
                stream.close()
            }
            return true
        } catch (error: Throwable) {
            if (activeStreams.remove(requestId, stream)) {
                // Never pass a CancellationException on: the response would end quietly instead of failing.
                stream.close(error as? StreamProtocolException ?: StreamProtocolException("STREAM_INTERRUPTED"))
                tellAgentToStop(stream.agent, requestId)
            }
            return false
        }
    }

    suspend fun registerAgent(shareCode: String, session: DefaultWebSocketSession): AgentConnection {
        val agent = AgentConnection(shareCode, session)
        val previous = synchronized(agents) {
            if (!agents.containsKey(shareCode) && agents.size >= minOf(config.maxAgents, config.maxAgentSockets)) {
                metrics.capacityReject()
                metrics.rejectConnection()
                throw RelayCapacityExceeded("agents")
            }
            agents.put(shareCode, agent)
        }
        previous?.session?.close(CloseReason(CloseReason.Codes.NORMAL, "Replaced by newer connection"))
        // Fix 4: Push "agent online" to all browsers waiting on this shareCode
        forwardToAllBrowsers(shareCode, """{"type":"status","agentOnline":true}""")
        return agent
    }
    suspend fun unregisterAgent(agent: AgentConnection) {
        val removed = agents.computeIfPresent(agent.shareCode) { _, existing -> if (existing.session === agent.session) null else existing }
        for ((requestId, pending) in pendingResponses.entries) {
            if (pending.agent.session === agent.session && pendingResponses.remove(requestId, pending)) {
                // A lost downstream connection is an HTTP gateway failure, not
                // cancellation of the browser's request (which left it unanswered).
                pending.deferred.complete(disconnectedResponse(requestId))
            }
        }
        for ((requestId, stream) in activeStreams.entries) {
            if (stream.agent.session === agent.session && activeStreams.remove(requestId, stream)) {
                stream.close(StreamProtocolException("NODE_DISCONNECTED"))
            }
        }
        // Fix 4: Push "agent offline" to all browsers if the agent was actually removed
        if (removed == null && !agents.containsKey(agent.shareCode)) {
            forwardToAllBrowsers(agent.shareCode, """{"type":"status","agentOnline":false}""")
        }
    }
    fun registerBrowser(shareCode: String, browserId: String, session: DefaultWebSocketSession): Boolean {
        synchronized(browsers) {
            val forNode = browsers.getOrPut(shareCode) { ConcurrentHashMap() }
            if (forNode.size >= config.maxBrowsersPerNode || connectedBrowserCount() >= config.maxBrowsers) {
                metrics.capacityReject()
                metrics.rejectConnection()
                return false
            }
            forNode[browserId] = session
            return true
        }
    }
    fun unregisterBrowser(shareCode: String, browserId: String) { browsers[shareCode]?.remove(browserId) }
    fun isAgentHealthy(shareCode: String): Boolean {
        val session = agents[shareCode]
        return session != null && session.session.isActive && !session.session.outgoing.isClosedForSend
    }
    fun connectedAgentCount(): Int = agents.size
    fun connectedBrowserCount(): Int = browsers.values.sumOf { it.size }
    fun pendingRequestCount(): Int = pendingResponses.size
    fun activeStreamCount(): Int = activeStreams.size
    fun connectedShareCodes(): List<String> = agents.keys().toList().sorted()
    fun getAgent(shareCode: String): AgentConnection? = agents[shareCode]
    fun isAgentConnectionCurrent(shareCode: String, agent: AgentConnection): Boolean =
        agents[shareCode]?.session === agent.session && isAgentHealthy(shareCode)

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
        addPending(requestId, PendingResponse(agent, deferred))

        return try {
            agent.sendEnvelope(request)
            withTimeoutOrNull(45_000) { deferred.await() }
        } catch (_: ClosedSendChannelException) {
            disconnectedResponse(requestId)
        } catch (_: java.io.IOException) {
            disconnectedResponse(requestId)
        } finally {
            pendingResponses.remove(requestId)
        }
    }

    suspend fun forwardStreamingEnvelope(
        agent: AgentConnection,
        request: RelayEnvelope,
        bodyChannel: ByteReadChannel,
        maxBytes: Long? = null
    ): RelayEnvelope? {
        val requestId = request.requestId ?: return null
        val deferred = CompletableDeferred<RelayEnvelope>()
        addPending(requestId, PendingResponse(agent, deferred))

        var ended = false
        return try {
            agent.sendEnvelope(request)
            val buffer = ByteArray(64 * 1024)
            var seqNum = 0
            var forwardedBytes = 0L
            while (true) {
                val bytesRead = bodyChannel.readAvailable(buffer, 0, buffer.size)
                if (bytesRead == -1) break
                if (bytesRead > 0) {
                    forwardedBytes += bytesRead
                    if (maxBytes != null && forwardedBytes > maxBytes) throw OfflineRelayBodyLimit()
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
            ended = true
            withTimeoutOrNull(20 * 60_000) { deferred.await() }
        } catch (error: Throwable) {
            if (!ended && maxBytes != null) withContext(NonCancellable) {
                withTimeoutOrNull(2_000) { runCatching { agent.sendEnvelope(RelayEnvelope(type = "stream-request-abort", requestId = requestId)) } }
            }
            throw error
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
        // Each download puts at least one piece on the phone's upload as soon as it starts; see UploadPacer.
        agent.pacer.startWaiting()
        val admitted = try {
            withTimeoutOrNull(PACE_ADMISSION_WAIT_MILLIS) { while (!agent.pacer.tryAdmit()) delay(50); true } ?: false
        } finally {
            agent.pacer.stopWaiting()
        }
        val stream = try {
            registerStream(requestId, agent, admitted)
        } catch (error: Throwable) {
            if (admitted) agent.pacer.cancelAdmission()
            throw error
        }
        try {
            addPending(requestId, PendingResponse(agent, deferred))
        } catch (error: Throwable) {
            unregisterStream(requestId)
            throw error
        }

        val startResponse = try {
            // Send the request envelope (headers only, no body for downloads)
            agent.sendEnvelope(request.copy(type = "streaming-request", flowWindowBytes = stream.lane.initialWindow))

            // Wait for the stream to start (first response with isStreaming=true)
            val startResponse = withTimeoutOrNull(45_000) { deferred.await() }
            startResponse
        } catch (e: Exception) {
            pendingResponses.remove(requestId)
            null
        }

        if (startResponse?.isStreaming != true) {
            unregisterStream(requestId)
        }
        return startResponse
    }

    fun completeResponse(agent: AgentConnection?, response: RelayEnvelope) {
        val requestId = response.requestId ?: return
        val pending = pendingResponses[requestId] ?: return
        if (pending.agent.session !== agent?.session) return
        if (response.isStreaming == true) {
            activeStreams[requestId]
                ?.takeIf { it.agent.session === agent?.session }
                ?.begin(response.headers.orEmpty()[HttpHeaders.ContentLength]?.toLongOrNull(), paced = response.flowControl == true)
        }
        if (pendingResponses.remove(requestId, pending)) {
            pending.deferred.complete(response)
        }
    }

    private fun addPending(requestId: String, pending: PendingResponse) {
        synchronized(pendingResponses) {
            if (pendingResponses.size >= minOf(config.maxPendingRequests, config.maxHttpRequests)) {
                metrics.capacityReject()
                throw RelayCapacityExceeded("pending_requests")
            }
            pendingResponses[requestId] = pending
        }
    }
}

private data class PendingResponse(
    val agent: AgentConnection,
    val deferred: CompletableDeferred<RelayEnvelope>
)

/**
 * One download on its way through. A phone that paces itself ([begin] with paced) sends only what the agent's
 * [UploadPacer] allows, so queueing its frames cannot block the agent's connection, which also carries every other
 * request to that phone. An older app version sends as fast as it can; it is held back by blocking that connection,
 * and only for a short while.
 */
private class ActiveStream(
    val requestId: String,
    val agent: AgentConnection,
    val lane: UploadPacer.Lane
) {
    private val channel = Channel<Frame>(Channel.UNLIMITED)
    private val unpacedSlots = Semaphore(STREAM_UNPACED_FRAMES)
    private var paced = false
    private var nextSequence = 0L
    private var totalBytes = 0L
    private var expectedBytes = -1L

    @Synchronized
    fun begin(expectedLength: Long?, paced: Boolean) {
        expectedBytes = expectedLength?.takeIf { it >= 0 } ?: -1L
        this.paced = paced
        // An app that ignores the window must not hold room meant for the phone's paced downloads.
        if (paced) agent.pacer.start(lane) else agent.pacer.close(lane)
    }

    fun close(cause: Throwable? = null) {
        agent.pacer.close(lane)
        channel.close(cause)
    }

    suspend fun receive(): ChannelResult<Frame> = channel.receiveCatching()

    suspend fun enqueue(frame: Frame) {
        if (!synchronized(this) { paced }) {
            withTimeoutOrNull(STREAM_BACKPRESSURE_TIMEOUT_MILLIS) { unpacedSlots.acquire(); true }
                ?: throw StreamProtocolException("STREAM_READER_TOO_SLOW")
        }
        if (channel.trySend(frame).isFailure) throw StreamProtocolException("STREAM_CLOSED")
    }

    /** Called once the browser side has taken [bytes]; tells a pacing phone how much more it may send. */
    suspend fun consumed(bytes: Int) {
        if (synchronized(this) { paced }) {
            agent.pacer.consumed(lane, bytes)
            agent.sendCredits()
        } else {
            unpacedSlots.release()
        }
    }

    @Synchronized
    fun validateBinary(data: ByteArray): String? {
        if (data.size < 21) return "STREAM_FRAME_MALFORMED"
        val buffer = java.nio.ByteBuffer.wrap(data)
        buffer.position(16)
        val type = buffer.get().toInt()
        val sequence = buffer.int.toLong() and 0xFFFFFFFFL
        if (type != 0) return "STREAM_FRAME_TYPE_UNSUPPORTED"
        if (data.size - 21 > STREAM_MAX_PAYLOAD_BYTES) return "STREAM_FRAME_TOO_LARGE"
        if (sequence != nextSequence) return "STREAM_SEQUENCE_MISMATCH"
        totalBytes += data.size - 21
        if (paced) agent.pacer.received(lane, data.size - 21)?.let { return it }
        if (expectedBytes >= 0 && totalBytes > expectedBytes) return "STREAM_LENGTH_EXCEEDED"
        nextSequence++
        return null
    }

    @Synchronized
    fun validateComplete(): String? = when {
        expectedBytes >= 0 && totalBytes != expectedBytes -> "STREAM_LENGTH_MISMATCH"
        else -> null
    }
}

private data class AgentConnection(
    val shareCode: String,
    val session: DefaultWebSocketSession,
    val sendMutex: Mutex = Mutex(),
    val pacer: UploadPacer = UploadPacer(STREAM_WINDOW_BUDGET_BYTES, STREAM_MAX_PAYLOAD_BYTES.toLong(), STREAM_WINDOW_FRAMES)
) {
    /** Sends whatever credit the phone's downloads may now have. */
    suspend fun sendCredits() {
        for ((requestId, bytes) in pacer.grants()) {
            sendEnvelope(RelayEnvelope(type = "stream-response-credit", requestId = requestId, creditBytes = bytes))
        }
    }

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

private data class AgentChallenge(
    val type: String = "agent_challenge",
    val challengeId: String,
    val nonce: String,
    val nodeId: String,
    val relayOrigin: String,
    val expiresAt: Long
)

private data class AgentAuth(
    val type: String,
    val challengeId: String,
    val nodeId: String,
    val publicKey: String,
    val signature: String
)

private fun randomNonce(): String {
    val bytes = ByteArray(32)
    SecureRandom().nextBytes(bytes)
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}

private fun String.toAgentAuthOrNull(): AgentAuth? {
    return try {
        val auth = gson.fromJson(this, AgentAuth::class.java)
        auth.takeIf {
            it.type == "agent_auth" &&
                it.challengeId.isNotBlank() &&
                it.nodeId.matches(Regex(AGENT_NODE_ID_PATTERN)) &&
                it.publicKey.length in 32..4096 &&
                it.signature.length in 32..4096
        }
    } catch (_: RuntimeException) {
        null
    }
}

private fun verifyAgentAuth(challenge: AgentChallenge, auth: AgentAuth): PublicKey? {
    if (System.currentTimeMillis() > challenge.expiresAt ||
        auth.challengeId != challenge.challengeId ||
        auth.nodeId != challenge.nodeId) return null

    return try {
        val publicKeyBytes = Base64.getUrlDecoder().decode(auth.publicKey)
        val publicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(publicKeyBytes))
        val expectedNodeId = MessageDigest.getInstance("SHA-256")
            .digest(publicKey.encoded)
            .joinToString("") { "%02X".format(Locale.US, it) }
        if (expectedNodeId != challenge.nodeId) return null

        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(publicKey)
        verifier.update(agentAuthCanonicalBytes(challenge))
        if (!verifier.verify(Base64.getUrlDecoder().decode(auth.signature))) null else publicKey
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun agentAuthCanonicalBytes(challenge: AgentChallenge): ByteArray =
    ("agent-auth-v1\n" +
        "nodeId=${challenge.nodeId}\n" +
        "challengeId=${challenge.challengeId}\n" +
        "nonce=${challenge.nonce}\n" +
        "relayOrigin=${challenge.relayOrigin}\n" +
        "expiresAt=${challenge.expiresAt}").toByteArray(Charsets.UTF_8)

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
    val isStreaming: Boolean? = null,  // Flag for streaming responses
    /** Offered to the phone with a download: how many bytes it may send ahead of "stream-response-credit". */
    val flowWindowBytes: Long? = null,
    /** The phone's answer in "stream-response-start": it will keep to the offered window. */
    val flowControl: Boolean? = null,
    val creditBytes: Long? = null
)
private class OfflineRelayBodyLimit : Exception()

private fun disconnectedResponse(requestId: String) = RelayEnvelope(type = "response", requestId = requestId, status = 502,
    headers = mapOf(HttpHeaders.ContentType to "application/json", HttpHeaders.CacheControl to "no-store"),
    bodyBase64 = """{"error":"NODE_DISCONNECTED"}""".toByteArray().encodeBase64())

private suspend fun io.ktor.server.application.ApplicationCall.proxyApiRequest(
    registry: SignalingRegistry,
    config: RelayConfig,
    metrics: RelayMetrics,
    control: ControlPlaneLink
) {
    if (request.path().startsWith("/api/offline/")) {
        // These selectors are scalar, including when HTTP combines repeated fields with commas.
        val ambiguousHeaders = listOf("X-Storage-Context", "X-Offline-Fingerprint", "Authorization", "X-Session-Token", "X-Node-Id")
            .any { name -> request.headers.getAll(name).orEmpty().let { values -> values.size > 1 || values.any { ',' in it } } }
        val nodes = request.headers.getAll("X-Node-Id").orEmpty() + request.queryParameters.getAll("nodeId").orEmpty()
        val ambiguousNode = request.queryParameters.getAll("nodeId").orEmpty().size > 1 ||
            nodes.map { it.trim().uppercase(Locale.ROOT) }.distinct().size > 1
        if (ambiguousHeaders || ambiguousNode) {
            respondJson(mapOf("error" to "AMBIGUOUS_OFFLINE_AUTHORITY"), HttpStatusCode.BadRequest)
            return
        }
    }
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

    // Operator blocklist and remote-access pause from the control backend (fails open).
    control.denial(nodeId, request.path())?.let { denial ->
        respondJson(mapOf("error" to denial.error), denial.status)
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

        println("PROXY_FAIL: offline record=${record != null}")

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
    metrics.request()
    val forwardedQuery = request.queryParameters.flattenEntries()
        .filterNot { (key, _) -> key.equals("nodeId", ignoreCase = true) }
        .formUrlEncode()
    val forwardedHeaders = request.headers.flattenEntries()
        .filterNot { (key, _) ->
            key.equals(HttpHeaders.Host, ignoreCase = true) ||
                key.equals("X-Node-Id", ignoreCase = true) ||
                RelayWebSafety.isAddressHeader(key) ||
                isHopByHopHeader(key)
        }
        .associate { (key, value) -> key to value }
        .plus("X-Forwarded-For" to RelayWebSafety.callerAddress(
            request.local.remoteAddress, request.headers["CF-Connecting-IP"], onRender = config.onRender
        ))

    val relayRequest = RelayEnvelope(
        type = "request",
        requestId = requestId,
        method = request.httpMethod.value,
        path = request.path(),
        query = forwardedQuery,
        headers = forwardedHeaders
    )

    // Determine if this request/response should use streaming
    val isOfflineFile = request.httpMethod == HttpMethod.Put && request.path().matches(Regex("^/api/offline/actions/[A-Za-z0-9_-]{1,128}/file$"))
    // A file added through a share link. Its sender has no account, so it is held to what the device itself allows for one.
    val isShareFile = request.httpMethod == HttpMethod.Post && request.path().matches(Regex("^/api/share/[A-Za-z0-9_-]{43}/upload$"))
    val singleFileMax = 25L * 1024 * 1024
    val tooLarge = when { isOfflineFile -> "OFFLINE_BODY_TOO_LARGE"; isShareFile -> "SHARE_BODY_TOO_LARGE"; else -> "STREAM_BODY_TOO_LARGE" }
    val isStreamingUpload = isOfflineFile || isShareFile || request.path().matches(
        Regex(".*/(upload_chunk|upload/archive|upload/archive/chunk|uploads/v1/[a-f0-9]{64}/chunk).*", RegexOption.IGNORE_CASE)
    )
    val streamMax = if (isOfflineFile || isShareFile) singleFileMax else STREAM_MAX_UPLOAD_BYTES
    if (isStreamingUpload && (request.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: 0) > streamMax) {
        respondJson(mapOf("error" to tooLarge), HttpStatusCode.PayloadTooLarge); return
    }
    val isLargeDownload = request.path().matches(Regex(".*/(download|download_folder|download_bulk|file-content|stream).*", RegexOption.IGNORE_CASE))
    val shouldStream = isLargeDownload || isStreamingUpload

    val relayResponse = try { if (isStreamingUpload) {
        // Upload streaming (already implemented)
        registry.forwardStreamingEnvelope(
            agent,
            relayRequest.copy(
                type = "stream-request-start",
                contentLength = request.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: -1L
            ),
            receiveChannel(), maxBytes = streamMax
        )
    } else if (shouldStream) {
        // Download streaming - request without body, expect streaming response
        registry.forwardStreamingRequest(
            agent,
            relayRequest.copy(isStreaming = true)
        )
    } else {
        // Standard request with Base64 body (small payloads only)
        if ((request.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: 0L) > config.maxBufferedRequestBytes) {
            metrics.requestBodyReject()
            respondJson(mapOf("error" to "REQUEST_BODY_TOO_LARGE"), HttpStatusCode.PayloadTooLarge); return
        }
        val requestBody = try {
            receiveChannel().readBounded(config.maxBufferedRequestBytes)
        } catch (_: BufferedRequestBodyLimit) {
            metrics.requestBodyReject()
            respondJson(mapOf("error" to "REQUEST_BODY_TOO_LARGE"), HttpStatusCode.PayloadTooLarge); return
        }
        registry.forwardEnvelope(agent, relayRequest.copy(bodyBase64 = requestBody.encodeBase64()))
    } } catch (_: OfflineRelayBodyLimit) {
        respondJson(mapOf("error" to if (isShareFile) tooLarge else "OFFLINE_BODY_TOO_LARGE"), HttpStatusCode.PayloadTooLarge); return
    } catch (error: RelayCapacityExceeded) {
        metrics.rejectRequest()
        respondJson(mapOf("error" to "RELAY_CAPACITY", "metric" to error.metric), HttpStatusCode.TooManyRequests); return
    }

    if (relayResponse == null) {
        metrics.timeout()
        println("PROXY_FAIL: timeout")
        respondJson(mapOf("error" to "NODE_UNREACHABLE"), HttpStatusCode.GatewayTimeout)
        return
    }

    if (relayResponse.status != null && relayResponse.status >= 400) {
        println("PROXY_FAIL: downstream status=${relayResponse.status}")
    }

    // Handle streaming response for downloads
    if (shouldStream && relayResponse.isStreaming == true) {
        respondStreamingRelayResponse(relayResponse, registry, requestId, nodeId, agent, metrics)
    } else {
        respondRelayResponse(relayResponse, config.maxInlineResponseBytes)
    }
}

private suspend fun io.ktor.server.application.ApplicationCall.respondRelayResponse(
    relayResponse: RelayEnvelope,
    maxInlineResponseBytes: Int
) {
    val status = relayResponse.status?.let(HttpStatusCode::fromValue) ?: HttpStatusCode.BadGateway
    relayResponse.headers.orEmpty()
        .filterNot { (key, _) ->
            isHopByHopHeader(key) || RelayWebSafety.isOwnHeader(key) || key.equals(HttpHeaders.ContentLength, ignoreCase = true)
        }
        .forEach { (key, value) ->
            response.headers.append(key, value, safeOnly = false)
        }

    val encodedBody = relayResponse.bodyBase64.orEmpty()
    if (encodedBody.length > (maxInlineResponseBytes * 4L / 3L + 4L)) {
        respondJson(mapOf("error" to "INLINE_RESPONSE_TOO_LARGE"), HttpStatusCode.BadGateway)
        return
    }
    val bodyBytes = encodedBody.decodeBase64()
    if (bodyBytes.size > maxInlineResponseBytes) {
        respondJson(mapOf("error" to "INLINE_RESPONSE_TOO_LARGE"), HttpStatusCode.BadGateway)
        return
    }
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
    nodeId: String,
    agent: AgentConnection,
    metrics: RelayMetrics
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
            key.equals(HttpHeaders.ContentDisposition, ignoreCase = true) ||
            // Lets a download that changes routes halfway tell that the rest is of the same file.
            key.equals("X-File-Version", ignoreCase = true)
        }
        .forEach { (key, value) ->
            response.headers.append(key, value, safeOnly = false)
        }

    // Keep the stream bound to the authenticated connection that handled the request.
    if (!registry.isAgentConnectionCurrent(nodeId, agent)) {
        respondJson(mapOf("error" to "node_disconnected"), HttpStatusCode.ServiceUnavailable)
        return
    }

    // The channel is registered before the request is sent. The Android node may
    // emit the first binary frame immediately after its stream-start response.
    val stream = registry.getStream(requestId, agent)
    if (stream == null) {
        respondJson(mapOf("error" to "STREAM_REGISTRATION_LOST"), HttpStatusCode.BadGateway)
        return
    }

    var finished = false
    try {
        // Not respondOutputStream: when its block throws it still closes the body normally, so a download that
        // failed halfway looked finished. See dropConnection below.
        respondBytesWriter(contentType = contentType, status = status) {
            var totalBytes = 0L

            // Listen for binary and text frames sent to this stream's bounded channel.
            while (true) {
                // Not withTimeout: its CancellationException would end the response quietly, as if it were complete.
                val result = withTimeoutOrNull(STREAM_IDLE_TIMEOUT_MILLIS) { stream.receive() }
                    ?: throw StreamProtocolException("STREAM_IDLE")
                if (result.isClosed) {
                    result.exceptionOrNull()?.let { throw it }
                    break
                }
                val frame = result.getOrNull() ?: break
                if (frame is Frame.Binary) {
                    val data = frame.data
                    val payloadSize = data.size - 21
                    if (data.size < 21 || payloadSize <= 0) {
                        throw StreamProtocolException("STREAM_FRAME_MALFORMED")
                    }
                    writeFully(data, 21, payloadSize)
                    flush()
                    totalBytes += payloadSize
                    stream.consumed(payloadSize)
                } else if (frame is Frame.Text) {
                    val text = frame.readText()
                    val envelope = text.toEnvelopeOrNull()
                    if (envelope?.type == "stream-response-end") {
                        finished = true
                        break
                    }
                }
            }
            println("STREAM_COMPLETE: total bytes=$totalBytes")
            metrics.addStreamedBytes(totalBytes)
        }
    } finally {
        if (finished) {
            registry.unregisterStream(requestId)
        } else {
            dropConnection()
            registry.abortStream(stream)
        }
    }
}

/** The status line is long gone, so closing the connection is the only way left to say "this download failed". Ktor would leave it hanging. */
private fun io.ktor.server.application.ApplicationCall.dropConnection() {
    val engineCall = (this as? RoutingApplicationCall)?.engineCall ?: this
    (engineCall as? NettyApplicationCall)?.context?.close()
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

private fun buildRelayLandingPage(): String {
    return """<!DOCTYPE html>
<html>
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Enablit Relay</title>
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
      <p class="muted">Connect to your Android storage node using its share code, then sign in. This gateway supports connection signaling and relayed file transfers. Private nodes are not listed publicly.</p>
    </div>
    <div class="card">
      <div class="label">OPEN A NODE BY SHARE CODE</div>
      <p class="muted">Paste the share code from the Enablit app.</p>
      <form action="/join" method="get">
        <input name="code" placeholder="e.g. E9455A2DC9" autocomplete="off" autocapitalize="characters">
        <button type="submit">Go →</button>
      </form>
    </div>
  </div>
</body>
</html>"""
}

/**
 * S18: admin-token check for operator routes. Constant-time (MessageDigest.isEqual) so response timing
 * does not reveal how much of a guessed token matched; a blank configured token never matches.
 */
internal fun adminTokenMatches(configured: String, provided: String): Boolean {
    if (configured.isBlank()) return false
    return java.security.MessageDigest.isEqual(configured.toByteArray(Charsets.UTF_8), provided.toByteArray(Charsets.UTF_8))
}
