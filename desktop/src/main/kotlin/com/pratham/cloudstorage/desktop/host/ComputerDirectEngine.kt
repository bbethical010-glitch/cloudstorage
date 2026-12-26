package com.pratham.cloudstorage.desktop.host

import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.DirectCall
import com.pratham.cloudstorage.DirectCaller
import com.pratham.cloudstorage.DirectChannel
import com.pratham.cloudstorage.DirectChannelEvents
import com.pratham.cloudstorage.DirectEngine
import com.pratham.cloudstorage.DirectLink
import com.pratham.cloudstorage.DirectLinkEvents
import com.pratham.cloudstorage.DirectLinkState
import com.pratham.cloudstorage.NodeLog
import com.pratham.cloudstorage.StatsEntry
import dev.onvoid.webrtc.CreateSessionDescriptionObserver
import dev.onvoid.webrtc.PeerConnectionFactory
import dev.onvoid.webrtc.PeerConnectionObserver
import dev.onvoid.webrtc.RTCAnswerOptions
import dev.onvoid.webrtc.RTCCandidatePairChangeEvent
import dev.onvoid.webrtc.RTCConfiguration
import dev.onvoid.webrtc.RTCContinualGatheringPolicy
import dev.onvoid.webrtc.RTCDataChannel
import dev.onvoid.webrtc.RTCDataChannelBuffer
import dev.onvoid.webrtc.RTCDataChannelInit
import dev.onvoid.webrtc.RTCDataChannelObserver
import dev.onvoid.webrtc.RTCDataChannelState
import dev.onvoid.webrtc.RTCIceCandidate
import dev.onvoid.webrtc.RTCIceConnectionState
import dev.onvoid.webrtc.RTCIceServer
import dev.onvoid.webrtc.RTCOfferOptions
import dev.onvoid.webrtc.RTCPeerConnection
import dev.onvoid.webrtc.RTCSdpType
import dev.onvoid.webrtc.RTCSessionDescription
import dev.onvoid.webrtc.RTCTcpCandidatePolicy
import dev.onvoid.webrtc.SetSessionDescriptionObserver
import dev.onvoid.webrtc.media.audio.HeadlessAudioDeviceModule
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.thread

/** WebRTC on a Mac or PC for `DirectPeers`. */
class ComputerDirectEngine private constructor() : DirectEngine, DirectCaller {
    /** The library is made for calls. With this in place of the computer's sound, no system asks about the microphone. */
    private val silence = HeadlessAudioDeviceModule()
    private val factory: PeerConnectionFactory = try { PeerConnectionFactory(silence) } catch (failure: Throwable) { silence.dispose(); throw failure }

    private val gate = Gate()
    private val connections: MutableSet<Connection> = ConcurrentHashMap.newKeySet()

    override fun open(servers: List<Map<String, String>>, events: DirectLinkEvents): DirectLink? = connect(servers, events) { ComputerLink(it) }
    override fun call(servers: List<Map<String, String>>, channels: Map<String, DirectChannelEvents>, events: DirectLinkEvents): DirectCall? = connect(servers, events) { ComputerCall(it, channels) }

    private fun <T> connect(servers: List<Map<String, String>>, events: DirectLinkEvents, end: (Connection) -> T): T? = gate.pass(null) {
        val connection = Connection { connections -= it }
        connection.native = factory.createPeerConnection(config(servers), Observer(events, connection)) ?: return@pass null
        connections += connection
        end(connection)
    }

    private fun config(servers: List<Map<String, String>>) = RTCConfiguration().apply {
        iceServers = servers.map { server -> RTCIceServer().apply { urls = listOf(server.getValue("urls")); server["username"]?.let { username = it }; server["credential"]?.let { password = it } } }
        continualGatheringPolicy = RTCContinualGatheringPolicy.GATHER_CONTINUALLY
        // Browsers use UDP. Waiting for TCP connections would only make a firewall ask the owner about Enablit.
        tcpCandidatePolicy = RTCTcpCandidatePolicy.DISABLED
    }

    /** With whatever is still open: a connection must never outlive the library's own threads. */
    override fun close() = gate.close { connections.toList().forEach { it.close() }; factory.dispose(); silence.dispose() }

