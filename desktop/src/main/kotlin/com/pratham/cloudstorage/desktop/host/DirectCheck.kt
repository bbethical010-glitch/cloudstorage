package com.pratham.cloudstorage.desktop.host

import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.DirectChannel
import com.pratham.cloudstorage.DirectChannelEvents
import com.pratham.cloudstorage.DirectLinkEvents
import com.pratham.cloudstorage.DirectLinkState
import dev.onvoid.webrtc.CreateSessionDescriptionObserver
import dev.onvoid.webrtc.PeerConnectionFactory
import dev.onvoid.webrtc.PeerConnectionObserver
import dev.onvoid.webrtc.RTCConfiguration
import dev.onvoid.webrtc.RTCDataChannel
import dev.onvoid.webrtc.RTCDataChannelBuffer
import dev.onvoid.webrtc.RTCDataChannelInit
import dev.onvoid.webrtc.RTCDataChannelObserver
import dev.onvoid.webrtc.RTCDataChannelState
import dev.onvoid.webrtc.RTCIceCandidate
import dev.onvoid.webrtc.RTCOfferOptions
import dev.onvoid.webrtc.RTCSdpType
import dev.onvoid.webrtc.RTCSessionDescription
import dev.onvoid.webrtc.SetSessionDescriptionObserver
import dev.onvoid.webrtc.media.audio.HeadlessAudioDeviceModule
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit

/**
 * Connects this computer directly to itself, on the libraries this app brought along: whether they load is only known in
 * the installed app. Nothing leaves the computer.
 */
object DirectCheck {
    /** [openMs]: how long the connection may take. A VPN on this computer can keep it from reaching itself. */
    fun run(openMs: Long = 20_000): String {
        val engine = checkNotNull(ComputerDirectEngine.orNull()) { "The library for direct connections doesn't work" }
        val heard = CompletableFuture<String>()
        lateinit var caller: Caller
        // The two ends never call each other from their own threads: each call waits for the other end's thread, and when
        // both did so at the same moment, both waited forever. Between two programs the network does this.
        val post = Executors.newSingleThreadExecutor { work -> Thread(work, "direct-check").apply { isDaemon = true } }
        fun pass(what: () -> Unit) { try { post.execute(what) } catch (over: RejectedExecutionException) { DebugEventLogger.log("DIRECT_CHECK a late message") } }
        try {
            val link = checkNotNull(engine.open(emptyList(), object : DirectLinkEvents {
                override fun candidate(mid: String?, line: Int, sdp: String) = pass { caller.candidate(mid.orEmpty(), line, sdp) }
                override fun channel(channel: DirectChannel) = channel.listen(object : DirectChannelEvents {
                    override fun text(text: String) { channel.send(ByteBuffer.wrap(text.reversed().toByteArray()), binary = false) }
                })
                override fun state(state: DirectLinkState) {}
                override fun routeChanged() {}
            }))
            caller = Caller(listOf("control"), onCandidate = { pass { link.addCandidate(it.sdpMid, it.sdpMLineIndex, it.sdp) } }, onText = { _, text -> heard.complete(text) })
            try {
                caller.call { offer -> pass { link.answer(offer, onAnswer = { pass { caller.answered(it) } }, onFailure = { heard.completeExceptionally(IllegalStateException(it)) }) } }
                caller.open.get(openMs, TimeUnit.MILLISECONDS)
                caller.send("control", "hello")
                val answer = heard.get(10, TimeUnit.SECONDS)
                check(answer == "olleh") { "It answered $answer" }
                return "connected to itself"
            } finally {
                // What is still on its way is dropped first: it would come to an end that is gone.
                post.shutdownNow(); post.awaitTermination(5, TimeUnit.SECONDS)
                link.close(); caller.close()
            }
        } finally { engine.close() }
    }
}

/** The other end, as a browser is one: it opens the channels and makes the offer. */
internal class Caller(
    labels: List<String>,
    onCandidate: (RTCIceCandidate) -> Unit,
    onText: (label: String, text: String) -> Unit,
    onBinary: (ByteBuffer) -> Unit = {},
) : AutoCloseable {
    private val silence = HeadlessAudioDeviceModule()
    private val factory = PeerConnectionFactory(silence)
    private val connection = factory.createPeerConnection(RTCConfiguration(), object : PeerConnectionObserver { override fun onIceCandidate(candidate: RTCIceCandidate) = onCandidate(candidate) })
    /** Done when every channel is open. */
    val open = CompletableFuture<Unit>()
    private val channels: Map<String, RTCDataChannel> = labels.associateWith { connection.createDataChannel(it, RTCDataChannelInit()) }

    init {
        channels.forEach { (label, channel) ->
            channel.registerObserver(object : RTCDataChannelObserver {
                override fun onBufferedAmountChange(sent: Long) {}
                override fun onStateChange() { if (channels.values.all { it.stateNow() == RTCDataChannelState.OPEN }) open.complete(Unit) }
                override fun onMessage(buffer: RTCDataChannelBuffer) = if (buffer.binary) onBinary(buffer.data) else onText(label, Charsets.UTF_8.decode(buffer.data).toString())
            })
        }
    }

    private fun failed(what: String) = object : SetSessionDescriptionObserver {
        override fun onSuccess() {}
        override fun onFailure(error: String?) { open.completeExceptionally(IllegalStateException("$what: $error")) }
    }

    fun call(send: (offer: String) -> Unit) = connection.createOffer(RTCOfferOptions(), object : CreateSessionDescriptionObserver {
        override fun onSuccess(offer: RTCSessionDescription) = connection.setLocalDescription(offer, object : SetSessionDescriptionObserver by failed("own offer") {
            override fun onSuccess() = send(offer.sdp)
        })
        override fun onFailure(error: String?) { open.completeExceptionally(IllegalStateException("offer: $error")) }
    })
    fun answered(sdp: String) = connection.setRemoteDescription(RTCSessionDescription(RTCSdpType.ANSWER, sdp), failed("answer"))
    fun candidate(mid: String, line: Int, sdp: String) = connection.addIceCandidate(RTCIceCandidate(mid, line, sdp))
    fun send(label: String, text: String) = channels.getValue(label).send(RTCDataChannelBuffer(ByteBuffer.wrap(text.toByteArray()), false))
    fun send(label: String, data: ByteBuffer) = channels.getValue(label).send(RTCDataChannelBuffer(data, true))
    override fun close() { channels.values.forEach { it.close(); it.dispose() }; connection.close(); factory.dispose(); silence.dispose() }
}
