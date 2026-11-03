package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketException

class RelayConnectionPolicyTest {
    @Test
    fun `retryable relay failure stays reconnecting instead of terminal error`() {
        assertEquals(TunnelStatus.Reconnecting, RelayConnectionPolicy.statusAfterRetryableFailure())
        assertTrue(RelayConnectionPolicy.HEALTH_TIMEOUT_MS >= 30_000L)
        assertTrue(RelayConnectionPolicy.NETWORK_TIMEOUT_SECONDS >= 45L)
    }

    @Test
    fun `websocket reader reset is recoverable and never classified as process fatal`() {
        assertTrue(RelayConnectionPolicy.isRecoverableTransportFailure(SocketException("Connection reset")))
        assertTrue(RelayConnectionPolicy.isRecoverableTransportFailure(IOException("peer closed")))
    }
}
