package com.pratham.cloudstorage

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * Moving, putting back or erasing a large folder can take longer than a relayed request may: on a slow phone 3 000 files
 * took 86 s to delete, and the tunnel gives up after 20 s (device run 2026-12-22). So the work belongs to the node, not to
 * the request. A request waits [answerWithinMs]; if the work is still going it is answered "still working", and the caller
 * follows it through [visibleTo] (part of `GET /api/bin`). Work that has started always runs to its end.
 */
class BinWork(
    private val scope: CoroutineScope,
    /** Work that outlived its request has finished. (A request reports its own changes.) */
    private val onFinished: () -> Unit = {},
    private val answerWithinMs: Long = 5_000,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    enum class State { RUNNING, DONE, FAILED }

    /** One piece of work. [error] is the same code the request would have been answered with. */
    data class Job(
        val id: String, val action: String, val name: String, val path: String, val binId: String?,
        val profileId: String, val state: State, val result: String? = null, val error: String? = null, val finishedAt: Long? = null,
    )

    private val jobs = LinkedHashMap<String, Job>()

    /** The block's value, or null (with the job) when it is still running after [answerWithinMs]. Its exceptions come through. */
    suspend fun <T : Any> run(
        action: String, name: String, path: String, by: StoragePrincipal, binId: String? = null,
        result: (T) -> String? = { null }, block: suspend () -> T,
    ): Pair<Job, T?> {
        val job = Job(UUID.randomUUID().toString(), action, name, path, binId, by.profileId, State.RUNNING)
        synchronized(jobs) {
            forgetOld()
            if (jobs.values.count { it.state == State.RUNNING } >= MAX_RUNNING) throw BinUnavailableException()
            jobs[job.id] = job
        }
        val work = scope.async(Dispatchers.IO) {
            // The outcome is a value: a failure here must reach the caller, not cancel the node's scope.
            // Counted as node work, so the phone stays awake after the request is answered.
            val outcome = NodeActivity.begin().use { runCatching { block() } }
            finish(outcome.fold(
                { job.copy(state = State.DONE, result = result(it), finishedAt = clock()) },
                { job.copy(state = State.FAILED, error = code(it), finishedAt = clock()) },
            ))
            outcome
        }
        val outcome = try {
            withTimeoutOrNull(answerWithinMs) { work.await() }
        } catch (gone: CancellationException) {
            // The caller hung up; the work goes on, and nobody else reports what it changed.
            work.invokeOnCompletion { runCatching { onFinished() } }
            throw gone
        }
        if (outcome == null) {
            work.invokeOnCompletion { runCatching { onFinished() } }
            return job to null
        }
        // Answered in the reply itself, so there is nothing left to follow.
        synchronized(jobs) { jobs.remove(job.id) }
        return job to outcome.getOrThrow()
    }

    /** Unfinished work, and work that finished in the last few minutes: all of it for the owner, otherwise only the caller's own. */
    fun visibleTo(principal: StoragePrincipal): List<Job> = synchronized(jobs) {
        forgetOld()
        jobs.values.filter { principal.session.role == "OWNER" || it.profileId == principal.profileId }
    }

    private fun finish(job: Job): Unit = synchronized(jobs) { if (job.id in jobs) jobs[job.id] = job }

    private fun forgetOld() {
        val now = clock()
        jobs.values.removeAll { it.finishedAt != null && now - it.finishedAt >= KEEP_MS }
    }

    companion object {
        const val KEEP_MS = 10L * 60 * 1000
        const val MAX_RUNNING = 32

        fun code(error: Throwable): String = when (error) {
            is BinUnavailableException -> "BIN_UNAVAILABLE"
            is BinItemNotFoundException -> "NOT_FOUND"
            is StorageDeniedException -> "PATH_NOT_ALLOWED"
            is StorageNotAnsweringException -> StorageNotAnsweringException.CODE
            is CancellationException -> "NODE_STOPPED"
            else -> "BIN_WORK_FAILED"
        }
    }
}
