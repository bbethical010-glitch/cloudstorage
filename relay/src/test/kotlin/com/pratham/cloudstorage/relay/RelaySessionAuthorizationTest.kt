package com.pratham.cloudstorage.relay

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.options
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** HTTP requests and agent WebSocket envelopes pass through the real relayModule. */
class RelaySessionAuthorizationTest {
    @Test
    fun `random token cannot use account existence as TURN authentication`() = testApplication {
        application { relayModule() }
        withNode { nodeId ->
            val response = client.get("/api/turn-credentials") {
                header("X-Node-Id", nodeId)
                header("X-Session-Token", "not-a-session")
            }
            assertEquals(HttpStatusCode.Unauthorized, response.status)
        }
    }

    @Test
    fun `authenticated browser gets validated static TURN without invoking provider`() = testApplication {
        val providerCalls = AtomicInteger()
        val staticCredentials =
            "[{\"urls\":\"turn:static.example:3478\",\"username\":\"static-user\",\"credential\":\"static-secret\"}]"
        val config = RelayConfig.fromEnvironment(
            mapOf(
                "RELAY_DATA_DIR" to "build/test-work/s18-static-turn",
                "TURN_ICE_SERVERS_JSON" to staticCredentials
            )
        )
        application {
            relayModule(
                fetchTurnCredentials = { providerCalls.incrementAndGet(); "[]" },
                relayConfig = config
            )
        }
        withNode { nodeId ->
            val response = client.get("/api/turn-credentials") {
                header("X-Node-Id", nodeId)
                header("X-Session-Token", "valid-$nodeId")
            }
            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(staticCredentials, response.bodyAsText())
            assertEquals(0, providerCalls.get())
        }
    }

    @Test
    fun `authenticated browser gets freshly minted shared-secret TURN for its own node`() = testApplication {
        val providerCalls = AtomicInteger()
        val secret = "0123456789abcdef0123456789abcdef"
        val config = RelayConfig.fromEnvironment(
            mapOf(
                "RELAY_DATA_DIR" to "build/test-work/turn-shared-secret-browser",
                "TURN_SHARED_SECRET" to secret,
                "TURN_URLS" to "turn:turn.example:3478?transport=udp"
            )
        )
        application {
            relayModule(fetchTurnCredentials = { providerCalls.incrementAndGet(); "[]" }, relayConfig = config)
        }
        withNode { nodeId ->
            val response = client.get("/api/turn-credentials") {
                header("X-Node-Id", nodeId)
                header("X-Session-Token", "valid-$nodeId")
            }
            assertEquals(HttpStatusCode.OK, response.status)
            val turn = JsonParser.parseString(response.bodyAsText()).asJsonArray.map { it.asJsonObject }
                .single { it["urls"].asString.startsWith("turn:") }
            val username = turn["username"].asString
            assertEquals(nodeId, username.substringAfter(':'))
            assertTrue(username.substringBefore(':').toLong() > System.currentTimeMillis() / 1_000)
            assertEquals(TurnRestCredentials.credential(secret, username), turn["credential"].asString)
            assertFalse(response.bodyAsText().contains(secret))
            assertEquals(0, providerCalls.get())

            val anonymous = client.get("/api/turn-credentials") { header("X-Node-Id", nodeId) }
            assertFalse(anonymous.status == HttpStatusCode.OK)
            assertFalse(anonymous.bodyAsText().contains("turn:"))
        }
    }

    @Test
    fun `random token cannot list nodes`() = testApplication {
        application { relayModule() }
        withNode { nodeId ->
            val response = client.get("/api/nodes") {
                header("X-Node-Id", nodeId)
                header("X-Session-Token", "not-a-session")
            }
            assertEquals(HttpStatusCode.Unauthorized, response.status)
        }
    }

