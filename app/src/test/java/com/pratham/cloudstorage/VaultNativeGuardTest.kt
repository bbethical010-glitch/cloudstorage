package com.pratham.cloudstorage

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

/** S14: the native app never writes plaintext into SecureVault nor opens vault ciphertext as a file. */
class VaultNativeGuardTest {
    @Test fun `vault paths and encrypted names are recognised`() {
        assertTrue(VaultPathPolicy.isInVault(CanonicalStoragePath.parse("SecureVault")))
        assertTrue(VaultPathPolicy.isInVault(CanonicalStoragePath.parse("SecureVault/abc.vault1")))
        assertFalse(VaultPathPolicy.isInVault(CanonicalStoragePath.parse("Docs/SecureVault")))
        assertFalse(VaultPathPolicy.isInVault(CanonicalStoragePath.parse("")))
        assertTrue(VaultPathPolicy.isEncryptedItem(CanonicalStoragePath.parse("Docs/x.vault1"), "x.vault1"))
        assertFalse(VaultPathPolicy.isEncryptedItem(CanonicalStoragePath.parse("Docs/x.txt"), "x.txt"))
    }

    @Test fun nativeCreateRenameAndOpenInsideTheVaultAreRefusedWithoutTouchingStorage() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("SecureVault", true); provider.add("SecureVault/RVNDVgECsecret.vault1")
        val controller = NativeFilesController(this, { NativeFileRepository(provider) {} }, Dispatchers.Unconfined)
        controller.refresh(CanonicalStoragePath.parse("SecureVault")); yield()
        assertEquals("SecureVault", controller.state.value.path.relative)
        val stored = controller.state.value.folder!!.entries.single()

        controller.create("plain-folder"); yield()
        assertEquals(VaultPathPolicy.NATIVE_WRITE_MESSAGE, controller.state.value.error)
        controller.rename(stored, "plain-name.txt"); yield()
        assertEquals(VaultPathPolicy.NATIVE_WRITE_MESSAGE, controller.state.value.error)
        var launched = false
        controller.open(stored) { _, _ -> launched = true }; yield()
        assertFalse("vault ciphertext must not be handed to a viewer", launched)
        assertEquals(VaultPathPolicy.NATIVE_OPEN_MESSAGE, controller.state.value.error)

        controller.refresh(); yield()
        assertEquals(listOf("RVNDVgECsecret.vault1"), controller.state.value.folder!!.entries.map { it.document.name })
    }
    @Test fun theVaultFolderIsNotListedWhileTheVaultIsTurnedOff() = runBlocking {
        val provider = TestNativeDocuments(); provider.add("SecureVault", true); provider.add("SecureVault/RVNDVgECsecret.vault1")
        provider.add("Docs", true); provider.add("Docs/SecureVault", true)
        val controller = NativeFilesController(this, { NativeFileRepository(provider) {} }, Dispatchers.Unconfined)
        controller.refresh(); yield()
        assertEquals(listOf("Docs"), controller.state.value.folder!!.entries.map { it.document.name })
        controller.navigate(controller.state.value.folder!!.entries.single()); yield()
        assertEquals("only the top-level vault folder is hidden", listOf("SecureVault"), controller.state.value.folder!!.entries.map { it.document.name })
        assertTrue("its files stay on the drive", "SecureVault/RVNDVgECsecret.vault1" in provider.rows)
        assertEquals("nothing is written", emptyList<String>(), provider.writes)
    }
}
