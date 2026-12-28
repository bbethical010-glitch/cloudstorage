package com.pratham.cloudstorage.desktop.host

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pratham.cloudstorage.CheckinPayload
import com.pratham.cloudstorage.ControlCheckinProtocol
import com.pratham.cloudstorage.ControlPolicy
import com.pratham.cloudstorage.ControlState
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.SetupAgreement
import com.pratham.cloudstorage.desktop.secrets.ComputerData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** What the operator of the service lets this cloud do online. */
enum class Service { OPEN, PAUSED, BLOCKED }

/** What a check-in says about the computer. Never its name. */
class ComputerSystem(val platform: String, val name: String, val version: String) {
    companion object {
        /** Null on a system Enablit isn't made for: nothing is sent from there. */
        fun of(name: String, version: String): ComputerSystem? = when {
            name.startsWith("Mac") -> ComputerSystem("macos", "macOS", version)
            name.startsWith("Windows") -> ComputerSystem("windows", name, version)
            else -> null
        }
        val here = of(System.getProperty("os.name").orEmpty(), System.getProperty("os.version").orEmpty())
    }
}

/**
 * The service didn't say that the record is gone. Without the places in the code it came through: they differ between an
 * adult who asked for it and a cloud for someone under 18, and the log, which goes into a report, must not tell the two apart.
 */
class RecordNotDeleted : IOException("Not deleted"), kotlinx.coroutines.CopyableThrowable<RecordNotDeleted> {
    override fun fillInStackTrace(): Throwable = this
    override fun createCopy(): RecordNotDeleted? = null
}

/**
 * The computer's check-ins with the control service: the same signed request as the phone's (`ControlCheckin.kt`), and
 * the same answers, but no Android version numbers, so that the phones' minimum version is never about a computer.
 *
 * Only an adult's cloud checks in: nothing that names this computer is sent before the question in setup is answered, nor
 * ever from a cloud for someone under 18 ([SetupAgreement]).
 *
 * Nothing waits for it: a service that can't be reached changes nothing, and a pause that it no longer confirms lapses.
 * [serviceUrl] null (practising): nothing is sent.
 */
