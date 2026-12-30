package com.pratham.cloudstorage.desktop.app

import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferSource
import com.pratham.cloudstorage.TransferStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Something that needs the owner: a transfer from here or to another device that ended badly. A download that a visitor broke off doesn't. */
internal fun TransferItem.needsALook() = status in setOf(TransferStatus.FAILED, TransferStatus.INTERRUPTED, TransferStatus.NEEDS_REVIEW, TransferStatus.PAUSED) && (!isDownload || source == TransferSource.OTHER_DEVICE)

/** [longMs]: from when on moving files are worth a message. [quietMs]: how long nothing may move before it counts as finished. [goneMs]: how long the connection may be away. */
class TellTimes(val longMs: Long = 10_000, val quietMs: Long = 3_000, val goneMs: Long = 60_000)

/**
 * What the system says for Enablit while its window isn't in front: that files have finished, and that the cloud stopped or
 * is back. One message for everything that moved together, none for what took a moment, and none for what the owner did.
 */
internal class Tells(private val scope: CoroutineScope, private val now: () -> Long, private val times: TellTimes, private val tell: (title: String, line: String) -> Unit) {
    private var since = 0L; private var underway = false; private var ending: Job? = null
    /** What had ended before these began. Everything else that ends belongs to them, also what was too quick to be seen moving. */
    private var before: Set<String>? = null; private var last: List<TransferItem> = emptyList()

    fun moving(items: List<TransferItem>) {
        val earlier = if (before == null) items else last
        last = items
        if (items.any { !it.status.terminal }) {
            if (!underway) { since = now(); underway = true; before = ended(earlier) }
            ending?.cancel(); ending = null
        } else if (underway) { if (ending == null) { val until = now(); ending = scope.launch { delay(times.quietMs); finished(until) } } }
        else before = ended(items)
    }
    private fun ended(items: List<TransferItem>) = items.filter { it.status.terminal }.mapTo(HashSet()) { it.id }

    private fun finished(until: Long) {
        val all = last.filter { it.status.terminal && it.id !in before.orEmpty() }; val long = until - since >= times.longMs
        underway = false; ending = null; before = ended(last)
        val failed = all.filter { it.needsALook() }; val done = all.filter { it.status == TransferStatus.COMPLETED }
        if (failed.isNotEmpty()) tell(if (failed.size == 1) "A file didn’t finish" else "${failed.size} files didn’t finish", "Open Enablit to see what to do.")
        // Only the last hundred are remembered.
        else if (long && done.isNotEmpty()) tell("All done", if (done.size >= 90) "Your files have finished." else done.singleOrNull()?.let { "“${it.filename}” has finished." } ?: "${Words.files(done.size)} have finished.")
    }

    private var stopped = false; private var waiting: Job? = null; private var wasAway = false

    /** [face]: null while the cloud is off, which the owner knows. */
    fun face(face: Face?, drive: String, wifi: Boolean = false) {
        val away = face == Face.RECONNECTING || face == Face.NO_INTERNET
        // Between "no internet" and "trying again" the time goes on.
        if (away && wasAway && waiting != null) return
        waiting?.cancel(); waiting = null; wasAway = away
        if (face == null || face == Face.REMOVED || face == Face.ALMOST_REMOVED) { stopped = false; return }
        if (face.linkWorks) { if (stopped) tell("Your cloud is back", "Your link works again."); stopped = false; return }
        if (stopped) return
        val line = when (face) {
            Face.DRIVE_AWAY -> "$drive isn’t plugged in any more. Plug it back in and it goes on by itself."
            Face.FOLDER_GONE -> "The folder you chose isn’t there any more."
            Face.NOT_ALLOWED -> "Enablit may not read $drive any more. Open Enablit to see what to do."
            Face.NO_INTERNET -> "This computer isn’t online. It goes on by itself when it is."
            Face.RECONNECTING -> if (wifi) "It can’t reach the internet and keeps trying. Devices on the same Wi-Fi can still use it." else "It can’t reach the internet. It keeps trying by itself."
            Face.PAUSED -> "Enablit has a break for everyone right now. It goes on by itself."
            else -> "Open Enablit to see why."
        }
        waiting = scope.launch { if (away) delay(times.goneMs); stopped = true; tell(if (wifi && face == Face.RECONNECTING) "Your cloud works on this Wi-Fi only" else "Your cloud can’t be reached", line) }
    }
}
