package com.pratham.cloudstorage

import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** Runs the check-in of `ControlCheckin.kt` on the phone: when, over which connection, and where the state is kept. */
object ControlPlane {
    private const val PREFS = "control_plane"
    private const val WORK_NAME = "control_plane_checkin"
    internal const val TIMEOUT_MS = 15_000

    /** Android's own default names the phone's model, which is only shared with the owner's consent. */
    internal const val USER_AGENT = "Enablit"
    private const val MAX_ANSWER_BYTES = 16 * 1024

    /** Where the service is. Only tests change it. */
    internal var serviceUrl: String = BuildConfig.CONTROL_API_BASE_URL.trimEnd('/')

    private val stateLock = Any()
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
        requests.withLock { checkInNow(context.applicationContext, reason, minIntervalMs) }
    }

    private fun checkInNow(app: Context, reason: String, minIntervalMs: Long): ControlState {
        val now = System.currentTimeMillis()
        val current = state(app)
        if (forgotten(app)) return current
        val nodePrefs = app.nodeAuthStore()
        if (!runCatching { NodeSecurity.hasAccount(nodePrefs) }.getOrDefault(false)) return current
        if (!ControlPolicy.shouldCheckIn(current, now, minIntervalMs)) return current
        if (serviceUrl.isBlank()) return current

        val share = shareDeviceDetails(app)
        val notificationsOn = NotificationManagerCompat.from(app).areNotificationsEnabled()
        val payload = CheckinPayload(
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            androidSdk = Build.VERSION.SDK_INT,
            manufacturer = if (share) Build.MANUFACTURER?.take(40) else null,
            model = if (share) Build.MODEL?.take(60) else null,
            notificationsEnabled = notificationsOn,
            fcmToken = if (notificationsOn) pushToken(app) else null,
            traffic = app.routeTraffic().totals()
        )
        val answer = signedPost(app, "/v1/node/checkin", ControlCheckinProtocol.body(payload))
        val response = ControlCheckinProtocol.parse(answer.text)
        // Applied to the state as it is now, not as it was before the request: the version check runs beside this one.
        val next = change(app) { ControlPolicy.afterAttempt(it, answer.status, response, System.currentTimeMillis(), answer.error) }
        DebugEventLogger.log(
            "CONTROL_CHECKIN reason=$reason status=${answer.status ?: "none"} error=${next.lastError ?: "none"} " +
                "remoteAccess=${next.remoteAccessEnabled} minVersion=${next.minAppVersionCode} blocked=${next.blocked}"
        )
        return next
    }

    /** One at a time: a check-in still on its way could otherwise bring back what [forget] just deleted. */
    private val requests = Mutex()

    /** True once the owner had this phone's record deleted. No check-ins until they turn them on again. */
    fun forgotten(context: Context): Boolean = prefs(context).getBoolean("forgotten", false)

    /**
     * Deletes what the service keeps about this phone and stops the check-ins, which would only create it again.
     * Remote access goes on: the operator's pause and blocks are also enforced by the relay, and the oldest supported
     * version is asked for without naming the phone. Returns false, and changes nothing, if the service did not confirm.
     */
    suspend fun forget(context: Context): Boolean = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        requests.withLock {
            val answer = signedPost(app, "/v1/node/forget", ControlCheckinProtocol.FORGET_BODY)
            val deleted = answer.status == 200 && ControlCheckinProtocol.parse(answer.text)?.ok == true
            if (deleted) {
                prefs(app).edit().putBoolean("forgotten", true).putBoolean("share_device_details", false).apply()
                app.routeTraffic().forget()
            }
            DebugEventLogger.log("CONTROL_FORGET status=${answer.status ?: "none"} error=${answer.error ?: "none"}")
            deleted
        }
    }

    suspend fun startCheckInsAgain(context: Context): ControlState {
        prefs(context).edit().putBoolean("forgotten", false).apply()
        return checkIn(context, reason = "turned_on")
    }

    private class Answer(val status: Int?, val text: String?, val error: String?)

    /** Sends [body] signed with this phone's key. */
    private fun signedPost(app: Context, path: String, body: ByteArray): Answer {
        val timestamp = System.currentTimeMillis()
        val nonce = ControlCheckinProtocol.newNonce()
        return try {
            val signed = NodeIdentity.signControlCheckin(app, timestamp, nonce, ControlCheckinProtocol.sha256Hex(body))
            val connection = (URL("$serviceUrl$path").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                doOutput = true
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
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
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.use { input -> input.readBytes().take(16 * 1024).toByteArray().toString(Charsets.UTF_8) }
                Answer(status, text, if (status in 200..299) null else runCatching { Gson().fromJson(text, Map::class.java)?.get("error") as? String }.getOrNull())
            } finally {
                connection.disconnect()
            }
        } catch (e: java.io.IOException) {
            Answer(null, null, "unreachable")
        } catch (e: java.security.GeneralSecurityException) {
            Answer(null, null, "signing_failed")
        }
    }

    @Volatile private var versionAskedAt: Long? = null

    fun updateRequired(context: Context): Boolean = ControlPolicy.updateRequired(state(context), BuildConfig.VERSION_CODE.toLong())

    /**
     * Asks for the oldest supported version whenever the app is opened, also before an owner account exists.
     * The request carries nothing about this phone. Without an answer the last known minimum stays.
     */
    suspend fun checkVersion(context: Context): Unit = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val now = SystemClock.elapsedRealtime()
        if (!ControlPolicy.shouldCheckVersion(versionAskedAt, now, updateRequired(app))) return@withContext
        if (serviceUrl.isBlank()) return@withContext
        versionAskedAt = now

        var status: Int? = null
        var config: PublicControlConfig? = null
        try {
            val connection = (URL("$serviceUrl/v1/public/config").openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
            }
            try {
                status = connection.responseCode
                if (status in 200..299) {
                    config = ControlCheckinProtocol.parsePublicConfig(connection.inputStream.use { it.readUpTo(MAX_ANSWER_BYTES) })
                }
            } finally {
                connection.disconnect()
            }
        } catch (_: java.io.IOException) {
            // Offline or the backend is away: keep what we knew.
        }
        val next = change(app) { ControlPolicy.afterPublicConfig(it, status, config) }
        // Without an answer, the next time the app comes to the front may ask again at once.
        if (config == null) versionAskedAt = null
        DebugEventLogger.log("CONTROL_VERSION_CHECK status=${status ?: "none"} minVersion=${next.minAppVersionCode}")
    }

    private fun java.io.InputStream.readUpTo(limit: Int): String {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (out.size() < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toString("UTF-8")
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

    /** Every change to the state goes through here, one at a time, so two requests can't undo each other. */
    private fun change(context: Context, update: (ControlState) -> ControlState): ControlState = synchronized(stateLock) {
        val before = state(context)
        update(before).also { if (it != before) save(context, it) }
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
        installAndroidNodeLog()
        ControlPlane.checkIn(applicationContext, reason = "periodic")
        // Periodic work runs again on schedule; a failed attempt is recorded, not retried immediately.
        return Result.success()
    }
}
