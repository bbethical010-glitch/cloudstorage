package com.pratham.cloudstorage

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NodeIdentityInstrumentedTest {
    @Test
    fun keystore_identity_persists_and_explicit_rotation_changes_node_address() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val first = NodeIdentity.getOrCreate(context)
        val reloaded = NodeIdentity.getOrCreate(context)
        assertEquals(first.nodeId, reloaded.nodeId)
        assertEquals(first.publicKey, reloaded.publicKey)

        val rotated = NodeIdentity.rotate(context)
        assertNotEquals(first.nodeId, rotated.nodeId)
        assertNotEquals(first.publicKey, rotated.publicKey)
        assertTrue(rotated.nodeId.matches(Regex("[A-F0-9]{64}")))
    }
}
