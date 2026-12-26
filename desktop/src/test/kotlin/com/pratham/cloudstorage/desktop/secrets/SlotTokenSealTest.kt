package com.pratham.cloudstorage.desktop.secrets

import com.pratham.cloudstorage.OtherCloudSignIn
import com.pratham.cloudstorage.OtherDevice
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SlotTokenSealTest {
    @get:Rule val temporary = TemporaryFolder()
    private val slot = TestSecret()
    private fun seal() = SlotTokenSeal { slot }

    @Test fun `a sign-in opens again only here and only for the same device`() {
        val sealed = seal().seal("secret token", "A|https://x")
        assertFalse("secret" in sealed); assertNotEquals(sealed, seal().seal("secret token", "A|https://x"))
        assertEquals("secret token", seal().open(sealed, "A|https://x"))
        assertNull(seal().open(sealed, "B|https://x")); assertNull(seal().open(sealed.dropLast(6) + "AAAAA=", "A|https://x")); assertNull(seal().open("no", "A|https://x"))
        slot.stored = ByteArray(32) { 7 }; assertNull(seal().open(sealed, "A|https://x"))
    }

    @Test fun `a key that is kept back is not replaced, a lost or damaged one is`() {
        val sealed = seal().seal("token", "A"); val key = slot.stored!!
        slot.refuses = true; assertFailsWith<KeyUnavailable> { seal().open(sealed, "A") }; assertFailsWith<KeyUnavailable> { seal().seal("other", "A") }
        slot.refuses = false; assertTrue(key.contentEquals(slot.stored!!)); assertEquals("token", seal().open(sealed, "A"))
        slot.stored = byteArrayOf(1); assertNull(seal().open(sealed, "A")); assertEquals("new", seal().run { open(seal("new", "A"), "A") })
    }

    @Test fun `the system is asked for the key only once there is a device, and removing the data takes both`() {
        val folder = temporary.root.toPath().resolve("Enablit")
        ComputerData.open(folder, { slot }) { TestSecret() }.use { data ->
            assertTrue(data.devices.all().isEmpty()); assertEquals(0, slot.reads)
            val device = data.devices.signedIn("A".repeat(64), "Laptop", OtherDevice.Kind.UNKNOWN, "https://x.example", OtherCloudSignIn("token", "maya", 0, setOf("BROWSE")), chosen = true)
            assertEquals("token", data.devices.token(device)); data.savedFiles.remember(device.nodeId, "a", 1, 1, "/place")
        }
        assertTrue(filesIn(folder).none { "token" == Files.readString(it) || "\"token\"" in Files.readString(it) })
        ComputerData.open(folder, { slot }) { TestSecret() }.use { data ->
            assertEquals("Laptop", data.devices.all().single().name); assertEquals("/place", data.savedFiles.placeOf("A".repeat(64), "a", 1, 1))
            data.forget {}
            assertTrue(data.devices.all().isEmpty()); assertNull(slot.stored); assertNull(data.savedFiles.placeOf("A".repeat(64), "a", 1, 1))
        }
        assertTrue(filesIn(folder).none { "Laptop" in Files.readString(it) || "/place" in Files.readString(it) })
    }
}
