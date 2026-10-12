package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JoinLinkContractTest {
    private val node = "a".repeat(64)
    private val host = "invite.easystoragecloud.app"

    @Test fun `accepts exact custom and verified https join links`() {
        val custom = JoinLinkContract.parseUri("easystoragecloud://join?code=$node&v=1", host)
        assertEquals(node.uppercase(), custom?.nodeId)
        assertEquals(JoinLinkContract.Source.CUSTOM_SCHEME, custom?.source)

        val appLink = JoinLinkContract.parseUri("https://$host/join?code=$node&v=1", host)
        assertEquals(node.uppercase(), appLink?.nodeId)
        assertEquals(JoinLinkContract.Source.APP_LINK, appLink?.source)
    }

    @Test fun `qr accepts a node id or a valid join url but never an arbitrary url`() {
        assertEquals(node.uppercase(), JoinLinkContract.parseQr(node, host)?.nodeId)
        assertEquals(JoinLinkContract.Source.QR_CODE, JoinLinkContract.parseQr("https://$host/join?code=$node&v=1", host)?.source)
        assertNull(JoinLinkContract.parseQr("https://attacker.invalid/join?code=$node", host))
        assertNull(JoinLinkContract.parseQr("javascript:alert(1)", host))
    }

    @Test fun `rejects malformed duplicated or mismatched selectors`() {
        val invalid = listOf(
            "easystoragecloud://join",
            "easystoragecloud://join?code=${node}&code=${node}",
            "easystoragecloud://join?code=$node&v=2",
            "easystoragecloud://join?code=${node.dropLast(1)}",
            "easystoragecloud://other?code=$node",
            "https://$host/not-join?code=$node",
            "https://$host/join?code=$node#fragment",
            "https://$host/join?code=$node&next=https%3A%2F%2Fattacker.invalid"
        )
        invalid.forEach { assertNull(it, JoinLinkContract.parseUri(it, host)) }
        assertTrue(JoinLinkContract.parseUri("HTTPS://$host/join?code=$node&v=1", host)?.nodeId == node.uppercase())
    }
}
