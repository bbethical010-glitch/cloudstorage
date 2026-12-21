package com.pratham.cloudstorage

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The relay side of the same rules is in the relay's RelaySlowDownloadTest. */
class RelayDownloadsTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val downloads = RelayDownloads()

    @AfterTest fun stop() = scope.cancel()

    @Test fun `sending stops at the window and goes on when the relay gives credit`() = runBlocking {
        val id = UUID.randomUUID(); val sent = AtomicLong(); val done = CompletableDeferred<Unit>()
        downloads.launch(scope, id.toString(), 1_000) { credit ->
            repeat(30) { credit!!.take(100); sent.addAndGet(100) }
            done.complete(Unit)
        }
        delay(200); assertEquals(1_000, sent.get())
        downloads.credit(UUID.randomUUID(), 5_000) // Someone else's download
        downloads.credit(id, -5); delay(100); assertEquals(1_000, sent.get())
        downloads.credit(id, 500); delay(200); assertEquals(1_500, sent.get())
        downloads.credit(id, 5_000); withTimeout(2_000) { done.await() }; assertEquals(3_000, sent.get())
    }

    @Test fun `a relay that offers no window is never waited for`() {
        for (window in listOf(null, 0L, -1L)) assertNull(DownloadCredit.offered(window))
        assertNotNull(DownloadCredit.offered(Long.MAX_VALUE))
    }

    @Test fun `a download the relay forgot about ends`() = runBlocking {
        val credit = DownloadCredit(10, stallTimeoutMs = 50); credit.take(10)
        assertFailsWith<IOException> { withTimeout(2_000) { credit.take(1) } }; Unit
    }

    @Test fun `the relay can stop one download, and losing the connection stops the rest`() = runBlocking {
        val ids = List(3) { UUID.randomUUID() }
        val stopped = ids.associateWith { CompletableDeferred<Unit>() }
        ids.forEach { id -> downloads.launch(scope, id.toString(), 100) { try { awaitCancellation() } finally { stopped.getValue(id).complete(Unit) } } }
        delay(100)
        downloads.cancel(ids[0]); withTimeout(2_000) { stopped.getValue(ids[0]).await() }
        assertFalse(stopped.getValue(ids[1]).isCompleted)
        downloads.cancelAll(); withTimeout(2_000) { stopped.values.forEach { it.await() } }
    }

    @Test fun `credit given before the sender waits is not lost`() = runBlocking {
        val credit = DownloadCredit(1); credit.take(1); credit.give(5)
        withTimeout(1_000) { async { credit.take(5) }.await() }
    }
}
