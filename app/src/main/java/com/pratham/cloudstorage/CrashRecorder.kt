package com.pratham.cloudstorage

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import java.io.File
import java.time.Instant

/**
 * Crash evidence for testers without a crash-reporting SDK or network access.
 *
 * - An uncaught JVM exception is saved as a content-free record (exception classes and stack frames, no
 *   messages) in app-private storage before the default handler runs.
 * - On Android 11+, the system's recent process-exit reasons are read, which also covers native crashes
 *   (e.g. the 2026-12-10 WebRTC teardown SIGILL), ANRs and low-memory kills that no JVM handler sees.
 *
 * Both appear in the copyable Diagnostics report; nothing leaves the phone unless the tester shares it.
 */
internal object CrashRecorder {
    private const val FILE_NAME = "last_crash.txt"
    private const val MAX_EXITS = 5
    @Volatile private var installed = false

    fun install(context: Context) {
        synchronized(this) { if (installed) return; installed = true }
        val directory = context.applicationContext.filesDir
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { File(directory, FILE_NAME).writeText(record(thread.name, error, Instant.now())) }
            previous?.uncaughtException(thread, error)
        }
    }

    fun record(threadName: String, error: Throwable, at: Instant): String =
        (listOf("Uncaught crash (UTC): $at thread=${DiagnosticRedactor.text(threadName).take(64)}") +
            DiagnosticReport.failureLines("uncaught", error)).joinToString("\n")

    fun lastCrash(context: Context): String? =
        runCatching { File(context.filesDir, FILE_NAME).takeIf { it.isFile }?.readText()?.take(4096) }.getOrNull()

    fun recentExits(context: Context): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return listOf("Exit history needs Android 11 or newer.")
        return runCatching {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            manager.getHistoricalProcessExitReasons(context.packageName, 0, MAX_EXITS).map { exit ->
                exitLine(exit.timestamp, exit.reason, exit.status, exit.importance)
            }.ifEmpty { listOf("No recorded exits.") }
        }.getOrElse { listOf("Exit history unavailable (${it.javaClass.simpleName}).") }
    }

    fun exitLine(timestampMs: Long, reason: Int, status: Int, importance: Int): String =
        "${Instant.ofEpochMilli(timestampMs)} reason=${reasonName(reason)} status=$status importance=$importance"

    /** Mirrors ApplicationExitInfo.REASON_* so the report reads without a lookup table. */
    fun reasonName(reason: Int): String = when (reason) {
        1 -> "EXIT_SELF"
        2 -> "SIGNALED"
        3 -> "LOW_MEMORY"
        4 -> "CRASH"
        5 -> "CRASH_NATIVE"
        6 -> "ANR"
        7 -> "INITIALIZATION_FAILURE"
        8 -> "PERMISSION_CHANGE"
        9 -> "EXCESSIVE_RESOURCE_USAGE"
        10 -> "USER_REQUESTED"
        11 -> "USER_STOPPED"
        12 -> "DEPENDENCY_DIED"
        13 -> "OTHER"
        14 -> "FREEZER"
        15 -> "PACKAGE_STATE_CHANGE"
        16 -> "PACKAGE_UPDATED"
        else -> "UNKNOWN($reason)"
    }
}
