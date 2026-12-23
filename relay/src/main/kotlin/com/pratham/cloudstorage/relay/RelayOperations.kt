package com.pratham.cloudstorage.relay

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.concurrent.atomic.AtomicLong

internal const val DEFAULT_RELAY_MAX_BUFFERED_REQUEST_BYTES = 4 * 1024 * 1024
internal const val MAX_RELAY_MAX_BUFFERED_REQUEST_BYTES = 4 * 1024 * 1024
internal const val DEFAULT_RELAY_MAX_INLINE_RESPONSE_BYTES = 1 * 1024 * 1024
internal const val MAX_RELAY_MAX_INLINE_RESPONSE_BYTES = 1 * 1024 * 1024
internal const val DEFAULT_RELAY_MAX_AGENTS = 100
internal const val MAX_RELAY_MAX_AGENTS = 1_000
internal const val DEFAULT_RELAY_MAX_BROWSERS_PER_NODE = 100
internal const val MAX_RELAY_MAX_BROWSERS_PER_NODE = 1_000
internal const val DEFAULT_RELAY_MAX_BROWSERS = 200
internal const val MAX_RELAY_MAX_BROWSERS = 2_000
internal const val DEFAULT_RELAY_MAX_AGENT_SOCKETS = 120
internal const val MAX_RELAY_MAX_AGENT_SOCKETS = 1_000
internal const val DEFAULT_RELAY_MAX_HTTP_REQUESTS = 32
internal const val MAX_RELAY_MAX_HTTP_REQUESTS = 256
internal const val DEFAULT_RELAY_MAX_PENDING_REQUESTS = 256
internal const val MAX_RELAY_MAX_PENDING_REQUESTS = 4_096
internal const val DEFAULT_RELAY_MAX_ACTIVE_STREAMS = 64
internal const val MAX_RELAY_MAX_ACTIVE_STREAMS = 512
internal const val DEFAULT_RELAY_MAX_REGISTRY_RECORDS = 10_000
internal const val MAX_RELAY_MAX_REGISTRY_RECORDS = 100_000
internal const val DEFAULT_RELAY_REGISTRY_TTL_MILLIS = 7L * 24 * 60 * 60 * 1_000
internal const val MAX_RELAY_REGISTRY_TTL_MILLIS = 30L * 24 * 60 * 60 * 1_000

private const val MAX_ICE_URL_BYTES = 2_048
private const val MAX_ICE_USERNAME_BYTES = 512
private const val MAX_ICE_CREDENTIAL_BYTES = 4_096
private const val MAX_METERED_API_KEY_BYTES = 4_096
private const val MAX_ICE_SERVERS_JSON_BYTES = 64 * 1024
private const val MAX_ICE_SERVERS = 16

internal val STUN_ICE_SERVERS: List<Map<String, String>> = listOf(
    mapOf("urls" to "stun:stun.l.google.com:19302"),
    mapOf("urls" to "stun:stun1.l.google.com:19302"),
    mapOf("urls" to "stun:stun.cloudflare.com:3478")
)

internal class RelayConfigurationException(message: String) : IllegalArgumentException(message)
internal class RelayCapacityExceeded(val metric: String) : Exception(metric)
internal class BufferedRequestBodyLimit : Exception()

/** Parse strict ICE JSON and flatten a WebRTC `urls` string array into entries. */
internal fun parseTurnCredentialsJson(raw: String): List<Map<String, String>> = parseIceServers(raw)

/** Validate a provider response while preserving its exact JSON representation for callers. */
internal fun validateTurnCredentialsJson(raw: String): String {
    parseIceServers(raw)
    return raw
}

