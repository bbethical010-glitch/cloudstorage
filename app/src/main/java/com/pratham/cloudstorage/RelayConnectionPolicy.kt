package com.pratham.cloudstorage

/** Startup policy for a relay that may be waking from a hosted-service cold start. */
internal object RelayConnectionPolicy {
    const val HEALTH_TIMEOUT_MS = 30_000L
    const val NETWORK_TIMEOUT_SECONDS = 45L

    fun statusAfterRetryableFailure(): TunnelStatus = TunnelStatus.Reconnecting
}
