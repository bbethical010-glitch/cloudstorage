package com.pratham.cloudstorage.desktop

import java.io.File
import java.net.BindException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlin.test.assertNotNull

/** The real relay program on this computer, as a process of its own: it uses another Ktor version. Never the live relay. */
internal class LocalRelay(private val folder: File) : AutoCloseable {
    private var port = 0
    private lateinit var log: File
    private lateinit var process: Process
    val url get() = "http://127.0.0.1:$port"

    init {
        var tries = 1
        start()
        try {
            waitFor("the relay to start") {
                // Seen on 2026-12-25: another program got the port as well, and answered in the relay's place.
                while (portIsShared()) { check(tries++ < 5) { "Other programs took five ports in a row" }; close(); start() }
                get("/api/health") == "ok"
            }
        } catch (failure: Throwable) { close(); throw failure }
    }

    private fun start() {
        port = ServerSocket(0).use { it.localPort }; log = File(folder, "relay-$port.log")
        process = ProcessBuilder(
            File(System.getProperty("java.home"), "bin/java").path, "-Djava.net.preferIPv4Stack=true",
            "-cp", File(assertNotNull(System.getProperty("enablit.relay.lib"), "run through Gradle"), "*").path, "com.pratham.cloudstorage.relay.RelayServerKt"
        ).apply {
            environment().keys.removeAll { it.startsWith("RELAY_") || it.startsWith("CONTROL_") || it.startsWith("TURN_") || it.startsWith("METERED_") }
            environment()["PORT"] = "$port"; environment()["RELAY_DATA_DIR"] = File(folder, "relay-data").apply { mkdirs() }.path
            directory(folder); redirectErrorStream(true); redirectOutput(log)
        }.start()
    }

    /** The relay listens on every address. A Mac lets another program have the same port on 127.0.0.1 only, and gives it what is sent there. */
    private fun portIsShared() = System.getProperty("os.name").startsWith("Mac") &&
        try { ServerSocket(port, 1, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).close(); false } catch (_: BindException) { true }

    fun get(path: String): String? = runCatching {
        (URL(url + path).openConnection() as HttpURLConnection).run { connectTimeout = 2_000; readTimeout = 5_000; inputStream.use { String(it.readBytes()) } }
    }.getOrNull()

    fun waitFor(what: String, seconds: Long = 30, done: () -> Boolean) {
        val until = System.nanoTime() + seconds * 1_000_000_000
        while (!done()) { check(System.nanoTime() < until) { "Waited $seconds s for $what. The relay said:\n${log.readText().takeLast(3000)}" }; Thread.sleep(50) }
    }

    override fun close() { process.destroy(); if (!process.waitFor(10, TimeUnit.SECONDS)) process.destroyForcibly() }
}
