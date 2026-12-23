package com.pratham.cloudstorage

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.OutputStream
import java.net.URI
import java.time.Instant

/** Only curated application events go here, never raw logcat, payloads or exception messages. */
object DiagnosticRedactor {
    private val urls = Regex("(?i)\\b(?:https?|wss?)://[^\\s<>\"']+")
    private val privateUris = Regex("(?i)\\b(?:content|file)://[^\\s\"']+")
    private val credentials = Regex(
        "(?i)([\"']?(?:authorization|cookie|set-cookie|password|passkey|token|sessionToken|" +
            "x-session-token|x-share-access|nonce|signature|publicKey|privateKey|shareCode|nodeId)" +
            "[\"']?\\s*[:=]\\s*)(?:\"[^\"]*\"|'[^']*'|[^\\s,;]+)"
    )
    private val bearer = Regex("(?i)\\bBearer\\s+[^\\s,;\"']+")
    private val sensitiveHeaders = Regex("(?im)(^|\\s)(?:cookie|set-cookie|authorization)\\s*:[^\\r\\n]*")
    private val identities = Regex("(?i)\\b[a-f0-9]{64}\\b")
    private val privatePaths = Regex("(?:/storage/|/sdcard/|/data/|/mnt/)[^\\s\"']*")
    /** A computer's paths name the person and their files, and have spaces in them: everything up to a quote or the line's end goes. */
    private val computerPaths = Regex("(?:/Users/|/Volumes/|/private/|/home/|\\b[A-Za-z]:\\\\|\\\\\\\\)[^\"'\\r\\n]*")

    fun endpoint(value: String): String = runCatching {
        val uri = URI(value)
        val scheme = uri.scheme?.lowercase()
        if (scheme !in setOf("https", "http", "wss", "ws") || uri.host.isNullOrBlank()) {
            "[invalid endpoint]"
        } else {
            "$scheme://${uri.host}${if (uri.port >= 0) ":${uri.port}" else ""}"
        }
    }.getOrDefault("[invalid endpoint]")

    fun text(value: String): String {
        var safe = privateUris.replace(value, "[private URI]")
        safe = urls.replace(safe) { endpoint(it.value) }
        safe = sensitiveHeaders.replace(safe, " [sensitive header omitted]")
        safe = bearer.replace(safe, "Bearer [redacted]")
        safe = credentials.replace(safe) { "${it.groupValues[1]}[redacted]" }
        safe = identities.replace(safe, "[node ID]")
        safe = computerPaths.replace(safe, "[private path]")
        safe = privatePaths.replace(safe, "[private path]")
        return safe.replace(Regex("[\\p{Cc}\\p{Cf}]+"), " ")
    }
}

/** Two bounds: line count for Compose and UTF-8 bytes for clipboard/export memory. */
class DiagnosticLogBuffer(
    private val maxEvents: Int = 200,
    private val maxBytes: Int = 96 * 1024,
    private val clock: () -> Instant = Instant::now
) {
    private val state = MutableStateFlow<List<String>>(emptyList())
    private var sequence = 0L
    /** The last line while it is a run of the same event, see [appendRun]. */
    private var run: Run? = null
    val events = state.asStateFlow()

    init { require(maxEvents > 0 && maxBytes >= 1024) }

    @Synchronized
    fun append(event: String): String {
        // Sanitize before truncation so a cut secret cannot evade redaction.
        val safe = DiagnosticRedactor.text(event).take(768)
        val line = "[${clock()}] #${++sequence} $safe"
        run = null
        keep(state.value + line)
        return line
    }

    private class Run(val event: String, val start: String, var last: Instant) { var count = 1; var longestGap = 0L }

    /**
     * For something that happens every few seconds: as long as nothing else is logged in between, it stays one line,
     * with how often it came, until when, and the longest wait between two. Otherwise it would push everything else out.
     */
    @Synchronized
    fun appendRun(event: String): String {
        val now = clock()
        val current = run?.takeIf { it.event == event && state.value.isNotEmpty() }
        if (current == null) {
            val line = append(event)
            run = Run(event, line, now)
            return line
        }
        current.count++
        current.longestGap = maxOf(current.longestGap, java.time.Duration.between(current.last, now).toMillis())
        current.last = now
        val line = "${current.start} times=${current.count} until=$now longestGapMs=${current.longestGap}"
        keep(state.value.dropLast(1) + line)
        return line
    }

    private fun keep(lines: List<String>) {
        val retained = lines.takeLast(maxEvents).toMutableList()
        var bytes = retained.sumOf { it.toByteArray(Charsets.UTF_8).size + 1 }
        while (bytes > maxBytes && retained.isNotEmpty()) {
            bytes -= retained.removeAt(0).toByteArray(Charsets.UTF_8).size + 1
        }
        state.value = retained.toList()
    }

    @Synchronized
    fun clear() { state.value = emptyList(); run = null }
}

