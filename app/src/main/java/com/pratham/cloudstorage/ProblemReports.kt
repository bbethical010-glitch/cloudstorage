package com.pratham.cloudstorage

import android.content.Context
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Everything that leaves the phone with a report, and nothing else does. Sent only when the person taps Send. */
internal data class ProblemReport(
    val id: String,
    val kind: String,
    val title: String,
    val code: String,
    val screen: String,
    val happenedAt: Long,
    val note: String?,
    val appVersionName: String,
    val appVersionCode: Int,
    val androidSdk: Int,
    val device: String?,
    val logs: String,
) {
    /** What people read out or paste to say which report is theirs. */
    val reference: String get() = id.take(8)

    fun json(): String = gson.toJson(this)

    /** The same content in readable form, for copying one that couldn't be sent. */
    fun readable(): String = buildString {
        appendLine(title)
        appendLine("Reference: $id")
        appendLine("Code: $code ($kind)")
        appendLine("Screen: $screen")
        appendLine("Time: ${java.time.Instant.ofEpochMilli(happenedAt)}")
        appendLine("App: $appVersionName ($appVersionCode)")
        appendLine("Android API: $androidSdk")
        if (device != null) appendLine("Phone: $device")
        if (note != null) appendLine("Your note: $note")
        appendLine()
        append(logs)
    }

    private companion object {
        // Without this every "=" of the log becomes six characters.
        val gson: Gson = GsonBuilder().disableHtmlEscaping().create()
    }
}

/**
 * Sends reports to the Enablit service. A report is written to the app's private storage first and removed once it
 * has arrived, so one made without internet, or while the app is being closed, still gets there; its ID keeps a
 * repeated send from counting twice. It is not signed and does not name the phone: the key, the clock or the account
 * may be the very thing that is broken, and a report has to work in that case too.
 */
internal object ProblemReports {
    const val NOTE_LIMIT = 1000
    /** The service keeps 64 K of log, and refuses a request over 96 KB. */
    private const val LOG_BYTES = 60 * 1024
    private const val WORK_NAME = "problem_reports"
    private const val KEEP_FILES = 10
    private const val KEEP_MS = 7 * 24 * 60 * 60_000L

    enum class Outcome { SENT, SAVED, FAILED }

    fun compose(context: Context, problem: AppProblem, note: String, withDevice: Boolean, id: String = UUID.randomUUID().toString().replace("-", "")): ProblemReport {
        val events = problem.logBefore + DebugEventLogger.events.value
        // Newest first until it is full: what happened last explains the most.
        var room = LOG_BYTES - captureDiagnosticReport(context, withDevice, emptyList()).toByteArray().size
        val kept = events.takeLastWhile { room -= it.toByteArray().size + 1; room >= 0 }
        return ProblemReport(
            id = id,
            kind = problem.kind.name.lowercase(),
            title = problem.title.take(120),
            code = DiagnosticRedactor.text(problem.code).take(200),
            screen = problem.screen ?: ProblemReporter.screen,
            happenedAt = problem.happenedAt ?: System.currentTimeMillis(),
            note = note.lines().joinToString("\n") { DiagnosticRedactor.text(it) }.trim().take(NOTE_LIMIT).ifEmpty { null },
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            androidSdk = Build.VERSION.SDK_INT,
            device = if (withDevice) "${Build.MANUFACTURER} ${Build.MODEL}".take(100) else null,
            logs = captureDiagnosticReport(context, withDevice, kept),
        )
    }

    private fun folder(context: Context) = File(context.filesDir, "problem_reports")

    /** What was reported from this phone, for "Your reports". Without the log. */
    fun history(context: Context) = ReportHistory(File(context.filesDir, "reports_made.json"))
    private val changed = MutableStateFlow(0L)
    /** Grows whenever [history] says something else. */
    val changes = changed.asStateFlow()
    private fun became(context: Context, id: String, state: MadeReport.State) { history(context).became(id, state); changed.update { it + 1 } }
    private val File.reportId get() = name.removeSuffix(".json")

