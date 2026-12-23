package com.pratham.cloudstorage.desktop

import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlin.test.assertNotNull

/** The real relay program on this computer, as a process of its own: it uses another Ktor version. Never the live relay. */
internal class LocalRelay(folder: File) : AutoCloseable {
    private val port = ServerSocket(0).use { it.localPort }
    private val log = File(folder, "relay-$port.log")
    val url = "http://127.0.0.1:$port"
    private val process = ProcessBuilder(
        File(System.getProperty("java.home"), "bin/java").path, "-Djava.net.preferIPv4Stack=true",
        "-cp", File(assertNotNull(System.getProperty("enablit.relay.lib"), "run through Gradle"), "*").path, "com.pratham.cloudstorage.relay.RelayServerKt"
    ).apply {
        environment().keys.removeAll { it.startsWith("RELAY_") || it.startsWith("CONTROL_") || it.startsWith("TURN_") || it.startsWith("METERED_") }
        environment()["PORT"] = "$port"; environment()["RELAY_DATA_DIR"] = File(folder, "relay-data").apply { mkdirs() }.path
        directory(folder); redirectErrorStream(true); redirectOutput(log)
    }.start()

    init { try { waitFor("the relay to start") { get("/api/health") == "ok" } } catch (failure: Throwable) { close(); throw failure } }

    fun get(path: String): String? = runCatching {
        (URL(url + path).openConnection() as HttpURLConnection).run { connectTimeout = 2_000; readTimeout = 5_000; inputStream.use { String(it.readBytes()) } }
    }.getOrNull()

    fun waitFor(what: String, seconds: Long = 30, done: () -> Boolean) {
        val until = System.nanoTime() + seconds * 1_000_000_000
        while (!done()) { check(System.nanoTime() < until) { "Waited $seconds s for $what. The relay said:\n${log.readText().takeLast(3000)}" }; Thread.sleep(50) }
    }

    override fun close() { process.destroy(); if (!process.waitFor(10, TimeUnit.SECONDS)) process.destroyForcibly() }
}
