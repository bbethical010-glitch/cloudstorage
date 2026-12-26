package com.pratham.cloudstorage.desktop.host

import com.pratham.cloudstorage.DirectChannel
import com.pratham.cloudstorage.DirectChannelEvents
import com.pratham.cloudstorage.DirectLink
import com.pratham.cloudstorage.DirectLinkEvents
import com.pratham.cloudstorage.DirectLinkState
import org.junit.Test
import java.nio.ByteBuffer
import java.util.Random
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The real library, closed at any moment. Used after it was freed it takes the whole process with it, so a fault here
 * ends the test run itself (SIGSEGV, exit value 134). Closing that waits for itself is the other way to get it wrong.
 */
class DirectClosingTest {
    private open class Events : DirectLinkEvents {
        override fun candidate(mid: String?, line: Int, sdp: String) {}
        override fun channel(channel: DirectChannel) {}
        override fun state(state: DirectLinkState) {}
        override fun routeChanged() {}
    }
    private fun List<Thread>.end(what: String) = forEach { it.join(15_000); assertFalse(it.isAlive, "$what hangs: " + it.stackTrace.take(8).joinToString(" < ")) }

    @Test fun `a cloud may be switched off while a connection is being made`() {
        val offered = CompletableFuture<String>(); val addresses = CopyOnWriteArrayList<Triple<String, Int, String>>()
        Caller(listOf("control", "files"), onCandidate = { addresses += Triple(it.sdpMid, it.sdpMLineIndex, it.sdp) }, onText = { _, _ -> }).use { caller ->
            caller.call { offered.complete(it) }; val offer = offered.get(10, TimeUnit.SECONDS); Thread.sleep(500)
            val random = Random(7)
            repeat(400) {
                val engine = checkNotNull(ComputerDirectEngine.orNull())
                val making = thread(isDaemon = true) {
                    val link = engine.open(emptyList(), Events()) ?: return@thread
                    link.answer(offer, {}, {}); addresses.forEach { (mid, line, sdp) -> link.addCandidate(mid, line, sdp) }; link.stats {}; link.restartIce(); link.state; link.close()
                }
                val until = System.nanoTime() + random.nextInt(6_000) * 1_000L; while (System.nanoTime() < until) Thread.onSpinWait()
                val closing = List(2) { thread(isDaemon = true) { engine.close() } }
                closing.end("closing"); listOf(making).end("connecting")
                assertNull(engine.open(emptyList(), Events()), "a closed library makes nothing"); assertNull(engine.call(emptyList(), emptyMap(), Events()))
            }
        }
    }

    /** As it is while files are sent: several threads send, the library's own thread answers, and all are cut off. */
    @Test fun `a cloud may be switched off in the middle of sending`() {
        val echoes = AtomicInteger()
        repeat(12) { round ->
            val engine = checkNotNull(ComputerDirectEngine.orNull()); val post = Executors.newSingleThreadExecutor(); val stop = AtomicBoolean()
            fun pass(what: () -> Unit) { try { post.execute(what) } catch (over: RejectedExecutionException) { /* The round is over. */ } }
            lateinit var caller: Caller; lateinit var link: DirectLink; val there = CopyOnWriteArrayList<DirectChannel>()
            link = checkNotNull(engine.open(emptyList(), object : Events() {
                override fun candidate(mid: String?, line: Int, sdp: String) = pass { caller.candidate(mid.orEmpty(), line, sdp) }
                override fun channel(channel: DirectChannel) {
                    channel.listen(object : DirectChannelEvents { override fun text(text: String) { channel.buffered; channel.send(ByteBuffer.wrap(text.toByteArray()), binary = false) } })
                    there += channel
                }
                override fun routeChanged() { link.stats {} }
            }))
            caller = Caller(listOf("control", "files"), onCandidate = { pass { link.addCandidate(it.sdpMid, it.sdpMLineIndex, it.sdp) } }, onText = { _, _ -> echoes.incrementAndGet() })
            caller.call { offer -> pass { link.answer(offer, { pass { caller.answered(it) } }, { caller.open.completeExceptionally(IllegalStateException(it)) }) } }
            caller.open.get(20, TimeUnit.SECONDS)
            val until = System.nanoTime() + 5_000_000_000; while (there.size < 2) { check(System.nanoTime() < until) { "no channels" }; Thread.sleep(5) }
            val busy = List(3) { thread(isDaemon = true) { val piece = ByteArray(65_536); while (!stop.get()) there.forEach { if (it.isOpen && it.buffered < 2_000_000) it.send(ByteBuffer.wrap(piece), binary = true) } } } +
                thread(isDaemon = true) { while (!stop.get()) { caller.send("control", "hello"); Thread.sleep(1) } } +
                thread(isDaemon = true) { while (!stop.get()) { link.state; link.stats {}; Thread.sleep(1) } }
            Thread.sleep(40L + round * 5)
            // Each way it can happen: all at once, a connection first, and its channels first.
            val closing = thread(isDaemon = true) { if (round % 3 == 2) there.forEach { it.close() }; if (round % 3 > 0) link.close(); engine.close() }
            listOf(closing).end("closing"); Thread.sleep(5); stop.set(true); busy.end("sending")
            there.forEach { assertFalse(it.isOpen); assertFalse(it.send(ByteBuffer.wrap(ByteArray(1)), binary = true)); assertEquals(0L, it.buffered); it.close() }; link.close(); engine.close()
            post.shutdownNow(); post.awaitTermination(5, TimeUnit.SECONDS); caller.close()
        }
        assertTrue(echoes.get() > 0, "nothing was answered")
    }
}