    @Test
    fun `valid owner sees only the node that validated the session`() = testApplication {
        application { relayModule() }
        withNode { ownId ->
            withNode { otherId ->
                val response = client.get("/api/nodes") {
                    header("X-Node-Id", ownId)
                    header("X-Session-Token", "valid-$ownId")
                }
                assertEquals(HttpStatusCode.OK, response.status)
                val body = response.bodyAsText()
                val nodes = JsonParser.parseString(body).asJsonObject.getAsJsonArray("nodes")
                assertEquals(listOf(ownId), nodes.map { it.asJsonObject["id"].asString })
                assertFalse(body.contains(otherId), "Unrelated private node leaked")
            }
        }
    }

    @Test
    fun `anonymous and conflicting credentials never reach the node or TURN provider`() = testApplication {
        val providerCalls = AtomicInteger()
        application { relayModule(fetchTurnCredentials = { providerCalls.incrementAndGet(); "[]" }) }
        val node = NodeBehavior()
        withNode(node) { id ->
            val credentials = listOf(
                emptyList(),
                listOf("X-Session-Token" to ""),
                listOf("Authorization" to "Basic abc"),
                listOf("Authorization" to "Bearer valid-$id", "X-Session-Token" to "different"),
                listOf("X-Session-Token" to "valid-$id", "X-Session-Token" to "different"),
                listOf("X-Session-Token" to "a".repeat(4097)),
                listOf("X-Session-Token" to "token with spaces"),
                listOf("Authorization" to "Bearer valid-$id", "Authorization" to "Bearer other")
            )
            for (route in listOf("/api/nodes", "/api/turn-credentials", "/api/debug/registry")) {
                for (headers in credentials) {
                    val response = client.get(route) {
                        header("X-Node-Id", id)
                        headers.forEach { (name, value) -> header(name, value) }
                    }
                    assertEquals(HttpStatusCode.Unauthorized, response.status, route)
                    assertEquals("no-store", response.headers["Cache-Control"])
                }
            }
            assertTrue(node.requests.isEmpty())
            assertEquals(0, providerCalls.get())
        }
    }

    @Test
    fun `missing invalid and conflicting node identity does not fan credentials out`() = testApplication {
        application { relayModule() }
        val node = NodeBehavior()
        withNode(node) { id ->
            for (headers in listOf(emptyList(), listOf("X-Node-Id" to "bad/id"),
                listOf("X-Node-Id" to id, "X-Node-Id" to "OTHER"))) {
                val response = client.get("/api/nodes") {
                    header("X-Session-Token", "valid-$id")
                    headers.forEach { (name, value) -> header(name, value) }
                }
                assertEquals(HttpStatusCode.BadRequest, response.status)
            }
            val conflict = client.get("/api/nodes?nodeId=OTHER") {
                header("X-Node-Id", id)
                header("X-Session-Token", "valid-$id")
            }
            assertEquals(HttpStatusCode.BadRequest, conflict.status)
            assertTrue(node.requests.isEmpty())
        }
    }

    @Test
    fun `valid bearer and legacy headers validate only auth me on the selected node`() = testApplication {
        application { relayModule() }
        val own = NodeBehavior()
        val unrelated = NodeBehavior()
        withNode(own) { id ->
            withNode(unrelated) {
                for (headerName in listOf("Authorization", "X-Session-Token")) {
                    val response = client.get("/api/nodes") {
                        header("X-Node-Id", id.lowercase())
                        header(headerName, if (headerName == "Authorization") "bearer valid-$id" else "valid-$id")
                        header("X-Peer-Id", "spoofed-peer")
                        header("X-Vault-Role", "OWNER")
                    }
                    assertEquals(HttpStatusCode.OK, response.status)
                    assertEquals("no-store", response.headers["Cache-Control"])
                }
                assertEquals(2, own.requests.size)
                own.requests.forEach { request ->
                    assertEquals("GET", request["method"].asString)
                    assertEquals("/api/auth/me", request["path"].asString)
                    assertEquals(setOf("Authorization", "X-Session-Token"), request.getAsJsonObject("headers").keySet())
                }
                assertTrue(unrelated.requests.isEmpty(), "Token was sent to an unrelated node")
            }
        }
    }

