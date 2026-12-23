package com.pratham.cloudstorage

import com.pratham.cloudstorage.ui_v2.copy.NoticeKind
import com.pratham.cloudstorage.ui_v2.screens.controlNoticeFor
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the check-in contract with the control backend. The same vector is verified by
 * backend/test/android-contract.test.ts, so both sides must agree byte for byte.
 */
class ControlCheckinProtocolTest {
    private object Vector {
        const val PUBLIC_KEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEUQmkF2im4qwmHAkKSnkTPsX9F7oBBOH8_2_jckgqJ2hsQ3-NimxlrCyhNPErkzknmgTZmi6utL2gaFymsp2v_A"
        const val NODE_ID = "35EAED7DEA69F3B068BF61C41F5C6827040220B9B5F65BAEFAFB49F1EE75D1FD"
        const val BODY = """{"appVersionName":"1.18","appVersionCode":18,"androidSdk":35,"notificationsEnabled":true}"""
        const val BODY_SHA256 = "9890fe56a21de47b026f2d0947fda35207c0a75fc1f5ab0f3587f722292456ce"
        const val TIMESTAMP = 1_797_000_000_000L
        const val NONCE = "contract-vector-nonce-01"
        const val SIGNATURE = "MEUCIE7WfjUi95iaqIrTgcSswFqGAawbe0hGNWIW6cCDE8k1AiEA5aWCAic4QA6dw3yskxVw0ik5ILFm5b13aaLJFWXmhoo"
    }

    @Test fun bodyIsCompactJsonWithoutDeviceDetailsByDefault() {
        val body = ControlCheckinProtocol.body(CheckinPayload("1.18", 18, 35, notificationsEnabled = true))
        assertEquals(Vector.BODY, body.toString(Charsets.UTF_8))
        assertEquals(Vector.BODY_SHA256, ControlCheckinProtocol.sha256Hex(body))
    }

    @Test fun deviceDetailsAreIncludedOnlyWhenProvided() {
        val body = ControlCheckinProtocol.body(CheckinPayload("1.18", 18, 35, "OnePlus", "CPH2661", false)).toString(Charsets.UTF_8)
        assertEquals("""{"appVersionName":"1.18","appVersionCode":18,"androidSdk":35,"manufacturer":"OnePlus","model":"CPH2661","notificationsEnabled":false}""", body)
    }

    @Test fun pushTokenIsSentLastAndOnlyWhenPresent() {
        val body = ControlCheckinProtocol.body(CheckinPayload("1.19", 19, 35, notificationsEnabled = true, fcmToken = "tok:APA91b-x")).toString(Charsets.UTF_8)
        assertEquals("""{"appVersionName":"1.19","appVersionCode":19,"androidSdk":35,"notificationsEnabled":true,"fcmToken":"tok:APA91b-x"}""", body)
    }

    /** The backend's `computers.test.ts` sends exactly this. */
    @Test fun aComputerSendsItsSystemAndNoAndroidVersions() {
        val body = ControlCheckinProtocol.body(CheckinPayload("1.0.0", notificationsEnabled = false, platform = "macos", osName = "macOS", osVersion = "15.2")).toString(Charsets.UTF_8)
        assertEquals("""{"appVersionName":"1.0.0","notificationsEnabled":false,"platform":"macos","osName":"macOS","osVersion":"15.2"}""", body)
    }

