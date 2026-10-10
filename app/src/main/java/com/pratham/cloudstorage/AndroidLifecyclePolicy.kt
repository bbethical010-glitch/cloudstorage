package com.pratham.cloudstorage

/**
 * Pure lifecycle decisions shared by boot recovery and tests.
 *
 * A persisted request to keep serving is not proof that the node may start:
 * the owner, SAF grant, identity and visible notification contract must all
 * still be valid at the time of recovery.
 */
internal object AndroidLifecyclePolicy {
    data class BootDecision(
        val shouldStart: Boolean,
        val reason: String
    )

    fun evaluateBootStart(
        wasRequestedRunning: Boolean,
        ownerReady: Boolean,
        storageUriPresent: Boolean,
        storagePermissionGranted: Boolean,
        identityAvailable: Boolean,
        notificationsEnabled: Boolean
    ): BootDecision = when {
        !wasRequestedRunning -> BootDecision(false, "not_requested")
        !ownerReady -> BootDecision(false, "owner_not_ready")
        !storageUriPresent -> BootDecision(false, "storage_not_selected")
        !storagePermissionGranted -> BootDecision(false, "storage_grant_revoked")
        !identityAvailable -> BootDecision(false, "identity_unavailable")
        !notificationsEnabled -> BootDecision(false, "notifications_disabled")
        else -> BootDecision(true, "ready")
    }

    /** A killed service must not be reconstructed from stale intent data. */
    fun restartAfterProcessDeath(): Boolean = false
}