    @Test
    fun `token for another node is rejected and never tried against other agents`() = testApplication {
        val providerCalls = AtomicInteger()
        application { relayModule(fetchTurnCredentials = { providerCalls.incrementAndGet(); "[]" }) }
        val own = NodeBehavior()
        val other = NodeBehavior()
        withNode(own) { ownId ->
            withNode(other) { otherId ->
                for (route in listOf("/api/nodes", "/api/turn-credentials")) {
                    assertEquals(HttpStatusCode.Unauthorized, client.get(route) {
                        header("X-Node-Id", otherId)
                        header("X-Session-Token", "valid-$ownId")
                    }.status)
                }
                assertTrue(own.requests.isEmpty())
                assertEquals(2, other.requests.size)
                assertEquals(0, providerCalls.get())
            }
        }
    }

    @Test
    fun `all authenticated roles can request TURN but discovery follows role permissions`() = testApplication {
        val providerCalls = AtomicInteger()
        val credentials = """[{"urls":"turn:fixture.invalid","username":"fixture","credential":"fixture"}]"""
        application { relayModule(fetchTurnCredentials = { providerCalls.incrementAndGet(); credentials }) }
        val node = NodeBehavior()
        withNode(node) { id ->
            for (role in listOf("VIEWER", "EDITOR", "MANAGER", "OWNER")) {
                node.role = role
                val turn = client.get("/api/turn-credentials") {
                    header("X-Node-Id", id); header("X-Session-Token", "valid-$id")
                }
                assertEquals(HttpStatusCode.OK, turn.status, role)
                assertEquals(credentials, turn.bodyAsText())
                val nodes = client.get("/api/nodes") {
                    header("X-Node-Id", id); header("X-Session-Token", "valid-$id")
                }
                assertEquals(if (role in listOf("MANAGER", "OWNER")) HttpStatusCode.OK else HttpStatusCode.Forbidden, nodes.status, role)
                val debug = client.get("/api/debug/registry") {
                    header("X-Node-Id", id); header("X-Session-Token", "valid-$id")
                }
                assertEquals(if (role == "OWNER") HttpStatusCode.OK else HttpStatusCode.Forbidden, debug.status, role)
            }
            assertEquals(4, providerCalls.get())
        }
    }

    @Test
    fun `revocation expiry and role changes are observed on the next request`() = testApplication {
        val providerCalls = AtomicInteger()
        application { relayModule(fetchTurnCredentials = { providerCalls.incrementAndGet(); "[]" }) }
        val node = NodeBehavior()
        withNode(node) { id ->
            for (route in listOf("/api/nodes", "/api/turn-credentials")) {
                node.authStatus = null
                assertEquals(HttpStatusCode.OK, client.get(route) {
                    header("X-Node-Id", id); header("X-Session-Token", "valid-$id")
                }.status)
                for (denial in listOf(401, 403, 410)) {
                    node.authStatus = denial
                    assertEquals(HttpStatusCode.Unauthorized, client.get(route) {
                        header("X-Node-Id", id); header("X-Session-Token", "valid-$id")
                    }.status)
                }
            }
            node.authStatus = null
            node.role = "VIEWER"
            assertEquals(HttpStatusCode.Forbidden, client.get("/api/nodes") {
                header("X-Node-Id", id); header("X-Session-Token", "valid-$id")
            }.status)
            assertEquals(1, providerCalls.get())
            assertEquals(9, node.requests.size)
        }
    }

