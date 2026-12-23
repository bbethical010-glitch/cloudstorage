package com.pratham.cloudstorage

import okhttp3.OkHttpClient
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/** Startup policy for a relay that may be waking from a hosted-service cold start. */
object RelayConnectionPolicy {
    const val HEALTH_TIMEOUT_MS = 30_000L

    /** For answers, the WebSocket upgrade included: a relay that sleeps accepts the connection at once and answers late. */
    const val NETWORK_TIMEOUT_SECONDS = 45L

    /**
     * Only for reaching the relay's address, which does not depend on whether the relay sleeps. Some networks drop
     * every packet of a new connection now and then: waiting doesn't help, a new connection does. 8 s leaves room
     * for the repeats after 1, 3 and 7 s on a slow network. Without this limit Android tries for about 31 s.
     */
    const val CONNECT_TIMEOUT_SECONDS = 8L

    /** How the tunnel's own client talks to the relay. */
    fun configure(client: OkHttpClient.Builder): OkHttpClient.Builder = client
        .pingInterval(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(NETWORK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(NETWORK_TIMEOUT_SECONDS, TimeUnit.SECONDS)

    fun statusAfterRetryableFailure(): TunnelStatus = TunnelStatus.Reconnecting

    /**
     * OkHttp's WebSocket reader can report a peer reset from a child reader
     * coroutine, outside the `webSocket {}` call's local try/catch. These are
     * connection failures, not process-fatal service failures.
     */
    fun isRecoverableTransportFailure(error: Throwable): Boolean =
        error is SocketException || error is SocketTimeoutException || error is IOException
}
