package com.pratham.cloudstorage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/**
 * The relay node identity is a self-certifying public-key identity.
 *
 * The private key never leaves Android Keystore. The relay learns only the
 * public key and a node ID derived from its SHA-256 digest, then authenticates
 * each connection by issuing a fresh challenge. A share code is therefore an
 * address, not an ownership credential.
 */
data class NodeIdentityMaterial(
    val nodeId: String,
    val publicKey: String,
    internal val privateKey: PrivateKey
)

object NodeIdentity {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "easy_storage_relay_agent_v1"
    private const val KEY_ALGORITHM = "EC"
    private const val CURVE = "secp256r1"

    @Suppress("UNUSED_PARAMETER")
    @Synchronized
    fun getOrCreate(context: Context): NodeIdentityMaterial {
        val keyStore = loadKeyStore()
        val entry = runCatching { keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.PrivateKeyEntry }
            .getOrNull()
            ?: run {
                if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
                generateKeyPair(keyStore)
            }
        val publicKey = entry.certificate.publicKey.encoded
        return NodeIdentityMaterial(
            nodeId = deriveNodeId(publicKey),
            publicKey = Base64.getUrlEncoder().withoutPadding().encodeToString(publicKey),
            privateKey = entry.privateKey
        )
    }

    /** Explicit recovery/rotation: the next connection advertises a new node ID. */
    @Synchronized
    fun rotate(context: Context): NodeIdentityMaterial {
        val keyStore = loadKeyStore()
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
        return getOrCreate(context)
    }

    fun signChallenge(context: Context, challenge: AgentChallengeMaterial): AgentAuthMaterial {
        val identity = getOrCreate(context)
        require(challenge.nodeId == identity.nodeId) { "Relay challenge targets a different node identity" }
        val signature = Signature.getInstance("SHA256withECDSA").apply {
            initSign(identity.privateKey)
            update(canonicalChallenge(challenge))
        }.sign()
        return AgentAuthMaterial(
            challengeId = challenge.challengeId,
            nodeId = identity.nodeId,
            publicKey = identity.publicKey,
            signature = Base64.getUrlEncoder().withoutPadding().encodeToString(signature)
        )
    }

    /**
     * Signs a control-backend check-in. Domain-separated from the relay's `agent-auth-v1`
     * challenge: the canonical text is built here, so this can't be used to sign arbitrary bytes.
     */
    fun signControlCheckin(context: Context, timestamp: Long, nonce: String, bodySha256Hex: String): ControlCheckinSignature {
        val identity = getOrCreate(context)
        val canonical = ControlCheckinProtocol.canonical(identity.nodeId, timestamp, nonce, bodySha256Hex)
        val signature = Signature.getInstance("SHA256withECDSA").apply {
            initSign(identity.privateKey)
            update(canonical.toByteArray(Charsets.UTF_8))
        }.sign()
        return ControlCheckinSignature(
            nodeId = identity.nodeId,
            publicKey = identity.publicKey,
            signature = Base64.getUrlEncoder().withoutPadding().encodeToString(signature)
        )
    }

    fun deriveNodeId(publicKey: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(publicKey)
        .joinToString("") { "%02X".format(java.util.Locale.US, it) }

    private fun loadKeyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private fun generateKeyPair(keyStore: KeyStore): KeyStore.PrivateKeyEntry {
        val generator = KeyPairGenerator.getInstance(KEY_ALGORITHM, KEYSTORE)
        generator.initialize(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_SIGN
            )
                .setAlgorithmParameterSpec(ECGenParameterSpec(CURVE))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(false)
                .build()
        )
        generator.generateKeyPair()
        return keyStore.getEntry(KEY_ALIAS, null) as KeyStore.PrivateKeyEntry
    }

    private fun canonicalChallenge(challenge: AgentChallengeMaterial): ByteArray =
        ("agent-auth-v1\n" +
            "nodeId=${challenge.nodeId}\n" +
            "challengeId=${challenge.challengeId}\n" +
            "nonce=${challenge.nonce}\n" +
            "relayOrigin=${challenge.relayOrigin}\n" +
            "expiresAt=${challenge.expiresAt}").toByteArray(Charsets.UTF_8)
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
