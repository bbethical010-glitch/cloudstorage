package com.pratham.cloudstorage

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RelayDiagnosticsState(
    val relayBaseUrl: String = "",
    val normalizedRelayBaseUrl: String = "",
    val relayWebSocketUrl: String = "",
    val shareCode: String = "",
    val resolvedHost: String = "",
    val dnsAddresses: List<String> = emptyList(),
    val dnsError: String = "",
    val healthCheckStatus: Int? = null,
    val healthCheckError: String = "",
    val healthCheckTimestamp: String = "",
    val lastExceptionClass: String = "",
    val lastExceptionMessage: String = "",
    val lastExceptionTimestamp: String = "",
    val lastReconnectTimestamp: String = "",
    val reconnectAttemptCount: Int = 0
)

object RelayDiagnostics {
    private val _state = MutableStateFlow(RelayDiagnosticsState())
    val state: StateFlow<RelayDiagnosticsState> = _state.asStateFlow()

    private val dateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private fun now(): String = dateFormat.format(Date())

    private fun redactUrl(value: String): String = value
        .substringBefore('?')
        .substringBefore('#')

    fun recordUrls(rawBaseUrl: String, normalizedBaseUrl: String, wsUrl: String, shareCode: String) {
        _state.update {
            it.copy(
                relayBaseUrl = redactUrl(rawBaseUrl),
                normalizedRelayBaseUrl = redactUrl(normalizedBaseUrl),
                relayWebSocketUrl = redactUrl(wsUrl),
                shareCode = shareCode
            )
        }
    }

    fun recordDnsStart(host: String) {
        _state.update { it.copy(resolvedHost = host, dnsAddresses = emptyList(), dnsError = "") }
    }

    fun recordDnsSuccess(addresses: List<String>) {
        _state.update { it.copy(dnsAddresses = addresses, dnsError = "") }
    }

    fun recordDnsFailure(message: String) {
        _state.update { it.copy(dnsError = message) }
    }

    fun recordHealthCheck(status: Int?, error: String?) {
        _state.update {
            it.copy(
                healthCheckStatus = status,
                healthCheckError = error.orEmpty(),
                healthCheckTimestamp = now()
            )
        }
    }

    fun recordException(className: String, message: String) {
        _state.update {
            it.copy(
                lastExceptionClass = className,
                lastExceptionMessage = message,
                lastExceptionTimestamp = now()
            )
        }
    }

    fun recordReconnectAttempt(attempt: Int) {
        _state.update {
            it.copy(
                reconnectAttemptCount = attempt,
                lastReconnectTimestamp = now()
            )
        }
    }

    fun clear() {
        _state.value = RelayDiagnosticsState()
    }
}
