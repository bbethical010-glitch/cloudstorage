package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * S10: BootReceiver starts ServerService after reboot. Apps targeting Android 15+ may not start these
 * foreground-service types from BOOT_COMPLETED (developer.android.com, Android 15 behavior changes):
 * dataSync, camera, mediaPlayback, phoneCall, mediaProjection, microphone. Before 2026-12-07 the node
 * used dataSync, so boot recovery threw ForegroundServiceStartNotAllowedException.
 */
class BootRecoveryServiceTypeTest {
    private val manifest = File("src/main/AndroidManifest.xml").readText()
    private val bootRestricted = setOf("dataSync", "camera", "mediaPlayback", "phoneCall", "mediaProjection", "microphone")

    @Test fun `the boot-recovered node service uses a type allowed from BOOT_COMPLETED`() {
        val service = Regex("""<service\s+android:name="\.ServerService"[\s\S]*?(/>|</service>)""").find(manifest)?.value
        assertNotNull(service)
        val types = Regex("""android:foregroundServiceType="([^"]+)"""").find(service!!)?.groupValues?.get(1)?.split('|').orEmpty()
        assertTrue("ServerService must declare a foreground service type", types.isNotEmpty())
        assertTrue("ServerService types $types include a BOOT_COMPLETED-restricted type", types.none { it in bootRestricted })
    }

    @Test fun `boot recovery still requires every current authority`() {
        fun decide(running: Boolean = true, owner: Boolean = true, uri: Boolean = true, grant: Boolean = true, id: Boolean = true, notify: Boolean = true) =
            AndroidLifecyclePolicy.evaluateBootStart(running, owner, uri, grant, id, notify)
        assertTrue(decide().shouldStart)
        assertEquals("not_requested", decide(running = false).reason)
        assertEquals("owner_not_ready", decide(owner = false).reason)
        assertEquals("storage_grant_revoked", decide(grant = false).reason)
        assertEquals("notifications_disabled", decide(notify = false).reason)
        assertFalse("a killed service must not be rebuilt from stale intents", AndroidLifecyclePolicy.restartAfterProcessDeath())
    }
}