    @Test fun canonicalTextMatchesTheBackend() {
        val canonical = ControlCheckinProtocol.canonical(Vector.NODE_ID, Vector.TIMESTAMP, Vector.NONCE, Vector.BODY_SHA256)
        assertEquals(
            "control-checkin-v1\nnodeId=${Vector.NODE_ID}\ntimestamp=1797000000000\nnonce=${Vector.NONCE}\nbodySha256=${Vector.BODY_SHA256}",
            canonical
        )
        // The fixed signature was made over exactly these bytes.
        val spki = Base64.getUrlDecoder().decode(Vector.PUBLIC_KEY)
        assertEquals(Vector.NODE_ID, NodeIdentity.deriveNodeId(spki))
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(spki))
        val ok = Signature.getInstance("SHA256withECDSA").run {
            initVerify(key)
            update(canonical.toByteArray(Charsets.UTF_8))
            verify(Base64.getUrlDecoder().decode(Vector.SIGNATURE))
        }
        assertTrue(ok)
    }

    @Test fun javaSignaturesUseTheFormatTheBackendAccepts() {
        // Keystore produces the same SHA256withECDSA DER output as the software provider.
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val sig = Signature.getInstance("SHA256withECDSA").run {
            initSign(pair.private)
            update("x".toByteArray())
            sign()
        }
        val encoded = ControlCheckinProtocol.base64Url(sig)
        assertTrue(encoded, Regex("^[A-Za-z0-9_-]{40,200}$").matches(encoded))
        assertEquals(0x30, sig[0].toInt() and 0xff)
        val publicKey = ControlCheckinProtocol.base64Url(pair.public.encoded)
        assertTrue(Regex("^[A-Za-z0-9_-]{60,600}$").matches(publicKey))
    }

    @Test fun noncesMatchTheBackendPattern() {
        repeat(20) {
            val nonce = ControlCheckinProtocol.newNonce(SecureRandom())
            assertTrue(nonce, Regex("^[A-Za-z0-9_-]{16,64}$").matches(nonce))
        }
    }

    @Test fun parsesResponsesAndRejectsJunk() {
        val parsed = ControlCheckinProtocol.parse(
            """{"ok":true,"blocked":false,"config":{"min_app_version_code":19,"remote_access_enabled":false,"maintenance_banner":"Down at 9"},"nextCheckinSeconds":21600}"""
        )!!
        assertEquals(true, parsed.ok)
        assertEquals(19L, parsed.config?.min_app_version_code)
        assertEquals(false, parsed.config?.remote_access_enabled)
        assertNull(ControlCheckinProtocol.parse("<html>502</html>"))
        assertNull(ControlCheckinProtocol.parse(""))
    }
}

class ControlPolicyTest {
    private val now = 1_800_000_000_000L
    private fun ok(enabled: Boolean? = true, min: Long? = 0, banner: String? = "", blocked: Boolean? = false) =
        CheckinResponse(ok = true, blocked = blocked, config = PublicControlConfig(min, enabled, banner))

    @Test fun successfulCheckInAppliesTheOperatorsSettings() {
        val next = ControlPolicy.afterAttempt(ControlState(), 200, ok(enabled = false, min = 20, banner = "Maintenance tonight", blocked = true), now, null)
        assertFalse(next.remoteAccessEnabled)
        assertEquals(20L, next.minAppVersionCode)
        assertEquals("Maintenance tonight", next.maintenanceBanner)
        assertTrue(next.blocked)
        assertEquals(now, next.lastCheckinAt)
        assertNull(next.lastError)
    }

    @Test fun failuresNeverPauseRemoteAccess() {
        val start = ControlState(remoteAccessEnabled = true, lastCheckinAt = 5)
        for ((status, response) in listOf(null to null, 500 to null, 401 to CheckinResponse(ok = false), 200 to null, 200 to CheckinResponse(ok = false))) {
            val next = ControlPolicy.afterAttempt(start, status, response, now, null)
            assertTrue(next.remoteAccessEnabled)
            assertEquals(5L, next.lastCheckinAt)
            assertEquals(now, next.lastAttemptAt)
            assertTrue(next.lastError != null)
        }
    }

    @Test fun missingFieldsKeepTheCurrentValues() {
        val start = ControlState(remoteAccessEnabled = false, minAppVersionCode = 7, maintenanceBanner = "x", blocked = true)
        val next = ControlPolicy.afterAttempt(start, 200, CheckinResponse(ok = true), now, null)
        assertFalse(next.remoteAccessEnabled)
        assertEquals(7L, next.minAppVersionCode)
        assertEquals("x", next.maintenanceBanner)
        assertTrue(next.blocked)
    }

    @Test fun aPauseLapsesIfTheBackendStopsConfirmingIt() {
        val paused = ControlState(remoteAccessEnabled = false, lastCheckinAt = now)
        assertFalse(ControlPolicy.remoteAccessAllowed(paused, now + 60_000))
        assertTrue(ControlPolicy.remoteAccessAllowed(paused, now + ControlPolicy.PAUSE_TTL_MS + 1))
        assertTrue(ControlPolicy.remoteAccessAllowed(ControlState(), now))
    }

