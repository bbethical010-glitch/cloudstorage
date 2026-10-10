package com.pratham.cloudstorage

import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.Protocol
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.atomic.AtomicLong

/** Observes the existing relay client; never reads bodies, headers or credentials. */
internal class RelayNetworkDiagnostics(call: Call) : EventListener() {
    private val id = nextId.incrementAndGet()
    private val started = System.nanoTime()
    private val operation = when (call.request().url.encodedPath) {
        "/health" -> "health"
        "/agent/connect" -> "agent-connect"
        else -> "relay-http"
    }

    private fun event(name: String, detail: String = "") {
        val elapsed = (System.nanoTime() - started) / 1_000_000
        DebugEventLogger.log("NET call=$id op=$operation elapsedMs=$elapsed $name $detail")
    }

    override fun callStart(call: Call) = event("CALL_START")
    override fun dnsStart(call: Call, domainName: String) = event("DNS_START")
    override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) =
        event("DNS_END", "count=${inetAddressList.size}")
    override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) =
        event("CONNECT_START", "proxy=${proxy.type()}")
    override fun secureConnectStart(call: Call) = event("TLS_START")
    override fun secureConnectEnd(call: Call, handshake: Handshake?) =
        event("TLS_END", "version=${handshake?.tlsVersion?.javaName} cipher=${handshake?.cipherSuite?.javaName}")
    override fun connectEnd(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy, protocol: Protocol?) =
        event("CONNECT_END", "protocol=$protocol")
    override fun connectFailed(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy, protocol: Protocol?, ioe: IOException) {
        event("CONNECT_FAILED")
        DebugEventLogger.failure("NET call=$id connect", ioe)
    }
    override fun responseHeadersEnd(call: Call, response: Response) =
        event("HTTP_RESPONSE", "status=${response.code}")
    override fun callEnd(call: Call) = event("CALL_END")
    override fun callFailed(call: Call, ioe: IOException) {
        event("CALL_FAILED")
        DebugEventLogger.failure("NET call=$id request", ioe)
    }

    companion object { private val nextId = AtomicLong() }
}
