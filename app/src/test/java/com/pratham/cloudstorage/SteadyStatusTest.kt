package com.pratham.cloudstorage

import com.pratham.cloudstorage.ui_v2.components.weather.SteadyStatus
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import org.junit.Assert.assertEquals
import org.junit.Test

/** Home's card and the node notification: getting worse must last before it shows; the rest shows at once. */
class SteadyStatusTest {
    @Test
    fun busyHoldsBetweenTwoFiles() {
        assertEquals(SteadyStatus.BUSY_MS, SteadyStatus.weatherHoldMs(WeatherState.Busy, WeatherState.On))
        assertEquals(0L, SteadyStatus.weatherHoldMs(WeatherState.On, WeatherState.Busy))
    }

    @Test
    fun aTunnelBlipMustLastBeforeTheCardDrops() {
        for (from in listOf(WeatherState.On, WeatherState.Busy)) {
            for (to in listOf(WeatherState.Waiting, WeatherState.Offline, WeatherState.Local)) {
                assertEquals("$from -> $to", SteadyStatus.DROP_MS, SteadyStatus.weatherHoldMs(from, to))
            }
        }
    }

    @Test
    fun whatThePersonDidOrMustFixShowsAtOnce() {
        for (to in listOf(WeatherState.Off, WeatherState.Starting, WeatherState.Needs, WeatherState.NoFolder)) {
            assertEquals("On -> $to", 0L, SteadyStatus.weatherHoldMs(WeatherState.On, to))
            assertEquals("Busy -> $to", 0L, SteadyStatus.weatherHoldMs(WeatherState.Busy, to))
        }
        // Getting better is never held.
        assertEquals(0L, SteadyStatus.weatherHoldMs(WeatherState.Waiting, WeatherState.On))
        assertEquals(0L, SteadyStatus.weatherHoldMs(WeatherState.Offline, WeatherState.Busy))
    }

    @Test
    fun reachabilityDropsAreHeldAndRecoveriesAreNot() {
        for (to in listOf(HostReachability.CONNECTING, HostReachability.RELAY_ERROR, HostReachability.OFFLINE, HostReachability.LOCAL_ONLY)) {
            assertEquals(SteadyStatus.DROP_MS, SteadyStatus.reachabilityHoldMs(HostReachability.REACHABLE, to))
            assertEquals(0L, SteadyStatus.reachabilityHoldMs(to, HostReachability.REACHABLE))
        }
        // Turning the cloud on is not a drop.
        assertEquals(0L, SteadyStatus.reachabilityHoldMs(HostReachability.REACHABLE, HostReachability.STARTING))
    }
}
