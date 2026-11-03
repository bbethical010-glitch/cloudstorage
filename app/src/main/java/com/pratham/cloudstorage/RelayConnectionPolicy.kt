package com.pratham.cloudstorage

import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException

/** Startup policy for a relay that may be waking from a hosted-service cold start. */
internal object RelayConnectionPolicy {
    const val HEALTH_TIMEOUT_MS = 30_000L
    const val NETWORK_TIMEOUT_SECONDS = 45L

    fun statusAfterRetryableFailure(): TunnelStatus = TunnelStatus.Reconnecting

    /**
     * OkHttp's WebSocket reader can report a peer reset from a child reader
     * coroutine, outside the `webSocket {}` call's local try/catch. These are
     * connection failures, not process-fatal service failures.
     */
    fun isRecoverableTransportFailure(error: Throwable): Boolean =
        error is SocketException || error is SocketTimeoutException || error is IOException
}
