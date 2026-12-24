package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test

/** S13 (V2): the QR shown by Home/Shared/Remote must be exactly what the scanner accepts. */
class JoinLinkQrPayloadTest {
    private val nodeId = "ab".repeat(32)

    @Test fun `qr payload round-trips through the scanner contract`() {
        val payload = JoinLinkContract.qrPayload(nodeId)
        assertEquals("easystoragecloud://join?code=${nodeId.uppercase()}&v=1", payload)
        val target = JoinLinkContract.parseQr(payload!!, "invite.example.app")
        assertEquals(nodeId.uppercase(), target?.nodeId)
        assertEquals(JoinLinkContract.Source.QR_CODE, target?.source)
    }

    @Test fun `no placeholder payload for a missing or invalid node id`() {
        assertNull(JoinLinkContract.qrPayload(""))
        assertNull(JoinLinkContract.qrPayload("842910"))
        assertNull(JoinLinkContract.qrPayload("ENABLIT_NODE"))
        assertNull(JoinLinkContract.parseQr("ENABLIT_NODE", "invite.example.app"))
    }

    /** A computer shows its web address as its code (`ComputerNode.link`), so that any camera can open it. The app refused it (2026-12-24). */
    @Test fun `a computer's code leads to its cloud in the browser`() {
        val relay = "https://easy-storage-relay.onrender.com"
        val code = NodeUrlBuilder.buildWebConsoleUrl(relay, nodeId)!!
        for (scanned in listOf(code, "$code/", " $code ", code.lowercase(), code.uppercase())) {
            val target = JoinLinkContract.parseWebLink(scanned, "$relay/")
            assertEquals(scanned, nodeId.uppercase(), target?.nodeId)
            assertEquals(JoinLinkContract.Source.WEB_LINK, target?.source)
        }
    }

    @Test fun `only an address on this app's own service opens`() {
        val relay = "https://relay.example"
        for (bad in listOf("https://attacker.invalid/node/$nodeId", "http://relay.example/node/$nodeId", "https://relay.example@attacker.invalid/node/$nodeId",
            "https://relay.example.attacker.invalid/node/$nodeId", "https://relay.example/x/node/$nodeId", "https://relay.example/node/$nodeId?next=https://attacker.invalid",
            "https://relay.example/node/${nodeId.drop(1)}", "https://relay.example:444/node/$nodeId", "javascript:alert(1)//node/$nodeId", nodeId, "")) {
            assertNull(bad, JoinLinkContract.parseWebLink(bad, relay))
        }
        assertNull(JoinLinkContract.parseWebLink("https://relay.example/node/$nodeId", ""))
        assertNull("a phone's own code still goes the other way", JoinLinkContract.parseWebLink(JoinLinkContract.qrPayload(nodeId)!!, relay))
    }
}
