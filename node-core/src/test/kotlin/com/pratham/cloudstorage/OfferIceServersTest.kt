package com.pratham.cloudstorage

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfferIceServersTest {
    @Test
    fun offerCarriesFreshTurnCredentials() {
        val msg = Gson().fromJson(
            """{"type":"signal","browserId":"b","signal":{"type":"offer","sdp":"v=0"},
               "iceServers":[{"urls":"stun:stun.example:3478"},
                             {"urls":"turn:turn.example:3478?transport=udp","username":"1800000000:ABC","credential":"c2VjcmV0"}]}""",
            Map::class.java
        )
        assertEquals(
            listOf(
                mapOf("urls" to "stun:stun.example:3478"),
                mapOf("urls" to "turn:turn.example:3478?transport=udp", "username" to "1800000000:ABC", "credential" to "c2VjcmV0")
            ),
            parseOfferIceServers(msg["iceServers"])
        )
    }

    @Test
    fun missingOrMalformedServersKeepTheCurrentOnes() {
        assertNull(parseOfferIceServers(null))
        assertNull(parseOfferIceServers("turn:x"))
        assertNull(parseOfferIceServers(emptyList<Any>()))
        assertNull(parseOfferIceServers(listOf(mapOf("urls" to 5), "x", mapOf("username" to "u"))))
    }
}
