package com.pratham.cloudstorage.relay

import com.google.gson.JsonParser
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.header
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RelayOperationsTest {
    @Test
    fun `liveness readiness status and metrics expose operational state without secrets`() = testApplication {
        application { relayModule() }

        assertEquals(HttpStatusCode.OK, client.get("/health/live").status)
        val ready = client.get("/health/ready")
        assertEquals(HttpStatusCode.OK, ready.status)
        assertContains(ready.bodyAsText(), "\"ready\":true")

        val status = client.get("/api/relay/status")
        assertEquals(HttpStatusCode.OK, status.status)
        assertContains(status.bodyAsText(), "\"topology\":\"single-instance\"")

        val metrics = client.get("/metrics").bodyAsText()
        assertContains(metrics, "relay_requests_total")
        assertContains(metrics, "relay_persistence_healthy 1")
        assertFalse(metrics.contains("METERED_API_KEY"))
        assertFalse(metrics.contains("openrelay"))
    }

    @Test
    fun `provider response validation accepts bounded ICE arrays and rejects malformed or oversized data`() {
        assertEquals("[]", validateTurnCredentialsJson("[]"))
        assertEquals(
            "[{\"urls\":\"turn:fixture.invalid\",\"username\":\"u\",\"credential\":\"c\"}]",
            validateTurnCredentialsJson("[{\"urls\":\"turn:fixture.invalid\",\"username\":\"u\",\"credential\":\"c\"}]")
        )
        assertFailsWith<RelayConfigurationException> { validateTurnCredentialsJson("not-json") }
        assertFailsWith<RelayConfigurationException> {
            validateTurnCredentialsJson("[{\"urls\":\"https://not-ice.example\"}]")
        }
        assertFailsWith<RelayConfigurationException> {
            validateTurnCredentialsJson("x".repeat(64 * 1024 + 1))
        }
    }

    @Test
    fun `configuration rejects unsupported topology and malformed managed TURN settings`() {
        assertFailsWith<RelayConfigurationException> {
            RelayConfig.fromEnvironment(mapOf("RELAY_TOPOLOGY" to "multi-instance"))
        }
        assertFailsWith<RelayConfigurationException> {
            RelayConfig.fromEnvironment(mapOf("RELAY_MAX_AGENTS" to "0"))
        }
        assertFailsWith<RelayConfigurationException> {
            RelayConfig.fromEnvironment(
                mapOf(
                    "TURN_ICE_SERVERS_JSON" to "[{\"urls\":\"turn:fixture.invalid\"}]"
                )
            )
        }
        val degraded = RelayConfig.fromEnvironment(mapOf("RELAY_REQUIRE_TURN" to "false"))
        assertFalse(degraded.turnConfigured)
        assertFalse(degraded.requireTurn)
    }

    @Test
    fun `required TURN makes readiness degraded until an operator configures it`() = testApplication {
        val config = RelayConfig.fromEnvironment(
            mapOf(
                "RELAY_REQUIRE_TURN" to "true",
                "RELAY_DATA_DIR" to "build/test-work/s18-turn-required"
            )
        )
        application { relayModule(fetchTurnCredentials = { "[]" }, relayConfig = config) }
        val response = client.get("/health/ready")
        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertContains(response.bodyAsText(), "turn_not_configured")
    }

    @Test
    fun `agent signaling never advertises hardcoded public TURN credentials`() = testApplication {
        application { relayModule() }
        val sockets = createClient { install(WebSockets) }
        val identity = newTestAgentIdentity()
        val agent = sockets.webSocketSession("/agent/connect?nodeId=${identity.nodeId}")
        try {
            val challenge = withTimeout(2_000) { (agent.incoming.receive() as Frame.Text).readText() }
            val challengeJson = JsonParser.parseString(challenge).asJsonObject
            agent.send(Frame.Text(identity.auth(challengeJson.entrySet().associate { it.key to when {
                it.value.isJsonPrimitive && it.value.asJsonPrimitive.isNumber -> it.value.asNumber
                it.value.isJsonPrimitive -> it.value.asString
                else -> it.value.toString()
            }})))
            val connected = withTimeout(2_000) { (agent.incoming.receive() as Frame.Text).readText() }
            assertFalse(connected.contains("openrelay"))
            assertFalse(connected.contains("openrelayproject"))
            assertContains(connected, "stun:stun.l.google.com")
        } finally {
            agent.close()
            sockets.close()
        }
    }

    @Test
    fun `public browser signaling never exposes configured static TURN credentials`() = testApplication {
        val config = RelayConfig.fromEnvironment(
            mapOf(
                "RELAY_DATA_DIR" to "build/test-work/s18-public-ice",
                "TURN_ICE_SERVERS_JSON" to
                    "[{\"urls\":\"turn:turn.example:3478\",\"username\":\"sentinel-user\",\"credential\":\"sentinel-secret\"}]"
            )
        )
        application { relayModule(fetchTurnCredentials = { "[]" }, relayConfig = config) }
        val sockets = createClient { install(WebSockets) }
        val browser = sockets.webSocketSession("/signal/${"A".repeat(64)}")
        try {
            val status = withTimeout(2_000) { (browser.incoming.receive() as Frame.Text).readText() }
            assertContains(status, "stun:stun.l.google.com")
            assertFalse(status.contains("sentinel-user"))
            assertFalse(status.contains("sentinel-secret"))
            assertFalse(status.contains("turn:turn.example:3478"))
        } finally {
            browser.close()
            sockets.close()
        }
    }

    @Test
    fun `ordinary buffered request body is rejected before forwarding to the node`() = testApplication {
        application { relayModule() }
        val sockets = createClient { install(WebSockets) }
        val identity = newTestAgentIdentity()
        val agent = sockets.webSocketSession("/agent/connect?nodeId=${identity.nodeId}")
        agent.authenticate(identity)
        try {
            val response = client.post("/api/probe") {
                header("X-Node-Id", identity.nodeId)
                contentType(ContentType.Application.OctetStream)
                setBody(ByteArray(DEFAULT_RELAY_MAX_BUFFERED_REQUEST_BYTES + 1))
            }
            assertEquals(HttpStatusCode.PayloadTooLarge, response.status)
            assertContains(response.bodyAsText(), "REQUEST_BODY_TOO_LARGE")
            assertTrue(agent.incoming.tryReceive().isFailure)
        } finally {
            agent.close()
            sockets.close()
        }
    }

    @Test
    fun `agent capacity rejects a new authenticated connection without replacing the current node`() = testApplication {
        val config = RelayConfig.fromEnvironment(
            mapOf(
                "RELAY_MAX_AGENTS" to "1",
                "RELAY_DATA_DIR" to "build/test-work/s18-capacity"
            )
        )
        application { relayModule(fetchTurnCredentials = { "[]" }, relayConfig = config) }
        val sockets = createClient { install(WebSockets) }
        val firstIdentity = newTestAgentIdentity()
        val secondIdentity = newTestAgentIdentity()
        val first = sockets.webSocketSession("/agent/connect?nodeId=${firstIdentity.nodeId}")
        first.authenticate(firstIdentity)
        val second = sockets.webSocketSession("/agent/connect?nodeId=${secondIdentity.nodeId}")
        try {
            val challenge = withTimeout(2_000) { (second.incoming.receive() as Frame.Text).readText() }
            val json = JsonParser.parseString(challenge).asJsonObject
            val values = json.entrySet().associate { it.key to when {
                it.value.isJsonPrimitive && it.value.asJsonPrimitive.isNumber -> it.value.asNumber
                it.value.isJsonPrimitive -> it.value.asString
                else -> it.value.toString()
            }}
            second.send(Frame.Text(secondIdentity.auth(values)))
            val result = withTimeout(2_000) { second.incoming.receiveCatching().getOrNull() }
            assertFalse((result as? Frame.Text)?.readText()?.contains("\"type\":\"connected\"") == true)
            assertEquals(HttpStatusCode.OK, client.get("/api/relay/status").status)
            assertContains(client.get("/api/relay/status").bodyAsText(), "\"connectedNodes\":1")
        } finally {
            second.close()
            first.close()
            sockets.close()
        }
    }
}
