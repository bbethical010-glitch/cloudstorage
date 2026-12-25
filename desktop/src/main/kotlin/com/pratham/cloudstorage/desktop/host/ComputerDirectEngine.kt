package com.pratham.cloudstorage.desktop.host

import com.pratham.cloudstorage.DebugEventLogger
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
import dev.onvoid.webrtc.RTCDataChannelObserver
import dev.onvoid.webrtc.RTCDataChannelState
import dev.onvoid.webrtc.RTCIceCandidate
import dev.onvoid.webrtc.RTCIceConnectionState
import dev.onvoid.webrtc.RTCIceServer
import dev.onvoid.webrtc.RTCPeerConnection
import dev.onvoid.webrtc.RTCSdpType
import dev.onvoid.webrtc.RTCSessionDescription
import dev.onvoid.webrtc.RTCTcpCandidatePolicy
import dev.onvoid.webrtc.SetSessionDescriptionObserver
import dev.onvoid.webrtc.media.audio.HeadlessAudioDeviceModule
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread

/** WebRTC on a Mac or PC for `DirectPeers`. */
class ComputerDirectEngine private constructor() : DirectEngine {
    /** The library is made for calls. With this in place of the computer's sound, no system asks about the microphone. */
    private val silence = HeadlessAudioDeviceModule()
    private val factory: PeerConnectionFactory = try { PeerConnectionFactory(silence) } catch (failure: Throwable) { silence.dispose(); throw failure }

    override fun open(servers: List<Map<String, String>>, events: DirectLinkEvents): DirectLink? {
        val config = RTCConfiguration().apply {
            iceServers = servers.map { server -> RTCIceServer().apply { urls = listOf(server.getValue("urls")); server["username"]?.let { username = it }; server["credential"]?.let { password = it } } }
            continualGatheringPolicy = RTCContinualGatheringPolicy.GATHER_CONTINUALLY
            // Browsers use UDP. Waiting for TCP connections would only make a firewall ask the owner about Enablit.
            tcpCandidatePolicy = RTCTcpCandidatePolicy.DISABLED
        }
        return factory.createPeerConnection(config, Observer(events))?.let(::ComputerLink)
    }

    override fun close() { factory.dispose(); silence.dispose() }

    private class Observer(private val events: DirectLinkEvents) : PeerConnectionObserver {
        override fun onIceCandidate(candidate: RTCIceCandidate) = events.candidate(candidate.sdpMid, candidate.sdpMLineIndex, candidate.sdp)
        override fun onDataChannel(channel: RTCDataChannel) = events.channel(ComputerChannel(channel))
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

/** Once closed, the library answers everything but questions about the state with [IllegalStateException]. */
private inline fun unlessClosed(call: () -> Unit) { try { call() } catch (closed: IllegalStateException) { NodeLog.d("ComputerDirectEngine", "Already closed") } }

/** Asked after it was disposed, a channel throws. */
internal fun RTCDataChannel.stateNow(): RTCDataChannelState = try { state } catch (gone: IllegalStateException) { RTCDataChannelState.CLOSED }

private class ComputerLink(private val connection: RTCPeerConnection) : DirectLink {
    override val state get() = connection.iceConnectionState.shared()

    override fun answer(offer: String, onAnswer: (String) -> Unit, onFailure: (String) -> Unit) = unlessClosed {
        connection.setRemoteDescription(RTCSessionDescription(RTCSdpType.OFFER, offer), object : SetSessionDescriptionObserver {
            override fun onSuccess() = unlessClosed {
                connection.createAnswer(RTCAnswerOptions(), object : CreateSessionDescriptionObserver {
                    override fun onSuccess(answer: RTCSessionDescription) = unlessClosed {
                        connection.setLocalDescription(answer, object : SetSessionDescriptionObserver {
                            override fun onSuccess() {}
                            override fun onFailure(error: String?) = onFailure("$error")
                        })
                        onAnswer(answer.sdp)
                    }
                    override fun onFailure(error: String?) = onFailure("$error")
                })
            }
            override fun onFailure(error: String?) = onFailure("$error")
        })
    }

    override fun addCandidate(mid: String, line: Int, sdp: String) = unlessClosed { connection.addIceCandidate(RTCIceCandidate(mid, line, sdp)) }
    override fun restartIce() = unlessClosed { connection.restartIce() }
    override fun stats(result: (Map<String, StatsEntry>) -> Unit) = unlessClosed {
        connection.getStats { report -> result(report.stats.mapValues { (_, item) -> StatsEntry(item.type.name.lowercase().replace('_', '-'), item.attributes) }) }
    }
    override fun close() = connection.close()
}

private class ComputerChannel(private val channel: RTCDataChannel) : DirectChannel {
    override val label: String = channel.label
    override val isOpen get() = channel.stateNow() == RTCDataChannelState.OPEN
    override val buffered get() = try { channel.bufferedAmount } catch (closed: IllegalStateException) { 0L }
    override fun listen(events: DirectChannelEvents) = unlessClosed {
        channel.registerObserver(object : RTCDataChannelObserver {
            override fun onMessage(buffer: RTCDataChannelBuffer) = if (buffer.binary) events.binary(buffer.data) else events.text(Charsets.UTF_8.decode(buffer.data).toString())
            override fun onBufferedAmountChange(sent: Long) {}
            override fun onStateChange() { if (channel.stateNow() == RTCDataChannelState.CLOSED) events.closed() }
        })
    }
    /** The library throws where the phone's says false. */
    override fun send(data: ByteBuffer, binary: Boolean) = try { channel.send(RTCDataChannelBuffer(data, binary)); true }
        catch (refused: Exception) { NodeLog.w("ComputerDirectEngine", "A channel took no more (${refused::class.simpleName})"); false }
    override fun close() { channel.close(); channel.dispose() }
}
