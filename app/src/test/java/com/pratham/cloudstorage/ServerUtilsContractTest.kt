package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerUtilsContractTest {
    private val nodeId = "a".repeat(64)

    @Test
    fun `custom relay origin is preserved for node and invite URLs`() {
        val relay = "https://relay.example.test/custom/"

        assertEquals(
            "https://relay.example.test/custom/node/${nodeId.uppercase()}",
            NodeUrlBuilder.buildWebConsoleUrl(relay, nodeId)
        )
        assertEquals(
            "https://relay.example.test/custom/#/console/${nodeId.uppercase()}?invite=invite-code&v=1",
            NodeUrlBuilder.buildRoleInviteUrl(relay, nodeId, "invite-code")
        )
    }

    @Test
    fun `invalid node identity cannot be placed into advertised URLs`() {
        assertNull(NodeUrlBuilder.buildWebConsoleUrl("https://relay.example.test", "known-prefix-only"))
        assertFalse(isValidNodeId("known-prefix-only"))
        assertTrue(isValidNodeId(nodeId))
    }

    @Test
    fun `loopback-only listener never advertises a LAN address`() {
        assertEquals("http://127.0.0.1:8080", buildLocalAccessUrl())
        assertTrue(buildLocalAccessUrls().isEmpty())
        assertTrue(buildAdvertisedLocalAccessUrls("127.0.0.1").isEmpty())
    }

    @Test
    fun `relay URLs reject credentials query and insecure non-local origins`() {
        assertFalse(isAllowedRelayBaseUrl("https://user:password@relay.example.test"))
        assertFalse(isAllowedRelayBaseUrl("https://relay.example.test/?token=secret"))
        assertFalse(isAllowedRelayBaseUrl("http://relay.example.test"))
        assertTrue(isAllowedRelayBaseUrl("http://127.0.0.1:8787"))
    }
}
