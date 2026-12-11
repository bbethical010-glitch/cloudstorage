package com.pratham.cloudstorage

/**
 * Typed, plain-language error kinds for the native app. Each kind says what went wrong and
 * what the owner can do about it; the original message stays visible as the detail line.
 */
enum class AndroidErrorKind(val title: String, val guidance: String) {
    NO_INTERNET("No internet connection", "Turn on Wi-Fi or mobile data. The node reconnects by itself once the phone is online."),
    RELAY_NOT_FOUND("Relay address not found", "Check the relay address in Settings and that the phone has internet."),
    RELAY_SECURE_CONNECTION("Secure connection failed", "The relay's certificate was not accepted. Check the phone's date and time, and the relay address."),
    RELAY_UNREACHABLE("Relay not reachable", "The relay did not accept the connection. It may be starting up (this can take up to a minute); the node keeps retrying."),
    RELAY_CONNECTION_DROPPED("Connection to the relay dropped", "The node is reconnecting. If this happens after you leave the app or the screen turns off, set this app’s battery use to Unrestricted and plug the phone in: otherwise the phone may pause the app and cut remote access."),
    RELAY_TIMEOUT("Relay did not respond in time", "The network may be slow. The node keeps retrying."),
    RELAY_REJECTED("Relay refused this phone", "The relay did not accept this node's sign-in. Open Settings → View logs for details, or restart the node."),
    STORAGE_ACCESS_LOST("Storage folder unavailable", "Choose the storage folder again so the app can read and write it."),
    PERMISSION_DENIED("Permission needed", "Grant the requested permission in Android settings, then try again."),
    STORAGE_FULL("Phone storage is full", "Free up space on the phone, then try again."),
    ALREADY_EXISTS("Already exists", "Something with that name is already there. Rename it or pick another location."),
    INVALID_INPUT("Check what you entered", "Correct the highlighted value, then try again."),
    UNKNOWN("Something went wrong", "Try again. If it keeps failing, open Settings → View logs and share the diagnostics."),
}

object AndroidErrorCatalog {
    /** Best-effort classification of an operation failure message produced anywhere in the app. */
    fun classify(operation: AndroidOperationV2, message: String): AndroidErrorKind {
        val text = message.lowercase()
        return when {
            "no space" in text || "storage is full" in text || "enospc" in text || "insufficient storage" in text -> AndroidErrorKind.STORAGE_FULL
            "already exists" in text || "conflict" in text -> AndroidErrorKind.ALREADY_EXISTS
            ("folder" in text || "storage" in text || "saf" in text) &&
                ("unavailable" in text || "revoked" in text || "disconnected" in text || "no longer" in text || "not accessible" in text) -> AndroidErrorKind.STORAGE_ACCESS_LOST
            "permission" in text || "denied" in text || "not allowed" in text -> AndroidErrorKind.PERMISSION_DENIED
            "authentication" in text || "agent challenge" in text -> AndroidErrorKind.RELAY_REJECTED
            "unknown host" in text || "unable to resolve" in text || "dns" in text -> AndroidErrorKind.RELAY_NOT_FOUND
            "ssl" in text || "tls" in text || "certificate" in text -> AndroidErrorKind.RELAY_SECURE_CONNECTION
            "timed out" in text || "timeout" in text -> AndroidErrorKind.RELAY_TIMEOUT
            "no internet" in text || "network is unreachable" in text || "offline" in text -> AndroidErrorKind.NO_INTERNET
            "invalid" in text || "must be" in text || "too short" in text || "required" in text -> AndroidErrorKind.INVALID_INPUT
            operation == AndroidOperationV2.RELAY_ENDPOINT || operation == AndroidOperationV2.REMOTE_CONNECTION ->
                if ("refused" in text || "connect" in text) AndroidErrorKind.RELAY_UNREACHABLE else AndroidErrorKind.UNKNOWN
            else -> AndroidErrorKind.UNKNOWN
        }
    }

    /**
     * The relay problem to show on the Home screen, or null when there is nothing to report
     * (connected, or the node is stopped/not configured).
     *
     * [category] is RelayDiagnostics' last failure category: connection_reset, network_failure,
     * tls_failure, timeout, connection_failure, or missing_agent_challenge.
     */
    fun relayIssue(
        nodeRunning: Boolean,
        status: TunnelStatus,
        category: String,
        dnsFailed: Boolean,
        deviceOnline: Boolean,
    ): AndroidErrorKind? {
        if (!nodeRunning || status == TunnelStatus.Connected || status == TunnelStatus.Offline) return null
        if (!deviceOnline) return AndroidErrorKind.NO_INTERNET
        return when (category) {
            "missing_agent_challenge" -> AndroidErrorKind.RELAY_REJECTED
            "tls_failure" -> AndroidErrorKind.RELAY_SECURE_CONNECTION
            "timeout" -> AndroidErrorKind.RELAY_TIMEOUT
            "connection_reset" -> AndroidErrorKind.RELAY_CONNECTION_DROPPED
            "network_failure" -> if (dnsFailed) AndroidErrorKind.RELAY_NOT_FOUND else AndroidErrorKind.RELAY_UNREACHABLE
            "connection_failure" -> AndroidErrorKind.RELAY_UNREACHABLE
            // Still on the first attempt, nothing has failed yet.
            else -> if (status == TunnelStatus.Error) AndroidErrorKind.RELAY_UNREACHABLE else null
        }
    }
}
