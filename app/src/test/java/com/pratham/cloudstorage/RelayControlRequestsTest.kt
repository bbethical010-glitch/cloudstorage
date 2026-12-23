package com.pratham.cloudstorage

import com.google.gson.JsonParser
import io.ktor.http.ContentType
import io.ktor.serialization.gson.gson
import io.ktor.server.application.*
import io.ktor.server.engine.connector
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.doublereceive.DoubleReceive
import io.ktor.server.response.respondText
import io.ktor.server.routing.*
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger

class RelayControlRequestsTest {
    private fun body(response: RelayEnvelope) = Base64.getDecoder().decode(response.bodyBase64).toString(Charsets.UTF_8)
    private fun request(id: String, path: String, body: String? = null, token: String? = null) = RelayEnvelope(
        type = "request", requestId = id, path = path, method = if (body == null) "GET" else "POST",
        headers = mapOf("Content-Type" to "application/json") + (token?.let { mapOf("Authorization" to "Bearer $it") } ?: emptyMap()),
        bodyBase64 = body?.let { Base64.getEncoder().encodeToString(it.toByteArray()) }
    )

    @Test fun `stalled storage cannot block login logout and credential reuse and requests remain bounded`() = testApplication {
        environment { connector { host = "127.0.0.1"; port = DEFAULT_PORT } }
        val prefs = MemoryPreferences().also { NodeSecurity.establishLocalOwner(it, "owner", "synthetic password") }
        val gate = CompletableDeferred<Unit>()
        val started = Channel<Unit>(4)
        val entered = AtomicInteger()
        application {
            install(DoubleReceive)
            install(ContentNegotiation) { gson() }
            routing {
                route("/api") { nodeAuthRoutes(prefs, { true }) }
                get("/api/files") { entered.incrementAndGet(); started.send(Unit); gate.await(); call.respondText("[]", ContentType.Application.Json) }
            }
        }
        startApplication()
        val responses = Channel<RelayEnvelope>(16)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val proxy = RelayControlRequests(scope, client, send = { responses.send(it) })
        // A slot is free only just after its answer went out, so on a busy machine the next request can be told "busy" once.
        suspend fun signIn(request: RelayEnvelope): RelayEnvelope {
            while (true) {
                proxy.submit(request)
                val response = responses.receive()
                if (response.status != 503) return response
                delay(20)
            }
        }
        try {
            withTimeout(10_000) {
                repeat(4) { proxy.submit(request("files-$it", "/api/files")); started.receive() }
                proxy.submit(request("overflow", "/api/files"))
                assertEquals(503, responses.receive().status)
                repeat(2) { index ->
                    val login = signIn(request("login-$index", "/api/auth/verify", """{"username":"owner","password":"synthetic password"}"""))
                    assertEquals("login-$index", login.requestId)
                    assertEquals(200, login.status)
                    val token = JsonParser.parseString(body(login)).asJsonObject["token"].asString
                    assertEquals(200, signIn(request("logout-$index", "/api/auth/logout", "{}", token)).status)
                    assertEquals(401, signIn(request("revoked-$index", "/api/auth/me", token = token)).status)
                }
                assertEquals(4, entered.get())
                gate.complete(Unit)
                repeat(4) { assertEquals(200, responses.receive().status) }
            }
        } finally { gate.complete(Unit); proxy.close(); scope.cancel() }
    }

    @Test fun `local request deadline responds once and disconnect cancels pending responses`() = testApplication {
        environment { connector { host = "127.0.0.1"; port = DEFAULT_PORT } }
        val gate = CompletableDeferred<Unit>()
        val started = Channel<Unit>(2)
        application { routing { get("/api/files") { started.send(Unit); gate.await(); call.respondText("[]") } } }
        startApplication()
        val responses = Channel<RelayEnvelope>(4)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val proxy = RelayControlRequests(scope, client, timeoutMillis = 500, send = { responses.send(it) })
        try {
            withTimeout(5_000) {
                proxy.submit(request("timeout", "/api/files"))
                started.receive()
                val response = responses.receive()
                assertEquals(504, response.status)
                assertTrue(body(response).contains("LOCAL_NODE_TIMEOUT"))
                proxy.submit(request("disconnected", "/api/files"))
                started.receive()
                proxy.close()
                gate.complete(Unit)
                scope.coroutineContext[Job]!!.children.forEach { it.join() }
                assertTrue(responses.tryReceive().isFailure)
            }
        } finally { gate.complete(Unit); proxy.close(); scope.cancel() }
    }
}
