package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test

/** S17: manual node entry accepts what people can actually paste; a short code never identifies a node. */
class NodeIdInputTest {
    private val id = "cd".repeat(32)

    @Test fun `node id, console link and join link are accepted`() {
        assertEquals(id.uppercase(), nodeIdFromUserInput(id))
        assertEquals(id.uppercase(), nodeIdFromUserInput("  $id  "))
        assertEquals(id.uppercase(), nodeIdFromUserInput("https://easy-storage-relay.onrender.com/node/$id"))
        assertEquals(id.uppercase(), nodeIdFromUserInput("https://easy-storage-relay.onrender.com/node/$id/"))
        assertEquals(id.uppercase(), nodeIdFromUserInput(JoinLinkContract.qrPayload(id)!!))
    }

    @Test fun `short codes and malformed links are refused`() {
        for (bad in listOf("", "684-920", "684920", id.drop(1), "https://x.test/node/$id/files", "ftp://x.test/node/$id", "ENABLIT_NODE")) {
            assertNull(bad, nodeIdFromUserInput(bad))
        }
    }
}
