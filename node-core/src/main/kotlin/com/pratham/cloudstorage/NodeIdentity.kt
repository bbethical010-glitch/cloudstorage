package com.pratham.cloudstorage

import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.util.Base64

/**
 * The relay node identity is a self-certifying public-key identity.
 *
 * The private key never leaves its [NodeKeyVault] (Android Keystore on the phone). The relay learns only the
 * public key and a node ID derived from its SHA-256 digest, then authenticates
 * each connection by issuing a fresh challenge. A share code is therefore an
 * address, not an ownership credential.
 */
data class NodeIdentityMaterial(
    val nodeId: String,
    val publicKey: String,
    val privateKey: PrivateKey
)

/** A node's EC P-256 key: the public half as X.509 bytes, and the private half, which may stay in secure hardware. */
class NodeKey(val publicKey: ByteArray, val privateKey: PrivateKey)

/** Where a node's private key lives: Android Keystore on the phone; the Keychain or Credential Manager on a computer. */
interface NodeKeyVault {
    /** The stored key, created on first use. The node's address depends on it, so it must come back unchanged. */
    fun getOrCreate(): NodeKey
    fun delete()
}

/** Signs as this node. Every signed text is built here, so no caller can have arbitrary bytes signed. */
class NodeSigner(private val vault: NodeKeyVault) {
    @Synchronized
    fun identity(): NodeIdentityMaterial {
        val key = vault.getOrCreate()
        return NodeIdentityMaterial(
            nodeId = deriveNodeId(key.publicKey),
            publicKey = Base64.getUrlEncoder().withoutPadding().encodeToString(key.publicKey),
            privateKey = key.privateKey
        )
    }

    /** Explicit recovery/rotation: the next connection advertises a new node ID. */
    @Synchronized
    fun rotate(): NodeIdentityMaterial {
        vault.delete()
        return identity()
    }

    fun signChallenge(challenge: AgentChallengeMaterial): AgentAuthMaterial {
        val identity = identity()
        require(challenge.nodeId == identity.nodeId) { "Relay challenge targets a different node identity" }
        return AgentAuthMaterial(
            challengeId = challenge.challengeId,
            nodeId = identity.nodeId,
            publicKey = identity.publicKey,
            signature = sign(identity, canonicalChallenge(challenge))
        )
    }

    /**
     * Signs a control-backend check-in. Domain-separated from the relay's `agent-auth-v1`
     * challenge: the canonical text is built here, so this can't be used to sign arbitrary bytes.
     */
    fun signControlCheckin(timestamp: Long, nonce: String, bodySha256Hex: String): ControlCheckinSignature {
        val identity = identity()
        val canonical = ControlCheckinProtocol.canonical(identity.nodeId, timestamp, nonce, bodySha256Hex)
        return ControlCheckinSignature(
            nodeId = identity.nodeId,
            publicKey = identity.publicKey,
            signature = sign(identity, canonical.toByteArray(Charsets.UTF_8))
        )
    }

    private fun sign(identity: NodeIdentityMaterial, bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(Signature.getInstance("SHA256withECDSA").apply {
            initSign(identity.privateKey)
            update(bytes)
        }.sign())

    private fun canonicalChallenge(challenge: AgentChallengeMaterial): ByteArray =
        ("agent-auth-v1\n" +
            "nodeId=${challenge.nodeId}\n" +
            "challengeId=${challenge.challengeId}\n" +
            "nonce=${challenge.nonce}\n" +
            "relayOrigin=${challenge.relayOrigin}\n" +
            "expiresAt=${challenge.expiresAt}").toByteArray(Charsets.UTF_8)

    companion object {
        fun deriveNodeId(publicKey: ByteArray): String = MessageDigest.getInstance("SHA-256")
            .digest(publicKey)
            .joinToString("") { "%02X".format(java.util.Locale.US, it) }
    }
}

data class AgentChallengeMaterial(
    val challengeId: String,
    val nonce: String,
    val nodeId: String,
    val relayOrigin: String,
    val expiresAt: Long
)

data class AgentAuthMaterial(
    val type: String = "agent_auth",
    val challengeId: String,
    val nodeId: String,
    val publicKey: String,
    val signature: String
)

data class ControlCheckinSignature(
    val nodeId: String,
    val publicKey: String,
    val signature: String
)