private fun parseIceServers(raw: String): List<Map<String, String>> {
    if (raw.toByteArray(Charsets.UTF_8).size > MAX_ICE_SERVERS_JSON_BYTES) {
        throw RelayConfigurationException("TURN ICE JSON is too large")
    }

    val array = try {
        JsonReader(StringReader(raw)).use { reader ->
            reader.isLenient = false
            val element = JsonParser.parseReader(reader)
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw RelayConfigurationException("TURN ICE JSON has trailing data")
            }
            element
        }
    } catch (error: RelayConfigurationException) {
        throw error
    } catch (_: Exception) {
        throw RelayConfigurationException("TURN ICE JSON is invalid")
    }

    if (!array.isJsonArray) {
        throw RelayConfigurationException("TURN ICE JSON must be an array")
    }
    if (array.asJsonArray.size() > MAX_ICE_SERVERS) {
        throw RelayConfigurationException("TURN ICE JSON has too many servers")
    }

    val result = ArrayList<Map<String, String>>()
    array.asJsonArray.forEach { element ->
        if (!element.isJsonObject) {
            throw RelayConfigurationException("TURN ICE entries must be objects")
        }
        val objectValue = element.asJsonObject
        val urlElement = objectValue["urls"]
            ?: throw RelayConfigurationException("TURN ICE server URLs are missing")
        val urls = when {
            urlElement.isJsonPrimitive && urlElement.asJsonPrimitive.isString ->
                listOf(urlElement.asString)
            urlElement.isJsonArray -> urlElement.asJsonArray.map { url ->
                if (!url.isJsonPrimitive || !url.asJsonPrimitive.isString) {
                    throw RelayConfigurationException("TURN ICE server URLs must be strings")
                }
                url.asString
            }
            else -> throw RelayConfigurationException("TURN ICE server URLs must be strings")
        }
        if (urls.isEmpty()) {
            throw RelayConfigurationException("TURN ICE server URLs are missing")
        }

        val username = optionalIceString(objectValue["username"], "TURN ICE username", MAX_ICE_USERNAME_BYTES)
        val credential = optionalIceString(objectValue["credential"], "TURN ICE credential", MAX_ICE_CREDENTIAL_BYTES)
        if ((username == null) != (credential == null)) {
            throw RelayConfigurationException("TURN ICE credentials must be provided together")
        }

        urls.forEach { url ->
            val isTurn = validateIceUrl(url)
            if (isTurn && (username.isNullOrBlank() || credential.isNullOrBlank())) {
                throw RelayConfigurationException("TURN ICE credentials are missing")
            }
            if (!isTurn && (username != null || credential != null)) {
                throw RelayConfigurationException("STUN ICE entries cannot contain TURN credentials")
            }
            if (result.size >= MAX_ICE_SERVERS) {
                throw RelayConfigurationException("TURN ICE JSON has too many servers")
            }
            val entry = linkedMapOf("urls" to url)
            if (username != null) entry["username"] = username
            if (credential != null) entry["credential"] = credential
            result += entry
        }
    }
    return result
}

private fun optionalIceString(element: JsonElement?, label: String, maxBytes: Int): String? {
    if (element == null) return null
    if (!element.isJsonPrimitive || !element.asJsonPrimitive.isString) {
        throw RelayConfigurationException("$label must be a string")
    }
    val value = element.asString
    if (value.isBlank() || value.toByteArray(Charsets.UTF_8).size > maxBytes || value.any(::isForbiddenIceCharacter)) {
        throw RelayConfigurationException("$label is invalid")
    }
    return value
}

private fun isForbiddenIceCharacter(character: Char): Boolean =
    character.isWhitespace() || character.isISOControl()

/** True only for a well-formed `turn:`/`turns:` URL (same rules as configured ICE JSON). */
internal fun isValidTurnUrl(url: String): Boolean = try {
    validateIceUrl(url)
} catch (_: RelayConfigurationException) {
    false
}

private fun validateIceUrl(url: String): Boolean {
    if (url.isEmpty() || url.toByteArray(Charsets.UTF_8).size > MAX_ICE_URL_BYTES || url.any(::isForbiddenIceCharacter)) {
        throw RelayConfigurationException("TURN ICE URL is invalid")
    }

    val colon = url.indexOf(':')
    if (colon <= 0) throw RelayConfigurationException("TURN ICE URL is invalid")
    val scheme = url.substring(0, colon).lowercase()
    if (scheme !in setOf("stun", "stuns", "turn", "turns")) {
        throw RelayConfigurationException("TURN ICE URL is not an ICE URL")
    }
    val remainder = url.substring(colon + 1)
    if (remainder.isEmpty() || remainder.contains('#')) {
        throw RelayConfigurationException("TURN ICE URL is invalid")
    }
    val queryIndex = remainder.indexOf('?')
    val authority = if (queryIndex >= 0) remainder.substring(0, queryIndex) else remainder
    val query = if (queryIndex >= 0) remainder.substring(queryIndex + 1) else null
    if (authority.isEmpty() || authority.contains('@') || authority.contains('/') || authority.contains('?')) {
        throw RelayConfigurationException("TURN ICE URL is invalid")
    }

    if (query != null) {
        val transport = Regex("transport=(udp|tcp)", RegexOption.IGNORE_CASE).matchEntire(query)?.groupValues?.get(1)
            ?: throw RelayConfigurationException("TURN ICE transport is invalid")
        if (scheme == "stuns" || scheme == "turns") {
            if (!transport.equals("tcp", ignoreCase = true)) {
                throw RelayConfigurationException("TLS ICE URLs require TCP transport")
            }
        }
    }

    val host = parseIceAuthority(authority)
    if (host.isEmpty()) throw RelayConfigurationException("TURN ICE host is missing")
    return scheme == "turn" || scheme == "turns"
}

