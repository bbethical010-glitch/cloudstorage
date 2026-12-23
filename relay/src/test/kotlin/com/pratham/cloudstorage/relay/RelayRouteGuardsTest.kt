package com.pratham.cloudstorage.relay

import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.plugin
import io.ktor.server.routing.HttpMethodRouteSelector
import io.ktor.server.routing.Route
import io.ktor.server.routing.Routing
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every route the relay has is either listed here as open or refuses a stranger, so a new one can't be left unguarded. */
class RelayRouteGuardsTest {
    /** They say nothing about a person or a phone, beyond whether a phone whose full 64-character code you have is online. */
    private val open = setOf(
        "/health", "/health/live", "/health/ready", "/api/health", "/api/relay/status", "/metrics", "/api/node/{shareCode}/status",
        "/", "/favicon.svg", "/nodes", "/node/{code}", "/join", "/{...}",
    )
    /**
     * WebSockets. A phone proves its key (AgentRegistrationTest). A browser's is open on purpose, for shared links: it says whether
     * the phone is online and passes connection offers on, and every request over such a connection needs the phone's own sign-in.
     */
    private val sockets = setOf("/agent/connect", "/signal/{shareCode}")
    /** Passed on to the phone, which decides (NodeServerOnAComputerTest). With no phone it answers that nobody is there. */
    private val forwarded = "/api/{...}"

    private fun routes(route: Route): List<Pair<HttpMethod, String>> =
        listOfNotNull((route.selector as? HttpMethodRouteSelector)?.let { it.method to route.parent.toString() }) + route.children.flatMap(::routes)

    @Test fun `nothing answers a stranger unless it is listed as open`() = testApplication {
        var all = emptyList<Pair<HttpMethod, String>>()
        application { relayModule(); all = routes(plugin(Routing)).filter { !it.second.startsWith("/assets/") } } // The console's own files.
        startApplication()
        val paths = all.map { it.second }.toSet()
        assertEquals(emptySet(), (open + sockets + forwarded) - paths, "Listed but no longer there")
        val guarded = all.filter { (method, path) -> path !in open && path !in sockets && path != forwarded && method != HttpMethod.Options }
        assertTrue(guarded.size >= 4, "$guarded")
        for ((method, path) in guarded) {
            val answer = client.request(path.replace("{nodeId}", "A".repeat(64))) { this.method = method; header("X-Node-Id", "A".repeat(64)) }
            assertEquals(HttpStatusCode.Unauthorized, answer.status, "${method.value} $path")
        }
        for (method in all.filter { it.second == forwarded && it.first != HttpMethod.Options }.map { it.first }) {
            val answer = client.request("/api/files") { this.method = method; header("X-Node-Id", "A".repeat(64)) }
            assertTrue(answer.status.value >= 400, "${method.value}: ${answer.status} ${answer.bodyAsText()}")
        }
    }
}
