package com.pratham.cloudstorage.host

import android.security.keystore.KeyGenParameterSpec
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyPairGeneratorSpi
import java.security.KeyStore
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date

/** "AndroidKeyStore" in memory, so tests can run the phone's node identity code on a plain JVM. */
object FakeAndroidKeyStore {
    private val keys = LinkedHashMap<String, KeyPair>()

    fun install() {
        keys.clear()
        Security.removeProvider("AndroidKeyStore")
        Security.addProvider(object : Provider("AndroidKeyStore", 1.0, "In-memory test double") {
            init {
                put("KeyStore.AndroidKeyStore", Store::class.java.name)
                put("KeyPairGenerator.EC", Generator::class.java.name)
            }
        })
    }

    private class PublicKeyOnly(private val key: PublicKey) : Certificate("test") {
        override fun getEncoded(): ByteArray = key.encoded
        override fun verify(key: PublicKey?) = Unit
        override fun verify(key: PublicKey?, sigProvider: String?) = Unit
        override fun toString() = "test"
        override fun getPublicKey() = key
    }

    class Generator : KeyPairGeneratorSpi() {
        private lateinit var spec: KeyGenParameterSpec
        override fun initialize(keysize: Int, random: SecureRandom?) = Unit
        override fun initialize(params: AlgorithmParameterSpec, random: SecureRandom?) { spec = params as KeyGenParameterSpec }
        // Not "SunEC" by name: Robolectric puts Conscrypt first on Linux (GitHub), and SunEC cannot start behind it.
        override fun generateKeyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(spec.algorithmParameterSpec) }
            .generateKeyPair().also { keys[spec.keystoreAlias] = it }
    }

    class Store : KeyStoreSpi() {
        override fun engineGetEntry(alias: String, protParam: KeyStore.ProtectionParameter?): KeyStore.Entry? =
            keys[alias]?.let { KeyStore.PrivateKeyEntry(it.private, arrayOf(PublicKeyOnly(it.public))) }
        override fun engineGetKey(alias: String, password: CharArray?): Key? = keys[alias]?.private
        override fun engineGetCertificateChain(alias: String): Array<Certificate>? = keys[alias]?.let { arrayOf(PublicKeyOnly(it.public)) }
        override fun engineGetCertificate(alias: String): Certificate? = keys[alias]?.let { PublicKeyOnly(it.public) }
        override fun engineGetCreationDate(alias: String): Date? = null
        override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) = throw UnsupportedOperationException()
        override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<out Certificate>?) = throw UnsupportedOperationException()
        override fun engineSetCertificateEntry(alias: String, cert: Certificate) = throw UnsupportedOperationException()
        override fun engineDeleteEntry(alias: String) { keys.remove(alias) }
        override fun engineAliases() = Collections.enumeration(keys.keys)
        override fun engineContainsAlias(alias: String) = keys.containsKey(alias)
        override fun engineSize() = keys.size
        override fun engineIsKeyEntry(alias: String) = keys.containsKey(alias)
        override fun engineIsCertificateEntry(alias: String) = false
        override fun engineGetCertificateAlias(cert: Certificate): String? = null
        override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
        override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
    }
}
