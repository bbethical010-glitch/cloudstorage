package com.pratham.cloudstorage.relay

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RelayWebSafetyTest {
    private val csp = "Content-Security-Policy"

    /** Sends one browser request to a phone, which answers with [answer]. Returns what each side got. */
    private suspend fun ApplicationTestBuilder.throughPhone(answer: Map<String, String>, body: String, sent: Map<String, String>): Pair<JsonObject, HttpResponse> {
        val sockets = createClient { install(WebSockets) }
        val identity = newTestAgentIdentity()
        val agent = sockets.webSocketSession("/agent/connect?nodeId=${identity.nodeId}")
        agent.authenticate(identity)
        try {
            return coroutineScope {
                val response = async {
                    client.get("/api/files") {
                        header("X-Node-Id", identity.nodeId)
                        sent.forEach { (name, value) -> header(name, value) }
                    }
                }
                val request = JsonParser.parseString((withTimeout(5_000) { agent.incoming.receive() } as Frame.Text).readText()).asJsonObject
                val reply = JsonObject().apply {
                    addProperty("type", "response")
                    addProperty("requestId", request["requestId"].asString)
                    addProperty("status", 200)
                    add("headers", JsonObject().apply { answer.forEach { (name, value) -> addProperty(name, value) } })
                    addProperty("bodyBase64", Base64.getEncoder().encodeToString(body.toByteArray()))
                }
                agent.send(Frame.Text(reply.toString()))
                request to withTimeout(5_000) { response.await() }
            }
        } finally { agent.close(); sockets.close() }
    }

    @Test fun `a page from a phone cannot run as if it were the console`() = testApplication {
        application { relayModule() }
        val (_, response) = throughPhone(
            mapOf("Content-Type" to "text/html", "Set-Cookie" to "a=b", csp to "script-src *", "Service-Worker-Allowed" to "/", "X-Vault-Role" to "OWNER"),
            "<script>steal()</script>", emptyMap()
        )
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(listOf(RelayWebSafety.PHONE_ANSWER_POLICY), response.headers.getAll(csp))
        assertEquals(listOf("nosniff"), response.headers.getAll("X-Content-Type-Options"))
        assertNull(response.headers["Set-Cookie"])
        assertNull(response.headers["Service-Worker-Allowed"])
        assertEquals("OWNER", response.headers["X-Vault-Role"], "Other answers from the phone still pass")
    }

    @Test fun `a caller cannot choose the address its sign-in attempts are counted by`() = testApplication {
        application { relayModule() }
        val forged = listOf("x-forwarded-for", "Forwarded", "X-Real-IP", "CF-Connecting-IP", "True-Client-IP").associateWith { "203.0.113.7" }
        val (request, _) = throughPhone(emptyMap(), "{}", forged)
        val headers = request["headers"].asJsonObject
        val addresses = headers.entrySet().filter { RelayWebSafety.isAddressHeader(it.key) }
        assertEquals(listOf("X-Forwarded-For"), addresses.map { it.key })
        assertFalse(headers.toString().contains("203.0.113.7"))
    }

    @Test fun `only Render's own header names the caller, and only on Render`() {
        assertEquals("203.0.113.7", RelayWebSafety.callerAddress("10.0.0.1", "203.0.113.7", onRender = true))
        assertEquals("2001:db8::1", RelayWebSafety.callerAddress("10.0.0.1", "2001:db8::1", onRender = true))
        assertEquals("10.0.0.1", RelayWebSafety.callerAddress("10.0.0.1", "203.0.113.7", onRender = false))
        assertEquals("10.0.0.1", RelayWebSafety.callerAddress("10.0.0.1", null, onRender = true))
        assertEquals("10.0.0.1", RelayWebSafety.callerAddress("10.0.0.1", "not an address", onRender = true))
        assertTrue(RelayConfig.fromEnvironment(mapOf("RENDER" to "true")).onRender)
        assertFalse(RelayConfig.fromEnvironment(emptyMap()).onRender)
    }

    @Test fun `the console runs its own scripts only, cannot be framed and stays out of search results`() = testApplication {
        application { relayModule() }
        val page = client.get("/")
        val policy = page.headers[csp].orEmpty()
        assertEquals(RelayWebSafety.consolePolicy(page.bodyAsText()), policy)
        assertTrue(Regex("script-src 'self' 'sha256-[A-Za-z0-9+/]{43}='; ").containsMatchIn(policy), policy)
        assertTrue("frame-ancestors 'none'" in policy)
        assertEquals("DENY", page.headers["X-Frame-Options"])
        assertEquals("noindex, nofollow", page.headers["X-Robots-Tag"])
        assertEquals("no-referrer", page.headers["Referrer-Policy"])
        // Any other script in the page would be refused: there must be exactly the one that is allowed by its text.
        assertEquals(1, Regex("<script(?![^>]*\\bsrc=)").findAll(page.bodyAsText()).count())
    }

    @Test fun `scripts are kept by the browser for good, and an unknown address says so`() = testApplication {
        application { relayModule() }
        val script = Regex("assets/index-[\\w-]+\\.js").find(client.get("/").bodyAsText())!!.value
        assertEquals("public, max-age=31536000, immutable", client.get("/$script").headers[HttpHeaders.CacheControl])
        assertNull(client.get("/assets/index-gone.js").headers[HttpHeaders.CacheControl], "A missing file is not remembered")

        val missing = client.get("/no/such/page")
        assertEquals(HttpStatusCode.NotFound, missing.status)
        assertTrue(missing.bodyAsText().contains("nothing at this address"))
        assertEquals(HttpStatusCode.OK, client.get("/favicon.svg").status)
    }
}
