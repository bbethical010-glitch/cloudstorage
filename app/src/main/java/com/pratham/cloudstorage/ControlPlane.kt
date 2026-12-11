package com.pratham.cloudstorage

import android.content.Context
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * Check-in with the control backend (Cloudflare Workers, `backend/` in this repo).
 *
 * The phone sends a small signed report and receives the operator's remote config:
 * minimum app version, the remote-access kill switch, a maintenance notice and whether
 * this node is blocked. No file names, paths, contents, tokens or passwords are sent.
 *
 * The server side of this contract is `backend/src/api/nodeAuth.ts` (`nodeCanonical`,
 * `verifyNodeRequest`); `ControlCheckinProtocolTest` and the backend's
 * `android-contract.test.ts` pin both sides to the same bytes.
 */

/** Body of `POST /v1/node/checkin`. Field names are the backend's. */
data class CheckinPayload(
    val appVersionName: String,
    val appVersionCode: Int,
    val androidSdk: Int,
    val manufacturer: String? = null,
    val model: String? = null,
    val notificationsEnabled: Boolean,
    /** FCM token, only while notifications are allowed. Null is omitted from the JSON. */
    val fcmToken: String? = null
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

    fun updateRequired(state: ControlState, versionCode: Long): Boolean =
        state.minAppVersionCode > 0 && versionCode < state.minAppVersionCode

    fun shouldCheckIn(state: ControlState, now: Long, minIntervalMs: Long): Boolean =
        now - state.lastAttemptAt >= minIntervalMs
}

object ControlPlane {
    private const val PREFS = "control_plane"
    private const val WORK_NAME = "control_plane_checkin"
    private const val TIMEOUT_MS = 15_000

    private val stateFlowInternal = MutableStateFlow<ControlState?>(null)

    fun stateFlow(context: Context): StateFlow<ControlState?> {
        if (stateFlowInternal.value == null) stateFlowInternal.value = load(context)
        return stateFlowInternal.asStateFlow()
    }

    fun state(context: Context): ControlState = stateFlowInternal.value ?: load(context).also { stateFlowInternal.value = it }

    fun remoteAccessAllowed(context: Context, now: Long = System.currentTimeMillis()): Boolean =
        ControlPolicy.remoteAccessAllowed(state(context), now)

    /** Device model and manufacturer are sent only with the owner's consent (off by default). */
    fun shareDeviceDetails(context: Context): Boolean = prefs(context).getBoolean("share_device_details", false)

    fun setShareDeviceDetails(context: Context, share: Boolean) {
        prefs(context).edit().putBoolean("share_device_details", share).apply()
    }

    private val backgroundScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    /** FCM issued a new token: remember it and tell the backend straight away. */
    fun onNewPushToken(context: Context, token: String) {
        val app = context.applicationContext
        prefs(app).edit().putString("fcm_token", token).apply()
        backgroundScope.launch { checkIn(app, reason = "push_token") }
    }

    /** Current FCM token, or null if Firebase isn't available (no Play services, no config). */
    private fun pushToken(context: Context): String? {
        val fresh = runCatching {
            com.google.android.gms.tasks.Tasks.await(
                com.google.firebase.messaging.FirebaseMessaging.getInstance().token,
                10,
                TimeUnit.SECONDS
            )
        }.getOrNull()
        if (!fresh.isNullOrBlank()) {
            prefs(context).edit().putString("fcm_token", fresh).apply()
            return fresh
        }
        return prefs(context).getString("fcm_token", null)
    }

