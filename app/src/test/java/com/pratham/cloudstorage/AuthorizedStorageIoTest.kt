package com.pratham.cloudstorage

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class AuthorizedStorageIoTest {
    @Test fun `allowed copies preserve exact bytes and empty files`() {
        for (bytes in listOf(byteArrayOf(), ByteArray(150_000) { (it % 251).toByte() })) {
            val output = ByteArrayOutputStream()
            assertEquals(bytes.size.toLong(), AuthorizedStorageIo.copy(ByteArrayInputStream(bytes), output, "Common/file", { true }))
            assertArrayEquals(bytes, output.toByteArray())
        }
    }

    @Test fun `authority loss during provider read must not publish the returned bytes`() {
        var active = true
        val input = object : ByteArrayInputStream("synthetic private bytes".toByteArray()) {
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                active = false
                return super.read(bytes, offset, length)
            }
        }
        val output = ByteArrayOutputStream()
        try {
            AuthorizedStorageIo.copy(input, output, "Common/file", { active })
            fail("Copy completed after root/session authority loss")
        } catch (_: StorageDeniedException) { }
        assertEquals(0, output.size())
    }

    @Test fun `logout during a stream prevents all subsequent chunks`() {
        val prefs = MemoryPreferences()
        NodeSecurity.establishLocalOwner(prefs, "owner", "synthetic owner password")
        val token = NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "viewer")
        val principal = StoragePrincipal((NodeSecurity.sessionStatus(prefs, token) as NodeSecurity.SessionStatus.Valid).record)
        val output = object : ByteArrayOutputStream() {
            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                super.write(bytes, offset, length)
                NodeSecurity.logout(prefs, token)
            }
        }
        try {
            AuthorizedStorageIo.copy(ByteArrayInputStream(ByteArray(150_000)), output, "Common/file", { principal.active(prefs) && principal.allows(it) })
            fail("Revoked session completed the stream")
        } catch (_: StorageDeniedException) { }
        assertTrue(output.size() in 1..65_536)
    }
}
