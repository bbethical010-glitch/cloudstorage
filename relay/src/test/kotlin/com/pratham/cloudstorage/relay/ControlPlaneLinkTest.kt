package com.pratham.cloudstorage.relay

import com.google.gson.JsonParser
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SECRET = "test-relay-secret-0123456789abcdef0123"
private const val NODE = "35EAED7DEA69F3B068BF61C41F5C6827040220B9B5F65BAEFAFB49F1EE75D1FD"

private class FakeControl(var blocklistBody: String = """{"nodes":[],"shares":[],"remoteAccessEnabled":true}""") {
    val calls = mutableListOf<Triple<String, Map<String, String>, String?>>()
    var eventsStatus = 200
    val transport: ControlTransport = { method, url, headers, body ->
        synchronized(calls) { calls += Triple("$method $url", headers, body) }
        when {
            url.endsWith(ControlPlaneLink.BLOCKLIST_PATH) -> ControlHttpResponse(200, blocklistBody)
            url.endsWith(ControlPlaneLink.EVENTS_PATH) -> ControlHttpResponse(eventsStatus, """{"ok":true}""")
            else -> ControlHttpResponse(404, "{}")
        }
    }
}

private fun link(fake: FakeControl, clock: () -> Long = System::currentTimeMillis) =
    ControlPlaneLink(ControlApiConfig("https://control.test", SECRET), fake.transport, clock)

class ControlPlaneLinkTest {
    @Test fun `signing matches the backend contract vector`() {
        // Same vectors as backend/test/android-contract.test.ts ("relay HMAC contract").
        val body = """{"events":[{"nodeId":"$NODE","type":"online","at":1797000000000}]}"""
        assertEquals(
            "6376c86d43d20f7ae5e9b0b8149dc5d7b79fe377f264398d1b3f7e467cc44d7f",
            ControlApiSigning.hmacHex(SECRET, ControlApiSigning.canonical("POST", "/v1/relay/events", 1_797_000_000_000, "contract-relay-nonce-01", body))
        )
        assertEquals(
            "73b33fb3e5ab37797587942e64ce46aff5a224cdbafef695bb69dc9ea1c42e77",
            ControlApiSigning.hmacHex(SECRET, ControlApiSigning.canonical("GET", "/v1/relay/blocklist", 1_797_000_000_000, "contract-relay-nonce-02", ""))
        )
    }

    @Test fun `events are batched, signed and requeued on failure`() = runBlocking {
        val fake = FakeControl()
        val link = link(fake, clock = { 1_797_000_000_000 })
        link.nodeOnline(NODE)
        link.nodeOffline(NODE)
        fake.eventsStatus = 503
        assertFalse(link.flushEvents())
        assertEquals(2, link.queuedEvents())
        fake.eventsStatus = 200
        assertTrue(link.flushEvents())
        assertEquals(0, link.queuedEvents())

        val (target, headers, body) = fake.calls.last()
        assertEquals("POST https://control.test/v1/relay/events", target)
        val events = JsonParser.parseString(body).asJsonObject.getAsJsonArray("events")
        assertEquals(listOf("online", "offline"), events.map { it.asJsonObject["type"].asString })
        val expected = ControlApiSigning.hmacHex(
            SECRET,
            ControlApiSigning.canonical("POST", "/v1/relay/events", headers.getValue("X-Relay-Timestamp").toLong(), headers.getValue("X-Relay-Nonce"), body!!)
        )
        assertEquals(expected, headers["X-Relay-Signature"])
        assertTrue(Regex("^[A-Za-z0-9_-]{16,64}$").matches(headers.getValue("X-Relay-Nonce")))
        assertTrue(Regex("^\\d{13}$").matches(headers.getValue("X-Relay-Timestamp")))
    }

    @Test fun `the queue is bounded`() {
        val link = link(FakeControl())
        repeat(ControlPlaneLink.MAX_QUEUED_EVENTS + 50) { link.nodeOnline(NODE) }
        assertEquals(ControlPlaneLink.MAX_QUEUED_EVENTS, link.queuedEvents())
    }

    @Test fun `blocklist drives denials and goes stale safely`() = runBlocking {
        var now = 1_000_000L
        val fake = FakeControl("""{"nodes":["${NODE.lowercase()}"],"shares":["badtoken123"],"remoteAccessEnabled":true}""")
        val link = link(fake, clock = { now })
        assertNull(link.denial(NODE, "/api/files"), "nothing is blocked before the first fetch")
        assertTrue(link.refreshBlocklist())
        assertEquals("node_blocked", link.denial(NODE, "/api/files")?.error)
        assertEquals(HttpStatusCode.Gone, link.denial("A".repeat(64), "/api/share/badtoken123/files")?.status)
        assertNull(link.denial("A".repeat(64), "/api/share/goodtoken123/files"))
        now += ControlPlaneLink.BLOCKLIST_FRESH_MILLIS + 1
        assertNull(link.denial(NODE, "/api/files"), "a stale blocklist fails open")
    }

