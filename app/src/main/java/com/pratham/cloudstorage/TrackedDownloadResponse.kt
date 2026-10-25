package com.pratham.cloudstorage

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respondOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID

/** Tracks the local HTTP delivery stage. It does not assert that a remote browser saved the file. */
suspend fun ApplicationCall.respondTrackedDownload(
    contentType: ContentType? = null, status: HttpStatusCode? = null,
    contentLength: Long? = null, producer: suspend OutputStream.() -> Unit
) {
    val expected = contentLength ?: response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: -1L
    val expectedHash = TransferIntegrity.expectedHash(
        buildMap {
            response.headers["X-Content-SHA256"]?.let { put("X-Content-SHA256", it) }
            response.headers["Digest"]?.let { put("Digest", it) }
        }
    )
    val filename = response.headers[HttpHeaders.ContentDisposition]?.substringAfter("filename=", "")?.trim('"')?.takeIf { it.isNotBlank() }
        ?: request.queryParameters["file"] ?: "Download stream"
    respondOutputStream(contentType, status, contentLength) {
        val id = "http:${UUID.randomUUID()}"
        val job = currentCoroutineContext()[Job]
        TransferManager.startTransfer(id, filename, expected, true, TransferSource.HOST_API,
            cancel = { job?.cancel(CancellationException("Local cancellation requested")) },
            expectedSha256 = expectedHash)
        var count = 0L
        val digest = MessageDigest.getInstance("SHA-256")
        val counted = object : FilterOutputStream(this) {
            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                job?.ensureActive()
                out.write(bytes, offset, length); digest.update(bytes, offset, length); count += length
                if (expected >= 0 && count > expected) throw IOException("Download length mismatch")
                TransferManager.updateProgress(id, count)
            }
            override fun write(value: Int) { write(byteArrayOf(value.toByte()), 0, 1) }
            // A ZIP producer may close its wrapper; Ktor owns the underlying response stream.
            override fun close() { flush() }
        }
        try {
            producer(counted)
            job?.ensureActive()
            counted.flush()
            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
            val validation = TransferIntegrity.validate(expected, count, expectedHash, actualHash, status?.value ?: 200)
            if (validation != null) throw IOException("Download validation failed: $validation")
            TransferManager.completeTransferVerified(id, status?.value ?: 200, count, actualHash, expectedHash)
        } catch (cancelled: CancellationException) {
            val requested = TransferManager.snapshot.value.items.singleOrNull { it.id == id }?.status == TransferStatus.CANCEL_REQUESTED
            TransferManager.finish(id, if (requested) TransferStatus.CANCELLED else TransferStatus.INTERRUPTED)
            throw cancelled
        } catch (failure: Exception) {
            TransferManager.completeTransfer(id, false)
            throw failure
        }
    }
}
