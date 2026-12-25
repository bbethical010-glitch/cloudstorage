package com.pratham.cloudstorage

import android.content.Context
import android.os.PowerManager
import android.util.Log
import org.webrtc.CandidatePairChangeEvent
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.nio.ByteBuffer

private const val TAG = "PhoneDirectEngine"

/** Android's WebRTC library for [DirectPeers]. */
class PhoneDirectEngine(context: Context) : DirectEngine {
    companion object {
        private var isInitialized = false

        /** Once per process. */
        @Synchronized
        private fun initialize(context: Context) {
            if (isInitialized) return
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context.applicationContext).setFieldTrials("").createInitializationOptions())
            isInitialized = true
            Log.i(TAG, "WebRTC global native library initialized")
        }

        /** Keeps the phone's processor on while a file is sent, at most half an hour. */
        fun keepAwake(context: Context): () -> Unit {
            val lock = (context.getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Enablit::HostDownloadWakeLock")
            lock.acquire(30 * 60 * 1000L)
            return { if (lock.isHeld) lock.release() }
        }
    }

    init { initialize(context) }
    private val factory: PeerConnectionFactory = PeerConnectionFactory.builder().setOptions(PeerConnectionFactory.Options()).createPeerConnectionFactory()

    override fun open(servers: List<Map<String, String>>, events: DirectLinkEvents): DirectLink? {
        val config = PeerConnection.RTCConfiguration(servers.map { server ->
            PeerConnection.IceServer.builder(server.getValue("urls")).apply {
                server["username"]?.let { setUsername(it) }
                server["credential"]?.let { setPassword(it) }
            }.createIceServer()
        }).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        return factory.createPeerConnection(config, Observer(events))?.let(::PhoneLink)
    }

    override fun close() = factory.dispose()

    private class Observer(private val events: DirectLinkEvents) : PeerConnection.Observer {
        override fun onIceCandidate(candidate: IceCandidate) = events.candidate(candidate.sdpMid, candidate.sdpMLineIndex, candidate.sdp)
        override fun onDataChannel(channel: DataChannel) = events.channel(PhoneChannel(channel))
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) = events.state(state.shared())
        override fun onSelectedCandidatePairChanged(event: CandidatePairChangeEvent) = events.routeChanged()
        override fun onSignalingChange(state: PeerConnection.SignalingState) {}
        override fun onIceConnectionReceivingChange(receiving: Boolean) {}
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
        override fun onAddStream(stream: MediaStream) {}
        override fun onRemoveStream(stream: MediaStream) {}
        override fun onRenegotiationNeeded() {}
        override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {}
    }
}

private fun PeerConnection.IceConnectionState.shared() = when (this) {
    PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> DirectLinkState.CONNECTED
    PeerConnection.IceConnectionState.DISCONNECTED -> DirectLinkState.DISCONNECTED
    PeerConnection.IceConnectionState.FAILED -> DirectLinkState.FAILED
    else -> DirectLinkState.OTHER
}

private class PhoneLink(private val connection: PeerConnection) : DirectLink {
    override val state get() = connection.iceConnectionState().shared()

    override fun answer(offer: String, onAnswer: (String) -> Unit, onFailure: (String) -> Unit) =
        connection.setRemoteDescription(object : Sdp(onFailure) {
            override fun onSetSuccess() = connection.createAnswer(object : Sdp(onFailure) {
                override fun onCreateSuccess(answer: SessionDescription) {
                    connection.setLocalDescription(Sdp(onFailure), answer)
                    onAnswer(answer.description)
                }
            }, MediaConstraints())
        }, SessionDescription(SessionDescription.Type.OFFER, offer))

    override fun addCandidate(mid: String, line: Int, sdp: String) { connection.addIceCandidate(IceCandidate(mid, line, sdp)) }
    override fun restartIce() = connection.restartIce()
    override fun stats(result: (Map<String, StatsEntry>) -> Unit) =
        connection.getStats { report -> result(report.statsMap.mapValues { (_, item) -> StatsEntry(item.type, item.members) }) }
    override fun close() { connection.close(); connection.dispose() }

    private open class Sdp(private val onFailure: (String) -> Unit) : SdpObserver {
        override fun onCreateSuccess(answer: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String) = onFailure(error)
        override fun onSetFailure(error: String) = onFailure(error)
    }
}

private class PhoneChannel(private val channel: DataChannel) : DirectChannel {
    override val label: String = channel.label()
    override val isOpen get() = channel.state() == DataChannel.State.OPEN
    override val buffered get() = channel.bufferedAmount()
    override fun listen(events: DirectChannelEvents) = channel.registerObserver(object : DataChannel.Observer {
        override fun onMessage(buffer: DataChannel.Buffer) =
            if (buffer.binary) events.binary(buffer.data) else events.text(Charsets.UTF_8.decode(buffer.data).toString())
        override fun onBufferedAmountChange(amount: Long) {}
        override fun onStateChange() { if (channel.state() == DataChannel.State.CLOSED) events.closed() }
    })
    override fun send(data: ByteBuffer, binary: Boolean) = channel.send(DataChannel.Buffer(data, binary))
    override fun close() { channel.close(); channel.dispose() }
}
