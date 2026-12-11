package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test

class AndroidErrorCatalogTest {
    private fun relay(status: TunnelStatus, category: String, dnsFailed: Boolean = false, online: Boolean = true, running: Boolean = true) =
        AndroidErrorCatalog.relayIssue(running, status, category, dnsFailed, online)

    @Test fun `no relay issue while connected, stopped, or not yet failed`() {
        assertNull(relay(TunnelStatus.Connected, "connection_reset"))
        assertNull(relay(TunnelStatus.Offline, "connection_reset"))
        assertNull(relay(TunnelStatus.Reconnecting, "connection_reset", running = false))
        assertNull(relay(TunnelStatus.Connecting, ""))
    }

    @Test fun `relay failure categories map to specific issues`() {
        // The 2026-12-07 screen-off failure: SocketException reset while the phone slept.
        assertEquals(AndroidErrorKind.RELAY_CONNECTION_DROPPED, relay(TunnelStatus.Reconnecting, "connection_reset"))
        assertEquals(AndroidErrorKind.RELAY_NOT_FOUND, relay(TunnelStatus.Reconnecting, "network_failure", dnsFailed = true))
        assertEquals(AndroidErrorKind.RELAY_UNREACHABLE, relay(TunnelStatus.Reconnecting, "network_failure"))
        assertEquals(AndroidErrorKind.RELAY_SECURE_CONNECTION, relay(TunnelStatus.Error, "tls_failure"))
        assertEquals(AndroidErrorKind.RELAY_TIMEOUT, relay(TunnelStatus.Reconnecting, "timeout"))
        assertEquals(AndroidErrorKind.RELAY_REJECTED, relay(TunnelStatus.Error, "missing_agent_challenge"))
        assertEquals(AndroidErrorKind.RELAY_UNREACHABLE, relay(TunnelStatus.Error, ""))
    }

    @Test fun `an offline phone reports no internet before any relay category`() {
        assertEquals(AndroidErrorKind.NO_INTERNET, relay(TunnelStatus.Reconnecting, "tls_failure", online = false))
    }

    @Test fun `the dropped connection guidance mentions charging`() {
        assertTrue(AndroidErrorKind.RELAY_CONNECTION_DROPPED.guidance.contains("plug the phone in"))
    }

    @Test fun `operation messages classify into actionable kinds`() {
        val c = { op: AndroidOperationV2, m: String -> AndroidErrorCatalog.classify(op, m) }
        assertEquals(AndroidErrorKind.RELAY_REJECTED, c(AndroidOperationV2.RELAY_ENDPOINT, "Relay authentication did not complete. Open Settings → View logs for diagnostics."))
        assertEquals(AndroidErrorKind.RELAY_UNREACHABLE, c(AndroidOperationV2.RELAY_ENDPOINT, "Relay connection failed. Open Settings → View logs to copy or download diagnostics."))
        assertEquals(AndroidErrorKind.STORAGE_ACCESS_LOST, c(AndroidOperationV2.FILE_LISTING, "Storage folder is no longer accessible"))
        assertEquals(AndroidErrorKind.STORAGE_FULL, c(AndroidOperationV2.UPLOAD, "write failed: ENOSPC (No space left on device)"))
        assertEquals(AndroidErrorKind.ALREADY_EXISTS, c(AndroidOperationV2.UPLOAD, "A file with that name already exists"))
        assertEquals(AndroidErrorKind.PERMISSION_DENIED, c(AndroidOperationV2.QR_SCAN, "Camera permission denied"))
        assertEquals(AndroidErrorKind.INVALID_INPUT, c(AndroidOperationV2.OWNER_SETUP, "Password must be at least 8 characters"))
        assertEquals(AndroidErrorKind.UNKNOWN, c(AndroidOperationV2.HOST_START, "Unexpected failure"))
    }

    @Test fun `the error model classifies automatically`() {
        val error = AndroidOperationErrorV2(AndroidOperationV2.UPLOAD, "No space left on device")
        assertEquals(AndroidErrorKind.STORAGE_FULL, error.kind)
    }
}
