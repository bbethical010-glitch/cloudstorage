package com.pratham.cloudstorage.relay

import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RelayAuthFailureTest {
    @Test fun `node disconnect during login returns a gateway error promptly`() = testApplication {
        application { relayModule() }
        val sockets = createClient { install(WebSockets) }
        val identity = newTestAgentIdentity()
        val agent = sockets.webSocketSession("/agent/connect?nodeId=${identity.nodeId}")
        agent.authenticate(identity)
        try {
            coroutineScope {
                val login = async {
                    client.post("/api/auth/verify") {
                        header("X-Node-Id", identity.nodeId)
                        contentType(ContentType.Application.Json)
                        setBody("""{"username":"owner","password":"synthetic password"}""")
                    }
                }
                assertTrue(withTimeout(2_000) { agent.incoming.receive() } is Frame.Text)
                agent.close()
                val response = withTimeout(5_000) { login.await() }
                assertEquals(HttpStatusCode.BadGateway, response.status)
                assertTrue(response.bodyAsText().contains("NODE_DISCONNECTED"))
            }
        } finally { agent.close(); sockets.close() }
    }

    @Test fun `the console page is asked for every time so an update reaches the browser`() = testApplication {
        application { relayModule() }
        val page = client.get("/")
        assertEquals(HttpStatusCode.OK, page.status)
        assertTrue(page.bodyAsText().contains("assets/index-"))
        assertEquals("no-cache", page.headers[HttpHeaders.CacheControl])
    }
}