object DiagnosticReport {
    fun failureLines(stage: String, error: Throwable): List<String> {
        val lines = mutableListOf<String>()
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Throwable, Boolean>())
        var cause: Throwable? = error
        repeat(5) { depth ->
            val current = cause ?: return lines
            if (!seen.add(current)) return lines
            lines += "ERROR $stage cause[$depth]=${current.javaClass.name} at=" +
                current.stackTrace.take(6).joinToString(" <- ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
            cause = current.cause
        }
        return lines
    }

    fun create(
        environment: List<Pair<String, String>>,
        relay: RelayDiagnosticsState,
        events: List<String>,
        generatedAt: Instant = Instant.now(),
        crashes: List<String> = emptyList()
    ): String = buildString {
        appendLine("Enablit — diagnostics v1")
        appendLine("Generated (UTC): $generatedAt")
        appendLine("Current app process only; latest 200 events, at most 96 KiB of event text.")
        appendLine("Curated startup/network/service events; not a full Android system log.")
        appendLine("Credentials, URL paths/queries, file details and exception messages are omitted.")
        appendLine()
        appendLine("Environment / current snapshot")
        environment.forEach { (key, value) -> appendLine("$key: ${DiagnosticRedactor.text(value).take(512)}") }
        appendLine()
        appendLine("Last relay observations (may precede the current snapshot)")
        listOf(
            "Configured endpoint" to DiagnosticRedactor.endpoint(relay.relayBaseUrl),
            "Normalized endpoint" to DiagnosticRedactor.endpoint(relay.normalizedRelayBaseUrl),
            "WebSocket endpoint" to DiagnosticRedactor.endpoint(relay.relayWebSocketUrl),
            "DNS host" to relay.resolvedHost,
            "DNS results" to relay.dnsAddresses.joinToString(", "),
            "DNS error" to relay.dnsError,
            "Health HTTP status" to (relay.healthCheckStatus?.toString() ?: "not recorded"),
            "Health error" to relay.healthCheckError,
            "Health observed at" to relay.healthCheckTimestamp,
            "Exception class" to relay.lastExceptionClass,
            "Exception category" to relay.lastExceptionMessage,
            "Exception observed at" to relay.lastExceptionTimestamp,
            "Reconnect attempt" to relay.reconnectAttemptCount.toString(),
            "Reconnect observed at" to relay.lastReconnectTimestamp
        ).forEach { (key, value) -> appendLine("$key: ${DiagnosticRedactor.text(value).take(512)}") }
        if (crashes.isNotEmpty()) {
            appendLine()
            appendLine("Crashes and recent app exits")
            crashes.forEach { appendLine(DiagnosticRedactor.text(it).take(1024)) }
        }
        appendLine()
        appendLine("Timeline (oldest → newest)")
        if (events.isEmpty()) appendLine("No events captured. Return Home and reproduce the issue.")
        events.forEach { appendLine(DiagnosticRedactor.text(it)) }
    }

    /** Success is reported only after flush AND close; provider errors propagate to the UI. */
    fun write(report: String, open: () -> OutputStream?) {
        val output = open() ?: throw java.io.IOException("Document provider returned no output stream")
        output.use {
            it.write(report.toByteArray(Charsets.UTF_8))
            it.flush()
        }
    }
}
