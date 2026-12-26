package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** A device is switched off just as a browser connects. A connection that is left over uses a library that is gone, and the app ends with it. */
class DirectPeersClosingTest {
    private val said = Collections.synchronizedList(ArrayList<String>())
    private val making = CountDownLatch(1); private val goOn = CountDownLatch(1)
    private val engine = object : DirectEngine {
        override fun open(servers: List<Map<String, String>>, events: DirectLinkEvents): DirectLink {
            said += "open"; making.countDown(); goOn.await(10, TimeUnit.SECONDS); said += "made"
            return object : DirectLink {
                override val state = DirectLinkState.OTHER
                override fun answer(offer: String, onAnswer: (String) -> Unit, onFailure: (String) -> Unit) { said += "answer" }
                override fun addCandidate(mid: String, line: Int, sdp: String) { said += "address" }
                override fun restartIce() { said += "restart" }
                override fun stats(result: (Map<String, StatsEntry>) -> Unit) { said += "stats" }
                override fun close() { said += "link closed" }
            }
        }
        override fun close() { said += "library closed" }
    }

    @Test fun `what is being made is finished and closed before the library`() {
        val peers = DirectPeers(engine, MemoryStore(), java.io.File("unused"), 1, RouteTraffic(MemoryStore()), onSignal = {})
        fun offer(browser: String) = peers.handleSignalingMessage("""{"type":"signal","browserId":"$browser","signal":{"type":"offer","sdp":"v=0"}}""")
        val connecting = thread { offer("one") }
        assertTrue(making.await(10, TimeUnit.SECONDS))
        val closing = thread { peers.destroy() }
        closing.join(300); goOn.countDown()
        listOf(connecting, closing).forEach { it.join(10_000); assertFalse("hangs", it.isAlive) }
        offer("two"); peers.handleSignalingMessage("""{"type":"signal","browserId":"one","signal":{"type":"ice","candidate":"c","sdpMid":"0","sdpMLineIndex":0}}""")
        assertEquals(listOf("open", "made", "answer", "link closed", "library closed"), said)
    }
}