    @Test
    fun `malformed and failed validator responses never authorize or call TURN`() = testApplication {
        val providerCalls = AtomicInteger()
        application { relayModule(fetchTurnCredentials = { providerCalls.incrementAndGet(); "[]" }) }
        val node = NodeBehavior()
        withNode(node) { id ->
            val invalidBodies = listOf("", "not-json", "null", "[]", "{}", """{"hasAccount":true}""",
                """{role:'OWNER',profileId:'owner',permissions:['BROWSE']}""",
                """{"role":"VIEWER","role":"OWNER","profileId":"owner","permissions":["BROWSE"]}""",
                """{"role":"OWNER"}""",
                """{"role":"UNKNOWN","profileId":"owner","permissions":["BROWSE"]}""",
                """{"role":123,"profileId":"owner","permissions":["BROWSE"]}""",
                """{"role":"OWNER","profileId":"","permissions":["BROWSE"]}""",
                """{"role":"OWNER","profileId":"owner","permissions":[]}""",
                """{"role":"OWNER","profileId":"owner","permissions":[123]}""",
                " ".repeat(20_000))
            for (route in listOf("/api/nodes", "/api/turn-credentials")) {
                for (body in invalidBodies) {
                    node.bodyOverride = body
                    assertEquals(HttpStatusCode.BadGateway, client.get(route) {
                        header("X-Node-Id", id); header("X-Session-Token", "valid-$id")
                    }.status, "$route must reject malformed identity")
                }
                node.bodyOverride = null
                node.encodedOverride = "invalid-base64!"
                assertEquals(HttpStatusCode.BadGateway, client.get(route) {
                    header("X-Node-Id", id); header("X-Session-Token", "valid-$id")
                }.status)
                node.encodedOverride = null
                node.authStatus = 500
                assertEquals(HttpStatusCode.BadGateway, client.get(route) {
                    header("X-Node-Id", id); header("X-Session-Token", "valid-$id")
                }.status)
                node.authStatus = null
            }
            assertEquals(0, providerCalls.get())
        }
    }

    @Test
    fun `unresponsive validator times out closed and a subsequent request can recover`() = testApplication {
        val providerCalls = AtomicInteger()
        application { relayModule(fetchTurnCredentials = { providerCalls.incrementAndGet(); "[]" }, sessionValidationTimeoutMillis = 100) }
        val node = NodeBehavior(ignoreValidation = true)
        withNode(node) { id ->
            val failed = withTimeout(3_000) {
                client.get("/api/turn-credentials") {
                    header("X-Node-Id", id); header("X-Session-Token", "valid-$id")
                }
            }
            assertEquals(HttpStatusCode.ServiceUnavailable, failed.status)
            assertEquals(0, providerCalls.get())
            node.ignoreValidation = false
            assertEquals(HttpStatusCode.OK, client.get("/api/turn-credentials") {
                header("X-Node-Id", id); header("X-Session-Token", "valid-$id")
            }.status)
            assertEquals(1, providerCalls.get())
        }
    }

    @Test
    fun `missing or disconnected node cannot reuse a previous successful validation`() = testApplication {
        application { relayModule() }
        var disconnectedId = ""
        withNode { id ->
            disconnectedId = id
            assertEquals(HttpStatusCode.OK, client.get("/api/nodes") {
                header("X-Node-Id", id); header("X-Session-Token", "valid-$id")
            }.status)
        }
        for (id in listOf(disconnectedId, "UNREGISTERED")) {
            val response = withTimeout(7_000) {
                client.get("/api/nodes") {
                    header("X-Node-Id", id); header("X-Session-Token", "valid-$id")
                }
            }
            assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
            assertFalse(response.bodyAsText().contains("storageUsedBytes"))
        }
    }

