package com.pratham.cloudstorage.desktop.host

import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread
import kotlin.test.assertTrue

/**
 * On Windows the packaged app's check hung in two builds out of four: each end waited for the other's thread. Whether
 * they connect depends on this computer's network and isn't asked here; the check has to come back either way.
 */
class DirectCheckComesBackTest {
    @Test fun `the check never hangs, however the two ends meet`() = repeat(60) { round ->
        val back = CountDownLatch(1)
        thread(isDaemon = true) { try { DirectCheck.run(openMs = 40) } catch (_: TimeoutException) { /* Not connected so soon. */ } finally { back.countDown() } }
        assertTrue(back.await(15, TimeUnit.SECONDS), "stuck in round $round")
    }
}