    suspend fun submit(context: Context, report: ProblemReport): Outcome = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        history(app).put(MadeReport(report.id, report.title, report.happenedAt, report.note, MadeReport.State.WAITING)); changed.update { it + 1 }
        val file = runCatching { save(app, report) }.onFailure { DebugEventLogger.failure("REPORT_SAVE", it) }.getOrNull()
        // Scheduled before the first try, so the report also gets there if the app is closed during it.
        if (file != null) schedule(app)
        val answer = post(report.json())
        DebugEventLogger.log("REPORT_SEND answer=$answer")
        when {
            answer == Answer.ARRIVED -> { file?.delete(); became(app, report.id, MadeReport.State.SENT); Outcome.SENT }
            answer == Answer.LATER && file != null -> Outcome.SAVED
            else -> { file?.delete(); became(app, report.id, MadeReport.State.NOT_SENT); Outcome.FAILED }
        }
    }

    /** Sends what is still waiting. False when some of it has to be tried again. */
    fun sendWaiting(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        var done = true
        waiting(context).forEach { file ->
            if (now - file.lastModified() > KEEP_MS) { file.delete(); became(context, file.reportId, MadeReport.State.NOT_SENT); return@forEach }
            val body = runCatching { file.readText() }.getOrNull() ?: return@forEach
            when (post(body)) {
                Answer.LATER -> done = false
                Answer.ARRIVED -> { file.delete(); became(context, file.reportId, MadeReport.State.SENT) }
                Answer.REFUSED -> { file.delete(); became(context, file.reportId, MadeReport.State.NOT_SENT) }
            }
        }
        return done
    }

    fun waiting(context: Context): List<File> =
        folder(context).listFiles { file -> file.name.endsWith(".json") }.orEmpty().sortedBy { it.lastModified() }

    private fun save(context: Context, report: ProblemReport): File {
        val folder = folder(context).apply { mkdirs() }
        waiting(context).dropLast(KEEP_FILES - 1).forEach { it.delete(); became(context, it.reportId, MadeReport.State.NOT_SENT) }
        val part = File(folder, "${report.id}.part").apply { writeText(report.json()) }
        return File(folder, "${report.id}.json").also { check(part.renameTo(it)) { "rename failed" } }
    }

    private fun schedule(context: Context) {
        val request = OneTimeWorkRequestBuilder<ProblemReportWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(1, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        runCatching { WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request) }
            .onFailure { DebugEventLogger.failure("REPORT_SCHEDULE", it) }
    }

    private enum class Answer { ARRIVED, LATER, REFUSED }

    private fun post(json: String): Answer {
        if (ControlPlane.serviceUrl.isBlank()) return Answer.LATER
        val body = json.toByteArray()
        return try {
            val connection = (URL("${ControlPlane.serviceUrl}/v1/public/problem-reports").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = ControlPlane.TIMEOUT_MS
                readTimeout = ControlPlane.TIMEOUT_MS
                doOutput = true
                useCaches = false
                setRequestProperty("User-Agent", ControlPlane.USER_AGENT)
                setRequestProperty("Content-Type", "application/json")
                setFixedLengthStreamingMode(body.size)
            }
            try {
                connection.outputStream.use { it.write(body) }
                when (connection.responseCode) {
                    in 200..299 -> Answer.ARRIVED
                    // Only these say the report itself can't be taken. A service that is busy, or not updated yet, can later.
                    400, 413 -> Answer.REFUSED
                    else -> Answer.LATER
                }
            } finally {
                connection.disconnect()
            }
        } catch (_: java.io.IOException) {
            Answer.LATER
        }
    }
}

class ProblemReportWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (ProblemReports.sendWaiting(applicationContext)) Result.success() else Result.retry()
    }
}

/**
 * The one way to a report from anywhere in the app: every error on screen offers [ask], and the sheet that opens over
 * everything (`ProblemReportHost`) does the rest. Outlives the screens, so turning the phone keeps a report going.
 */
object ProblemReporter {
    internal sealed interface Stage {
        data class Writing(val problem: AppProblem, val id: String) : Stage
        /** [byHand]: written on the page under More, which stays behind the sheet. */ data class Sending(val problem: AppProblem, val byHand: Boolean = false) : Stage
        data class Done(val outcome: ProblemReports.Outcome, val report: ProblemReport, val byHand: Boolean = false) : Stage
    }

    /** The screen in front, in the words of the app. */
    @Volatile var screen: String = "Start"
        private set

    private val current = MutableStateFlow<Stage?>(null)
    internal val stage = current.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun onScreen(name: String) {
        if (name == screen) return
        screen = name
        DebugEventLogger.log("SCREEN $name")
    }

    /** Every error that is shown leaves a line in the log, also when nobody reports it. */
    fun shown(problem: AppProblem) = DebugEventLogger.log("PROBLEM_SHOWN screen=${problem.screen ?: screen} code=${problem.code}")

    fun ask(problem: AppProblem) {
        if (current.value is Stage.Sending) return
        current.value = Stage.Writing(problem.copy(happenedAt = problem.happenedAt ?: System.currentTimeMillis(), screen = problem.screen ?: screen),
            UUID.randomUUID().toString().replace("-", ""))
    }

    /** Closing while it is being sent doesn't stop it. */
    fun close() { current.value = null }

    internal fun send(context: Context, note: String, withDevice: Boolean) {
        val writing = current.value as? Stage.Writing ?: return
        start(context, writing, note, withDevice, byHand = false)
    }

    /** From the page "Report a problem", in one tap. The phone's model goes along only if the person lets the service know it. */
    internal fun sendByHand(context: Context, note: String) {
        if (current.value is Stage.Sending) return
        ask(AppProblem("Written by hand", "MANUAL", ProblemKind.MANUAL))
        start(context, current.value as? Stage.Writing ?: return, note, ControlPlane.shareDeviceDetails(context), byHand = true)
    }

    private fun start(context: Context, writing: Stage.Writing, note: String, withDevice: Boolean, byHand: Boolean) {
        val sending = Stage.Sending(writing.problem, byHand)
        current.value = sending
        val app = context.applicationContext
        scope.launch {
            val report = ProblemReports.compose(app, writing.problem, note, withDevice, writing.id)
            val outcome = ProblemReports.submit(app, report)
            current.compareAndSet(sending, Stage.Done(outcome, report, byHand))
        }
    }
}
