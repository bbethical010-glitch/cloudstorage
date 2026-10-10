package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelayConnectionPolicyTest {
    @Test
    fun `retryable relay failure stays reconnecting instead of terminal error`() {
        assertEquals(TunnelStatus.Reconnecting, RelayConnectionPolicy.statusAfterRetryableFailure())
        assertTrue(RelayConnectionPolicy.HEALTH_TIMEOUT_MS >= 30_000L)
        assertTrue(RelayConnectionPolicy.NETWORK_TIMEOUT_SECONDS >= 45L)
    }
}