    @Test fun updateRequiredOnlyBelowAPositiveMinimum() {
        assertFalse(ControlPolicy.updateRequired(ControlState(minAppVersionCode = 0), 18))
        assertFalse(ControlPolicy.updateRequired(ControlState(minAppVersionCode = 18), 18))
        assertTrue(ControlPolicy.updateRequired(ControlState(minAppVersionCode = 19), 18))
    }

    @Test fun startCheckInsAreThrottled() {
        val state = ControlState(lastAttemptAt = now)
        assertFalse(ControlPolicy.shouldCheckIn(state, now + 60_000, ControlPolicy.MIN_START_INTERVAL_MS))
        assertTrue(ControlPolicy.shouldCheckIn(state, now + ControlPolicy.MIN_START_INTERVAL_MS, ControlPolicy.MIN_START_INTERVAL_MS))
        assertTrue(ControlPolicy.shouldCheckIn(state, now, 0))
    }

    @Test fun homeShowsTheMostImportantNoticeFirst() {
        assertNull(controlNoticeFor(ControlState(), "1.18", now))
        assertEquals(NoticeKind.MAINTENANCE, controlNoticeFor(ControlState(maintenanceBanner = "Hi"), "1.18", now)?.kind)
        assertEquals("Hi", controlNoticeFor(ControlState(maintenanceBanner = "Hi"), "1.18", now)?.body)
        assertEquals(NoticeKind.REMOTE_PAUSED, controlNoticeFor(ControlState(remoteAccessEnabled = false, lastCheckinAt = now), "1.18", now)?.kind)
        assertEquals(
            NoticeKind.BLOCKED,
            controlNoticeFor(ControlState(blocked = true, remoteAccessEnabled = false, lastCheckinAt = now), "1.18", now)?.kind
        )
    }

    // ── The version check when the app opens ──

    @Test fun theVersionCheckReadsTheBackendsPlainSettings() {
        val config = ControlCheckinProtocol.parsePublicConfig("""{"min_app_version_code":21,"remote_access_enabled":false,"maintenance_banner":"x"}""")
        assertEquals(21L, config?.min_app_version_code)
        assertNull(ControlCheckinProtocol.parsePublicConfig("<html>sign in to this Wi-Fi</html>"))
        assertNull(ControlCheckinProtocol.parsePublicConfig(""))
    }

    @Test fun theVersionCheckChangesOnlyTheMinimum() {
        val before = ControlState(lastCheckinAt = 5, lastAttemptAt = 6, lastError = "e", remoteAccessEnabled = true, maintenanceBanner = "b")
        val after = ControlPolicy.afterPublicConfig(before, 200, PublicControlConfig(21, false, "other"))
        assertEquals(before.copy(minAppVersionCode = 21), after)
        assertEquals("lowering it lets people back in", 0L, ControlPolicy.afterPublicConfig(after, 200, PublicControlConfig(0)).minAppVersionCode)
    }

    @Test fun withoutAnAnswerTheLastKnownMinimumStays() {
        val blocked = ControlState(minAppVersionCode = 21)
        assertEquals(blocked, ControlPolicy.afterPublicConfig(blocked, null, null))
        assertEquals(blocked, ControlPolicy.afterPublicConfig(blocked, 503, PublicControlConfig(0)))
        assertEquals(blocked, ControlPolicy.afterPublicConfig(blocked, 200, PublicControlConfig()))
        assertEquals("never locks anyone out by itself", ControlState(), ControlPolicy.afterPublicConfig(ControlState(), null, null))
    }

    @Test fun aFailedCheckInDoesNotUndoAFreshMinimum() {
        val fresh = ControlPolicy.afterPublicConfig(ControlState(), 200, PublicControlConfig(21))
        assertEquals(21L, ControlPolicy.afterAttempt(fresh, null, null, now, "unreachable").minAppVersionCode)
    }

    @Test fun theVersionIsAskedForOncePerMinuteAndSoonerWhileBlocked() {
        assertTrue(ControlPolicy.shouldCheckVersion(null, 5, updateRequired = false))
        assertFalse(ControlPolicy.shouldCheckVersion(1_000, 31_000, updateRequired = false))
        assertTrue(ControlPolicy.shouldCheckVersion(1_000, 61_000, updateRequired = false))
        assertTrue(ControlPolicy.shouldCheckVersion(1_000, 31_000, updateRequired = true))
    }
}
