package com.pratham.cloudstorage.desktop.host

import com.pratham.cloudstorage.DirectCall
import com.pratham.cloudstorage.DirectCaller
import com.pratham.cloudstorage.DirectChannel
import com.pratham.cloudstorage.DirectChannelEvents
import com.pratham.cloudstorage.DirectEngine
import com.pratham.cloudstorage.DirectLink
import com.pratham.cloudstorage.DirectLinkEvents
import com.pratham.cloudstorage.DirectLinkState
import com.pratham.cloudstorage.StatsEntry
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Direct links without a network, for both ends, which can be cut, muted or made to lie. The real library does none of that when asked. */
internal class Wire : DirectEngine, DirectCaller {
    /** No link can be made. */
    @Volatile var refuses = false
    /** What is sent arrives nowhere, and nobody says so. */
    @Volatile var mute = false
    /** One look at everything on its way to the caller; false drops it. */
    @Volatile var toCaller: (label: String, data: ByteArray, binary: Boolean) -> Boolean = { _, _, _ -> true }
    @Volatile var whenEnded: () -> Unit = {}
    /** A cut link takes nothing more at once, but tells the caller only after this long. */
    @Volatile var saysLateMs = 0L
    /** How fast bytes get to the host; 0 is at once. One line for all channels. */
    @Volatile var bytesASecond = 0
    val made = AtomicInteger(); val refused = AtomicInteger()
    val toHost = AtomicLong(); val fromHost = AtomicLong()
    private val calls = ConcurrentHashMap<String, Call>()

    override fun open(servers: List<Map<String, String>>, events: DirectLinkEvents) = object : DirectLink {
        private var call: Call? = null
        override val state get() = if (call?.up == true) DirectLinkState.CONNECTED else DirectLinkState.OTHER
        override fun answer(offer: String, onAnswer: (String) -> Unit, onFailure: (String) -> Unit) {
            val to = calls[offer] ?: return onFailure("nobody")
            call = to; to.host = events; onAnswer("answer to $offer"); events.candidate("0", 0, "an address")
        }
        override fun addCandidate(mid: String, line: Int, sdp: String) = Unit
        override fun restartIce() = Unit
        override fun stats(result: (Map<String, StatsEntry>) -> Unit) = Unit
        override fun close() { call?.cut() }
    }
    override fun call(servers: List<Map<String, String>>, channels: Map<String, DirectChannelEvents>, events: DirectLinkEvents): DirectCall? = Call("offer ${made.incrementAndGet()}", channels).also { calls[it.name] = it }
    override fun close() = Unit
    fun cut() = calls.values.forEach { it.cut() }

    private inner class Call(val name: String, private val events: Map<String, DirectChannelEvents>) : DirectCall {
        @Volatile var up = false
        private var over = false
        var host: DirectLinkEvents? = null
        private val here = Executors.newSingleThreadExecutor(); private val there = Executors.newSingleThreadExecutor()
        private val ends = events.keys.associateWith { End(it, toCaller = false) to End(it, toCaller = true) }
        private var answer = false

        override fun offer(onOffer: (String) -> Unit, onFailure: (String) -> Unit) = if (refuses) { refused.incrementAndGet(); onFailure("refused") } else onOffer(name)
        override fun answered(sdp: String, onDone: () -> Unit, onFailure: (String) -> Unit) { check(sdp == "answer to $name"); answer = true; onDone() }
        /** As with the library: an address is of no use before the answer. */
        override fun addCandidate(mid: String, line: Int, sdp: String) {
            check(answer) { "too early" }
            if (up || over) return
            up = true
            ends.values.forEach { (_, theirs) -> host!!.channel(theirs) }; host!!.state(DirectLinkState.CONNECTED)
            events.values.forEach { heard -> here.execute { heard.opened() } }
        }
        override fun channel(label: String): DirectChannel? = ends[label]?.first
        override fun close() = cut()
        @Synchronized fun cut() {
            if (over) return
            over = true; up = false; whenEnded()
            here.execute { Thread.sleep(saysLateMs); events.values.forEach { it.closed() } }; there.execute { ends.values.forEach { it.second.heard?.closed() } }
            here.shutdown(); there.shutdown()
        }

        private inner class End(override val label: String, private val toCaller: Boolean) : DirectChannel {
            @Volatile var heard: DirectChannelEvents? = null
            private val waiting = AtomicLong()
            override val isOpen get() = up
            override val buffered get() = waiting.get()
            override fun listen(events: DirectChannelEvents) { heard = events }
            override fun close() = Unit
            override fun send(data: ByteBuffer, binary: Boolean): Boolean {
                if (!up) return false
                val bytes = ByteArray(data.remaining()).also { data.get(it) }
                if (binary) (if (toCaller) fromHost else toHost).addAndGet(bytes.size.toLong())
                waiting.addAndGet(bytes.size.toLong())
                return try { (if (toCaller) here else there).execute {
                    if (!toCaller && bytesASecond > 0) Thread.sleep(bytes.size * 1000L / bytesASecond)
                    waiting.addAndGet(-bytes.size.toLong())
                    if (mute || toCaller && !toCaller(label, bytes, binary)) return@execute
                    val to = if (toCaller) events.getValue(label) else ends.getValue(label).second.heard
                    if (binary) to?.binary(ByteBuffer.wrap(bytes)) else to?.text(String(bytes))
                }; true } catch (over: RejectedExecutionException) { false }
            }
        }
    }
}
