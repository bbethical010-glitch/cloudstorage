package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class DiagnosticReportTest {
    @Test fun `report omits secrets and private paths while retaining useful network stages`() {
        val buffer = DiagnosticLogBuffer()
        listOf(
            "NET TLS_END version=TLSv1.3",
            "HEALTH_CHECK status=503 url=https://alice:user-secret@relay.example/private-folder?token=query-secret#fragment-secret",
            "Authorization: Bearer header-secret",
            "Cookie: session=cookie-secret; refresh=refresh-secret",
            "{\"password\":\"password secret\",\"nonce\":\"nonce-secret\",\"signature\":\"signature-secret\"}",
            "path=content://provider/tree/private-document /storage/emulated/0/private.txt",
            "nodeId=${"A".repeat(64)}"
        ).forEach(buffer::append)
        val report = DiagnosticReport.create(
            listOf("App" to "1.13 (13)", "Relay" to "https://alice:config-secret@relay.example/path?token=secret"),
            RelayDiagnosticsState(shareCode = "hidden-node", relayBaseUrl = "https://relay.example?token=state-secret"),
            buffer.events.value
        )
        listOf("user-secret", "query-secret", "fragment-secret", "header-secret", "cookie-secret",
            "refresh-secret", "password secret", "nonce-secret", "signature-secret", "private-document",
            "private.txt", "config-secret", "state-secret", "hidden-node", "A".repeat(64)).forEach {
            assertFalse("Leaked $it", report.contains(it))
        }
        assertTrue(report.contains("TLSv1.3"))
        assertTrue(report.contains("status=503"))
        assertTrue(report.contains("https://relay.example"))
    }

    @Test fun `paths of a computer are left out, with spaces and all`() {
        listOf("open /Users/maya/My files/Secret plan.txt", "stat \"/Volumes/Samsung T7/Secret plan.txt\" failed", "C:\\Users\\maya\\Secret plan.txt",
            "\\\\server\\share\\Secret plan.txt", "/private/var/folders/Secret plan.txt", "/home/maya/Secret plan.txt").forEach {
            val shown = DiagnosticRedactor.text(it)
            assertFalse(shown, shown.contains("Secret") || shown.contains("maya") || shown.contains("Samsung") || shown.contains("plan"))
        }
        assertEquals("GET /api/files took 12 ms", DiagnosticRedactor.text("GET /api/files took 12 ms"))
    }

    @Test fun `malformed endpoints never echo the input`() {
        listOf("password=secret", "https://user:secret@", "not a url", "content://private/path").forEach {
            assertEquals("[invalid endpoint]", DiagnosticRedactor.endpoint(it))
        }
    }

    @Test fun `buffer is count and byte bounded and removes control characters`() {
        val buffer = DiagnosticLogBuffer(maxEvents = 4, maxBytes = 4096, clock = { Instant.EPOCH })
        repeat(20) { buffer.append("event=$it " + "界".repeat(1200) + "\n\u001b[31m") }
        assertTrue(buffer.events.value.size <= 4)
        assertTrue(buffer.events.value.sumOf { it.toByteArray().size + 1 } <= 4096)
        assertTrue(buffer.events.value.last().contains("event=19"))
        buffer.append("injected\nlog\u001b")
        assertFalse(buffer.events.value.last().contains('\n'))
        assertFalse(buffer.events.value.last().contains('\u001b'))
        buffer.clear()
        assertTrue(buffer.events.value.isEmpty())
    }

    @Test fun `heartbeats for a whole night leave the rest of the log in place`() {
        var now = Instant.EPOCH
        val buffer = DiagnosticLogBuffer(clock = { now })
        repeat(20) { buffer.append("event=$it") }
        repeat(6_000) { now = now.plusSeconds(if (it == 3_000) 65 else 5); buffer.appendRun("HEARTBEAT_SENT") }
        val quiet = buffer.events.value
        assertEquals(21, quiet.size)
        assertTrue(quiet.first().contains("event=0"))
        assertTrue(quiet.last(), quiet.last().contains("#21 HEARTBEAT_SENT times=6000 until=1970-01-01T08:21:00Z longestGapMs=65000"))
        buffer.append("TUNNEL_CLOSED")
        buffer.appendRun("HEARTBEAT_SENT"); buffer.appendRun("OTHER_BEAT")
        assertEquals(listOf("TUNNEL_CLOSED", "HEARTBEAT_SENT", "OTHER_BEAT"), buffer.events.value.takeLast(3).map { it.substringAfterLast(' ') })
        buffer.clear()
        buffer.appendRun("OTHER_BEAT")
        assertEquals("a cleared log starts a new line", 1, buffer.events.value.size)
        assertFalse(buffer.events.value.single().contains("times="))
    }

    @Test fun `concurrent writers retain distinct events and immutable export snapshot`() {
        val buffer = DiagnosticLogBuffer(maxEvents = 500)
        val pool = Executors.newFixedThreadPool(4)
        try {
            repeat(4) { worker -> pool.submit { repeat(100) { buffer.append("worker=$worker event=$it") } } }
            pool.shutdown()
            assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS))
            val snapshot = buffer.events.value
            assertEquals(400, snapshot.size)
            assertEquals(400, snapshot.toSet().size)
            buffer.clear()
            assertEquals(400, snapshot.size)
        } finally { pool.shutdownNow() }
    }

    @Test fun `failure contains root class and code locations but not exception messages`() {
        val root = javax.net.ssl.SSLHandshakeException("private password=secret")
        root.stackTrace = arrayOf(StackTraceElement("example.Tls", "connect", "Tls.kt", 41))
        val error = IOException("raw response payload", root)
        val lines = DiagnosticReport.failureLines("CONNECT", error).joinToString("\n")
        assertTrue(lines.contains("SSLHandshakeException"))
        assertTrue(lines.contains("example.Tls.connect:41"))
        assertFalse(lines.contains("secret"))
        assertFalse(lines.contains("raw response payload"))
    }

    @Test fun `export writes exact UTF8 snapshot and closes output`() {
        var closed = false
        val output = object : ByteArrayOutputStream() { override fun close() { closed = true; super.close() } }
        val report = "Diagnostics — Unicode 界\n" + "x".repeat(96 * 1024)
        DiagnosticReport.write(report) { output }
        assertArrayEquals(report.toByteArray(Charsets.UTF_8), output.toByteArray())
        assertTrue(closed)
    }

    @Test fun `missing provider stream and write flush close failures never report success`() {
        val providers: List<() -> OutputStream?> = listOf(
            { null },
            { object : OutputStream() { override fun write(b: Int) { throw IOException("full") } } },
            { object : ByteArrayOutputStream() { override fun flush() { throw IOException("flush") } } },
            { object : ByteArrayOutputStream() { override fun close() { throw IOException("close") } } }
        )
        providers.forEach { open ->
            try { DiagnosticReport.write("report", open); fail("Expected provider error") }
            catch (_: IOException) { /* expected */ }
        }
    }
}
