package com.pratham.cloudstorage

import kotlinx.coroutines.flow.StateFlow

object DebugEventLogger {
    private val buffer = DiagnosticLogBuffer()
    val events: StateFlow<List<String>> = buffer.events
    val processStartedAt: String = java.time.Instant.now().toString()

    fun log(event: String) {
        val formattedEvent = buffer.append(event)
        NodeLog.d("RelayDebug", formattedEvent)
    }

    /** For what repeats every few seconds, such as a heartbeat: a run of it takes one line. */
    fun logRun(event: String) {
        NodeLog.d("RelayDebug", buffer.appendRun(event))
    }

    // Exception messages can contain URLs, auth payloads and provider paths. Preserve
    // types and code locations instead, including nested causes from Ktor/OkHttp.
    fun failure(stage: String, error: Throwable) {
        DiagnosticReport.failureLines(stage, error).forEach(::log)
    }

    fun clear() {
        buffer.clear()
    }
}
