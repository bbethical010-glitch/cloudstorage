package com.pratham.cloudstorage

import com.google.gson.Gson
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay

/**
 * Confirms a verified upload whose `/complete` request outlived its transport deadline.
 *
 * Publishing a large file (final hash plus SAF commit) can take longer than a request may wait, so a
 * timeout on `/complete` means "still publishing", not failure. `complete()` is idempotent and `/status`
 * waits on the same upload lock, so the record read here is the real outcome. Only COMPLETED counts;
 * any other settled state is reported as unconfirmed and never resent.
 */
internal object UploadPublication {
    const val WAIT_MILLIS = 10 * 60_000L
    const val POLL_MILLIS = 3_000L
    private val gson = Gson()

    /** [fetchStatus] returns the HTTP status and body of `GET /api/uploads/v1/{id}/status`. */
    suspend fun await(
        waitMillis: Long = WAIT_MILLIS,
        pollMillis: Long = POLL_MILLIS,
        fetchStatus: suspend () -> Pair<Int, String>,
    ): Map<*, *> {
        val attempts = maxOf(1L, waitMillis / pollMillis)
        for (attempt in 0 until attempts) {
            val (status, body) = try { fetchStatus() } catch (_: TimeoutCancellationException) { 504 to "" }
            when {
                status in 200..299 -> {
                    val row = runCatching { gson.fromJson(body, Map::class.java) as? Map<*, *> }.getOrNull()
                        ?: throw java.io.IOException("The phone's save status was malformed. Check the destination before retrying.")
                    when (row["state"]) {
                        "COMPLETED" -> return row
                        "VERIFYING", "PUBLISHING" -> Unit
                        else -> throw java.io.IOException(
                            "The phone did not confirm the saved file (${row["state"]}${row["error"]?.let { " · $it" } ?: ""}). " +
                                "Check the destination before retrying."
                        )
                    }
                }
                status == 504 -> Unit
                else -> throw java.io.IOException("The phone's save status could not be read (HTTP $status). Check the destination before retrying.")
            }
            if (attempt < attempts - 1) delay(pollMillis)
        }
        throw java.io.IOException("The phone did not confirm the saved file in time. Check the destination before retrying.")
    }
}
