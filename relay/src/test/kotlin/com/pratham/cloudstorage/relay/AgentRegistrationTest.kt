package com.pratham.cloudstorage.relay

import com.google.gson.Gson
import com.google.gson.JsonParser
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.server.testing.testApplication
import io.ktor.websocket.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.util.Base64
import java.util.UUID
import kotlin.test.*

class AgentRegistrationTest {
    @Test
    fun `knowing an existing share code cannot register a replacement agent`() = testApplication {
        application { relayModule() }
        val sockets = createClient { install(WebSockets) }
        val ownerIdentity = newTestAgentIdentity()
        val attackerIdentity = newTestAgentIdentity()
        val owner = sockets.webSocketSession("/agent/connect?shareCode=${ownerIdentity.nodeId}")
        owner.authenticate(ownerIdentity)
        val attacker = sockets.webSocketSession("/agent/connect?shareCode=${ownerIdentity.nodeId}")
        try {
            val challenge = withTimeout(2_000) { attacker.incoming.receive() } as Frame.Text
            val challengeJson = JsonParser.parseString(challenge.readText()).asJsonObject
            val forged = Gson().toJson(mapOf(
                "type" to "agent_auth",
                "challengeId" to challengeJson["challengeId"].asString,
                "nodeId" to ownerIdentity.nodeId,
                "publicKey" to Base64.getUrlEncoder().withoutPadding().encodeToString(attackerIdentity.keyPair.public.encoded),
                "signature" to "invalid"
            ))
            attacker.send(Frame.Text(forged))
            val first = withTimeout(2_000) { attacker.incoming.receiveCatching().getOrNull() }
            val type = (first as? Frame.Text)?.readText()?.let { JsonParser.parseString(it).asJsonObject["type"]?.asString }
            assertNotEquals("connected", type, "Unauthenticated duplicate registered as owner")
        } finally {
            attacker.close(); owner.close(); sockets.close()
        }
    }

    @Test
    fun `another agent cannot inject an HTTP response for a known request id`() = testApplication {
        application { relayModule() }
        val sockets = createClient { install(WebSockets) }
        val ownerIdentity = newTestAgentIdentity()
        val attackerIdentity = newTestAgentIdentity()
        val owner = sockets.webSocketSession("/agent/connect?shareCode=${ownerIdentity.nodeId}")
        val attacker = sockets.webSocketSession("/agent/connect?shareCode=${attackerIdentity.nodeId}")
        owner.authenticate(ownerIdentity)
        attacker.authenticate(attackerIdentity)
        val observer = sockets.webSocketSession("/signal/${attackerIdentity.nodeId}")
        withTimeout(2_000) { observer.incoming.receive() }
        try {
            coroutineScope {
                val response = async { client.get("/api/probe") { header("X-Node-Id", ownerIdentity.nodeId) } }
                val request = JsonParser.parseString((withTimeout(2_000) { owner.incoming.receive() } as Frame.Text).readText()).asJsonObject
                val requestId = request["requestId"].asString
                attacker.send(Frame.Text(responseFrame(requestId, "injected")))
                attacker.send(Frame.Text("""{"type":"signal","barrier":true}"""))
                withTimeout(2_000) { observer.incoming.receive() }
                owner.send(Frame.Text(responseFrame(requestId, "legitimate")))
                assertEquals("legitimate", withTimeout(2_000) { response.await().bodyAsText() })
            }
        } finally {
            observer.close(); attacker.close(); owner.close(); sockets.close()
        }
    }

    @Test
    fun `agent frames never write tokens or content to relay stdout`() = testApplication {
        application { relayModule() }
        val sockets = createClient { install(WebSockets) }
        val identity = newTestAgentIdentity()
        val agent = sockets.webSocketSession("/agent/connect?shareCode=${identity.nodeId}")
        agent.authenticate(identity)
        val observer = sockets.webSocketSession("/signal/${identity.nodeId}")
        withTimeout(2_000) { observer.incoming.receive() }
        val previous = System.out
        val capture = ByteArrayOutputStream()
        try {
            System.setOut(PrintStream(capture))
            agent.send(Frame.Text("""{"type":"signal","token":"S02-SECRET-SENTINEL","bodyBase64":"U0VDUkVU"}"""))
            withTimeout(2_000) { observer.incoming.receive() }
        } finally {
            System.setOut(previous)
            observer.close(); agent.close(); sockets.close()
        }
        assertFalse(capture.toString().contains("S02-SECRET-SENTINEL"))
        assertFalse(capture.toString().contains("U0VDUkVU"))
    }

