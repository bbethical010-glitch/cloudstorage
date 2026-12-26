package com.pratham.cloudstorage

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.path
import io.ktor.server.response.respondBytesWriter
import io.ktor.util.AttributeKey
import io.ktor.utils.io.close
import io.ktor.utils.io.jvm.javaio.toOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID

/** Tracks the local HTTP delivery stage. It does not assert that a remote browser saved the file. */
suspend fun ApplicationCall.respondTrackedDownload(
    contentType: ContentType? = null, status: HttpStatusCode? = null,
    contentLength: Long? = null,
    /** From [FilePart.of], so that the browser can say that it was cancelled there. */
    file: String? = null,
    producer: suspend OutputStream.() -> Unit
) {
    val expected = contentLength ?: response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: -1L
    val expectedHash = TransferIntegrity.expectedHash(
        buildMap {
            response.headers["X-Content-SHA256"]?.let { put("X-Content-SHA256", it) }
            response.headers["Digest"]?.let { put("Digest", it) }
        }
    )
    val filename = ContentDispositionHeader.fileName(response.headers[HttpHeaders.ContentDisposition])
        ?: request.queryParameters["file"] ?: "Download stream"
    // The direct link lists what it sends itself. Listed here as well, a folder's zip was in Activity twice.
    request.headers[LocalForwardingPolicy.DIRECT_REQUEST]?.takeIf { isUserFileTransfer(request.path()) }?.let { direct ->
        file?.let { TransferManager.announce(direct, FilePart(it + direct, 0, expected)) }
        return respondStreamOrFail(contentType, status, contentLength) { producer(this) }
    }
    respondStreamOrFail(contentType, status, contentLength) {
        val id = "http:${UUID.randomUUID()}"
        val job = currentCoroutineContext()[Job]
        file?.let { TransferManager.announce(id, FilePart(it + id, 0, expected)) }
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

/**
 * Closes the connection a call came in on. Each device's server sets it for every call: once a download has begun,
 * that is the only way left to say it failed. Without it a failed download still ends as if it were complete.
 */
val DropConnection = AttributeKey<() -> Unit>("EnablitDropConnection")

/**
 * Ktor's respondOutputStream ends the body normally even when its block throws, so a download that failed halfway
 * (a drive pulled out, a bad read) looked finished to the browser. Here a failure drops the connection instead.
 */
internal suspend fun ApplicationCall.respondStreamOrFail(
    contentType: ContentType?, status: HttpStatusCode?, contentLength: Long?, body: suspend OutputStream.() -> Unit
) = respondBytesWriter(contentType, status, contentLength) {
    val channel = this
    try {
        withContext(Dispatchers.IO) { channel.toOutputStream().run { body(); flush() } } // Blocking writes
    } catch (failure: Throwable) {
        val drop = attributes.getOrNull(DropConnection)
        if (drop != null) drop() else channel.close()
        throw failure
    }
}