class CheckIns(
    private val data: ComputerData, private val serviceUrl: String?, private val appVersion: String,
    private val system: ComputerSystem? = ComputerSystem.here, private val clock: () -> Long = System::currentTimeMillis,
    /** Whether the cloud is on. Only then it checks in: signing would otherwise make a key for a computer that was just forgotten. */
    private val cloudIsOn: () -> Boolean,
) {
    private val states = MutableStateFlow(load())
    private val agreement = SetupAgreement(data.settings, clock)
    val state: StateFlow<ControlState> = states.asStateFlow()

    /** One at a time: a check-in still on its way could otherwise bring back what [forget] just deleted. */
    private val requests = Mutex()

    /** A block or a note that nobody confirms any more lapses like a pause does. The relay is what enforces a block, so this only ends what is said about it. */
    private fun confirmed(state: ControlState) = clock() - state.lastCheckinAt <= ControlPolicy.PAUSE_TTL_MS

    fun service(): Service = states.value.let { when { it.blocked && confirmed(it) -> Service.BLOCKED; !ControlPolicy.remoteAccessAllowed(it, clock()) -> Service.PAUSED; else -> Service.OPEN } }

    /** The operator's note, if there is one. */
    fun note(): String? = states.value.takeIf { !forgotten && confirmed(it) }?.maintenanceBanner?.trim()?.ifEmpty { null }

    /** The owner had this computer's record deleted. No check-ins until they want them again. */
    val forgotten: Boolean get() = data.settings.getBoolean(FORGOTTEN, false)

    /** Looked at often, by the clock on the wall: a computer sleeps, and a timer of hours sleeps with it. */
    suspend fun checkInIfDue() = checkIn("periodic", if (states.value.lastError != null || service() != Service.OPEN) SOON_MS else EVERY_MS)
    suspend fun checkInAtStart() = checkIn("turned_on", ControlPolicy.MIN_START_INTERVAL_MS)

    private suspend fun checkIn(reason: String, every: Long) = withContext(Dispatchers.IO) { requests.withLock { checkInNow(reason, every) } }

    /** Only while [requests] is held. */
    private fun checkInNow(reason: String, every: Long) {
        // What still has to be deleted goes first, or the check-in would add to it.
        if (!deletePendingNow(if (reason == "setup") 0L else SOON_MS) || serviceUrl == null || system == null || forgotten || !agreement.mayCheckIn || !cloudIsOn()) return
        val now = clock(); val last = states.value
        // A clock that was set back must not stop the check-ins until it has caught up.
        if (last.lastAttemptAt <= now && !ControlPolicy.shouldCheckIn(last, now, every)) return
        // Before it goes: the answer may be lost, and then there is a record all the same.
        data.settings.edit().putBoolean(RECORD, true).commit()
        val answer = post(signed("/v1/node/checkin", ControlCheckinProtocol.body(CheckinPayload(
            appVersionName = appVersion, notificationsEnabled = false, platform = system.platform, osName = system.name, osVersion = system.version, traffic = data.traffic.totals(),
        ))))
        val next = ControlPolicy.afterAttempt(states.value, answer.status, ControlCheckinProtocol.parse(answer.text), clock(), answer.error)
        save(next)
        DebugEventLogger.log("CONTROL_CHECKIN reason=$reason status=${answer.status ?: "none"} error=${next.lastError ?: "none"} remoteAccess=${next.remoteAccessEnabled} blocked=${next.blocked}")
    }

    /** Deletes what the service keeps about this computer and stops the check-ins, which would only create it again. */
    suspend fun forget() = withContext(Dispatchers.IO) { requests.withLock {
        check(agreement.state != SetupAgreement.State.UNANSWERED) { "Nobody answered the question yet" }
        deleteRecordNow()
        if (!data.settings.edit().putBoolean(FORGOTTEN, true).commit()) throw IOException("commit")
    } }

    /** The service may hold something about this computer: it was sent something since the last time that was deleted. */
    fun recordMayExist(): Boolean = serviceUrl != null && (data.settings.getBoolean(RECORD, false) || !forgotten && states.value.lastAttemptAt != 0L)

    /** Only while [requests] is held. */
    private fun deleteRecordNow() {
        if (serviceUrl != null) {
            val answer = post(signed("/v1/node/forget", ControlCheckinProtocol.FORGET_BODY))
            DebugEventLogger.log("CONTROL_FORGET status=${answer.status ?: "none"} error=${answer.error ?: "none"}")
            if (answer.status != 200 || ControlCheckinProtocol.parse(answer.text)?.ok != true) throw RecordNotDeleted()
        }
        if (!data.settings.edit().remove(RECORD).commit()) throw IOException("commit")
        data.traffic.forget()
    }

    /** Only while [requests] is held. True when nothing has to be deleted any more. */
    private fun deletePendingNow(every: Long = 0L): Boolean {
        if (!agreement.deletePending) return true
        val now = clock()
        if (now >= triedAt && now - triedAt < every) return false
        triedAt = now
        return try {
            deleteRecordNow()
            agreement.recordDeleted()
            // Nothing confirms a pause, a block or a note here any more; the relay goes on enforcing them.
            save(ControlState())
            true
        } catch (_: RecordNotDeleted) { false // The answer is in the log already.
        } catch (failure: Exception) { DebugEventLogger.log("CONTROL_FORGET failed ${failure.javaClass.simpleName}"); false } // Not where: see [RecordNotDeleted].
    }
    @Volatile private var triedAt = 0L

    /** After an answer in setup or a withdrawal. False when a record that has to go is still there: say so. It is tried again. */
    suspend fun agreementChanged(): Boolean = withContext(Dispatchers.IO) { requests.withLock { checkInNow("setup", 0); !agreement.deletePending } }

    /** Also while the cloud is off: what was promised to be deleted doesn't wait for it. True when nothing is left. */
    suspend fun deleteIfDue(): Boolean = withContext(Dispatchers.IO) { requests.withLock {
        deletePendingNow(SOON_MS)
    } }
    suspend fun deletePending(): Boolean = withContext(Dispatchers.IO) { requests.withLock { deletePendingNow() } }

    /** One step, so that a check-in that is due can't come in between and be sent as well. */
    suspend fun startAgain() = withContext(Dispatchers.IO) { requests.withLock {
        check(agreement.mayCheckIn) { "This cloud doesn't check in" }
        if (!data.settings.edit().putBoolean(FORGOTTEN, false).commit()) throw IOException("commit")
        checkInNow("turned_on_again", 0)
    } }

    /**
     * Carries out a [change] after which this computer has another key or none. Nobody could delete the old record
     * later, so that is asked for now, signed with the old key. Best effort: [change] neither waits for it nor fails with it.
     */
    suspend fun changingKey(later: CoroutineScope, change: suspend () -> Unit) = requests.withLock {
        val goodbye = if (agreement.state == SetupAgreement.State.UNANSWERED || !recordMayExist() && !agreement.deletePending) null else withContext(Dispatchers.IO) {
            runCatching { signed("/v1/node/forget", ControlCheckinProtocol.FORGET_BODY) }.onFailure { DebugEventLogger.failure("CONTROL_GOODBYE", it) }.getOrNull()
        }
        try { change() } finally {
            if (goodbye != null) later.launch(Dispatchers.IO) { val answer = post(goodbye); DebugEventLogger.log("CONTROL_GOODBYE status=${answer.status ?: "none"}") }
            // The new address has no history yet. After "Remove Enablit's data" there is nothing left here at all.
            val left = load()
            if (data.settings.contains(RECORD)) data.settings.edit().remove(RECORD).commit()
            if (left.lastAttemptAt != 0L) save(left.copy(lastCheckinAt = 0L, lastAttemptAt = 0L, lastError = null)) else states.value = left
        }
    }

    // ---- The connection ----

    private class Request(val path: String, val body: ByteArray, val headers: Map<String, String>)
    private class Answer(val status: Int?, val text: String? = null, val error: String? = null)

    private fun signed(path: String, body: ByteArray): Request {
        val at = clock(); val nonce = ControlCheckinProtocol.newNonce()
        val signature = data.signer.signControlCheckin(at, nonce, ControlCheckinProtocol.sha256Hex(body))
        return Request(path, body, mapOf("Content-Type" to "application/json", "User-Agent" to "Enablit desktop", "X-Node-Id" to signature.nodeId, "X-Node-Public-Key" to signature.publicKey,
            "X-Node-Timestamp" to "$at", "X-Node-Nonce" to nonce, "X-Node-Signature" to signature.signature))
    }

    private fun post(request: Request): Answer = try {
        val connection = (URL(serviceUrl + request.path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = TIMEOUT_MS; readTimeout = TIMEOUT_MS; doOutput = true; useCaches = false; instanceFollowRedirects = false
            request.headers.forEach(::setRequestProperty); setFixedLengthStreamingMode(request.body.size)
        }
        try {
            connection.outputStream.use { it.write(request.body) }
            val status = connection.responseCode; val good = status in 200..299
            val text = (if (good) connection.inputStream else connection.errorStream)?.use { String(it.readNBytes(MAX_ANSWER_BYTES)) }
            Answer(status, text, if (good) null else runCatching { (JsonParser.parseString(text) as JsonObject).get("error").asString.take(40) }.getOrNull())
        } finally { connection.disconnect() }
    } catch (_: IOException) { Answer(null, error = "unreachable") }

    // ---- What is kept ----

    private fun load() = data.settings.let { ControlState(
        lastCheckinAt = it.getLong("control_checkin_at", 0L), lastAttemptAt = it.getLong("control_attempt_at", 0L), lastError = it.getString("control_error", null),
        remoteAccessEnabled = it.getBoolean("control_remote_access", true), maintenanceBanner = it.getString("control_note", null).orEmpty(), blocked = it.getBoolean("control_blocked", false),
    ) }

    private fun save(state: ControlState) {
        states.value = state
        val kept = data.settings.edit().putLong("control_checkin_at", state.lastCheckinAt).putLong("control_attempt_at", state.lastAttemptAt).putString("control_error", state.lastError)
            .putBoolean("control_remote_access", state.remoteAccessEnabled).putString("control_note", state.maintenanceBanner).putBoolean("control_blocked", state.blocked).commit()
        if (!kept) DebugEventLogger.log("CONTROL_SAVE failed")
    }

    companion object {
        private const val FORGOTTEN = "control_forgotten"
        /** Something was sent since the last time the record was deleted. */
        private const val RECORD = "control_record"
        private const val TIMEOUT_MS = 15_000
        private const val MAX_ANSWER_BYTES = 16 * 1024
        internal const val EVERY_MS = 6 * 60 * 60_000L
        /** After a failure, and while something is held back: so that it ends soon after the operator ends it. */
        internal const val SOON_MS = 30 * 60_000L
    }
}
