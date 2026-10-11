package com.pratham.cloudstorage

data class NativeCounterSample(val elapsedMs: Long, val processCpuMs: Long, val receivedBytes: Long, val sentBytes: Long)
data class NativeMetricRates(val processCpuPercent: Double?, val networkBytesPerSecond: Long?)

/** CPU is a sample delta, as percent of one CPU core; UID traffic is network, not storage I/O. */
class NativeMetricSampler {
    private var previous: NativeCounterSample? = null
    fun sample(current: NativeCounterSample): NativeMetricRates {
        val old = previous; previous = current
        if (old == null || current.elapsedMs <= old.elapsedMs) return NativeMetricRates(null, null)
        val elapsed = current.elapsedMs - old.elapsedMs
        val cpu = if (current.processCpuMs >= old.processCpuMs) (current.processCpuMs - old.processCpuMs).toDouble() * 100 / elapsed else null
        val network = if (old.receivedBytes >= 0 && old.sentBytes >= 0 && current.receivedBytes >= old.receivedBytes && current.sentBytes >= old.sentBytes)
            (((current.receivedBytes - old.receivedBytes).toDouble() + current.sentBytes - old.sentBytes) * 1000 / elapsed).toLong() else null
        return NativeMetricRates(cpu, network)
    }
}
