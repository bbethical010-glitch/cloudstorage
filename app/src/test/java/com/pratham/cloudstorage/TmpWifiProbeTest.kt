package com.pratham.cloudstorage

import android.app.Application
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

/** TEMPORARY: prints why a device on the same Wi-Fi isn't met on GitHub's Linux. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TmpWifiProbeTest {
    private val here = InetAddress.getByName("127.0.0.1")
    private fun say(what: String, error: Throwable) { println("$what FAIL"); error.printStackTrace(System.out) }

    @Test fun probe() {
        println("PROVIDERS " + java.security.Security.getProviders().joinToString { it.name + " " + it.version })
        println("STORE ${java.security.KeyStore.getDefaultType()} KEYS ${KeyManagerFactory.getDefaultAlgorithm()}")
        println("NETWORK " + java.net.NetworkInterface.getByInetAddress(here)?.let { "${it.name} p2p=${it.isPointToPoint} ${it.interfaceAddresses}" })
        val signer = NodeSigner(object : NodeKeyVault {
            private val key = java.security.KeyPairGenerator.getInstance("EC").apply { initialize(java.security.spec.ECGenParameterSpec("secp256r1")) }.generateKeyPair().let { NodeKey(it.public.encoded, it.private) }
            override fun getOrCreate() = key
            override fun delete() = Unit
        })
        val id = signer.identity().nodeId; val expecting = WifiIdentity.Expecting(id)
        fun context() = SSLContext.getInstance("TLS").apply { init(null, arrayOf(expecting), null) }
        fun okhttp(port: Int) = okhttp3.OkHttpClient.Builder().sslSocketFactory(context().socketFactory, expecting).hostnameVerifier { _, session -> println("VERIFY ${session.javaClass} ${session.peerCertificates.size}"); true }
            .dns(object : okhttp3.Dns { override fun lookup(hostname: String) = listOf(here) }).retryOnConnectionFailure(false).build()
            .newCall(okhttp3.Request.Builder().url("https://enablit-wifi.invalid:$port/api/health").build()).execute().use { println("ANSWER ${it.code}") }

        val server = try { WifiIdentity.server(signer) } catch (error: Throwable) { say("IDENTITY", error); return }
        for (way in listOf("RAW", "OKHTTP")) java.net.ServerSocket(0).use { listen ->
            val serving = Thread { try {
                val caller = listen.accept(); println("$way FROM ${caller.localAddress} ${caller.inetAddress}")
                val secure = server.context.socketFactory.createSocket(caller, null, caller.port, true) as SSLSocket
                secure.useClientMode = false
                secure.enabledProtocols = secure.supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
                secure.use { it.startHandshake(); println("$way SERVER OK ${it.session.protocol} ${it.javaClass}"); it.inputStream.read(ByteArray(4096)); it.outputStream.write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()) }
            } catch (error: Throwable) { say("$way SERVER", error) } }.apply { start() }
            try {
                if (way == "OKHTTP") okhttp(listen.localPort)
                else (context().socketFactory.createSocket(here, listen.localPort) as SSLSocket).use { it.soTimeout = 5_000; it.startHandshake(); println("RAW CLIENT OK ${it.session.protocol}"); it.outputStream.write(1); it.inputStream.read() }
            } catch (error: Throwable) { say("$way CLIENT", error) }
            serving.join(6_000); if (serving.isAlive) println("$way SERVER HANGS " + serving.stackTrace.joinToString("\n"))
        }
        FakeClouds().use { clouds -> WifiDoor(signer, java.net.URI(clouds.address).port).use { door ->
            try { okhttp(door.port) } catch (error: Throwable) { say("DOOR", error) }
            println("DOOR ANSWERS ${Neighbour(id, OtherDevice.Kind.PHONE, here, door.port).answers()}")
        } }
    }
}