    private class Observer(private val events: DirectLinkEvents, private val connection: Connection) : PeerConnectionObserver {
        override fun onIceCandidate(candidate: RTCIceCandidate) = events.candidate(candidate.sdpMid, candidate.sdpMLineIndex, candidate.sdp)
        /** One that comes while the connection is being closed is of no use to anybody. */
        override fun onDataChannel(channel: RTCDataChannel) { connection.channel(channel)?.let(events::channel) }
        override fun onIceConnectionChange(state: RTCIceConnectionState) = events.state(state.shared())
        override fun onSelectedCandidatePairChanged(event: RTCCandidatePairChangeEvent) = events.routeChanged()
    }

    companion object {
        /** Null where the library doesn't work; the cloud then goes on through the relay alone. */
        fun orNull(): ComputerDirectEngine? = if (stuck) null else try { inTime(LOAD_MS, ComputerDirectEngine::close, ::ComputerDirectEngine) }
            catch (late: TimeoutException) { stuck = true; failed(late) } catch (failure: Exception) { failed(failure) } catch (failure: LinkageError) { failed(failure) }

        /** Loading didn't come back once. Trying again would only leave one more thread waiting. */
        @Volatile private var stuck = false
        private const val LOAD_MS = 15_000L

        /** The connection to the relay waits for this, so a library that hangs must not hold it up. What comes too late is thrown away. */
        internal fun <T : Any> inTime(ms: Long, tooLate: (T) -> Unit, make: () -> T): T {
            val made = CompletableFuture<T>()
            thread(isDaemon = true, name = "direct-engine") {
                try { val it = make(); if (!made.complete(it)) tooLate(it) } catch (failure: Throwable) { made.completeExceptionally(failure) }
            }
            try { return made.get(ms, TimeUnit.MILLISECONDS) }
            catch (late: TimeoutException) { if (made.completeExceptionally(late)) throw late; return made.get() }
            catch (failed: ExecutionException) { throw failed.cause ?: failed }
        }
        private fun failed(failure: Throwable): Nothing? {
            DebugEventLogger.failure("DIRECT_ENGINE", failure)
            NodeLog.e("ComputerDirectEngine", "Direct connections don't work on this computer", failure)
            return null
        }
    }
}

private fun RTCIceConnectionState.shared() = when (this) {
    RTCIceConnectionState.CONNECTED, RTCIceConnectionState.COMPLETED -> DirectLinkState.CONNECTED
    RTCIceConnectionState.DISCONNECTED -> DirectLinkState.DISCONNECTED
    RTCIceConnectionState.FAILED -> DirectLinkState.FAILED
    else -> DirectLinkState.OTHER
}

/** Asked after it was disposed, a channel throws. */
internal fun RTCDataChannel.stateNow(): RTCDataChannelState = try { state } catch (gone: IllegalStateException) { RTCDataChannelState.CLOSED }

/**
 * Lets calls into the library until what they are about is closed, and closes it only when none is under way. The library
 * frees memory that such a call still uses, and then the whole app is gone.
 *
 * A call never waits here: many come on the library's own thread, which the others are waiting for. Closing does wait, so
 * it must never come from that thread.
 */
internal class Gate {
    private val lock = ReentrantReadWriteLock()
    @Volatile private var over = false
    private var freed = false

    /** [closed] once it is closed or just being closed. */
    fun <T> pass(closed: T, call: () -> T): T {
        if (over || !lock.readLock().tryLock()) return closed
        try { return if (over) closed else call() }
        catch (gone: IllegalStateException) { NodeLog.d("ComputerDirectEngine", "Already closed"); return closed }
        finally { lock.readLock().unlock() }
    }

    /** Does [free] once. Whoever comes second waits until it is done. */
    fun close(free: () -> Unit) {
        check(lock.readHoldCount == 0) { "Closed from inside a call" }
        over = true
        lock.writeLock().lock()
        try { if (!freed) { freed = true; free() } } finally { lock.writeLock().unlock() }
    }
}

/** One connection and its channels, which are closed before it. */
private class Connection(private val onClosed: (Connection) -> Unit) {
    lateinit var native: RTCPeerConnection
    private val gate = Gate()
    private val channels: MutableSet<ComputerChannel> = ConcurrentHashMap.newKeySet()

    fun <T> ask(closed: T, call: (RTCPeerConnection) -> T): T = gate.pass(closed) { call(native) }
    fun channel(native: RTCDataChannel): ComputerChannel? = gate.pass(null) { ComputerChannel(native).also { channels += it } }
    fun close() = gate.close { channels.forEach { it.close() }; native.close(); onClosed(this) }
}

private fun set(failed: (String) -> Unit, done: () -> Unit = {}) = object : SetSessionDescriptionObserver {
    override fun onSuccess() = done()
    override fun onFailure(error: String?) = failed("$error")
}

