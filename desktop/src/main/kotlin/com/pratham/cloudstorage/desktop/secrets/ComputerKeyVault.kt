package com.pratham.cloudstorage.desktop.secrets

import com.pratham.cloudstorage.KeyValueStore
import com.pratham.cloudstorage.NodeKey
import com.pratham.cloudstorage.NodeKeyVault
import com.pratham.cloudstorage.NodeSigner
import java.io.IOException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * This computer has a key but it can't be used now. It is never answered with a new key: the address, and every link
 * and phone that knows it, depends on the old one. The owner tries again, or asks for a new address.
 */
class KeyUnavailable(val reason: Reason, detail: String, cause: Throwable? = null) : IOException(detail, cause) {
    enum class Reason {
        /** The system keeps it back: the Keychain is locked, or its question was answered with "Deny". */
        REFUSED,
        /** There was a key and it is gone. */
        MISSING,
        /** It is there but is not the key it should be, or belongs to another computer account. */
        DAMAGED,
    }
}

/** One secret in the system's own store, readable by this computer account only. */
interface SecretSlot {
    /** Null only when the system is certain that there is none; anything else it can't give is a [KeyUnavailable]. */
    fun read(): ByteArray?
    /** Never replaces one that is there. */
    fun create(secret: ByteArray)
    /** Works on a secret that can't be read. Nothing there is fine too; still there afterwards throws. */
    fun delete()
}

/**
 * The computer's node key, the same kind as the phone's (EC P-256), in a [SecretSlot]. Unlike Android Keystore, the
 * system hands the key itself to the app, so it is in memory while Enablit runs; on the disk it is only ever encrypted.
 */
class ComputerKeyVault(private val slot: SecretSlot, private val settings: () -> KeyValueStore) : NodeKeyVault {
    // Every signature asks for the key. Asking the Keychain each time could put its question on the screen each time.
    private var loaded: NodeKey? = null

    @Synchronized override fun getOrCreate(): NodeKey = loaded ?: (load() ?: create()).also { loaded = it }

    /** The key first: if that fails, this is still the same computer with the same address. */
    @Synchronized override fun delete() {
        val noted = settings() // Damaged settings have to stop this before the key is gone.
        slot.delete()
        loaded = null
        if (!noted.edit().remove(ADDRESS).commit()) throw IOException("The old address could not be removed")
    }

    private fun load(): NodeKey? {
        val address = settings().getString(ADDRESS, null)
        val secret = slot.read()
            ?: if (address == null) return null else throw KeyUnavailable(KeyUnavailable.Reason.MISSING, "This computer's key is gone")
        val key = try { decode(secret) } finally { secret.fill(0) }
        val its = NodeSigner.deriveNodeId(key.publicKey)
        when (address) {
            its -> Unit
            null -> remember(its) // Enablit was closed between storing the key and noting its address.
            else -> throw KeyUnavailable(KeyUnavailable.Reason.DAMAGED, "The stored key belongs to another address")
        }
        return key
    }

    private fun create(): NodeKey {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val secret = encode(pair.public.encoded, pair.private)
        try { slot.create(secret) } finally { secret.fill(0) }
        // Used only once the system has given back what it was given.
        val stored = slot.read() ?: throw KeyUnavailable(KeyUnavailable.Reason.MISSING, "The new key was not kept")
        val key = try { decode(stored) } finally { stored.fill(0) }
        if (!key.publicKey.contentEquals(pair.public.encoded)) throw KeyUnavailable(KeyUnavailable.Reason.DAMAGED, "Another key was stored")
        remember(NodeSigner.deriveNodeId(key.publicKey))
        return key
    }

    /** The address is public. Kept so that a key that disappears is noticed instead of quietly replaced. */
    private fun remember(address: String) {
        if (!settings().edit().putString(ADDRESS, address).commit()) throw IOException("The address could not be saved")
    }

    private fun encode(publicKey: ByteArray, privateKey: PrivateKey): ByteArray = Base64.getEncoder().run {
        (FORMAT + "\n").toByteArray() + encode(publicKey) + '\n'.code.toByte() + encode(privateKey.encoded)
    }

    /** Both halves, proven to belong together by a signature. */
    private fun decode(secret: ByteArray): NodeKey = try {
        val (format, public, private) = String(secret, Charsets.US_ASCII).split('\n').also { require(it.size == 3) }
        require(format == FORMAT)
        val publicBytes = Base64.getDecoder().decode(public)
        val factory = KeyFactory.getInstance("EC")
        val privateKey = factory.generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(private)))
        val signature = Signature.getInstance("SHA256withECDSA").run { initSign(privateKey); update(publicBytes); sign() }
        require(Signature.getInstance("SHA256withECDSA").run {
            initVerify(factory.generatePublic(X509EncodedKeySpec(publicBytes))); update(publicBytes); verify(signature)
        })
        NodeKey(publicBytes, privateKey)
    } catch (error: Exception) {
        // Without the cause: its message could quote the key.
        throw KeyUnavailable(KeyUnavailable.Reason.DAMAGED, "The stored key can't be read (${error.javaClass.simpleName})")
    }

    companion object {
        internal const val ADDRESS = "node_address"
        private const val FORMAT = "enablit-node-key-1"
    }
}