    /** Periodic check-in every 6 hours while online. KEEP so app starts don't reset the schedule. */
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<ControlCheckinWorker>(6, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        runCatching {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }

    /**
     * One check-in. Skipped until local owner setup exists, so phones that never finish setup are
     * never registered, and skipped if the last attempt was under [minIntervalMs] ago.
     */
    suspend fun checkIn(context: Context, reason: String, minIntervalMs: Long = 0L): ControlState = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        val current = state(app)
        val nodePrefs = app.getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
        if (!runCatching { NodeSecurity.hasAccount(nodePrefs) }.getOrDefault(false)) return@withContext current
        if (!ControlPolicy.shouldCheckIn(current, now, minIntervalMs)) return@withContext current
        val baseUrl = BuildConfig.CONTROL_API_BASE_URL.trimEnd('/')
        if (baseUrl.isBlank()) return@withContext current

        val share = shareDeviceDetails(app)
        val notificationsOn = NotificationManagerCompat.from(app).areNotificationsEnabled()
        val payload = CheckinPayload(
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            androidSdk = Build.VERSION.SDK_INT,
            manufacturer = if (share) Build.MANUFACTURER?.take(40) else null,
            model = if (share) Build.MODEL?.take(60) else null,
            notificationsEnabled = notificationsOn,
            fcmToken = if (notificationsOn) pushToken(app) else null
        )
        val body = ControlCheckinProtocol.body(payload)
        val timestamp = System.currentTimeMillis()
        val nonce = ControlCheckinProtocol.newNonce()

        var status: Int? = null
        var response: CheckinResponse? = null
        var error: String? = null
        try {
            val signed = NodeIdentity.signControlCheckin(app, timestamp, nonce, ControlCheckinProtocol.sha256Hex(body))
            val connection = (URL("$baseUrl/v1/node/checkin").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("X-Node-Id", signed.nodeId)
                setRequestProperty("X-Node-Public-Key", signed.publicKey)
                setRequestProperty("X-Node-Timestamp", timestamp.toString())
                setRequestProperty("X-Node-Nonce", nonce)
                setRequestProperty("X-Node-Signature", signed.signature)
                setFixedLengthStreamingMode(body.size)
            }
            try {
                connection.outputStream.use { it.write(body) }
                status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.use { input -> input.readBytes().take(16 * 1024).toByteArray().toString(Charsets.UTF_8) }
                response = ControlCheckinProtocol.parse(text)
                if (status !in 200..299) error = runCatching { Gson().fromJson(text, Map::class.java)?.get("error") as? String }.getOrNull()
            } finally {
                connection.disconnect()
            }
        } catch (e: java.io.IOException) {
            error = "unreachable"
        } catch (e: java.security.GeneralSecurityException) {
            error = "signing_failed"
        }

        val next = ControlPolicy.afterAttempt(current, status, response, System.currentTimeMillis(), error)
        save(app, next)
        DebugEventLogger.log(
            "CONTROL_CHECKIN reason=$reason status=${status ?: "none"} error=${next.lastError ?: "none"} " +
                "remoteAccess=${next.remoteAccessEnabled} minVersion=${next.minAppVersionCode} blocked=${next.blocked}"
        )
        next
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(context: Context): ControlState {
        val p = prefs(context)
        return ControlState(
            lastCheckinAt = p.getLong("last_checkin_at", 0L),
            lastAttemptAt = p.getLong("last_attempt_at", 0L),
            lastError = p.getString("last_error", null),
            remoteAccessEnabled = p.getBoolean("remote_access_enabled", true),
            minAppVersionCode = p.getLong("min_app_version_code", 0L),
            maintenanceBanner = p.getString("maintenance_banner", "") ?: "",
            blocked = p.getBoolean("blocked", false)
        )
    }

    private fun save(context: Context, state: ControlState) {
        prefs(context).edit()
            .putLong("last_checkin_at", state.lastCheckinAt)
            .putLong("last_attempt_at", state.lastAttemptAt)
            .putString("last_error", state.lastError)
            .putBoolean("remote_access_enabled", state.remoteAccessEnabled)
            .putLong("min_app_version_code", state.minAppVersionCode)
            .putString("maintenance_banner", state.maintenanceBanner)
            .putBoolean("blocked", state.blocked)
            .apply()
        stateFlowInternal.value = state
    }
}

class ControlCheckinWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        ControlPlane.checkIn(applicationContext, reason = "periodic")
        // Periodic work runs again on schedule; a failed attempt is recorded, not retried immediately.
        return Result.success()
    }
}