private class ComputerLink(private val connection: Connection) : DirectLink {
    override val state get() = connection.ask(DirectLinkState.OTHER) { it.iceConnectionState.shared() }

    override fun answer(offer: String, onAnswer: (String) -> Unit, onFailure: (String) -> Unit) = connection.ask(Unit) {
        it.setRemoteDescription(RTCSessionDescription(RTCSdpType.OFFER, offer), set(onFailure) { answer(onAnswer, onFailure) })
    }
    private fun answer(onAnswer: (String) -> Unit, onFailure: (String) -> Unit) = connection.ask(Unit) {
        it.createAnswer(RTCAnswerOptions(), object : CreateSessionDescriptionObserver {
            override fun onSuccess(answer: RTCSessionDescription) { if (connection.ask(false) { it.setLocalDescription(answer, set(onFailure)); true }) onAnswer(answer.sdp) }
            override fun onFailure(error: String?) = onFailure("$error")
        })
    }

    override fun addCandidate(mid: String, line: Int, sdp: String) = connection.ask(Unit) { it.addIceCandidate(RTCIceCandidate(mid, line, sdp)) }
    override fun restartIce() = connection.ask(Unit) { it.restartIce() }
    override fun stats(result: (Map<String, StatsEntry>) -> Unit) = connection.ask(Unit) {
        it.getStats { report -> result(report.stats.mapValues { (_, item) -> StatsEntry(item.type.name.lowercase().replace('_', '-'), item.attributes) }) }
    }
    override fun close() = connection.close()
}

/** The end that begins. */
private class ComputerCall(private val connection: Connection, channels: Map<String, DirectChannelEvents>) : DirectCall {
    private val made: Map<String, Channel> = channels.mapValues { (label, events) ->
        Channel(checkNotNull(connection.ask(null) { connection.channel(it.createDataChannel(label, RTCDataChannelInit())) }).also { it.listen(events) })
    }

    override fun offer(onOffer: (String) -> Unit, onFailure: (String) -> Unit) = connection.ask(Unit) {
        it.createOffer(RTCOfferOptions(), object : CreateSessionDescriptionObserver {
            override fun onSuccess(offer: RTCSessionDescription) = connection.ask(Unit) { it.setLocalDescription(offer, set(onFailure) { onOffer(offer.sdp) }) }
            override fun onFailure(error: String?) = onFailure("$error")
        })
    }
    override fun answered(sdp: String, onDone: () -> Unit, onFailure: (String) -> Unit) = connection.ask(Unit) { it.setRemoteDescription(RTCSessionDescription(RTCSdpType.ANSWER, sdp), set(onFailure, onDone)) }
    override fun addCandidate(mid: String, line: Int, sdp: String) = connection.ask(Unit) { it.addIceCandidate(RTCIceCandidate(mid, line, sdp)) }
    override fun channel(label: String): DirectChannel? = made[label]
    override fun close() = connection.close()

    private inner class Channel(private val channel: ComputerChannel) : DirectChannel by channel {
        override fun close() = this@ComputerCall.close()
    }
}

private class ComputerChannel(private val native: RTCDataChannel) : DirectChannel {
    private val gate = Gate()
    private val state get() = gate.pass(RTCDataChannelState.CLOSED) { native.state }
    override val label: String = native.label
    override val isOpen get() = state == RTCDataChannelState.OPEN
    override val buffered get() = gate.pass(0L) { native.bufferedAmount }
    override fun listen(events: DirectChannelEvents) = gate.pass(Unit) {
        native.registerObserver(object : RTCDataChannelObserver {
            override fun onMessage(buffer: RTCDataChannelBuffer) = if (buffer.binary) events.binary(buffer.data) else events.text(Charsets.UTF_8.decode(buffer.data).toString())
            override fun onBufferedAmountChange(sent: Long) {}
            override fun onStateChange() = when (state) { RTCDataChannelState.OPEN -> events.opened(); RTCDataChannelState.CLOSED -> events.closed(); else -> Unit }
        })
    }
    /** The library throws where the phone's says false. */
    override fun send(data: ByteBuffer, binary: Boolean) = gate.pass(false) {
        try { native.state == RTCDataChannelState.OPEN && run { native.send(RTCDataChannelBuffer(data, binary)); true } }
        catch (refused: Exception) { NodeLog.w("ComputerDirectEngine", "A channel took no more (${refused::class.simpleName})"); false }
    }
    override fun close() = gate.close { native.close(); native.dispose() }
}
