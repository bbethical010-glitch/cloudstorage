package com.pratham.cloudstorage

import java.nio.ByteBuffer

/** The WebRTC library of a system, as far as [DirectPeers] needs it. Closed once, after all of its links. */
interface DirectEngine {
    /** A link that waits for a browser's offer; null when the library refuses. [servers] have `urls` and, for TURN, `username` and `credential`. */
    fun open(servers: List<Map<String, String>>, events: DirectLinkEvents): DirectLink?
    fun close()
}

enum class DirectLinkState { CONNECTED, DISCONNECTED, FAILED, OTHER }

/** One connection to a browser. After [close] every other call is allowed and does nothing. */
interface DirectLink {
    val state: DirectLinkState
    fun answer(offer: String, onAnswer: (String) -> Unit, onFailure: (String) -> Unit)
    fun addCandidate(mid: String, line: Int, sdp: String)
    fun restartIce()
    fun stats(result: (Map<String, StatsEntry>) -> Unit)
    fun close()
}

/** Called on the library's own threads, so nothing here may wait. */
interface DirectLinkEvents {
    fun candidate(mid: String?, line: Int, sdp: String)
    fun channel(channel: DirectChannel)
    fun state(state: DirectLinkState)
    /** Another pair of addresses is in use. */
    fun routeChanged()
}

interface DirectChannel {
    val label: String
    val isOpen: Boolean
    /** Bytes handed over by [send] that have not left yet. */
    val buffered: Long
    fun listen(events: DirectChannelEvents)
    /** False when the channel didn't take it. [data] may be used again afterwards. */
    fun send(data: ByteBuffer, binary: Boolean): Boolean
    fun close()
}

/** Called on the library's own threads. The data of [binary] is only valid until it returns. */
interface DirectChannelEvents {
    fun text(text: String) {}
    fun binary(data: ByteBuffer) {}
    fun closed() {}
}
