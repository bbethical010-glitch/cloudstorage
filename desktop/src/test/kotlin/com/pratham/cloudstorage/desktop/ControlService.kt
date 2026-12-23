package com.pratham.cloudstorage.desktop

import com.pratham.cloudstorage.ControlCheckinProtocol
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList

/** Answers check-ins as `backend/src/api/index.ts` does, and like it refuses what isn't signed by the key it names. */
internal class ControlService : AutoCloseable {
    class Sent(val path: String, val nodeId: String, val body: String)
    val sent = CopyOnWriteArrayList<Sent>()
    @Volatile var remoteAccess = true
    @Volatile var note = ""
    @Volatile var blocked = false
    @Volatile var up = true
    /** What `GET /v1/public/config` says about versions, and how often it was asked. */
    @Volatile var versions = """{"desktop_latest_macos":"","desktop_min_macos":"","desktop_latest_windows":"","desktop_min_windows":""}"""
    val asked = CopyOnWriteArrayList<String>()

    private val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0).apply {
        createContext("/v1/public/config") { exchange -> exchange.use {
            // Nothing about the computer may come along.
            asked += "${it.requestMethod} ${it.requestURI} " + it.requestHeaders.keys.filter { name -> name.startsWith("X-", ignoreCase = true) || name.equals("Cookie", ignoreCase = true) }
            val answer = versions.toByteArray(); it.sendResponseHeaders(if (up) 200 else 500, answer.size.toLong()); it.responseBody.write(answer)
        } }
        createContext("/") { exchange -> exchange.use {
            val body = it.requestBody.readBytes(); val path = it.requestURI.path
            fun header(name: String) = it.requestHeaders.getFirst("X-Node-$name").orEmpty()
            val text = ControlCheckinProtocol.canonical(header("Id"), header("Timestamp").toLong(), header("Nonce"), ControlCheckinProtocol.sha256Hex(body))
            val key = Base64.getUrlDecoder().decode(header("Public-Key"))
            val good = ControlCheckinProtocol.sha256Hex(key).uppercase() == header("Id") && Signature.getInstance("SHA256withECDSA").run {
                initVerify(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(key))); update(text.toByteArray()); verify(Base64.getUrlDecoder().decode(header("Signature")))
            }
            val (status, answer) = when {
                !up -> 500 to """{"error":"internal_error"}"""
                !good -> 401 to """{"error":"bad_signature"}"""
                path == "/v1/node/forget" -> 200 to """{"ok":true}"""
                else -> 200 to """{"ok":true,"blocked":$blocked,"config":{"min_app_version_code":999,"remote_access_enabled":$remoteAccess,"maintenance_banner":"$note"},"nextCheckinSeconds":21600}"""
            }
            if (status == 200) sent += Sent(path, header("Id"), String(body))
            it.sendResponseHeaders(status, answer.length.toLong()); it.responseBody.write(answer.toByteArray())
        } }
        start()
    }
    val url = "http://127.0.0.1:${server.address.port}"
    override fun close() = server.stop(0)
}