    @Test
    fun `public health and node entry page reveal no private IDs while owner diagnostics are scoped`() = testApplication {
        application { relayModule() }
        withNode { ownId ->
            withNode { otherId ->
                for (route in listOf("/health", "/api/health", "/api/relay/status", "/nodes", "/nodes/")) {
                    val response = client.get(route)
                    assertEquals(HttpStatusCode.OK, response.status, route)
                    val body = response.bodyAsText()
                    assertFalse(body.contains(ownId), route)
                    assertFalse(body.contains(otherId), route)
                }
                assertEquals(HttpStatusCode.Unauthorized, client.get("/api/debug/registry").status)
                val own = client.get("/api/debug/registry") {
                    header("X-Node-Id", ownId); header("X-Session-Token", "valid-$ownId")
                }
                assertEquals(HttpStatusCode.OK, own.status)
                val body = own.bodyAsText()
                assertTrue(body.contains(ownId))
                assertFalse(body.contains(otherId))
            }
        }
    }

    @Test
    fun `TURN configuration errors follow validation and provider exceptions do not leak secrets`() = testApplication {
        val providerCalls = AtomicInteger()
        application { relayModule(fetchTurnCredentials = { providerCalls.incrementAndGet(); error("secret-provider-url") }) }
        withNode { id ->
            assertEquals(HttpStatusCode.Unauthorized, client.get("/api/turn-credentials") {
                header("X-Node-Id", id); header("X-Session-Token", "random")
            }.status)
            assertEquals(0, providerCalls.get())
            val response = client.get("/api/turn-credentials") {
                header("X-Node-Id", id); header("X-Session-Token", "valid-$id")
            }
            assertEquals(HttpStatusCode.BadGateway, response.status)
            assertFalse(response.bodyAsText().contains("secret-provider-url"))
            assertEquals(1, providerCalls.get())
        }
    }

    @Test
    fun `missing TURN configuration is reported only to an authenticated session`() = testApplication {
        application { relayModule() }
        withNode { id ->
            val response = client.get("/api/turn-credentials") {
                header("X-Node-Id", id); header("X-Session-Token", "valid-$id")
            }
            assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
            assertTrue(response.bodyAsText().contains("turn_not_configured"))
        }
    }

