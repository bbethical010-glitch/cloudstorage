package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteClientContractTest {
    private val nodeId = "b".repeat(64)

    @Test
    fun `remote client config normalizes node and relay identity`() {
        val config = RemoteClientContract.create(
            nodeId = nodeId.lowercase(),
            relayBaseUrl = "relay.example.test/",
            username = "owner",
            password = "password-1234"
        )

        assertEquals(nodeId.uppercase(), config.nodeId)
        assertEquals("https://relay.example.test", config.relayBaseUrl)
        assertEquals("owner", config.username)
    }

    @Test
    fun `remote client config rejects incomplete or unsafe authority`() {
        expectIllegalArgument {
            RemoteClientContract.create("short", "https://relay.example.test", "owner", "password-1234")
        }
        expectIllegalArgument {
            RemoteClientContract.create(nodeId, "http://relay.example.test", "owner", "password-1234")
        }
        expectIllegalArgument {
            RemoteClientContract.create(nodeId, "https://relay.example.test", "", "password-1234")
        }
    }

    private fun expectIllegalArgument(block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // Expected contract rejection.
        }
    }
}
