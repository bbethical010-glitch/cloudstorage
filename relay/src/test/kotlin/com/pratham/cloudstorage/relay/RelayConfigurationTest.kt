package com.pratham.cloudstorage.relay

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RelayConfigurationTest {
    @Test
    fun `defaults are bounded and leave anonymous clients with STUN only`() {
        val config = RelayConfig.fromEnvironment(emptyMap())

        assertEquals(4 * 1024 * 1024, config.maxBufferedRequestBytes)
        assertEquals(1 * 1024 * 1024, config.maxInlineResponseBytes)
        assertEquals(200, config.maxBrowsers)
        assertEquals(120, config.maxAgentSockets)
        assertEquals(32, config.maxHttpRequests)
        assertEquals(STUN_ICE_SERVERS, config.iceServers)
        assertFalse(config.turnConfigured)
        assertTrue(config.toString().contains("single-instance"))

        val copied = config.copy(maxBrowsers = 201)
        assertEquals(201, copied.maxBrowsers)
        assertEquals(config.iceServers, copied.iceServers)
    }

    @Test
    fun `numeric environment values reject garbage overflow zero and upper bounds`() {
        val numericBounds = listOf(
            "RELAY_REGISTRY_TTL_MILLIS" to MAX_RELAY_REGISTRY_TTL_MILLIS,
            "RELAY_MAX_REGISTRY_RECORDS" to MAX_RELAY_MAX_REGISTRY_RECORDS,
            "RELAY_MAX_AGENTS" to MAX_RELAY_MAX_AGENTS,
            "RELAY_MAX_BROWSERS_PER_NODE" to MAX_RELAY_MAX_BROWSERS_PER_NODE,
            "RELAY_MAX_BROWSERS" to MAX_RELAY_MAX_BROWSERS,
            "RELAY_MAX_AGENT_SOCKETS" to MAX_RELAY_MAX_AGENT_SOCKETS,
            "RELAY_MAX_HTTP_REQUESTS" to MAX_RELAY_MAX_HTTP_REQUESTS,
            "RELAY_MAX_PENDING_REQUESTS" to MAX_RELAY_MAX_PENDING_REQUESTS,
            "RELAY_MAX_ACTIVE_STREAMS" to MAX_RELAY_MAX_ACTIVE_STREAMS,
            "RELAY_MAX_BUFFERED_REQUEST_BYTES" to MAX_RELAY_MAX_BUFFERED_REQUEST_BYTES,
            "RELAY_MAX_INLINE_RESPONSE_BYTES" to MAX_RELAY_MAX_INLINE_RESPONSE_BYTES
        )

        numericBounds.forEach { (name, maximum) ->
            assertFailsWith<RelayConfigurationException>("$name garbage") {
                RelayConfig.fromEnvironment(mapOf(name to "not-a-number"))
            }
            assertFailsWith<RelayConfigurationException>("$name overflow") {
                RelayConfig.fromEnvironment(mapOf(name to Long.MAX_VALUE.toString() + "0"))
            }
            assertFailsWith<RelayConfigurationException>("$name zero") {
                RelayConfig.fromEnvironment(mapOf(name to "0"))
            }
            assertFailsWith<RelayConfigurationException>("$name upper bound") {
                RelayConfig.fromEnvironment(mapOf(name to (maximum.toLong() + 1).toString()))
            }
            RelayConfig.fromEnvironment(mapOf(name to maximum.toString()))
        }
    }

    @Test
    fun `metered configuration requires a complete valid pair`() {
        assertFailsWith<RelayConfigurationException> {
            RelayConfig.fromEnvironment(mapOf("METERED_APP_NAME" to "relay-app"))
        }
        assertFailsWith<RelayConfigurationException> {
            RelayConfig.fromEnvironment(mapOf("METERED_API_KEY" to "secret"))
        }
        assertFailsWith<RelayConfigurationException> {
            RelayConfig.fromEnvironment(
                mapOf("METERED_APP_NAME" to "bad app", "METERED_API_KEY" to "secret")
            )
        }
        assertFailsWith<RelayConfigurationException> {
            RelayConfig.fromEnvironment(
                mapOf("METERED_APP_NAME" to "-bad", "METERED_API_KEY" to "secret")
            )
        }

        val config = RelayConfig.fromEnvironment(
            mapOf("METERED_APP_NAME" to "relay-app", "METERED_API_KEY" to "fake-secret")
        )
        assertTrue(config.turnConfigured)
        assertFalse(config.toString().contains("fake-secret"))
    }

    @Test
    fun `static STUN and TURN configuration are distinguished`() {
        val stunOnly = RelayConfig.fromEnvironment(
            mapOf("TURN_ICE_SERVERS_JSON" to "[{\"urls\":\"stuns:stun.example:443\"}]")
        )
        assertFalse(stunOnly.turnConfigured)
        assertEquals("stuns:stun.example:443", stunOnly.iceServers.single()["urls"])

        val empty = RelayConfig.fromEnvironment(mapOf("TURN_ICE_SERVERS_JSON" to "[]"))
        assertFalse(empty.turnConfigured)
        assertTrue(empty.iceServers.isEmpty())

        val turn = RelayConfig.fromEnvironment(
            mapOf(
                "TURN_ICE_SERVERS_JSON" to
                    "[{\"urls\":\"turns:turn.example:443?transport=tcp\",\"username\":\"user\",\"credential\":\"secret\"}]"
            )
        )
        assertTrue(turn.turnConfigured)
        assertFalse(turn.toString().contains("secret"))
    }

    @Test
    fun `TURN TLS and URL arrays are parsed into bounded string entries`() {
        val raw = """
            [{
              "urls": [
                "turns:turn.example:443?transport=tcp",
                "turn:turn.example:3478?transport=udp"
              ],
              "username": "user",
              "credential": "credential"
            }]
        """.trimIndent()

        assertEquals(
            listOf(
                mapOf("urls" to "turns:turn.example:443?transport=tcp", "username" to "user", "credential" to "credential"),
                mapOf("urls" to "turn:turn.example:3478?transport=udp", "username" to "user", "credential" to "credential")
            ),
            parseTurnCredentialsJson(raw)
        )
        assertEquals(raw, validateTurnCredentialsJson(raw))
    }

    @Test
    fun `strict ICE validation rejects malformed ports whitespace userinfo fragments and non ICE URLs`() {
        val invalidUrls = listOf(
            "turn:turn.example:not-a-port",
            "turn:turn.example:0",
            "turn:turn.example:65536",
            "turn:turn.example:",
            "turn:turn.example:3478/path",
            "turn:user@turn.example:3478",
            "turn:turn.example:3478#fragment",
            "turn:turn.example:3478?transport=sctp",
            "https://turn.example:443",
            "turn:turn example:3478"
        )
        invalidUrls.forEach { url ->
            assertFailsWith<RelayConfigurationException>(url) {
                validateTurnCredentialsJson("[{\"urls\":\"$url\",\"username\":\"u\",\"credential\":\"c\"}]")
            }
        }

        assertFailsWith<RelayConfigurationException> {
            validateTurnCredentialsJson("[{\"urls\":123}]")
        }
        assertFailsWith<RelayConfigurationException> {
            validateTurnCredentialsJson("[{\"urls\":[\"turn:turn.example:3478\",123],\"username\":\"u\",\"credential\":\"c\"}]")
        }
        assertFailsWith<RelayConfigurationException> {
            validateTurnCredentialsJson("[{\"urls\":\"turn:turn.example:3478\",\"username\":\" \",\"credential\":\"c\"}]")
        }
        assertFailsWith<RelayConfigurationException> {
            validateTurnCredentialsJson("[{\"urls\":\"turn:turn.example:3478\",\"username\":\"u\"}]")
        }
    }

    @Test
    fun `provider JSON is bounded and empty arrays remain valid`() {
        assertEquals(emptyList(), parseTurnCredentialsJson("[]"))
        assertEquals("[]", validateTurnCredentialsJson("[]"))
        assertFailsWith<RelayConfigurationException> {
            validateTurnCredentialsJson("x".repeat(64 * 1024 + 1))
        }
        assertFailsWith<RelayConfigurationException> {
            validateTurnCredentialsJson(
                (1..17).joinToString(prefix = "[", postfix = "]") {
                    "{\"urls\":\"stun:stun$it.example:3478\"}"
                }
            )
        }
    }
}
