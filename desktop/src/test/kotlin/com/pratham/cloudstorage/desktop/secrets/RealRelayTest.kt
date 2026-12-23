package com.pratham.cloudstorage.desktop.secrets

import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.RelayTunnelClient
import com.pratham.cloudstorage.RelayTunnelHost
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyFactory
import java.security.interfaces.ECPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** This system's own key store and the real relay program, run on this computer. Never the live relay. */
class RealRelayTest {
    @get:Rule val temporary = TemporaryFolder()
    private val name = "test-${UUID.randomUUID()}"

    @Test fun aComputerPassesTheRelaysChallengeWithAKeyFromTheSystemsStore() {
        val folder = temporary.root.toPath().resolve("Enablit")
        val slot = systemSecret(name, folder)
        fun <T> data(use: (ComputerData) -> T) = ComputerData.open(folder) { systemSecret(name, it) }.use(use)
        val port = ServerSocket(0).use { it.localPort }
        val log = temporary.newFile("relay.log")
        val relay = relay(port, log)
        try {
            waitFor("the relay to start", log) { get("http://127.0.0.1:$port/api/health") == "ok" }
            val first = data { d ->
                NodeSecurity.establishLocalOwner(d.accounts, "owner", "correct horse battery")
                online(d, port, log)
            }
            assertNotPlain(folder, slot)
            data { d ->
                assertEquals(first, online(d, port, log), "the same address after a restart")
                val second = d.newAddress {}.nodeId
                assertNotEquals(first, second); assertEquals(second, online(d, port, log))
                d.forget {}
            }
            assertNull(slot.read())
        } finally {
            relay.destroy(); if (!relay.waitFor(10, TimeUnit.SECONDS)) relay.destroyForcibly()
            slot.delete()
        }
    }

    /** Connects as the app would; the relay itself has to say that the node is online, and offline again afterwards. */
    private fun online(data: ComputerData, port: Int, log: File): String {
        val id = data.signer.identity().nodeId
        fun seen() = get("http://127.0.0.1:$port/api/node/$id/status")
        assertEquals("""{"online":false}""", seen())
        val client = RelayTunnelClient(
            RelayTunnelHost(data.accounts, data.signer::signChallenge, data.cache.toFile(), { System.nanoTime() / 1_000_000 }, openPeers = { null }),
            "http://127.0.0.1:$port", id
        )
        try { client.start(); waitFor("the node to be online", log) { seen() == """{"online":true}""" } } finally { client.stop() }
        waitFor("the node to be offline", log) { seen() == """{"online":false}""" }
        return id
    }

    /** The private key in none of the forms it could be written in, in any file Enablit has here. */
    private fun assertNotPlain(folder: Path, slot: SecretSlot) {
        val secret = assertNotNull(slot.read())
        val private = Base64.getDecoder().decode(String(secret).split('\n')[2])
        val number = (KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(private)) as ECPrivateKey).s.toByteArray().dropWhile { it == 0.toByte() }.toByteArray()
        val forms = listOf(secret, private, number).flatMap { listOf(it, Base64.getEncoder().encode(it).dropLastWhile { c -> c == '='.code.toByte() }.toByteArray(), it.joinToString("") { b -> "%02x".format(b) }.toByteArray()) }
            .map { String(it, Charsets.ISO_8859_1) }
        val files = filesIn(folder)
        assertTrue(files.any { it.fileName.toString() == "cloud_storage_app.json" })
        for (file in files) {
            // Windows locks "in-use" against reading, also for this process.
            val text = if (file.fileName.toString() == "in-use") { assertEquals(0, Files.size(file)); "" } else String(Files.readAllBytes(file), Charsets.ISO_8859_1)
            forms.forEach { assertFalse(it in text || it.uppercase() in text, "$file holds the private key") }
        }
    }

    private fun relay(port: Int, log: File): Process {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val libraries = File(assertNotNull(System.getProperty("enablit.relay.lib"), "run through Gradle"), "*").path
        return ProcessBuilder(java, "-Djava.net.preferIPv4Stack=true", "-cp", libraries, "com.pratham.cloudstorage.relay.RelayServerKt").apply {
            environment().keys.removeAll { it.startsWith("RELAY_") || it.startsWith("CONTROL_") || it.startsWith("TURN_") || it.startsWith("METERED_") }
            environment()["PORT"] = "$port"; environment()["RELAY_DATA_DIR"] = temporary.newFolder("relay-data").path
            directory(temporary.root); redirectErrorStream(true); redirectOutput(log)
        }.start()
    }

    private fun waitFor(what: String, log: File, seconds: Long = 30, done: () -> Boolean) {
        val until = System.nanoTime() + seconds * 1_000_000_000
        while (!done()) { check(System.nanoTime() < until) { "Waited $seconds s for $what. The relay said:\n${log.readText().takeLast(3000)}" }; Thread.sleep(50) }
    }

    private fun get(url: String): String? = runCatching {
        (URL(url).openConnection() as HttpURLConnection).run { connectTimeout = 2_000; readTimeout = 5_000; inputStream.use { String(it.readBytes()) } }
    }.getOrNull()
}
