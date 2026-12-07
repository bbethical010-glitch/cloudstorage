package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test

class NodeWakePolicyTest {
    @Test fun `charging with a live or reconnecting tunnel holds the lock`() {
        for (status in listOf(TunnelStatus.Connected, TunnelStatus.Connecting, TunnelStatus.Reconnecting)) {
            assertTrue(status.name, NodeWakePolicy.shouldHold(serviceRunning = true, charging = true, tunnel = status, activeWork = 0))
        }
    }

    @Test fun `charging with the tunnel offline or failed does not hold the lock`() {
        for (status in listOf(TunnelStatus.Offline, TunnelStatus.Error)) {
            assertFalse(status.name, NodeWakePolicy.shouldHold(true, true, status, 0))
        }
    }

    @Test fun `on battery only in-flight work holds the lock`() {
        assertFalse(NodeWakePolicy.shouldHold(true, false, TunnelStatus.Connected, 0))
        assertTrue(NodeWakePolicy.shouldHold(true, false, TunnelStatus.Connected, 1))
        assertTrue(NodeWakePolicy.shouldHold(true, false, TunnelStatus.Offline, 2))
    }

    @Test fun `on battery the lock stays held briefly after work so request bursts do not churn it`() {
        // Device evidence: a console polling every ~2 s flipped the lock held/released each time.
        assertTrue(NodeWakePolicy.shouldHold(true, false, TunnelStatus.Connected, 0, msSinceWork = 2_000))
        assertTrue(NodeWakePolicy.shouldHold(true, false, TunnelStatus.Connected, 0, msSinceWork = NodeWakePolicy.WORK_GRACE_MS - 1))
        assertFalse(NodeWakePolicy.shouldHold(true, false, TunnelStatus.Connected, 0, msSinceWork = NodeWakePolicy.WORK_GRACE_MS))
    }

    @Test fun `tracker reports idle time since work ended`() {
        var now = 1_000L
        val tracker = NodeActivityTracker(clock = { now })
        val token = tracker.begin()
        now = 5_000
        assertEquals(0, tracker.msSinceActivity())
        token.close()
        now = 12_000
        assertEquals(7_000, tracker.msSinceActivity())
    }

    @Test fun `a stopped service never holds the lock`() {
        assertFalse(NodeWakePolicy.shouldHold(false, true, TunnelStatus.Connected, 3))
    }

    @Test fun `any non-zero plug type counts as charging`() {
        assertFalse(NodeWakePolicy.isPlugged(0))
        assertTrue(NodeWakePolicy.isPlugged(1)) // AC
        assertTrue(NodeWakePolicy.isPlugged(2)) // USB
        assertTrue(NodeWakePolicy.isPlugged(4)) // wireless
    }

    @Test fun `tokens count while open and closing twice is harmless`() {
        val tracker = NodeActivityTracker()
        val a = tracker.begin()
        val b = tracker.begin()
        assertEquals(2, tracker.activeCount())
        a.close(); a.close()
        assertEquals(1, tracker.activeCount())
        assertEquals(1, tracker.active.value)
        b.close()
        assertEquals(0, tracker.activeCount())
    }

    @Test fun `leaked tokens expire so they cannot keep the cpu awake`() {
        var now = 0L
        val tracker = NodeActivityTracker(maxAgeMs = 1_000, clock = { now })
        tracker.begin() // never closed
        assertEquals(1, tracker.activeCount())
        now = 1_001
        assertEquals(0, tracker.activeCount())
        assertEquals(0, tracker.active.value)
    }
}
