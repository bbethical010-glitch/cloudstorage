package com.pratham.cloudstorage

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * How two devices on the same Wi-Fi know each other without anybody in between (docs/production/SAME_WIFI.md).
 *
 * A node's id is the fingerprint of its public key. For the encrypted connection it makes a second key, new at every start,
 * and signs with the first that this second one is its own. The certificate carries that, so whoever expects a certain id
 * can check it alone: no certificate authority, no list, and nothing that has to be online.
 */
object WifiIdentity {
    /** In the certificate: the proof that its key belongs to the node. */
    private const val PROOF = "2.25.1187203961"
    private const val DAY_S = 24 * 60 * 60L
    /** The key lives as long as the cloud is on; this only ends one that was copied. */
    internal const val VALID_S = 30 * DAY_S
    /** Clocks of devices that were never online differ. */
    private const val CLOCKS_S = 2 * DAY_S

    /** What the server end needs. [until]: seconds. */
    class Server(val context: SSLContext, val until: Long)

    fun server(signer: NodeSigner, nowS: Long = System.currentTimeMillis() / 1000): Server {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val until = nowS + VALID_S
        val proof = signer.signWifiKey(fingerprint(pair.public), until)
        val text = listOf("v1", proof.publicKey, "$until", proof.signature).joinToString(".")
        val certificate = certificate(pair.public.encoded, text, nowS - CLOCKS_S, until) { Signature.getInstance("SHA256withECDSA").run { initSign(pair.private); update(it); sign() } }
        val none = CharArray(0)
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, none); setKeyEntry("wifi", pair.private, none, arrayOf(certificate)) }
        val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, none) }
        return Server(SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, SecureRandom()) }, until)
    }

    /** Whether [certificate] is that of the node with the id [nodeId], now. */
    internal fun check(certificate: X509Certificate, nodeId: String, nowS: Long = System.currentTimeMillis() / 1000) {
        val problem = try {
            val value = certificate.getExtensionValue(PROOF) ?: throw CertificateException("No proof")
            val (version, key, until, signature) = String(content(content(value)), Charsets.US_ASCII).split('.').also { if (it.size != 4) throw CertificateException("Proof not readable") }
            val publicKey = Base64.getUrlDecoder().decode(key)
            val said = NodeSigner.wifiKeyText(NodeSigner.deriveNodeId(publicKey), fingerprint(certificate.publicKey), until.toLong())
            val signed = Signature.getInstance("SHA256withECDSA").run {
                initVerify(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(publicKey))); update(said); verify(Base64.getUrlDecoder().decode(signature))
            }
            when {
                version != "v1" -> "Unknown version"
                NodeSigner.deriveNodeId(publicKey) != nodeId.uppercase(Locale.ROOT) -> "Another device"
                !signed -> "Not signed by it"
                until.toLong() + CLOCKS_S < nowS -> "Too old"
                else -> null
            }
        } catch (error: CertificateException) { throw error } catch (error: Exception) { throw CertificateException("Proof not readable", error) }
        if (problem != null) throw CertificateException(problem)
    }

    /** Trusts the node with one id, and nobody else. */
    class Expecting(private val nodeId: String) : X509TrustManager {
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) =
            check(chain?.firstOrNull() ?: throw CertificateException("No certificate"), nodeId)
        /** This end is never a server. */
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw CertificateException("Not for clients")
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    /**
     * The id in a form two people can compare from one screen to the other: 60 bits of it, without letters that look alike.
     * To pass for a device, someone would have to find a key with the same 60 bits.
     */
    fun code(nodeId: String): String {
        val first = BigInteger(nodeId.take(15), 16)
        return (11 downTo 0).map { LETTERS[first.shiftRight(it * 5).toInt() and 31] }.joinToString("").chunked(4).joinToString(" ")
    }
    private const val LETTERS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    private fun fingerprint(key: PublicKey) = MessageDigest.getInstance("SHA-256").digest(key.encoded).joinToString("") { "%02x".format(Locale.US, it) }

    // ── The certificate, in DER ──────────────────────────

    private fun der(tag: Int, vararg parts: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        val size = parts.sumOf { it.size }
        write(tag)
        when { size < 0x80 -> write(size); size < 0x100 -> { write(0x81); write(size) }; else -> { write(0x82); write(size shr 8); write(size) } }
        parts.forEach { write(it) }
    }.toByteArray()

    /** What is inside one DER value. */
    private fun content(value: ByteArray): ByteArray {
        val first = value[1].toInt() and 0xff
        val head = if (first < 0x80) 2 else 2 + (first and 0x7f)
        return value.copyOfRange(head, value.size)
    }

    private fun oid(text: String): ByteArray {
        val parts = text.split('.').map { it.toLong() }
        return der(0x06, *(listOf(parts[0] * 40 + parts[1]) + parts.drop(2)).map { part ->
            generateSequence(part) { it shr 7 }.takeWhile { it > 0 }.map { (it and 0x7f).toInt() }.toList().ifEmpty { listOf(0) }.reversed()
                .let { digits -> ByteArray(digits.size) { i -> (digits[i] or if (i < digits.size - 1) 0x80 else 0).toByte() } }
        }.toTypedArray())
    }

    private fun certificate(publicKey: ByteArray, proof: String, fromS: Long, untilS: Long, sign: (ByteArray) -> ByteArray): X509Certificate {
        val algorithm = der(0x30, oid("1.2.840.10045.4.3.2")) // ecdsa-with-SHA256
        val name = der(0x30, der(0x31, der(0x30, oid("2.5.4.3"), der(0x0c, "Enablit".toByteArray()))))
        val time = SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        fun at(seconds: Long): ByteArray = time.format(Date(seconds * 1000)).let { if (it < "2050") der(0x17, it.drop(2).toByteArray()) else der(0x18, it.toByteArray()) }
        val serial = der(0x02, BigInteger(120, SecureRandom()).add(BigInteger.ONE).toByteArray())
        val extension = der(0x30, oid(PROOF), der(0x04, der(0x0c, proof.toByteArray(Charsets.US_ASCII))))
        val body = der(0x30, der(0xa0, der(0x02, byteArrayOf(2))), serial, algorithm, name, der(0x30, at(fromS), at(untilS)), name, publicKey, der(0xa3, der(0x30, extension)))
        val whole = der(0x30, body, algorithm, der(0x03, byteArrayOf(0), sign(body)))
        return CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(whole)) as X509Certificate
    }
}
