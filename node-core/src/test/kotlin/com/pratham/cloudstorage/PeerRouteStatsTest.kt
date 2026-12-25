package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The route is read from WebRTC's statistics: the pair in use, not one that was only tried. */
class PeerRouteStatsTest {
    private fun candidate(type: String) = StatsEntry("local-candidate", mapOf("candidateType" to type))
    private fun pair(local: String, remote: String, nominated: Boolean = false) =
        StatsEntry("candidate-pair", mapOf("localCandidateId" to local, "remoteCandidateId" to remote, "nominated" to nominated, "state" to "succeeded"))

    private val ends = mapOf("host" to candidate("host"), "srflx" to candidate("srflx"), "relay" to candidate("relay"))

    @Test fun `the pair the transport names is the one in use`() {
        val stats = ends + mapOf("tried" to pair("host", "srflx", nominated = true), "used" to pair("relay", "srflx"),
            "T" to StatsEntry("transport", mapOf("selectedCandidatePairId" to "used")))
        assertEquals("relay" to "srflx", selectedCandidateTypes(stats))
    }

    @Test fun `without that, the nominated pair counts`() {
        assertEquals("host" to "srflx", selectedCandidateTypes(ends + mapOf("a" to pair("relay", "host"), "b" to pair("host", "srflx", nominated = true))))
    }

    @Test fun `nothing is claimed before a pair is chosen`() {
        assertNull(selectedCandidateTypes(ends + mapOf("a" to pair("host", "srflx"))))
    }
}
