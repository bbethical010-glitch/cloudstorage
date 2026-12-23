package com.pratham.cloudstorage

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.net.SocketException
import java.net.SocketTimeoutException
import javax.net.SocketFactory
import kotlin.concurrent.thread

class RelayConnectionPolicyTest {
    @Test
    fun `retryable relay failure stays reconnecting instead of terminal error`() {
        assertEquals(TunnelStatus.Reconnecting, RelayConnectionPolicy.statusAfterRetryableFailure())
        assertTrue(RelayConnectionPolicy.HEALTH_TIMEOUT_MS >= 30_000L)
        assertTrue(RelayConnectionPolicy.NETWORK_TIMEOUT_SECONDS >= 45L)
    }

    @Test
    fun `websocket reader reset is recoverable and never classified as process fatal`() {
        assertTrue(RelayConnectionPolicy.isRecoverableTransportFailure(SocketException("Connection reset")))
        assertTrue(RelayConnectionPolicy.isRecoverableTransportFailure(IOException("peer closed")))
    }

    /** A connection whose packets all get lost costs 8 s, then the next address is tried; a slow answer still gets 45 s. */
    @Test
    fun `a dead connection is given up early and a waking relay is not`() {
        ServerSocket(0).use { server ->
            thread(isDaemon = true) {
                server.accept().use { peer ->
                    peer.getInputStream().read(ByteArray(4096))
                    peer.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok".toByteArray())
                }
            }
            val connectLimits = mutableListOf<Int>()
            val sockets = mutableListOf<Socket>()
            val factory = object : SocketFactory() {
                override fun createSocket(): Socket = object : Socket() {
                    override fun connect(endpoint: SocketAddress, timeout: Int) {
                        connectLimits += timeout
                        if (connectLimits.size == 1) throw SocketTimeoutException("every packet lost")
                        super.connect(endpoint, timeout)
                    }
                }.also { sockets += it }
                override fun createSocket(host: String?, port: Int) = error("unused")
                override fun createSocket(host: String?, port: Int, local: InetAddress?, localPort: Int) = error("unused")
                override fun createSocket(host: InetAddress?, port: Int) = error("unused")
                override fun createSocket(host: InetAddress?, port: Int, local: InetAddress?, localPort: Int) = error("unused")
            }
            val answerLimits = mutableListOf<Int>()
            val local = InetAddress.getByName("127.0.0.1")
            val client = RelayConnectionPolicy.configure(OkHttpClient.Builder())
                .socketFactory(factory)
                .dns(object : Dns {
                    override fun lookup(hostname: String) = listOf(local, InetAddress.getByAddress("second", local.address))
                })
                .addNetworkInterceptor { chain ->
                    answerLimits += chain.connection()!!.socket().soTimeout
                    chain.proceed(chain.request())
                }
                .build()
            client.newCall(Request.Builder().url("http://relay.test:${server.localPort}/").build()).execute().use {
                assertEquals("ok", it.body!!.string())
            }
            assertEquals(listOf(8_000, 8_000), connectLimits)
            assertEquals(listOf(45_000), answerLimits)
        }
    }
}
