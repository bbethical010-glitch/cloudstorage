package com.pratham.cloudstorage.desktop

import com.pratham.cloudstorage.desktop.drives.DriveInfo
import com.pratham.cloudstorage.desktop.drives.Drives
import com.pratham.cloudstorage.desktop.host.NodeCheck
import com.pratham.cloudstorage.desktop.secrets.KeyCheck
import kotlin.system.exitProcess

/**
 * Headless DT0 check (`./gradlew :desktop:probe`): what this machine looks like to the desktop host. Drive IDs are
 * shortened in the output; node IDs are not printed in full (CLAUDE.md: redact node IDs).
 */
fun main() {
    exitProcess(runProbe())
}

/**
 * Also run by the packaged app (`Enablit --probe`, or `--probe-out=<file>` where the app has no console, as on
 * Windows) to check its bundled runtime. Returns the exit code.
 */
fun runProbe(outFile: java.io.File? = null): Int {
    val lines = mutableListOf<String>()
    fun println(line: String) { kotlin.io.println(line); lines += line }
    try { return probe(::println) } finally { outFile?.writeText(lines.joinToString("\n", postfix = "\n")) }
}

private fun probe(println: (String) -> Unit): Int {
    println("os=${System.getProperty("os.name")} ${System.getProperty("os.version")} arch=${System.getProperty("os.arch")} java=${System.getProperty("java.version")}")
    val drives = runCatching { Drives.forThisOs().list() }
    drives.onSuccess { list ->
        println("drives=${list.size}")
        list.forEach { println("  ${describe(it)}") }
    }.onFailure { println("drives=FAILED ${it.javaClass.simpleName}: ${it.message}") }
    val key = KeyCheck.run()
    println("keyStore ok=${key.ok} ms=${key.millis} nodeId=${key.nodeId?.let { "${it.take(6)}…(${it.length} hex)" }} detail=${key.detail}")
    val node = runCatching { NodeCheck.run() }
    println("node " + node.fold({ "ok=true $it" }, { "ok=false ${generateSequence(it) { e -> e.cause }.take(6).joinToString(" < ") { e -> "${e.javaClass.name}: ${e.message}" }}" }))
    return if (drives.isSuccess && key.ok && node.isSuccess) 0 else 1
}

internal fun describe(d: DriveInfo): String =
    "[${if (d.external) "external" else "internal"}] \"${d.name}\" at ${d.mountPoint} · ${d.fileSystem}" +
        (d.bus?.let { " · $it" } ?: "") +
        " · ${gb(d.freeBytes)} free of ${gb(d.totalBytes)}" +
        (d.maxFileBytes?.let { " · files under 4 GB only" } ?: "") +
        " · id ${d.id.take(12)}…"

internal fun gb(bytes: Long): String = "%.1f GB".format(java.util.Locale.US, bytes / 1e9)
