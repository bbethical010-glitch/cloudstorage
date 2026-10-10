package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidLifecyclePolicyTest {
    @Test
    fun bootRecoveryRequiresEveryCurrentAuthorityAndVisibilityGate() {
        val valid = AndroidLifecyclePolicy.evaluateBootStart(
            wasRequestedRunning = true,
            ownerReady = true,
            storageUriPresent = true,
            storagePermissionGranted = true,
            identityAvailable = true,
            notificationsEnabled = true
        )
        assertTrue(valid.shouldStart)
        assertEquals("ready", valid.reason)

        val cases = listOf(
            "not_requested" to mapOf("wasRequestedRunning" to false),
            "owner_not_ready" to mapOf("ownerReady" to false),
            "storage_not_selected" to mapOf("storageUriPresent" to false),
            "storage_grant_revoked" to mapOf("storagePermissionGranted" to false),
            "identity_unavailable" to mapOf("identityAvailable" to false),
            "notifications_disabled" to mapOf("notificationsEnabled" to false)
        )

        cases.forEach { (reason, disabled) ->
            val decision = AndroidLifecyclePolicy.evaluateBootStart(
                wasRequestedRunning = disabled["wasRequestedRunning"] ?: true,
                ownerReady = disabled["ownerReady"] ?: true,
                storageUriPresent = disabled["storageUriPresent"] ?: true,
                storagePermissionGranted = disabled["storagePermissionGranted"] ?: true,
                identityAvailable = disabled["identityAvailable"] ?: true,
                notificationsEnabled = disabled["notificationsEnabled"] ?: true
            )
            assertFalse(reason, decision.shouldStart)
            assertEquals(reason, decision.reason)
        }
    }

    @Test
    fun processDeathDoesNotClaimThatAStaleServiceIsStillServing() {
        assertFalse(AndroidLifecyclePolicy.restartAfterProcessDeath())
    }
}
