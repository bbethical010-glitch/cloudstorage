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
}
