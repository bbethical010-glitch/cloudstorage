package com.pratham.cloudstorage.relay

import com.google.gson.Gson
import com.google.gson.JsonParser
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.SecureRandom
import java.time.Duration
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Link from the relay to the control backend (Cloudflare Workers, `backend/`).
 *
 * - Reports node online/offline transitions to `POST /v1/relay/events`.
 * - Polls `GET /v1/relay/blocklist` and enforces it before proxying: blocked nodes and share
 *   links are refused, and the operator's remote-access pause refuses relay traffic.
 *
 * Fails open: when the link is not configured, the backend is unreachable or the last blocklist
 * is stale, nothing is blocked. Agents stay connected even when blocked, so phones don't fall
 * into reconnect loops; only browser traffic to them is refused.
 *
 * The server side is `backend/src/api/nodeAuth.ts` (`relayCanonical`, `verifyRelayRequest`);
 * `ControlPlaneLinkTest` and the backend's `android-contract.test.ts` share one HMAC vector.
 */
internal data class ControlApiConfig(val baseUrl: String, val secret: String) {
    override fun toString(): String = "ControlApiConfig(baseUrl='$baseUrl', secret=<redacted>)"
}

internal object ControlApiSigning {
    /** Must stay byte-identical to `relayCanonical` in backend/src/api/nodeAuth.ts. */
    fun canonical(method: String, path: String, timestamp: Long, nonce: String, body: String): String =
        listOf("relay-v1", method.uppercase(), path, timestamp.toString(), nonce, body).joinToString("\n")

