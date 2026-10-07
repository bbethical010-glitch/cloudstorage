package com.pratham.cloudstorage.relay

import com.google.gson.Gson
import com.google.gson.JsonParser
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.withTimeout
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

internal data class TestAgentIdentity(val keyPair: KeyPair, val nodeId: String) {
    fun auth(challenge: Map<String, Any?>): String {
        val challengeId = challenge["challengeId"].toString()
        val nonce = challenge["nonce"].toString()
        val nodeId = challenge["nodeId"].toString()
        val relayOrigin = challenge["relayOrigin"].toString()
        val expiresAt = (challenge["expiresAt"] as Number).toLong()
        check(nodeId == this.nodeId)
        val canonical = canonicalChallenge(nodeId, challengeId, nonce, relayOrigin, expiresAt)
        val signature = Signature.getInstance("SHA256withECDSA").apply {
            initSign(keyPair.private)
            update(canonical)
        }.sign()
        return Gson().toJson(mapOf(
            "type" to "agent_auth",
            "challengeId" to challengeId,
            "nodeId" to nodeId,
            "publicKey" to Base64.getUrlEncoder().withoutPadding().encodeToString(keyPair.public.encoded),
            "signature" to Base64.getUrlEncoder().withoutPadding().encodeToString(signature)
        ))
    }
}

internal fun newTestAgentIdentity(): TestAgentIdentity {
    val generator = KeyPairGenerator.getInstance("EC")
    generator.initialize(ECGenParameterSpec("secp256r1"))
    val keyPair = generator.generateKeyPair()
    val nodeId = MessageDigest.getInstance("SHA-256")
        .digest(keyPair.public.encoded)
        .joinToString("") { "%02X".format(java.util.Locale.US, it) }
    return TestAgentIdentity(keyPair, nodeId)
}

internal suspend fun DefaultWebSocketSession.authenticate(identity: TestAgentIdentity) {
    val challengeFrame = withTimeout(5_000) { incoming.receive() }
    check(challengeFrame is Frame.Text)
    val challenge = JsonParser.parseString(challengeFrame.readText()).asJsonObject
        .entrySet().associate { it.key to when {
            it.value.isJsonPrimitive && it.value.asJsonPrimitive.isNumber -> it.value.asNumber
            it.value.isJsonPrimitive -> it.value.asString
            else -> it.value.toString()
        }}
    send(Frame.Text(identity.auth(challenge)))
    val connected = withTimeout(5_000) { incoming.receive() }
    check(connected is Frame.Text)
    check(JsonParser.parseString(connected.readText()).asJsonObject["type"].asString == "connected")
}

private fun canonicalChallenge(
    nodeId: String,
    challengeId: String,
    nonce: String,
    relayOrigin: String,
    expiresAt: Long
): ByteArray = ("agent-auth-v1\n" +
    "nodeId=$nodeId\n" +
    "challengeId=$challengeId\n" +
    "nonce=$nonce\n" +
    "relayOrigin=$relayOrigin\n" +
    "expiresAt=$expiresAt").toByteArray(Charsets.UTF_8)
