package com.pratham.cloudstorage.desktop.app

import com.pratham.cloudstorage.Pace

/** The files being added from this computer, counted together. Used on the window's thread only. */
class Adding {
    /** One time files were picked or dropped. */
    class Batch { var stopped = false; internal set }
    private val batches = mutableSetOf<Batch>()
    private var files = 0; private var done = 0; private var bytes = 0L; private var doneBytes = 0L
    private var pace: Pace? = null; private var most = 0L

    /** One file is a row of its own, with its name. */
    val many get() = batches.isNotEmpty() && files > 1

    /** More files join the ones that are still under way. */
    fun begin(count: Int, size: Long): Batch { files += count; bytes += size; return Batch().also(batches::add) }
    fun oneDone(size: Long) { done++; doneBytes += size }
    fun end(batch: Batch) {
        batches -= batch
        if (batches.isEmpty()) { files = 0; done = 0; bytes = 0; doneBytes = 0; pace = null; most = 0 }
    }
    fun stop() = batches.forEach { it.stopped = true }

    /** [now]: how much of the file under way has been copied. */
    fun row(now: Long, at: Long): Moving {
        // Between two files the one that has just been copied is in neither number for a moment.
        most = maxOf(most, (doneBytes + now).coerceAtMost(bytes))
        val speed = (pace ?: Pace(at, most).also { pace = it }).at(at, most)
        return Moving(ID, "Adding $files files", if (bytes > 0) (most * 100 / bytes).toInt() else null, false,
            if (batches.all { it.stopped }) "Stopping" else Words.left(bytes - most, speed), batches.any { !it.stopped },
            "$done of $files files · ${Words.sizeOf(most, bytes)}", speed, files - done, toGo = bytes - most)
    }

    companion object { const val ID = "adding" }
}
