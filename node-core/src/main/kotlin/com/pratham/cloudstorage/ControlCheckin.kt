package com.pratham.cloudstorage

import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Check-in with the control backend (Cloudflare Workers, `backend/` in this repo).
 *
 * The phone or computer sends a small signed report and receives the operator's remote config:
 * minimum app version, the remote-access kill switch, a maintenance notice and whether
 * this node is blocked. No file names, paths, contents, tokens or passwords are sent.
 *
 * The server side of this contract is `backend/src/api/nodeAuth.ts` (`nodeCanonical`,
 * `verifyNodeRequest`); `ControlCheckinProtocolTest` and the backend's
 * `android-contract.test.ts` pin both sides to the same bytes.
 */

/** Body of `POST /v1/node/checkin`. Field names are the backend's. What is null is left out of the JSON. */
data class CheckinPayload(
    val appVersionName: String,
    /** Android's own version numbers. A computer has none, and is never measured against the phones' minimum. */
    val appVersionCode: Int? = null,
    val androidSdk: Int? = null,
    val manufacturer: String? = null,
    val model: String? = null,
    val notificationsEnabled: Boolean,
    /** FCM token, only while notifications are allowed. */
    val fcmToken: String? = null,
    /** Only from a computer: `macos` or `windows`, and the system's own name and version. */
    val platform: String? = null,
    val osName: String? = null,
    val osVersion: String? = null,
    /** How much data took which route since the installation: amounts only. */
    val traffic: TrafficTotals? = null
)

@Suppress("PropertyName")
data class PublicControlConfig(
    val min_app_version_code: Long? = null,
    val remote_access_enabled: Boolean? = null,
    val maintenance_banner: String? = null
)

data class CheckinResponse(
    val ok: Boolean? = null,
    val blocked: Boolean? = null,
    val config: PublicControlConfig? = null,
    val nextCheckinSeconds: Long? = null
)

object ControlCheckinProtocol {
    private val gson = Gson()
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    /** Must stay byte-identical to `nodeCanonical` in backend/src/api/nodeAuth.ts. */
    fun canonical(nodeId: String, timestamp: Long, nonce: String, bodySha256Hex: String): String =
        "control-checkin-v1\n" +
            "nodeId=$nodeId\n" +
            "timestamp=$timestamp\n" +
            "nonce=$nonce\n" +
            "bodySha256=$bodySha256Hex"

    /** The exact bytes that are hashed, signed and sent. Serialized once so nothing re-encodes them. */
    fun body(payload: CheckinPayload): ByteArray = gson.toJson(payload).toByteArray(Charsets.UTF_8)

    /** Asks the service to delete what it keeps about this phone or computer. Must equal FORGET_BODY in backend/src/api/index.ts. */
    val FORGET_BODY: ByteArray = """{"forget":true}""".toByteArray(Charsets.UTF_8)

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(java.util.Locale.US, it) }

    /** 16 random bytes → 22 base64url characters (the backend accepts 16–64). */
    fun newNonce(random: SecureRandom = SecureRandom()): String = encoder.encodeToString(ByteArray(16).also(random::nextBytes))

    fun base64Url(bytes: ByteArray): String = encoder.encodeToString(bytes)

    fun parse(text: String?): CheckinResponse? = try {
        if (text.isNullOrBlank()) null else gson.fromJson(text, CheckinResponse::class.java)
    } catch (_: JsonSyntaxException) {
        null
    } catch (_: IllegalStateException) {
        null
    }

    /** `GET /v1/public/config`: the settings on their own, not wrapped like a check-in response. */
    fun parsePublicConfig(text: String?): PublicControlConfig? = try {
        if (text.isNullOrBlank()) null else gson.fromJson(text, PublicControlConfig::class.java)
    } catch (_: JsonSyntaxException) {
        null
    } catch (_: IllegalStateException) {
        null
    }
}

/** What the app currently believes the operator has configured. Persisted across restarts. */
data class ControlState(
    val lastCheckinAt: Long = 0L,
    val lastAttemptAt: Long = 0L,
    val lastError: String? = null,
    val remoteAccessEnabled: Boolean = true,
    val minAppVersionCode: Long = 0L,
    val maintenanceBanner: String = "",
    val blocked: Boolean = false
)

object ControlPolicy {
    /** A pause the backend hasn't re-confirmed for this long lapses, so a dead backend can't strand phones. */
    const val PAUSE_TTL_MS = 24L * 60L * 60L * 1000L
    /** Node starts don't check in more often than this (the backend allows 30 per hour). */
    const val MIN_START_INTERVAL_MS = 10L * 60L * 1000L
    /** Opening the app doesn't ask for the oldest supported version more often than this. */
    const val VERSION_CHECK_INTERVAL_MS = 60_000L
    /** While an update is required it asks more often, so lowering the minimum lets people back in quickly. */
    const val VERSION_CHECK_BLOCKED_INTERVAL_MS = 15_000L

    /**
     * Next state after an attempt. Fails open: only a successful response changes the operator
     * settings; errors and missing fields leave them as they were.
     */
    fun afterAttempt(current: ControlState, httpStatus: Int?, response: CheckinResponse?, now: Long, error: String?): ControlState {
        if (httpStatus == null || httpStatus !in 200..299 || response?.ok != true) {
            return current.copy(lastAttemptAt = now, lastError = error ?: httpStatus?.let { "http_$it" } ?: "unreachable")
        }
        val config = response.config
        return current.copy(
            lastCheckinAt = now,
            lastAttemptAt = now,
            lastError = null,
            remoteAccessEnabled = config?.remote_access_enabled ?: current.remoteAccessEnabled,
            minAppVersionCode = config?.min_app_version_code?.coerceAtLeast(0L) ?: current.minAppVersionCode,
            maintenanceBanner = config?.maintenance_banner?.take(280) ?: current.maintenanceBanner,
            blocked = response.blocked ?: current.blocked
        )
    }

    /** False only while the operator's pause is current (confirmed within [PAUSE_TTL_MS]). */
    fun remoteAccessAllowed(state: ControlState, now: Long): Boolean =
        state.remoteAccessEnabled || now - state.lastCheckinAt > PAUSE_TTL_MS

    /**
     * Next state after asking only for the public settings. It changes the minimum version and nothing else:
     * the pause depends on when a signed check-in last confirmed it, and the check-in times throttle the next one.
     * A failed request, an unreadable answer or a missing field leaves the minimum as it was.
     */
    fun afterPublicConfig(current: ControlState, httpStatus: Int?, config: PublicControlConfig?): ControlState {
        val minimum = config?.min_app_version_code ?: return current
        if (httpStatus == null || httpStatus !in 200..299) return current
        return current.copy(minAppVersionCode = minimum.coerceAtLeast(0L))
    }

    fun updateRequired(state: ControlState, versionCode: Long): Boolean =
        state.minAppVersionCode > 0 && versionCode < state.minAppVersionCode

    /** [lastAskedAt] and [now] come from the same clock; null means not asked since the app started. */
    fun shouldCheckVersion(lastAskedAt: Long?, now: Long, updateRequired: Boolean): Boolean =
        lastAskedAt == null || now - lastAskedAt >= if (updateRequired) VERSION_CHECK_BLOCKED_INTERVAL_MS else VERSION_CHECK_INTERVAL_MS

    fun shouldCheckIn(state: ControlState, now: Long, minIntervalMs: Long): Boolean =
        now - state.lastAttemptAt >= minIntervalMs
}
