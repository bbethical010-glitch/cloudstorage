package com.pratham.cloudstorage

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.ByteArrayContent
import io.ktor.util.flattenEntries
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import java.io.ByteArrayOutputStream
import java.util.Base64

/** Connection-owned, bounded work; slow storage requests cannot queue login behind them. */
class RelayControlRequests(
    parent: CoroutineScope,
    private val client: HttpClient,
    private val port: Int = DEFAULT_PORT,
    private val timeoutMillis: Long = 20_000,
    private val send: suspend (RelayEnvelope) -> Unit
) {
    private val job = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + job + Dispatchers.IO)
    private val authSlots = Semaphore(2)
    private val otherSlots = Semaphore(4)

    suspend fun submit(request: RelayEnvelope) {
        val slots = if (request.path?.startsWith("/api/auth/") == true) authSlots else otherSlots
        if (!slots.tryAcquire()) {
            sendResponse(failure(request, 503, "LOCAL_NODE_BUSY"))
            return
        }
        val work = scope.launch(start = CoroutineStart.LAZY) {
            sendResponse(forward(request))
        }
        work.invokeOnCompletion { slots.release() }
        work.start()
    }

    fun close() { job.cancel() }

    private suspend fun sendResponse(response: RelayEnvelope) {
        try { send(response) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { close() } // A closed socket must not crash the Android process.
    }

    private suspend fun forward(request: RelayEnvelope): RelayEnvelope {
        return try {
            withTimeout(timeoutMillis) {
                val url = LocalForwardingPolicy.url(request.path ?: "/", request.query.orEmpty(), port)
                val headers = LocalForwardingPolicy.headers(request.headers.orEmpty())
                client.prepareRequest(url) {
                    method = HttpMethod.parse(request.method ?: "GET")
                    headers.forEach { (key, value) -> header(key, value) }
                    request.bodyBase64?.let { encoded ->
                        val body = Base64.getDecoder().decode(encoded)
                        val type = headers.entries.firstOrNull { it.key.equals(HttpHeaders.ContentType, true) }?.value
                        setBody(ByteArrayContent(body, type?.let(ContentType::parse)))
                    }
                }.execute { response ->
                    // execute { } keeps reading inside the deadline and closes the
                    // response on cancellation/overflow rather than buffering first.
                    val channel = response.bodyAsChannel()
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = channel.readAvailable(buffer, 0, buffer.size)
                        if (read == -1) break
                        if (output.size() + read > 1024 * 1024) return@execute failure(request, 502, "INLINE_RESPONSE_TOO_LARGE")
                        if (read > 0) output.write(buffer, 0, read)
                    }
                    RelayEnvelope(type = "response", requestId = request.requestId, status = response.status.value,
                        headers = response.headers.flattenEntries().filterNot { (key, _) ->
                            key.lowercase() in setOf("content-length", "connection", "keep-alive", "proxy-authenticate",
                                "proxy-authorization", "te", "trailer", "transfer-encoding", "upgrade")
                        }.toMap(),
                        bodyBase64 = Base64.getEncoder().encodeToString(output.toByteArray()))
                }
            }
        } catch (_: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            NodeLog.w("RelayTunnel", "This device's own server did not answer in ${timeoutMillis / 1000} s (${request.method})")
            failure(request, 504, "LOCAL_NODE_TIMEOUT")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IllegalArgumentException) {
            failure(request, 400, "FORWARDING_POLICY_DENIED")
        } catch (failed: Exception) {
            NodeLog.w("RelayTunnel", "This device's own server could not be reached (${failed::class.simpleName})")
            failure(request, 502, "LOCAL_NODE_UNREACHABLE")
        }
    }

    private fun failure(request: RelayEnvelope, status: Int, code: String) = RelayEnvelope(
        type = "response", requestId = request.requestId, status = status,
        headers = mapOf(HttpHeaders.ContentType to "application/json", HttpHeaders.CacheControl to "no-store"),
        bodyBase64 = Base64.getEncoder().encodeToString("""{"error":"$code"}""".toByteArray())
    )
}
