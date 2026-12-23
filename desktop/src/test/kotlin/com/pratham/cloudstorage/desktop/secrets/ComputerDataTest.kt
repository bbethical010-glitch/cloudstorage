package com.pratham.cloudstorage.desktop.secrets

import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.desktop.drives.DriveChoice
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ComputerDataTest {
    @get:Rule val temporary = TemporaryFolder()
    private val secret = TestSecret()
    private val folder: Path get() = temporary.root.toPath().resolve("Enablit")
    private fun <T> data(use: (ComputerData) -> T): T = ComputerData.open(folder) { secret }.use(use)
    private fun address() = data { it.signer.identity().nodeId }
    private fun reason(use: () -> Unit) = assertFailsWith<KeyUnavailable> { use() }.reason

    @Test fun theAddressStaysAndTheKeyIsAskedForOnce() {
        val first = address()
        secret.reads = 0
        data { d -> repeat(3) { assertEquals(first, d.signer.identity().nodeId) } }
        assertEquals(1, secret.reads)
    }

    @Test fun aKeyThatIsKeptBackIsNeverReplaced() {
        val first = address(); val key = secret.stored!!.copyOf()
        secret.refuses = true
        repeat(2) { assertEquals(KeyUnavailable.Reason.REFUSED, reason { address() }) }
        secret.refuses = false
        assertContentEquals(key, secret.stored); assertEquals(first, address())
        // And on the very first start: "not now" is not "none".
        data { it.forget {} }; secret.refuses = true
        assertEquals(KeyUnavailable.Reason.REFUSED, reason { address() }); assertNull(secret.stored)
    }

    @Test fun aLostOrDamagedKeyNeedsTheOwnersDecision() {
        val first = address(); val key = secret.stored!!
        secret.stored = null
        assertEquals(KeyUnavailable.Reason.MISSING, reason { address() }); assertNull(secret.stored)
        val other = TestSecret().also { slot -> ComputerData.open(temporary.root.toPath().resolve("other")) { slot }.use { it.signer.identity() } }.stored!!
        val halves = { from: ByteArray -> String(from).split('\n') }
        val mixed = listOf(halves(key)[0], halves(key)[1], halves(other)[2]).joinToString("\n").toByteArray()
        for (bad in listOf(ByteArray(0), "nonsense".toByteArray(), key.copyOf(key.size - 9), other, mixed)) {
            secret.stored = bad.copyOf()
            assertEquals(KeyUnavailable.Reason.DAMAGED, reason { address() }); assertContentEquals(bad, secret.stored)
        }
        var stopped = false
        val fresh = data { d -> d.newAddress { stopped = true }.nodeId }
        assertTrue(stopped); assertNotEquals(first, fresh); assertEquals(fresh, address())
    }

    @Test fun aKeyStoredJustBeforeACrashIsKept() {
        val first = address()
        data { it.settings.edit().remove(ComputerKeyVault.ADDRESS).commit() }
        assertEquals(first, address())
        secret.stored = null
        assertEquals(KeyUnavailable.Reason.MISSING, reason { address() })
    }

    @Test fun newAddressKeepsTheOwnerAndStopsHostingFirst() {
        data { d ->
            NodeSecurity.establishLocalOwner(d.accounts, "owner", PASSWORD)
            val first = d.signer.identity().nodeId
            assertFailsWith<IllegalStateException> { d.newAddress { error("could not stop") } }
            assertEquals(first, d.signer.identity().nodeId)
            assertNotEquals(first, d.newAddress {}.nodeId)
            assertTrue(NodeSecurity.verifyOwnerCredentials(d.accounts, "owner", PASSWORD))
        }
    }

    @Test fun theOwnersPasswordIsKeptAsOnThePhone() {
        data { NodeSecurity.establishLocalOwner(it.accounts, "owner", PASSWORD) }
        data { d ->
            assertTrue(NodeSecurity.canServe(d.accounts))
            assertTrue(NodeSecurity.verifyOwnerCredentials(d.accounts, "owner", PASSWORD))
            assertFalse(NodeSecurity.verifyOwnerCredentials(d.accounts, "owner", "$PASSWORD."))
            assertEquals(120_000, d.accounts.getInt("password_hash_iterations", 0)); assertEquals(2, d.accounts.getInt("password_hash_version", 0))
            for (part in listOf("password_salt", "password_hash")) assertEquals(32, Base64.getDecoder().decode(d.accounts.getString(part, null)).size)
        }
        filesIn(folder).forEach { assertFalse(PASSWORD in String(Files.readAllBytes(it), Charsets.ISO_8859_1), it.toString()) }
    }

    @Test fun forgettingLeavesOnlyTheDrive() {
        val drive = temporary.newFolder("Drive").toPath()
        val photo = drive.resolve("photo.jpg").also { Files.write(it, byteArrayOf(1, 2, 3)) }
        val first = data { d ->
            NodeSecurity.establishLocalOwner(d.accounts, "owner", PASSWORD)
            DriveChoice("test-drive", "", "Drive").save(d.settings)
            Files.write(d.uploads.resolve("part"), ByteArray(9))
            // A way out of Enablit's folder and onto the drive: a link, or on Windows a junction, which needs no special rights.
            if (System.getProperty("os.name").startsWith("Windows")) {
                assertEquals(0, ProcessBuilder("cmd", "/c", "mklink", "/J", "${d.cache.resolve("link")}", "$drive").redirectErrorStream(true).start().run { inputStream.readBytes(); waitFor() })
            } else Files.createSymbolicLink(d.cache.resolve("link"), drive)
            assertTrue(Files.exists(d.cache.resolve("link").resolve("photo.jpg")))
            Files.write(folder.resolve(".NodeAuthSettings.json123.new"), "owner".toByteArray())
            val address = d.signer.identity().nodeId
            assertFailsWith<IllegalStateException> { d.forget { error("could not stop") } }
            assertTrue(NodeSecurity.hasAccount(d.accounts))
            d.forget {}
            assertFalse(NodeSecurity.hasAccount(d.accounts)); assertNull(DriveChoice.load(d.settings))
            address
        }
        assertNull(secret.stored); assertContentEquals(byteArrayOf(1, 2, 3), Files.readAllBytes(photo))
        filesIn(folder).forEach { file -> val text = String(Files.readAllBytes(file)); for (trace in listOf("owner", "test-drive", first)) assertFalse(trace in text, "$file: $trace") }
        assertFalse(Files.exists(folder.resolve("uploads"))); assertFalse(Files.exists(folder.resolve("cache")))
        assertNotEquals(first, address())
    }

    @Test fun forgettingGoesOnPastAFailureAndSaysSo() {
        address(); data { NodeSecurity.establishLocalOwner(it.accounts, "owner", PASSWORD) }
        secret.refusesDelete = true
        data { d ->
            assertEquals(1, assertFailsWith<ForgetIncomplete> { d.forget {} }.problems.size)
            assertFalse(NodeSecurity.hasAccount(d.accounts))
        }
        secret.refusesDelete = false
        data { it.forget {} }
        assertNull(secret.stored)
    }

    @Test fun damagedFilesAreNotTakenForAFirstStart() {
        val first = address(); data { NodeSecurity.establishLocalOwner(it.accounts, "owner", PASSWORD) }
        val files = listOf("NodeAuthSettings.json", "cloud_storage_app.json").map(folder::resolve)
        val good = files.map(Files::readAllBytes)
        files.forEach { Files.write(it, "{".toByteArray()) }
        data { d ->
            assertFailsWith<StoreDamaged> { d.accounts }; assertFailsWith<StoreDamaged> { d.settings }
            assertFailsWith<StoreDamaged> { d.signer.identity() }
            // The key must outlive a new address that can't be noted.
            assertFailsWith<StoreDamaged> { d.newAddress {} }; assertTrue(secret.stored != null)
        }
        files.zip(good).forEach { (file, bytes) -> Files.write(file, bytes) }
        assertEquals(first, address()); assertTrue(data { NodeSecurity.hasAccount(it.accounts) })
        // Forgetting is the way out when they can't be repaired.
        files.forEach { Files.write(it, "{".toByteArray()) }
        data { d -> d.forget {}; assertFalse(NodeSecurity.hasAccount(d.accounts)); assertNotEquals(first, d.signer.identity().nodeId) }
    }

    @Test fun enablitRunsOnceAtATime() {
        data {
            repeat(2) { assertFailsWith<AlreadyRunning> { ComputerData.open(folder) { secret } } }
            // Still locked for another program after the refused tries: this one says "free" only if it gets the lock.
            assertEquals("held", otherProgram())
        }
        assertEquals("free", otherProgram())
        address()
    }

    private fun otherProgram(): String {
        val source = temporary.root.toPath().resolve("Lock.java")
        Files.write(source, """class Lock { public static void main(String[] a) throws Exception {
            var c = java.nio.channels.FileChannel.open(java.nio.file.Path.of(a[0]), java.nio.file.StandardOpenOption.WRITE);
            System.out.print(c.tryLock() == null ? "held" : "free"); } }""".toByteArray())
        val java = java.io.File(System.getProperty("java.home"), "bin/java").path
        return ProcessBuilder(java, "$source", "${folder.resolve("in-use")}").redirectError(ProcessBuilder.Redirect.DISCARD).start().run { String(inputStream.readBytes()).also { waitFor() } }
    }

    @Test fun whatACrashLeftBehindIsRemovedAtTheNextStart() {
        address()
        val left = folder.resolve(".NodeAuthSettings.json123.new").also { Files.write(it, "owner".toByteArray()) }
        address()
        assertFalse(Files.exists(left))
    }

    private companion object { const val PASSWORD = "correct horse battery" }
}
