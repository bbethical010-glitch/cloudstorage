package com.pratham.cloudstorage.ui_v2.components

import com.pratham.cloudstorage.AppProblem
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.FilesNotice
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.ui_v2.components.graphite.GToast
import com.pratham.cloudstorage.ui_v2.components.graphite.GToastKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

internal data class AppNotice(val done: Boolean, val title: String, val detail: String?, val aboutTransfers: Boolean = false, val code: String? = null) {
    /** What a report says about it: never [detail], which may name a file. */
    fun problem(): AppProblem? = if (done || aboutTransfers) null else AppProblem(title, code ?: "FILES")
}

/**
 * Turns transfers ending one by one into one message per batch: "12 files arrived". Only what ends while the app is open
 * counts, never the saved history. A transfer counts once, as it ends, because the history keeps only the latest ones.
 */
internal class TransferBatches(private val since: Long) {
    private val running = HashSet<String>()
    private val counted = HashSet<String>()
    private val arrived = ArrayList<String>()
    private val sent = ArrayList<String>()
    private var failed = 0

    /** Takes note of [snapshot]; true while something is still on its way. */
    fun take(snapshot: TransferSnapshot): Boolean {
        for (item in snapshot.items) {
            if (!item.status.terminal) { running += item.id; counted -= item.id }
            else if (running.remove(item.id) || (item.lastUpdateMs >= since && item.id !in counted)) { counted += item.id; count(item) }
        }
        val present = snapshot.items.mapTo(HashSet()) { it.id }
        running.retainAll(present); counted.retainAll(present)
        return running.isNotEmpty()
    }

    private fun count(item: TransferItem) {
        when (item.status) {
            // 206 is a part of a file: a browser playing a video asks for hundreds of them.
            TransferStatus.COMPLETED -> if (item.responseStatus != 206) (if (item.isDownload) sent else arrived) += item.filename
            TransferStatus.CANCELLED -> Unit // They stopped it themselves.
            else -> failed++
        }
    }

    /** The message for what ended since the last one, if anything did. */
    fun summary(): AppNotice? {
        val done = arrived.size + sent.size
        fun files(count: Int) = if (count == 1) "1 file" else "%,d files".format(count)
        val notice = when {
            done == 0 && failed == 0 -> null
            done == 0 -> AppNotice(false, if (failed == 1) "A file didn't finish" else "${files(failed)} didn't finish", "See Activity for what happened.", true)
            else -> AppNotice(
                failed == 0,
                listOfNotNull(files(arrived.size).takeIf { arrived.isNotEmpty() }?.plus(" arrived"), files(sent.size).takeIf { sent.isNotEmpty() }?.plus(" sent")).joinToString(", "),
                if (failed > 0) "${files(failed)} didn't finish. See Activity for what happened."
                else if (done == 1) "“${(arrived + sent).single()}”" else if (sent.isEmpty()) "They're in your folder." else null,
                true
            )
        }
        arrived.clear(); sent.clear(); failed = 0
        return notice
    }
}

/** Short messages over the bottom of the screen: how a file action ended, and each batch of files that arrived or left. */
@Composable
internal fun NoticesV2(files: FilesNotice?, transfers: TransferSnapshot, onOpenTransfers: () -> Unit, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf<AppNotice?>(null) }
    // Saved, so turning the phone doesn't say it again.
    var lastSeen by rememberSaveable { mutableStateOf(files?.id ?: 0L) }
    LaunchedEffect(files?.id) {
        val notice = files ?: return@LaunchedEffect
        if (notice.id != lastSeen) { lastSeen = notice.id; shown = AppNotice(notice.done, notice.title, notice.detail, code = notice.code) }
    }
    val latest by rememberUpdatedState(transfers)
    LaunchedEffect(Unit) {
        val batches = TransferBatches(System.currentTimeMillis())
        // Between two files of one batch nothing may be running for a moment, so the end is waited for.
        snapshotFlow { latest }.collectLatest { if (!batches.take(it)) { delay(BATCH_END_MS); batches.summary()?.let { notice -> shown = notice } } }
    }
    val notice = shown ?: return
    // An error stays long enough to read it and decide to report it.
    LaunchedEffect(notice) { delay(if (notice.done) 5_000 else ERROR_SHOWN_MS); shown = null }
    Box(modifier.padding(12.dp).clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Dismiss") { shown = null }) {
        GToast(if (notice.done) GToastKind.Success else GToastKind.Error, notice.title,
            // Files that didn't finish are reported from Activity, where "See" leads.
            problem = notice.problem(),
            message = notice.detail,
            actionLabel = "See".takeIf { notice.aboutTransfers }, onAction = { shown = null; onOpenTransfers() })
    }
}

private const val BATCH_END_MS = 3_000L
private const val ERROR_SHOWN_MS = 20_000L
