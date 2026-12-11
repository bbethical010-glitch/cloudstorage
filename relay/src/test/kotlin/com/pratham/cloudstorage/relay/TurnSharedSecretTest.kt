package com.pratham.cloudstorage.relay

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TurnSharedSecretTest {
    private val secret = "0123456789abcdef0123456789abcdef"
    private val urls = "turn:turn.example:3478?transport=udp,turn:turn.example:3478?transport=tcp,turns:turn.example:5349?transport=tcp"

    private fun env(vararg extra: Pair<String, String>) = mapOf(
        "RELAY_DATA_DIR" to "build/test-work/turn-shared-secret",
        "TURN_SHARED_SECRET" to secret,
        "TURN_URLS" to urls
    ) + extra

    @Test
    fun `credential matches the coturn REST vector used on the server`() {
        // Same formula as: printf '%s' "$U" | openssl dgst -binary -sha1 -hmac "$SECRET" | base64
        assertEquals("1800000000:ABCDEF", TurnRestCredentials.username(1_800_000_000L, "ABCDEF"))
        assertEquals("ZB4BVQiPJfTPyqG0UtqhxGYGLqI=", TurnRestCredentials.credential(secret, "1800000000:ABCDEF"))
    }

    @Test
    fun `minted servers keep STUN first and share one expiring credential across TURN URLs`() {
        val config = RelayConfig.fromEnvironment(env("TURN_CREDENTIAL_TTL_SECONDS" to "3600"))
        val servers = config.mintedIceServers("ABCDEF", nowMillis = 1_799_996_400_000L)

        assertEquals(STUN_ICE_SERVERS, servers.take(STUN_ICE_SERVERS.size))
        val turn = servers.drop(STUN_ICE_SERVERS.size)
        assertEquals(urls.split(','), turn.map { it["urls"] })
        turn.forEach {
            assertEquals("1800000000:ABCDEF", it["username"])
            assertEquals("ZB4BVQiPJfTPyqG0UtqhxGYGLqI=", it["credential"])
        }
        // The minted list passes the same strict validation as provider responses.
        validateTurnCredentialsJson(Gson().toJson(servers))
    }

    @Test
    fun `configuration enables TURN, defaults to six hours and never prints the secret`() {
        val config = RelayConfig.fromEnvironment(env())
        val turn = assertNotNull(config.turnSecret)
        assertTrue(config.turnConfigured)
        assertEquals(DEFAULT_TURN_CREDENTIAL_TTL_SECONDS, turn.ttlSeconds)
        assertEquals(6L * 60 * 60, turn.ttlSeconds)
        assertFalse(config.toString().contains(secret))
        assertFalse(turn.toString().contains(secret))
        // Public signaling still never carries TURN.
        assertTrue(config.publicIceServers.none { it["urls"].orEmpty().startsWith("turn") })
    }

    @Test
    fun `TURN_URLS shipped in render yaml parse`() {
        val yaml = generateSequence(java.io.File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
            .map { java.io.File(it, "render.yaml") }
            .first { it.isFile }
            .readText()
        val shipped = Regex("""key: TURN_URLS\s+value: (\S+)""").find(yaml)?.groupValues?.get(1)
        val turn = assertNotNull(RelayConfig.fromEnvironment(env("TURN_URLS" to assertNotNull(shipped))).turnSecret)
        assertEquals(3, turn.urls.size)
        assertEquals(
            "21600",
            Regex("""key: TURN_CREDENTIAL_TTL_SECONDS\s+value: "(\d+)"""").find(yaml)?.groupValues?.get(1)
        )
    }

    @Test
    fun `half configuration runs without TURN instead of failing the deploy`() {
        val noUrls = RelayConfig.fromEnvironment(mapOf("TURN_SHARED_SECRET" to secret))
        assertNull(noUrls.turnSecret)
        assertFalse(noUrls.turnConfigured)
        val noSecret = RelayConfig.fromEnvironment(mapOf("TURN_URLS" to urls))
        assertNull(noSecret.turnSecret)
        assertEquals(STUN_ICE_SERVERS, noSecret.mintedIceServers("ABCDEF"))
    }

    @Test
    fun `invalid secret URLs and lifetimes are rejected`() {
        assertFailsWith<RelayConfigurationException> {
            RelayConfig.fromEnvironment(env("TURN_SHARED_SECRET" to "too-short"))
        }
        assertFailsWith<RelayConfigurationException> {
            RelayConfig.fromEnvironment(env("TURN_SHARED_SECRET" to "0123456789abcdef 0123456789abcdef"))
        }
        listOf(
            "stun:turn.example:3478",
            "turn:user@turn.example:3478",
            "turns:turn.example:5349?transport=udp",
            "https://turn.example",
            List(MAX_TURN_URLS + 1) { "turn:turn.example:3478" }.joinToString(",")
        ).forEach { bad ->
            assertFailsWith<RelayConfigurationException>(bad) { RelayConfig.fromEnvironment(env("TURN_URLS" to bad)) }
        }
        listOf("599", "86401", "soon").forEach { bad ->
            assertFailsWith<RelayConfigurationException>(bad) {
                RelayConfig.fromEnvironment(env("TURN_CREDENTIAL_TTL_SECONDS" to bad))
            }
        }
    }

    @Test
    fun `agent gets minted TURN on connect and fresh TURN with each forwarded offer only`() = testApplication {
        val config = RelayConfig.fromEnvironment(env())
        application { relayModule(fetchTurnCredentials = { error("provider must not be called") }, relayConfig = config) }
        val identity = newTestAgentIdentity()
        val sockets = createClient { install(WebSockets) }
        val agent = sockets.webSocketSession("/agent/connect?shareCode=${identity.nodeId}")

        val challengeFrame = withTimeout(5_000) { agent.incoming.receive() } as Frame.Text
        val challenge = JsonParser.parseString(challengeFrame.readText()).asJsonObject.entrySet().associate {
            it.key to if (it.value.asJsonPrimitive.isNumber) it.value.asNumber else it.value.asString
        }
        agent.send(Frame.Text(identity.auth(challenge)))
        val connected = JsonParser.parseString((withTimeout(5_000) { agent.incoming.receive() } as Frame.Text).readText()).asJsonObject
        assertEquals("connected", connected["type"].asString)
        assertTurnFor(identity.nodeId, connected)

        val browser = sockets.webSocketSession("/signal/${identity.nodeId}")
        val status = JsonParser.parseString((withTimeout(5_000) { browser.incoming.receive() } as Frame.Text).readText()).asJsonObject
        assertTrue(status.getAsJsonArray("iceServers").none { it.asJsonObject["urls"].asString.startsWith("turn") })

        browser.send(Frame.Text("""{"type":"signal","signal":{"type":"ice","candidate":"c"}}"""))
        val ice = JsonParser.parseString((withTimeout(5_000) { agent.incoming.receive() } as Frame.Text).readText()).asJsonObject
        assertEquals("ice", ice.getAsJsonObject("signal")["type"].asString)
        assertFalse(ice.has("iceServers"))

        browser.send(Frame.Text("""{"type":"signal","signal":{"type":"offer","sdp":"v=0"}}"""))
        val offer = JsonParser.parseString((withTimeout(5_000) { agent.incoming.receive() } as Frame.Text).readText()).asJsonObject
        assertEquals("offer", offer.getAsJsonObject("signal")["type"].asString)
        assertTurnFor(identity.nodeId, offer)

        browser.close()
        agent.close()
        sockets.close()
    }

    private fun assertTurnFor(nodeId: String, message: JsonObject) {
        val turn = message.getAsJsonArray("iceServers").map { it.asJsonObject }
            .filter { it["urls"].asString.startsWith("turn") }
        assertEquals(urls.split(','), turn.map { it["urls"].asString })
        val nowSeconds = System.currentTimeMillis() / 1_000
        turn.forEach {
            val username = it["username"].asString
            val expiry = username.substringBefore(':').toLong()
            assertEquals(nodeId, username.substringAfter(':'))
            assertTrue(expiry in (nowSeconds + DEFAULT_TURN_CREDENTIAL_TTL_SECONDS - 60)..(nowSeconds + DEFAULT_TURN_CREDENTIAL_TTL_SECONDS + 1))
            assertEquals(TurnRestCredentials.credential(secret, username), it["credential"].asString)
        }
    }
}
