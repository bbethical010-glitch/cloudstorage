package com.pratham.cloudstorage.host

import com.pratham.cloudstorage.nodeEngine
import com.pratham.cloudstorage.respondTrackedDownload
import io.ktor.server.application.call
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

/** On the server the phone really runs: a drive pulled out halfway must not look like a finished download. */
class FailedDownloadTest {
    private val engine = nodeEngine("127.0.0.1", 0) {
        routing {
            get("/fails") { call.respondTrackedDownload { write(ByteArray(300_000)); throw IOException("drive gone") } }
            get("/works") { call.respondTrackedDownload { write(ByteArray(300_000)) } }
        }
    }.start()
    private val http = OkHttpClient.Builder().readTimeout(5, TimeUnit.SECONDS).retryOnConnectionFailure(false).build()
    private val port = runBlocking { engine.resolvedConnectors().first().port }

    @After fun stop() = engine.stop(0, 0)

    private fun read(path: String) = http.newCall(Request.Builder().url("http://127.0.0.1:$port$path").build()).execute().use { it.body!!.bytes().size }

    @Test fun `a download that fails halfway breaks the connection at once`() {
        val started = System.nanoTime()
        assertThrows(IOException::class.java) { read("/fails") }
        assertEquals("the reader must be told, not left waiting", true, System.nanoTime() - started < 3_000_000_000)
        assertEquals("the server still answers", 300_000, read("/works"))
    }
}