    fun hmacHex(secret: String, message: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(message.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private val random = SecureRandom()
    fun newNonce(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(16).also(random::nextBytes))
}

internal data class ControlHttpResponse(val status: Int, val body: String)

/** Injectable for tests; the default uses the JDK HTTP client. */
internal typealias ControlTransport = suspend (method: String, url: String, headers: Map<String, String>, body: String?) -> ControlHttpResponse

internal data class BlocklistSnapshot(
    val nodes: Set<String>,
    val shares: Set<String>,
    val remoteAccessEnabled: Boolean,
    val fetchedAtMillis: Long
)

internal data class ControlDenial(val status: HttpStatusCode, val error: String)

internal class ControlPlaneLink(
    private val config: ControlApiConfig?,
    private val transport: ControlTransport = { m, u, h, b -> jdkTransport(m, u, h, b) },
    private val clock: () -> Long = System::currentTimeMillis
) {
    val enabled: Boolean get() = config != null

    @Volatile var blocklist: BlocklistSnapshot? = null
        private set
    @Volatile var lastEventFlushAt: Long = 0L
        private set

    private val pending = ArrayDeque<Map<String, Any>>()
    private val gson = Gson()

    fun nodeOnline(nodeId: String) = enqueue(nodeId, "online")
    fun nodeOffline(nodeId: String) = enqueue(nodeId, "offline")

    private fun enqueue(nodeId: String, type: String) {
        if (config == null) return
        synchronized(pending) {
            pending.addLast(mapOf("nodeId" to nodeId, "type" to type, "at" to clock()))
            while (pending.size > MAX_QUEUED_EVENTS) pending.removeFirst()
        }
    }

    fun queuedEvents(): Int = synchronized(pending) { pending.size }

    /** Refusal for a proxied browser request, or null to let it through. */
    fun denial(nodeId: String, path: String): ControlDenial? {
        val snapshot = blocklist?.takeIf { clock() - it.fetchedAtMillis <= BLOCKLIST_FRESH_MILLIS } ?: return null
        if (nodeId in snapshot.nodes) return ControlDenial(HttpStatusCode.Forbidden, "node_blocked")
        SHARE_PATH.find(path)?.groupValues?.get(1)?.let { token ->
            if (token in snapshot.shares) return ControlDenial(HttpStatusCode.Gone, "share_blocked")
        }
        if (!snapshot.remoteAccessEnabled) return ControlDenial(HttpStatusCode.ServiceUnavailable, "remote_access_paused")
        return null
    }

    /** Sends up to [EVENT_BATCH] queued events; on failure they go back to the front of the queue. */
    suspend fun flushEvents(): Boolean {
        val cfg = config ?: return true
        val batch = synchronized(pending) {
            val out = mutableListOf<Map<String, Any>>()
            while (out.size < EVENT_BATCH && pending.isNotEmpty()) out += pending.removeFirst()
            out
        }
        if (batch.isEmpty()) return true
        val body = gson.toJson(mapOf("events" to batch))
        val ok = try {
            val response = transport("POST", cfg.baseUrl + EVENTS_PATH, signedHeaders(cfg, "POST", EVENTS_PATH, body), body)
            response.status in 200..299
        } catch (e: CancellationException) {
            requeue(batch)
            throw e
        } catch (_: Exception) {
            false
        }
        if (ok) lastEventFlushAt = clock() else requeue(batch)
        return ok
    }

    suspend fun refreshBlocklist(): Boolean {
        val cfg = config ?: return true
        return try {
            val response = transport("GET", cfg.baseUrl + BLOCKLIST_PATH, signedHeaders(cfg, "GET", BLOCKLIST_PATH, ""), null)
            if (response.status !in 200..299) return false
            val json = JsonParser.parseString(response.body).asJsonObject
            fun strings(name: String): Set<String> =
                json.getAsJsonArray(name)?.mapNotNull { runCatching { it.asString }.getOrNull() }?.toSet().orEmpty()
            blocklist = BlocklistSnapshot(
                nodes = strings("nodes").map { it.uppercase() }.toSet(),
                shares = strings("shares"),
                remoteAccessEnabled = json.get("remoteAccessEnabled")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: true,
                fetchedAtMillis = clock()
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    fun start(scope: CoroutineScope): Job? {
        if (config == null) {
            println("CONTROL_LINK disabled (CONTROL_API_BASE_URL / CONTROL_API_HMAC_SECRET not set)")
            return null
        }
        println("CONTROL_LINK enabled base=${config.baseUrl}")
        return scope.launch {
            launch {
                while (isActive) {
                    val ok = refreshBlocklist()
                    if (!ok) println("CONTROL_LINK blocklist_refresh_failed")
                    delay(if (ok) BLOCKLIST_INTERVAL_MILLIS else BLOCKLIST_RETRY_MILLIS)
                }
            }
            launch {
                var backoff = EVENT_INTERVAL_MILLIS
                while (isActive) {
                    delay(backoff)
                    backoff = if (flushEvents()) EVENT_INTERVAL_MILLIS else minOf(backoff * 2, MAX_EVENT_BACKOFF_MILLIS)
                }
            }
        }
    }

    private fun signedHeaders(cfg: ControlApiConfig, method: String, path: String, body: String): Map<String, String> {
        val timestamp = clock()
        val nonce = ControlApiSigning.newNonce()
        return mapOf(
            "Content-Type" to "application/json",
            "X-Relay-Timestamp" to timestamp.toString(),
            "X-Relay-Nonce" to nonce,
            "X-Relay-Signature" to ControlApiSigning.hmacHex(cfg.secret, ControlApiSigning.canonical(method, path, timestamp, nonce, body))
        )
    }

    private fun requeue(batch: List<Map<String, Any>>) = synchronized(pending) {
        batch.asReversed().forEach { pending.addFirst(it) }
        while (pending.size > MAX_QUEUED_EVENTS) pending.removeLast()
    }

    companion object {
        const val EVENTS_PATH = "/v1/relay/events"
        const val BLOCKLIST_PATH = "/v1/relay/blocklist"
        const val EVENT_BATCH = 100
        const val MAX_QUEUED_EVENTS = 1_000
        const val EVENT_INTERVAL_MILLIS = 10_000L
        const val MAX_EVENT_BACKOFF_MILLIS = 5 * 60_000L
        const val BLOCKLIST_INTERVAL_MILLIS = 5 * 60_000L
        const val BLOCKLIST_RETRY_MILLIS = 60_000L
        /** An older blocklist is ignored (fail open), e.g. after the backend has been down for a while. */
        const val BLOCKLIST_FRESH_MILLIS = 30 * 60_000L
        private val SHARE_PATH = Regex("^/api/share/([^/?#]+)")

        private val httpClient: HttpClient by lazy {
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build()
        }

        suspend fun jdkTransport(method: String, url: String, headers: Map<String, String>, body: String?): ControlHttpResponse =
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val builder = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                headers.forEach { (name, value) -> builder.header(name, value) }
                builder.method(method, if (body == null) HttpRequest.BodyPublishers.noBody() else HttpRequest.BodyPublishers.ofString(body))
                val response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString())
                ControlHttpResponse(response.statusCode(), response.body().take(256 * 1024))
            }
    }
}