private fun parseIceAuthority(authority: String): String {
    if (authority.startsWith('[')) {
        val closing = authority.indexOf(']')
        if (closing <= 1) throw RelayConfigurationException("TURN ICE IPv6 host is invalid")
        val host = authority.substring(1, closing)
        if (!host.matches(Regex("[0-9A-Fa-f:.]+")) || !host.contains(':')) {
            throw RelayConfigurationException("TURN ICE IPv6 host is invalid")
        }
        validateIcePort(authority.substring(closing + 1), allowMissing = true)
        return host
    }

    if (authority.count { it == ':' } > 1) {
        throw RelayConfigurationException("TURN ICE IPv6 hosts must be bracketed")
    }
    val separator = authority.indexOf(':')
    val host = if (separator >= 0) authority.substring(0, separator) else authority
    if (host.length > 253 || !host.matches(Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)*"))) {
        throw RelayConfigurationException("TURN ICE host is invalid")
    }
    if (separator >= 0) validateIcePort(authority.substring(separator))
    return host
}

private fun validateIcePort(portPart: String, allowMissing: Boolean = false) {
    if (portPart.isEmpty() || !portPart.startsWith(':')) {
        if (portPart.isEmpty() && allowMissing) return
        throw RelayConfigurationException("TURN ICE port is invalid")
    }
    if (portPart.length == 1) {
        throw RelayConfigurationException("TURN ICE port is invalid")
    }
    val port = portPart.substring(1).toIntOrNull()
    if (port == null || port !in 1..65_535) {
        throw RelayConfigurationException("TURN ICE port is invalid")
    }
}

