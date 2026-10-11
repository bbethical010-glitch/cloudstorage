package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test

class NativeMetricSamplerTest {
    @Test fun firstSampleIsUnknownAndRatesUseDeltasRatherThanDeviceUptime() {
        val sampler = NativeMetricSampler()
        assertEquals(NativeMetricRates(null, null), sampler.sample(NativeCounterSample(9_000_000, 5000, 9000, 1000)))
        val next = sampler.sample(NativeCounterSample(9_002_000, 5500, 11_000, 5000))
        assertEquals(25.0, next.processCpuPercent!!, 0.001)
        assertEquals(3000L, next.networkBytesPerSecond)
    }
    @Test fun idleCanBeZeroAndUnsupportedOrResetTrafficStaysUnknown() {
        val sampler = NativeMetricSampler()
        sampler.sample(NativeCounterSample(1000, 100, -1, -1))
        val idle = sampler.sample(NativeCounterSample(2000, 100, -1, -1))
        assertEquals(0.0, idle.processCpuPercent!!, 0.0)
        assertNull(idle.networkBytesPerSecond)
        sampler.sample(NativeCounterSample(3000, 100, 1000, 1000))
        assertNull(sampler.sample(NativeCounterSample(4000, 50, 0, 0)).networkBytesPerSecond)
    }
}