    @Test
    fun `the same key can reconnect after a socket restart`() = testApplication {
        application { relayModule() }
        val sockets = createClient { install(WebSockets) }
        val identity = newTestAgentIdentity()
        val first = sockets.webSocketSession("/agent/connect?shareCode=${identity.nodeId}")
        first.authenticate(identity)
        first.close()
        val second = sockets.webSocketSession("/agent/connect?shareCode=${identity.nodeId}")
        try {
            second.authenticate(identity)
        } finally {
            second.close(); sockets.close()
        }
    }

    @Test
    fun `an authentication response from an earlier challenge cannot be replayed`() = testApplication {
        application { relayModule() }
        val sockets = createClient { install(WebSockets) }
        val identity = newTestAgentIdentity()
        val first = sockets.webSocketSession("/agent/connect?shareCode=${identity.nodeId}")
        val oldChallenge = withTimeout(2_000) { (first.incoming.receive() as Frame.Text).readText() }
        first.close()
        val second = sockets.webSocketSession("/agent/connect?shareCode=${identity.nodeId}")
        try {
            val newChallenge = withTimeout(2_000) { (second.incoming.receive() as Frame.Text).readText() }
            assertNotEquals(
                JsonParser.parseString(oldChallenge).asJsonObject["challengeId"].asString,
                JsonParser.parseString(newChallenge).asJsonObject["challengeId"].asString
            )
            val old = JsonParser.parseString(oldChallenge).asJsonObject.entrySet().associate { it.key to when {
                it.value.isJsonPrimitive && it.value.asJsonPrimitive.isNumber -> it.value.asNumber
                it.value.isJsonPrimitive -> it.value.asString
                else -> it.value.toString()
            }}
            second.send(Frame.Text(identity.auth(old)))
            val result = withTimeout(2_000) { second.incoming.receiveCatching().getOrNull() }
            val type = (result as? Frame.Text)?.readText()?.let { JsonParser.parseString(it).asJsonObject["type"]?.asString }
            assertNotEquals("connected", type)
        } finally {
            second.close(); sockets.close()
        }
    }

    @Test
    fun `rotating the key produces a new identity and the old identity cannot claim it`() = testApplication {
        application { relayModule() }
        val sockets = createClient { install(WebSockets) }
        val oldIdentity = newTestAgentIdentity()
        val newIdentity = newTestAgentIdentity()
        assertNotEquals(oldIdentity.nodeId, newIdentity.nodeId)
        val replacement = sockets.webSocketSession("/agent/connect?shareCode=${newIdentity.nodeId}")
        try {
            replacement.authenticate(newIdentity)
            val forged = sockets.webSocketSession("/agent/connect?shareCode=${newIdentity.nodeId}")
            val challenge = withTimeout(2_000) { (forged.incoming.receive() as Frame.Text).readText() }
            val challengeMap = JsonParser.parseString(challenge).asJsonObject.entrySet().associate { it.key to when {
                it.value.isJsonPrimitive && it.value.asJsonPrimitive.isNumber -> it.value.asNumber
                it.value.isJsonPrimitive -> it.value.asString
                else -> it.value.toString()
            }}
            // Signatures are valid for the old key, but the self-certifying node ID does not match.
            val oldChallenge = challengeMap.toMutableMap().apply { this["nodeId"] = oldIdentity.nodeId }
            val oldAuth = oldIdentity.auth(oldChallenge)
            forged.send(Frame.Text(oldAuth))
            val result = withTimeout(2_000) { forged.incoming.receiveCatching().getOrNull() }
            val type = (result as? Frame.Text)?.readText()?.let { JsonParser.parseString(it).asJsonObject["type"]?.asString }
            assertNotEquals("connected", type)
            forged.close()
        } finally {
            replacement.close(); sockets.close()
        }
    }

    private fun responseFrame(id: String, body: String): String = Gson().toJson(mapOf(
        "type" to "response", "requestId" to id, "status" to 200,
        "bodyBase64" to Base64.getEncoder().encodeToString(body.toByteArray())
    ))
}
