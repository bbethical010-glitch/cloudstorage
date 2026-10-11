package com.pratham.cloudstorage

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.application.call
import io.ktor.server.response.header
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class TrackedDownloadResponseTest {
    @Test fun actualHttpWriterTracksKnownAndUnknownLengthsOnlyAtTerminalCompletion() = testApplication {
        TransferManager.clear()
        application { routing {
            get("/known") {
                call.response.header(HttpHeaders.ContentLength, "3")
                call.respondTrackedDownload(ContentType.Text.Plain) {
                    write("abc".toByteArray())
                    assertEquals(TransferStatus.ACTIVE, TransferManager.getActiveTransfers().single().status)
                }
            }
            get("/unknown") { call.respondTrackedDownload(ContentType.Text.Plain) { write("unknown length".toByteArray()) } }
        } }
        assertEquals("abc", client.get("/known").bodyAsText())
        assertEquals("unknown length", client.get("/unknown").bodyAsText())
        assertTrue(TransferManager.getActiveTransfers().isEmpty())
        assertEquals(2, TransferManager.transferHistory.value.count { it.status == TransferStatus.COMPLETED })
        assertEquals(setOf(3L, 14L), TransferManager.transferHistory.value.map { it.bytesTransferred }.toSet())
        assertEquals(-1L, TransferManager.transferHistory.value.single { it.bytesTransferred == 14L }.totalBytes)
    }

    @Test fun failedWriterLeavesFailureInsteadOfCompletedBytes() = testApplication {
        TransferManager.clear()
        application { routing {
            get("/failed") { call.respondTrackedDownload(ContentType.Text.Plain) {
                write("partial".toByteArray())
                throw IOException("Synthetic provider failure")
            } }
        } }
        runCatching { client.get("/failed").bodyAsText() }
        assertTrue(TransferManager.getActiveTransfers().isEmpty())
        assertEquals(TransferStatus.FAILED, TransferManager.transferHistory.value.single().status)
        assertEquals(7L, TransferManager.transferHistory.value.single().bytesTransferred)
        assertEquals(0, TransferManager.transferState.value!!.completedFiles)
    }
}