internal fun validateMeteredPair(appName: String, apiKey: String) {
    if (appName.isBlank() || apiKey.isBlank()) {
        throw RelayConfigurationException("Metered TURN configuration requires app name and API key")
    }
    if (!appName.matches(Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?"))) {
        throw RelayConfigurationException("Metered TURN app name is invalid")
    }
    if (apiKey.toByteArray(Charsets.UTF_8).size > MAX_METERED_API_KEY_BYTES || apiKey.any(::isForbiddenIceCharacter)) {
        throw RelayConfigurationException("Metered TURN API key is invalid")
    }
}

internal fun decodeUtf8Strict(bytes: ByteArray): String = try {
    Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
        .toString()
} catch (_: Exception) {
    throw RelayConfigurationException("TURN provider response is not valid UTF-8")
}

internal data class RelayConfig(
    val topology: String,
    val dataDir: File,
    val relayOrigin: String,
    val registryTtlMillis: Long,
    val maxRegistryRecords: Int,
    val maxAgents: Int,
    val maxBrowsers: Int,
    val maxAgentSockets: Int,
    val maxHttpRequests: Int,
    val maxBrowsersPerNode: Int,
    val maxPendingRequests: Int,
    val maxActiveStreams: Int,
    val maxBufferedRequestBytes: Int,
    val maxInlineResponseBytes: Int,
    val requireTurn: Boolean,
    val turnConfigured: Boolean,
    val iceServers: List<Map<String, String>>,
    /** Control backend link; null when CONTROL_API_BASE_URL / CONTROL_API_HMAC_SECRET are unset. */
    val controlApi: ControlApiConfig? = null,
    /** Self-hosted TURN with short-lived credentials; null when TURN_SHARED_SECRET / TURN_URLS are unset. */
    val turnSecret: TurnSecretConfig? = null,
    /** Render sets RENDER=true itself. Only there may CF-Connecting-IP be believed (see [RelayWebSafety.callerAddress]). */
    val onRender: Boolean = false
) {
    val persistenceFile: File get() = File(dataDir, "nodes_registry.json")
    val staticTurnConfigured: Boolean
        get() = iceServers.any { isTurnIceUrl(it["urls"].orEmpty()) }

    /**
     * ICE servers for one node, with fresh TURN credentials when a shared secret is configured.
     * Only for the node's own agent socket and its signed-in browsers, never public signaling.
     */
    fun mintedIceServers(nodeId: String, nowMillis: Long = System.currentTimeMillis()): List<Map<String, String>> =
        turnSecret?.let { TurnRestCredentials.iceServers(it, nodeId, nowMillis, publicIceServers) } ?: iceServers

    /** ICE data safe to include in the public browser signaling status message. */
    val publicIceServers: List<Map<String, String>>
        get() = iceServers.filterNot { isTurnIceUrl(it["urls"].orEmpty()) }
            .ifEmpty { STUN_ICE_SERVERS }

    override fun toString(): String =
        "RelayConfig(" +
            "topology='$topology', dataDir=$dataDir, relayOrigin='$relayOrigin', " +
            "registryTtlMillis=$registryTtlMillis, maxRegistryRecords=$maxRegistryRecords, " +
            "maxAgents=$maxAgents, maxBrowsers=$maxBrowsers, maxAgentSockets=$maxAgentSockets, " +
            "maxHttpRequests=$maxHttpRequests, maxBrowsersPerNode=$maxBrowsersPerNode, " +
            "maxPendingRequests=$maxPendingRequests, maxActiveStreams=$maxActiveStreams, " +
            "maxBufferedRequestBytes=$maxBufferedRequestBytes, maxInlineResponseBytes=$maxInlineResponseBytes, " +
            "requireTurn=$requireTurn, turnConfigured=$turnConfigured, " +
            "iceServers=${redactedIceServers()}, controlApi=$controlApi, turnSecret=$turnSecret)"

    private fun redactedIceServers(): List<Map<String, String>> = iceServers.map { server ->
        server.mapValues { (key, value) ->
            if (key == "username" || key == "credential") "<redacted>" else value
        }
    }

    companion object {
        fun fromEnvironment(): RelayConfig = fromEnvironment(System.getenv())

        internal fun fromEnvironment(environment: Map<String, String>): RelayConfig {
            val topology = env(environment, "RELAY_TOPOLOGY", "single-instance")
            if (topology != "single-instance") {
                throw RelayConfigurationException("Only the single-instance relay topology is supported")
            }

            val dataDir = File(env(environment, "RELAY_DATA_DIR", "./relay-data")).absoluteFile
            val configuredIce = environment["TURN_ICE_SERVERS_JSON"]?.trim().orEmpty()
            val iceServers = if (configuredIce.isBlank()) STUN_ICE_SERVERS else parseIceServers(configuredIce)
            val appName = environment["METERED_APP_NAME"]?.trim().orEmpty()
            val apiKey = environment["METERED_API_KEY"]?.trim().orEmpty()
            val meteredConfigured = appName.isNotBlank() || apiKey.isNotBlank()
            if (meteredConfigured) validateMeteredPair(appName, apiKey)
            val turnSecret = parseTurnSecretConfig(
                environment,
                boundedLong(
                    environment,
                    "TURN_CREDENTIAL_TTL_SECONDS",
                    DEFAULT_TURN_CREDENTIAL_TTL_SECONDS,
                    MIN_TURN_CREDENTIAL_TTL_SECONDS,
                    MAX_TURN_CREDENTIAL_TTL_SECONDS
                )
            )
            val turnConfigured = turnSecret != null || meteredConfigured || iceServers.any { isTurnIceUrl(it["urls"].orEmpty()) }
            val controlApi = parseControlApi(environment)

            return RelayConfig(
                topology = topology,
                dataDir = dataDir,
                relayOrigin = env(environment, "RELAY_ORIGIN", "easy-storage-relay"),
                registryTtlMillis = boundedLong(environment, "RELAY_REGISTRY_TTL_MILLIS", DEFAULT_RELAY_REGISTRY_TTL_MILLIS, 1, MAX_RELAY_REGISTRY_TTL_MILLIS),
                maxRegistryRecords = boundedInt(environment, "RELAY_MAX_REGISTRY_RECORDS", DEFAULT_RELAY_MAX_REGISTRY_RECORDS, 1, MAX_RELAY_MAX_REGISTRY_RECORDS),
                maxAgents = boundedInt(environment, "RELAY_MAX_AGENTS", DEFAULT_RELAY_MAX_AGENTS, 1, MAX_RELAY_MAX_AGENTS),
                maxBrowsers = boundedInt(environment, "RELAY_MAX_BROWSERS", DEFAULT_RELAY_MAX_BROWSERS, 1, MAX_RELAY_MAX_BROWSERS),
                maxAgentSockets = boundedInt(environment, "RELAY_MAX_AGENT_SOCKETS", DEFAULT_RELAY_MAX_AGENT_SOCKETS, 1, MAX_RELAY_MAX_AGENT_SOCKETS),
                maxHttpRequests = boundedInt(environment, "RELAY_MAX_HTTP_REQUESTS", DEFAULT_RELAY_MAX_HTTP_REQUESTS, 1, MAX_RELAY_MAX_HTTP_REQUESTS),
                maxBrowsersPerNode = boundedInt(environment, "RELAY_MAX_BROWSERS_PER_NODE", DEFAULT_RELAY_MAX_BROWSERS_PER_NODE, 1, MAX_RELAY_MAX_BROWSERS_PER_NODE),
                maxPendingRequests = boundedInt(environment, "RELAY_MAX_PENDING_REQUESTS", DEFAULT_RELAY_MAX_PENDING_REQUESTS, 1, MAX_RELAY_MAX_PENDING_REQUESTS),
                maxActiveStreams = boundedInt(environment, "RELAY_MAX_ACTIVE_STREAMS", DEFAULT_RELAY_MAX_ACTIVE_STREAMS, 1, MAX_RELAY_MAX_ACTIVE_STREAMS),
                maxBufferedRequestBytes = boundedInt(environment, "RELAY_MAX_BUFFERED_REQUEST_BYTES", DEFAULT_RELAY_MAX_BUFFERED_REQUEST_BYTES, 1, MAX_RELAY_MAX_BUFFERED_REQUEST_BYTES),
                maxInlineResponseBytes = boundedInt(environment, "RELAY_MAX_INLINE_RESPONSE_BYTES", DEFAULT_RELAY_MAX_INLINE_RESPONSE_BYTES, 1, MAX_RELAY_MAX_INLINE_RESPONSE_BYTES),
                requireTurn = boolean(environment, "RELAY_REQUIRE_TURN", false),
                turnConfigured = turnConfigured,
                iceServers = iceServers,
                controlApi = controlApi,
                turnSecret = turnSecret,
                onRender = environment["RENDER"]?.trim() == "true"
            )
        }

        private fun parseControlApi(environment: Map<String, String>): ControlApiConfig? {
            val base = environment["CONTROL_API_BASE_URL"]?.trim().orEmpty().trimEnd('/')
            val secret = environment["CONTROL_API_HMAC_SECRET"]?.trim().orEmpty()
            if (base.isEmpty() && secret.isEmpty()) return null
            if (base.isEmpty() || secret.isEmpty()) {
                // Optional link: a half-configured deploy (e.g. secret not added in Render yet) runs without it.
                println("CONTROL_LINK disabled: CONTROL_API_BASE_URL and CONTROL_API_HMAC_SECRET must both be set")
                return null
            }
            if (!base.startsWith("https://") && !base.startsWith("http://localhost") && !base.startsWith("http://127.0.0.1")) {
                throw RelayConfigurationException("CONTROL_API_BASE_URL must use https")
            }
            if (secret.length < 32) throw RelayConfigurationException("CONTROL_API_HMAC_SECRET must be at least 32 characters")
            return ControlApiConfig(base, secret)
        }

        private fun env(environment: Map<String, String>, name: String, fallback: String): String =
            environment[name]?.trim()?.takeUnless { it.isNullOrBlank() } ?: fallback

        private fun boundedInt(environment: Map<String, String>, name: String, fallback: Int, minimum: Int, maximum: Int): Int {
            val raw = environment[name] ?: return fallback
            val value = raw.trim().toLongOrNull()
                ?: throw RelayConfigurationException("$name must be an integer")
            if (value !in minimum.toLong()..maximum.toLong()) {
                throw RelayConfigurationException("$name must be between $minimum and $maximum")
            }
            return value.toInt()
        }

        private fun boundedLong(environment: Map<String, String>, name: String, fallback: Long, minimum: Long, maximum: Long): Long {
            val raw = environment[name] ?: return fallback
            val value = raw.trim().toLongOrNull()
                ?: throw RelayConfigurationException("$name must be an integer")
            if (value !in minimum..maximum) {
                throw RelayConfigurationException("$name must be between $minimum and $maximum")
            }
            return value
        }

        private fun boolean(environment: Map<String, String>, name: String, fallback: Boolean): Boolean {
            val raw = environment[name]?.trim()?.takeUnless { it.isNullOrBlank() } ?: return fallback
            return when (raw.lowercase()) {
                "true", "1", "yes" -> true
                "false", "0", "no" -> false
                else -> throw RelayConfigurationException("$name must be boolean")
            }
        }

        private fun isTurnIceUrl(url: String): Boolean =
            url.substringBefore(':', missingDelimiterValue = "").lowercase() in setOf("turn", "turns")
    }
}

internal class RelayMetrics {
    private val requests = AtomicLong()
    private val rejectedRequests = AtomicLong()
    private val rejectedConnections = AtomicLong()
    private val capacityRejections = AtomicLong()
    private val requestBodyRejections = AtomicLong()
    private val timeouts = AtomicLong()
    private val providerFailures = AtomicLong()
    private val persistenceFailures = AtomicLong()
    private val streamedBytes = AtomicLong()

    fun request() = requests.incrementAndGet()
    fun rejectRequest() = rejectedRequests.incrementAndGet()
    fun rejectConnection() = rejectedConnections.incrementAndGet()
    fun capacityReject() = capacityRejections.incrementAndGet()
    fun requestBodyReject() = requestBodyRejections.incrementAndGet()
    fun timeout() = timeouts.incrementAndGet()
    fun providerFailure() = providerFailures.incrementAndGet()
    fun persistenceFailure() = persistenceFailures.incrementAndGet()
    fun addStreamedBytes(value: Long) { streamedBytes.addAndGet(value) }

    fun render(
        connectedAgents: Int,
        connectedBrowsers: Int,
        pendingRequests: Int,
        activeStreams: Int,
        persistenceHealthy: Boolean,
        turnConfigured: Boolean
    ): String = buildString {
        appendMetric("relay_requests_total", requests.get())
        appendMetric("relay_rejected_requests_total", rejectedRequests.get())
        appendMetric("relay_rejected_connections_total", rejectedConnections.get())
        appendMetric("relay_capacity_rejections_total", capacityRejections.get())
        appendMetric("relay_request_body_rejections_total", requestBodyRejections.get())
        appendMetric("relay_timeouts_total", timeouts.get())
        appendMetric("relay_turn_provider_failures_total", providerFailures.get())
        appendMetric("relay_persistence_failures_total", persistenceFailures.get())
        appendMetric("relay_streamed_bytes_total", streamedBytes.get())
        appendMetric("relay_connected_agents", connectedAgents.toLong())
        appendMetric("relay_connected_browsers", connectedBrowsers.toLong())
        appendMetric("relay_pending_requests", pendingRequests.toLong())
        appendMetric("relay_active_streams", activeStreams.toLong())
        appendMetric("relay_persistence_healthy", if (persistenceHealthy) 1 else 0)
        appendMetric("relay_turn_configured", if (turnConfigured) 1 else 0)
    }

    private fun StringBuilder.appendMetric(name: String, value: Long) {
        append(name).append(' ').append(value).append('\n')
    }
}

internal suspend fun ByteReadChannel.readBounded(maxBytes: Int): ByteArray {
    val output = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
    val buffer = ByteArray(minOf(maxBytes, 64 * 1024).coerceAtLeast(1))
    while (true) {
        val count = readAvailable(buffer, 0, buffer.size)
        if (count == -1) break
        if (count == 0) continue
        if (output.size() + count > maxBytes) throw BufferedRequestBodyLimit()
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}