    @Test
    fun `browser preflight allows explicit node and session headers`() = testApplication {
        application { relayModule() }
        val response = client.options("/api/nodes") {
            header("Origin", "https://console.example")
            header("Access-Control-Request-Method", "GET")
            header("Access-Control-Request-Headers", "x-node-id,x-session-token,authorization")
        }
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.headers["Access-Control-Allow-Headers"].orEmpty().lowercase().contains("x-session-token"))
    }

    @Test
    fun `public share forwarding preserves grants selected node and denied response without console login`() = testApplication {
        application { relayModule() }
        val behavior = NodeBehavior()
        withNode(behavior) { nodeId ->
            val response = client.get("/api/share/synthetic-share/files?nodeId=$nodeId") {
                header("X-Node-Id", nodeId)
                header("X-Share-Access", "synthetic-unlock-grant")
            }
            assertEquals(HttpStatusCode.Unauthorized, response.status) // Synthetic host intentionally denies; relay must preserve it.
            val forwarded = behavior.requests.single { it["path"]?.asString == "/api/share/synthetic-share/files" }
            val headers = forwarded.getAsJsonObject("headers")
            assertEquals("synthetic-unlock-grant", headers.entrySet().single { it.key.equals("X-Share-Access", true) }.value.asString)
            assertTrue(behavior.requests.none { it["path"]?.asString == "/api/auth/me" })
        }
        val preflight = client.options("/api/share/synthetic-share/files") {
            header("Origin", "https://console.example")
            header("Access-Control-Request-Method", "GET")
            header("Access-Control-Request-Headers", "x-node-id,x-share-access")
        }
        assertEquals(HttpStatusCode.OK, preflight.status)
        assertTrue(preflight.headers["Access-Control-Allow-Headers"].orEmpty().lowercase().contains("x-share-access"))
    }

    @Test
    fun `the phone's own error answers reach the browser unchanged`() = testApplication {
        // Regression (vivo V2544, 2026-12-15): a status page rewrote every proxied 404 into an empty 406, so
        // "not in the Bin", "not found" and an older app's missing route all arrived as a meaningless 406.
        application { relayModule() }
        val node = NodeBehavior()
        withNode(node) { id ->
            for ((status, body) in listOf(404 to """{"error":"NOT_IN_BIN"}""", 405 to """{"error":"METHOD"}""", 500 to """{"error":"REQUEST_FAILED"}""")) {
                node.otherStatus = status
                node.otherBody = body
                val response = client.get("/api/bin/${"a".repeat(32)}") {
                    header("X-Node-Id", id.lowercase())
                    header("X-Session-Token", "valid-$id")
                }
                assertEquals(status, response.status.value)
                assertEquals(body, response.bodyAsText())
            }
        }
    }

    private class NodeBehavior(
        @Volatile var role: String = "OWNER",
        @Volatile var authStatus: Int? = null,
        @Volatile var bodyOverride: String? = null,
        @Volatile var encodedOverride: String? = null,
        @Volatile var ignoreValidation: Boolean = false,
        /** When set, every path other than the auth checks answers with this status and body. */
        @Volatile var otherStatus: Int? = null,
        @Volatile var otherBody: String = "{}",
        val requests: MutableList<JsonObject> = CopyOnWriteArrayList()
    )

    private suspend fun ApplicationTestBuilder.withNode(
        behavior: NodeBehavior = NodeBehavior(),
        block: suspend (String) -> Unit
    ) {
        val identity = newTestAgentIdentity()
        val nodeId = identity.nodeId
        val wsClient = createClient { install(WebSockets) }
        val socket = wsClient.webSocketSession("/agent/connect?shareCode=$nodeId")
        socket.authenticate(identity)
        val observer = wsClient.webSocketSession("/signal/$nodeId")
        withTimeout(5_000) { observer.incoming.receive() }
        socket.send(Frame.Text("""{"type":"heartbeat","isPublic":false,"storageUsedBytes":12,"storageTotalBytes":100}"""))
        // This signal is handled after the heartbeat on the same agent's message loop.
        // Waiting for it prevents an empty registry from producing a false-positive denial.
        socket.send(Frame.Text("""{"type":"signal","testReady":true}"""))
        withTimeout(5_000) { observer.incoming.receive() }
        observer.close()
        val worker = CoroutineScope(currentCoroutineContext()).launch {
            for (frame in socket.incoming) {
                if (frame !is Frame.Text) continue
                val request = JsonParser.parseString(frame.readText()).asJsonObject
                if (request["type"]?.asString != "request") continue
                behavior.requests.add(request)
                if (behavior.ignoreValidation) continue
                val headers = request.getAsJsonObject("headers") ?: JsonObject()
                val token = headers["Authorization"]?.asString?.removePrefix("Bearer ")
                    ?: headers["X-Session-Token"]?.asString
                val path = request["path"]?.asString
                // Public status answers 200 regardless of token, just like the Android handler.
                val valid = path == "/api/auth/me" && token == "valid-$nodeId"
                val other = behavior.otherStatus?.takeIf { path != "/api/auth/me" && path != "/api/auth/status" }
                val status = other ?: if (valid) behavior.authStatus ?: 200 else if (path == "/api/auth/status") 200 else 401
                val body = if (other != null) behavior.otherBody else if (valid) {
                    behavior.bodyOverride ?: """{"role":"${behavior.role}","displayName":"User","profileId":"user","permissions":["BROWSE","DOWNLOAD"]}"""
                } else if (path == "/api/auth/status") """{"hasAccount":true}""" else "{}"
                socket.send(Frame.Text(Gson().toJson(mapOf(
                    "type" to "response", "requestId" to request["requestId"].asString,
                    "status" to status, "headers" to mapOf("Content-Type" to "application/json"),
                    "bodyBase64" to (behavior.encodedOverride ?: Base64.getEncoder().encodeToString(body.toByteArray()))
                ))))
            }
        }
        try { block(nodeId) } finally {
            socket.close()
            worker.cancelAndJoin()
            wsClient.close()
        }
    }
}
