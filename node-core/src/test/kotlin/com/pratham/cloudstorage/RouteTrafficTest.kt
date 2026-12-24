package com.pratham.cloudstorage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteTrafficTest {
    @Test fun `each route is counted by itself and the totals outlive a restart`() {
        val store = MemoryStore()
        val traffic = RouteTraffic(store)
        assertEquals(TrafficTotals(0, 0, 0), traffic.totals())
        traffic.add(DataRoute.DIRECT, 900); traffic.add(DataRoute.TURN, 90); traffic.add(DataRoute.RELAY, 10); traffic.add(DataRoute.RELAY, -5)
        assertEquals(TrafficTotals(900, 90, 10), traffic.totals())
        val afterRestart = RouteTraffic(store)
        afterRestart.add(DataRoute.DIRECT, 100)
        assertEquals(TrafficTotals(1000, 90, 10), afterRestart.totals())
    }

    @Test fun `an app that is killed loses little`() {
        val store = MemoryStore()
        RouteTraffic(store).add(DataRoute.DIRECT, RouteTraffic.SAVE_EVERY_BYTES)
        assertEquals(RouteTraffic.SAVE_EVERY_BYTES, RouteTraffic(store).totals().direct)
    }

    @Test fun `forgetting the device forgets what it counted`() {
        val store = MemoryStore()
        val traffic = RouteTraffic(store).apply { add(DataRoute.RELAY, 5); totals(); forget() }
        assertEquals(TrafficTotals(0, 0, 0), traffic.totals()); assertEquals(TrafficTotals(0, 0, 0), RouteTraffic(store).totals())
    }

    @Test fun `what is sent before the route is known is counted once it is`() {
        val traffic = RouteTraffic(); val peer = PeerRoute(traffic)
        peer.add(30)
        assertEquals(TrafficTotals(0, 0, 0), traffic.totals())
        peer.known(DataRoute.DIRECT); peer.add(5)
        peer.known(DataRoute.TURN); peer.add(7)
        peer.closed()
        assertEquals(TrafficTotals(35, 7, 0), traffic.totals())
    }

    @Test fun `a route that never became known is not called direct`() {
        val traffic = RouteTraffic()
        PeerRoute(traffic).apply { add(8); closed() }
        assertEquals(TrafficTotals(0, 8, 0), traffic.totals())
    }

    @Test fun `TURN at either end is TURN`() {
        assertEquals(DataRoute.DIRECT, PeerRoute.of("host", "prflx"))
        assertEquals(DataRoute.TURN, PeerRoute.of("relay", "srflx"))
        assertEquals(DataRoute.TURN, PeerRoute.of("host", "relay"))
        assertNull(PeerRoute.of("host", null)); assertNull(PeerRoute.of(null, null))
    }

    @Test fun `the check-in carries amounts, under the names the service expects`() {
        fun body(traffic: TrafficTotals?) = ControlCheckinProtocol.body(CheckinPayload("1.0.0", notificationsEnabled = false, traffic = traffic)).toString(Charsets.UTF_8)
        assertFalse("traffic" in body(null))
        assertTrue(""""traffic":{"direct":3,"turn":2,"relay":1}""" in body(TrafficTotals(3, 2, 1)))
    }
}
