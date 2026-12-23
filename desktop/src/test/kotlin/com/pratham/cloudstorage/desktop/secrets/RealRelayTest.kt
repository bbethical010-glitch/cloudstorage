package com.pratham.cloudstorage.desktop.secrets

import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.RelayTunnelClient
import com.pratham.cloudstorage.RelayTunnelHost
import com.pratham.cloudstorage.desktop.LocalRelay
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyFactory
import java.security.interfaces.ECPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.UUID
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
        val relay = LocalRelay(temporary.root)
        try {
            val first = data { d ->
                NodeSecurity.establishLocalOwner(d.accounts, "owner", "correct horse battery")
                online(d, relay)
            }
            assertNotPlain(folder, slot)
            data { d ->
                assertEquals(first, online(d, relay), "the same address after a restart")
                val second = d.newAddress {}.nodeId
                assertNotEquals(first, second); assertEquals(second, online(d, relay))
                d.forget {}
            }
            assertNull(slot.read())
        } finally {
            relay.close()
            slot.delete()
        }
    }

    /** Connects as the app would; the relay itself has to say that the node is online, and offline again afterwards. */
    private fun online(data: ComputerData, relay: LocalRelay): String {
        val id = data.signer.identity().nodeId
        fun seen() = relay.get("/api/node/$id/status")
        assertEquals("""{"online":false}""", seen())
        val client = RelayTunnelClient(
            RelayTunnelHost(data.accounts, data.signer::signChallenge, data.cache.toFile(), { System.nanoTime() / 1_000_000 }, openPeers = { null }),
            relay.url, id
        )
        try { client.start(); relay.waitFor("the node to be online") { seen() == """{"online":true}""" } } finally { client.stop() }
        relay.waitFor("the node to be offline") { seen() == """{"online":false}""" }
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
}
