package com.pratham.cloudstorage

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** A report the person made, as their own list shows it. */
data class MadeReport(val id: String, val title: String, val at: Long, val note: String?, val state: State) {
    enum class State { WAITING, SENT, NOT_SENT }
    /** What people read out to say which report is theirs. */
    val reference: String get() = id.take(8)
}

/**
 * The reports made on this device, for "Your reports" (docs/production/PROBLEM_REPORTS.md). Kept here only, in a private file:
 * no log, and nothing that isn't in the report itself. Not being able to write it never stops a report.
 */
class ReportHistory(private val file: File) {
    /** The newest first. */
    fun all(): List<MadeReport> = synchronized(ONE) { read() }
    fun put(report: MadeReport) = change { listOf(report) + it.filterNot { old -> old.id == report.id } }
    fun became(id: String, state: MadeReport.State) = change { all -> all.map { if (it.id == id) it.copy(state = state) else it } }

    private fun change(how: (List<MadeReport>) -> List<MadeReport>) = synchronized(ONE) {
        try { val was = read(); val now = how(was).sortedByDescending { it.at }.take(MOST); if (now != was) write(now) } catch (failure: IOException) { DebugEventLogger.failure("REPORT_HISTORY", failure) }
    }

    private fun read(): List<MadeReport> = if (!file.exists()) emptyList() else try {
        JsonParser.parseString(file.readText()).asJsonArray.map { it.asJsonObject }.map { one ->
            MadeReport(one["id"].asString, one["title"].asString, one["at"].asLong, one["note"]?.takeIf { it.isJsonPrimitive }?.asString, MadeReport.State.valueOf(one["state"].asString))
        }
    } catch (failure: Exception) { DebugEventLogger.failure("REPORT_HISTORY_READ", failure); emptyList() }

    private fun write(reports: List<MadeReport>) {
        val body = JsonArray().apply { reports.forEach { one -> add(JsonObject().apply {
            addProperty("id", one.id); addProperty("title", one.title); addProperty("at", one.at); one.note?.let { addProperty("note", it) }; addProperty("state", one.state.name)
        }) } }
        file.absoluteFile.parentFile.mkdirs()
        val part = File(file.path + ".part")
        part.writeText(body.toString())
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private companion object { val ONE = Any(); const val MOST = 100 }
}
