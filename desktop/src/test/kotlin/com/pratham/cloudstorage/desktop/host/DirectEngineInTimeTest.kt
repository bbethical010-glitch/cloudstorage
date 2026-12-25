package com.pratham.cloudstorage.desktop.host

import org.junit.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** A library that hangs while it loads costs the direct connections, never the cloud. */
class DirectEngineInTimeTest {
    @Test fun `what takes too long is given up, and thrown away when it comes after all`() {
        val go = CompletableFuture<Unit>(); val thrownAway = CompletableFuture<String>()
        assertFailsWith<TimeoutException> { ComputerDirectEngine.inTime(50, thrownAway::complete) { go.get(); "engine" } }
        go.complete(Unit); assertEquals("engine", thrownAway.get(5, TimeUnit.SECONDS))
    }

    @Test fun `what comes in time is used, and its own failure is told`() {
        assertEquals("engine", ComputerDirectEngine.inTime(5_000, { error("in use") }) { "engine" })
        assertFailsWith<UnsatisfiedLinkError> { ComputerDirectEngine.inTime<String>(5_000, {}) { throw UnsatisfiedLinkError("missing") } }
    }
}
