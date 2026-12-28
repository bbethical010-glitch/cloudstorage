package com.pratham.cloudstorage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.spec.ECGenParameterSpec

/** The phone's node identity: [NodeSigner] over a key that never leaves Android Keystore. */
object NodeIdentity {
    internal val signer = NodeSigner(AndroidKeystoreVault)

    @Suppress("UNUSED_PARAMETER")
    @Synchronized
    fun getOrCreate(context: Context): NodeIdentityMaterial = signer.identity()

    /** Explicit recovery/rotation: the next connection advertises a new node ID. */
    @Suppress("UNUSED_PARAMETER")
    @Synchronized
    fun rotate(context: Context): NodeIdentityMaterial = signer.rotate()

    fun signChallenge(challenge: AgentChallengeMaterial): AgentAuthMaterial = signer.signChallenge(challenge)

    @Suppress("UNUSED_PARAMETER")
    fun signControlCheckin(context: Context, timestamp: Long, nonce: String, bodySha256Hex: String): ControlCheckinSignature =
        signer.signControlCheckin(timestamp, nonce, bodySha256Hex)

    fun deriveNodeId(publicKey: ByteArray): String = NodeSigner.deriveNodeId(publicKey)
}

/** The alias, curve and digest are fixed: changing any of them gives every phone a new address. */
private object AndroidKeystoreVault : NodeKeyVault {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "easy_storage_relay_agent_v1"
    private const val KEY_ALGORITHM = "EC"
    private const val CURVE = "secp256r1"

    override fun getOrCreate(): NodeKey {
        val keyStore = loadKeyStore()
        val entry = runCatching { keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.PrivateKeyEntry }
            .getOrNull()
            ?: run {
                if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
                generateKeyPair(keyStore)
            }
        return NodeKey(entry.certificate.publicKey.encoded, entry.privateKey)
    }

    override fun delete() {
        val keyStore = loadKeyStore()
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
    }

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
}
