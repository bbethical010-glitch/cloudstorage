package com.pratham.cloudstorage.desktop.app

import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.ProblemKind
import com.pratham.cloudstorage.desktop.secrets.PrivateFiles
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * A failure that nobody could report there and then, kept in [folder] so that the next start can ask about it once.
 *
 * Nothing is guessed: a power cut, logging out or an update must not look like a failure of ours. There are two proofs, a failure the app
 * noticed itself ([note]), and the file Java leaves in one of [javaLeaves] when native code, such as the direct connection's, breaks the whole program.
 * Of that file only the time and the name of the broken part are used; it has paths of this computer in it.
 */
internal class LastCrash(
    private val folder: Path,
    private val javaLeaves: List<Path> = listOf(Paths.get("").toAbsolutePath(), Paths.get(System.getProperty("java.io.tmpdir"))),
    private val pid: Long = ProcessHandle.current().pid(),
) {
    private data class Note(val title: String?, val code: String?, val at: Long, val screen: String?, val log: List<String>?)
    private data class Run(val pid: Long, val from: Long)
    private val crash = folder.resolve("crash.json"); private val run = folder.resolve("run.json"); private val log = folder.resolve("log.txt")
    private val gson = Gson()
    /** Only while this Enablit holds the computer's data: a second copy must not touch what the first one wrote. */
    private var running = false
    private var kept: List<String> = emptyList()

    /** What to ask about, if there is something. From here on this run is watched too. */
    @Synchronized fun begin(): AppProblem? {
        if (running) return null
        PrivateFiles.folder(folder)
        read(run, Run::class.java)?.let { before ->
            brokenDown(before)?.let { (at, part) -> write(Note("Enablit closed unexpectedly", "CRASH_NATIVE $part".trim(), at, "unknown", lastLines())) }
        }
        PrivateFiles.write(run, gson.toJson(Run(pid, System.currentTimeMillis())).toByteArray(), replace = true)
        Files.deleteIfExists(log); kept = emptyList()
        running = true
        val note = read(crash, Note::class.java) ?: return null
        return AppProblem(note.title ?: "Something went wrong", note.code ?: "CRASH", ProblemKind.CRASH, note.at, note.log.orEmpty(), note.screen)
    }

    @Synchronized fun note(problem: AppProblem, screen: String) {
        if (running) write(Note(problem.title, problem.code, problem.happenedAt ?: System.currentTimeMillis(), screen, DebugEventLogger.events.value))
    }

    /** The person was asked, or reported it already. */
    @Synchronized fun forget() { if (running) Files.deleteIfExists(crash) }

    /** A copy of the log for the case that everything ends at once. What only counts up in its last line is not worth writing. */
    @Synchronized fun keepLog(events: List<String> = DebugEventLogger.events.value) {
        if (!running || events.size == kept.size && events.dropLast(1) == kept.dropLast(1)) return
        PrivateFiles.folder(folder)
        // Not forced onto the disk: it has to outlive this program, not the computer.
        Files.write(log, events); kept = events
    }

    /** Enablit ends as it should. */
    @Synchronized fun end() { if (running) { running = false; Files.deleteIfExists(run); Files.deleteIfExists(log) } }

    private fun write(note: Note) { PrivateFiles.folder(folder); PrivateFiles.write(crash, gson.toJson(note).toByteArray(), replace = true) }
    private fun lastLines(): List<String> = if (Files.isRegularFile(log)) Files.readAllLines(log) else emptyList()

    /** One that can't be read was cut off while it was written. There is nothing to ask about then. */
    private fun <T> read(file: Path, type: Class<T>): T? = try { if (Files.isRegularFile(file)) gson.fromJson(String(Files.readAllBytes(file)), type) else null }
        catch (broken: JsonParseException) { DebugEventLogger.failure("CRASH_READ", broken); null }

    private fun brokenDown(before: Run): Pair<Long, String>? = javaLeaves.map { it.resolve("hs_err_pid${before.pid}.log") }.firstNotNullOfOrNull { file ->
        try {
            val at = if (Files.isRegularFile(file)) Files.getLastModifiedTime(file).toMillis() else return@firstNotNullOfOrNull null
            // Another program had this number before.
            if (at < before.from) null else at to partIn(Files.newInputStream(file).use { String(it.readNBytes(8_192), Charsets.ISO_8859_1) })
        } catch (closed: IOException) { DebugEventLogger.failure("CRASH_LOOK", closed); null }
    }

    companion object {
        /** From a line like `# C  [webrtc-java.dll+0x1a2b]  …`: the file's name only. */
        fun partIn(text: String): String = Regex("^# [A-Za-z]\\s+\\[([\\w.\\-]{1,60})\\+0x", RegexOption.MULTILINE).find(text)?.groupValues?.get(1).orEmpty()
    }
}
