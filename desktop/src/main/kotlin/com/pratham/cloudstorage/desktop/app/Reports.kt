package com.pratham.cloudstorage.desktop.app

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.DiagnosticRedactor
import com.pratham.cloudstorage.MadeReport
import com.pratham.cloudstorage.ReportHistory
import com.pratham.cloudstorage.desktop.host.ComputerSystem
import com.pratham.cloudstorage.desktop.secrets.PrivateFiles
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

/** One report as it leaves the computer. The names are those the service knows from the phone; it has no field for a computer's own version number. */
internal data class ComputerReport(
    val id: String, val kind: String, val title: String, val code: String, val screen: String, val happenedAt: Long,
    val note: String?, val appVersionName: String, val device: String?, val logs: String,
    /** Which app it is about. Always sent: which computer exactly ([device]) is the person's choice. */
    val platform: String?,
) {
    val reference: String get() = id.take(8)
    fun json(): String = gson.toJson(this)
    fun readable(): String = buildString {
        appendLine(title); appendLine("Reference: $reference"); appendLine("Code: $code ($kind)"); appendLine("Page: $screen")
        appendLine("Time: ${Instant.ofEpochMilli(happenedAt)}"); appendLine("Enablit: $appVersionName" + when (platform) { "macos" -> " for Mac"; "windows" -> " for Windows"; else -> "" })
        if (device != null) appendLine("Computer: $device")
        if (note != null) appendLine("Your words: $note")
        appendLine(); append(logs)
    }
    private companion object { val gson: Gson = GsonBuilder().disableHtmlEscaping().create() }
}

/**
 * "Report this problem" on a computer (docs/production/PROBLEM_REPORTS.md). Works without an account, a key or a cloud
 * that runs. A report is written down first and deleted once it has arrived, so one made without internet still gets
 * there. While practising ([sendTo] null) reports stay in the practice folder.
 */
class Reports(private val folder: Path, private val sendTo: String?) {
    enum class Outcome { SENT, SAVED, FAILED }
    /** What the person made here, for "Your reports". In the same folder, so that it goes with "Remove Enablit's data". */
    val history = ReportHistory(folder.resolve("made.list").toFile())

    internal fun compose(problem: AppProblem, note: String, withComputer: Boolean, page: String, id: String = ReportDraft().id): ComputerReport {
        val events = problem.logBefore + DebugEventLogger.events.value
        var room = LOG_BYTES
        // The newest lines explain the most.
        val kept = events.takeLastWhile { room -= it.toByteArray().size + 1; room >= 0 }
        return ComputerReport(
            id = id, kind = problem.kind.name.lowercase(), title = problem.title.take(120),
            code = DiagnosticRedactor.text(problem.code).take(200), screen = (problem.screen ?: page).take(40), happenedAt = problem.happenedAt ?: System.currentTimeMillis(),
            note = note.lines().joinToString("\n") { DiagnosticRedactor.text(it) }.trim().take(NOTE_LIMIT).ifEmpty { null },
            appVersionName = VERSION, device = if (withComputer) SYSTEM.take(100) else null, logs = kept.joinToString("\n"), platform = ComputerSystem.here?.platform,
        )
    }

    /** Off the window's thread. */
    internal fun send(report: ComputerReport): Outcome {
        val file = try { save(report) } catch (failure: IOException) { DebugEventLogger.failure("REPORT_SAVE", failure); null }
        return deliver(report, file).also { outcome ->
            history.put(MadeReport(report.id, report.title, report.happenedAt, report.note, when (outcome) { Outcome.SENT -> MadeReport.State.SENT; Outcome.SAVED -> MadeReport.State.WAITING; Outcome.FAILED -> MadeReport.State.NOT_SENT }))
        }
    }
    private fun deliver(report: ComputerReport, file: Path?): Outcome {
        if (sendTo == null) return if (file != null) Outcome.SAVED else Outcome.FAILED
        val answer = post(report.json())
        DebugEventLogger.log("REPORT_SEND answer=$answer")
        return when {
            answer == Answer.ARRIVED -> { file?.let(::forget); Outcome.SENT }
            answer == Answer.LATER && file != null -> Outcome.SAVED
            else -> { file?.let(::forget); Outcome.FAILED }
        }
    }

    /** Sends what is still waiting. Called now and then while the app runs. True when something changed. */
    fun sendWaiting(now: Long = System.currentTimeMillis()): Boolean {
        if (sendTo == null) return false
        var changed = false
        fun ended(file: Path, state: MadeReport.State) { forget(file); history.became(idOf(file), state); changed = true }
        for (file in waiting()) {
            if (!Files.exists(file)) continue // "Remove Enablit's data" came in between.
            if (now - Files.getLastModifiedTime(file).toMillis() > KEEP_MS) { ended(file, MadeReport.State.NOT_SENT); continue }
            val body = try { String(Files.readAllBytes(file)) } catch (failure: IOException) { DebugEventLogger.failure("REPORT_READ", failure); continue }
            when (post(body)) { Answer.LATER -> return changed; Answer.ARRIVED -> ended(file, MadeReport.State.SENT); Answer.REFUSED -> ended(file, MadeReport.State.NOT_SENT) }
        }
        return changed
    }
    private fun idOf(file: Path) = file.fileName.toString().removeSuffix(".json")

    internal fun waiting(): List<Path> = if (!Files.isDirectory(folder)) emptyList()
        else Files.newDirectoryStream(folder, "*.json").use { it.sortedBy { file -> Files.getLastModifiedTime(file).toMillis() } }

    private fun save(report: ComputerReport): Path {
        PrivateFiles.folder(folder)
        waiting().dropLast(KEEP_FILES - 1).forEach { forget(it); history.became(idOf(it), MadeReport.State.NOT_SENT) }
        return folder.resolve("${report.id}.json").also { PrivateFiles.write(it, report.json().toByteArray(), replace = true) }
    }
    private fun forget(file: Path) { runCatching { Files.deleteIfExists(file) }.onFailure { DebugEventLogger.failure("REPORT_FORGET", it) } }

    private enum class Answer { ARRIVED, LATER, REFUSED }

    private fun post(json: String): Answer {
        val body = json.toByteArray()
        return try {
            val connection = (URL("$sendTo/v1/public/problem-reports").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; connectTimeout = 15_000; readTimeout = 15_000; doOutput = true; useCaches = false
                setRequestProperty("User-Agent", "Enablit desktop"); setRequestProperty("Content-Type", "application/json")
                setFixedLengthStreamingMode(body.size)
            }
            try {
                connection.outputStream.use { it.write(body) }
                when (connection.responseCode) { in 200..299 -> Answer.ARRIVED; 400, 413 -> Answer.REFUSED; else -> Answer.LATER }
            } finally { connection.disconnect() }
        } catch (_: IOException) { Answer.LATER }
    }

    companion object {
        const val NOTE_LIMIT = 1000
        /** The service keeps 64 K of log and refuses a request over 96 KB. */
        private const val LOG_BYTES = 60 * 1024
        private const val KEEP_FILES = 10
        private const val KEEP_MS = 7 * 24 * 60 * 60_000L
        val VERSION: String = System.getProperty("jpackage.app-version") ?: "from source"
        val SYSTEM: String = "${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")})"
    }
}