    @Test fun `remote access pause refuses relay traffic only while fresh`() = runBlocking {
        val fake = FakeControl("""{"nodes":[],"shares":[],"remoteAccessEnabled":false}""")
        val link = link(fake)
        link.refreshBlocklist()
        assertEquals("remote_access_paused", link.denial(NODE, "/api/files")?.error)
        fake.blocklistBody = "<html>500</html>"
        assertFalse(link.refreshBlocklist(), "a bad response keeps the last good snapshot")
        assertEquals("remote_access_paused", link.denial(NODE, "/api/files")?.error)
    }

    @Test fun `an unconfigured link never calls out or blocks`() = runBlocking {
        val fake = FakeControl()
        val link = ControlPlaneLink(null, fake.transport)
        link.nodeOnline(NODE)
        assertTrue(link.flushEvents())
        assertTrue(link.refreshBlocklist())
        assertNull(link.denial(NODE, "/api/files"))
        assertTrue(fake.calls.isEmpty())
    }

    @Test fun `configuration needs both values, https and a long secret`() {
        val base = mapOf("RELAY_DATA_DIR" to Files.createTempDirectory("relay-cfg").toString())
        assertNull(RelayConfig.fromEnvironment(base).controlApi)
        val ok = RelayConfig.fromEnvironment(base + mapOf("CONTROL_API_BASE_URL" to "https://control.test/", "CONTROL_API_HMAC_SECRET" to SECRET))
        assertEquals("https://control.test", ok.controlApi?.baseUrl)
        assertFalse(ok.toString().contains(SECRET), "the secret never appears in logs")
        // Half-configured (secret not added yet): the relay still starts, without the link.
        assertNull(RelayConfig.fromEnvironment(base + mapOf("CONTROL_API_BASE_URL" to "https://control.test")).controlApi)
        assertFailsWith<RelayConfigurationException> {
            RelayConfig.fromEnvironment(base + mapOf("CONTROL_API_BASE_URL" to "http://control.test", "CONTROL_API_HMAC_SECRET" to SECRET))
        }
        assertFailsWith<RelayConfigurationException> {
            RelayConfig.fromEnvironment(base + mapOf("CONTROL_API_BASE_URL" to "https://control.test", "CONTROL_API_HMAC_SECRET" to "short"))
        }
    }
}

class ControlPlaneRelayIntegrationTest {
    private fun config() = RelayConfig.fromEnvironment(
        mapOf(
            "RELAY_DATA_DIR" to Files.createTempDirectory("relay-control").toString(),
            "CONTROL_API_BASE_URL" to "https://control.test",
            "CONTROL_API_HMAC_SECRET" to SECRET
        )
    )

    @Test fun `blocked nodes and share links are refused before proxying`() = testApplication {
        val fake = FakeControl("""{"nodes":["$NODE"],"shares":["badtoken123"],"remoteAccessEnabled":true}""")
        val control = ControlPlaneLink(ControlApiConfig("https://control.test", SECRET), fake.transport)
        application { relayModule(fetchTurnCredentials = { "[]" }, relayConfig = config(), controlLink = control) }
        startApplication()
        withTimeout(5_000) { while (control.blocklist == null) delay(20) }

        val blocked = client.get("/api/files?nodeId=$NODE")
        assertEquals(HttpStatusCode.Forbidden, blocked.status)
        assertTrue(blocked.bodyAsText().contains("node_blocked"))

        val share = client.get("/api/share/badtoken123/files?nodeId=${"B".repeat(64)}")
        assertEquals(HttpStatusCode.Gone, share.status)

        // Not blocked: whatever the relay normally answers for an offline node, but never a block.
        val open = client.get("/api/files?nodeId=${"B".repeat(64)}")
        assertTrue(open.status != HttpStatusCode.Forbidden && open.status != HttpStatusCode.Gone, "unexpected ${open.status}")
        assertFalse(open.bodyAsText().contains("blocked"))
    }

    @Test fun `agent connections report online and offline`() = testApplication {
        val fake = FakeControl()
        val control = ControlPlaneLink(ControlApiConfig("https://control.test", SECRET), fake.transport)
        application { relayModule(fetchTurnCredentials = { "[]" }, relayConfig = config(), controlLink = control) }
        val ws = createClient { install(WebSockets) }
        val identity = newTestAgentIdentity()
        ws.webSocket("/agent/connect?nodeId=${identity.nodeId}") { authenticate(identity) }
        withTimeout(5_000) { while (control.queuedEvents() < 2) delay(20) }
        assertTrue(control.flushEvents())
        val events = fake.calls.filter { it.first.endsWith(ControlPlaneLink.EVENTS_PATH) }
            .flatMap { JsonParser.parseString(it.third).asJsonObject.getAsJsonArray("events").map { e -> e.asJsonObject } }
        assertEquals(listOf("online", "offline"), events.map { it["type"].asString })
        assertTrue(events.all { it["nodeId"].asString == identity.nodeId })
    }
}
