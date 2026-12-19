package com.pratham.cloudstorage.desktop.secrets

import com.github.javakeyring.Keyring
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/**
 * DT0 key-storage spike. Creates a node key exactly as the phone does (EC P-256; node ID = SHA-256 of the public
 * key, upper-case hex, as in NodeIdentity.deriveNodeId), keeps the private key in the OS's secure store (macOS
 * Keychain; Windows Credential Manager, which DPAPI protects per user), reads it back, signs a relay-style
 * challenge with the restored key, verifies it, and deletes the test entry. Nothing is written in plain form.
 */
object KeySpike {
    private const val SERVICE = "Enablit (DT0 spike)"
    private const val ACCOUNT = "node-key-spike"

    data class Result(val ok: Boolean, val store: String, val nodeId: String?, val millis: Long, val detail: String)

    fun nodeIdOf(publicKey: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(publicKey).joinToString("") { "%02X".format(java.util.Locale.US, it) }

    fun run(): Result {
        val started = System.currentTimeMillis()
        val store = storeName()
        return runCatching {
            val generator = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
            val pair = generator.generateKeyPair()
            val nodeId = nodeIdOf(pair.public.encoded)
            Keyring.create().use { keyring ->
                keyring.setPassword(SERVICE, ACCOUNT, Base64.getEncoder().encodeToString(pair.private.encoded))
                try {
                    val restored = KeyFactory.getInstance("EC")
                        .generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(keyring.getPassword(SERVICE, ACCOUNT))))
                    val challenge = "challengeId=spike\nnodeId=$nodeId\nexpiresAt=${System.currentTimeMillis()}".toByteArray()
                    val signature = Signature.getInstance("SHA256withECDSA").run { initSign(restored); update(challenge); sign() }
                    val verified = Signature.getInstance("SHA256withECDSA").run { initVerify(pair.public); update(challenge); verify(signature) }
                    check(verified) { "the restored key's signature did not verify" }
                } finally {
                    runCatching { keyring.deletePassword(SERVICE, ACCOUNT) }
                }
            }
            Result(true, store, nodeId, System.currentTimeMillis() - started, "stored, restored, signed and verified; test entry deleted")
        }.getOrElse { Result(false, store, null, System.currentTimeMillis() - started, "${it.javaClass.simpleName}: ${it.message}") }
    }

    private fun storeName(): String {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        return when {
            os.startsWith("mac") -> "macOS Keychain"
            os.startsWith("windows") -> "Windows Credential Manager (DPAPI)"
            else -> "Secret Service"
        }
    }
}
