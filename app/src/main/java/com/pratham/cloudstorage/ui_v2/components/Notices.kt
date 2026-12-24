package com.pratham.cloudstorage.ui_v2.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.FilesNotice
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferSnapshot
import com.pratham.cloudstorage.TransferSource
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.ui_v2.components.graphite.GLift
import com.pratham.cloudstorage.ui_v2.components.graphite.GToast
import com.pratham.cloudstorage.ui_v2.components.graphite.GToastKind
import com.pratham.cloudstorage.ui_v2.components.graphite.hardShadow
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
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
    private val saved = ArrayList<String>()
    private var savedIn: String? = null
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
            TransferStatus.COMPLETED -> when {
                item.responseStatus == 206 -> Unit
                item.source == TransferSource.OTHER_DEVICE && item.isDownload -> { saved += item.filename; savedIn = item.scope.destination }
                item.isDownload || item.source == TransferSource.OTHER_DEVICE -> sent += item.filename
                else -> arrived += item.filename
            }
            TransferStatus.CANCELLED -> Unit // They stopped it themselves.
            // What went wrong between this phone and another device was said when it happened, with the reason.
            else -> if (item.source != TransferSource.OTHER_DEVICE) failed++
        }
    }

    /** The message for what ended since the last one, if anything did. */
    fun summary(): AppNotice? {
        val done = arrived.size + sent.size + saved.size
        fun files(count: Int) = if (count == 1) "1 file" else "%,d files".format(count)
        val notice = when {
            done == 0 && failed == 0 -> null
            done == 0 -> AppNotice(false, if (failed == 1) "A file didn't finish" else "${files(failed)} didn't finish", "See Activity for what happened.", true)
            failed == 0 && done == saved.size -> AppNotice(true, if (done == 1) "Saved to this phone" else "${files(done)} saved to this phone",
                savedIn?.let { if (done == 1) "“${saved.single()}” is in $it." else "They're in $it." } ?: "“${saved.single()}”".takeIf { done == 1 }, true)
            else -> AppNotice(
                failed == 0,
                listOfNotNull(files(arrived.size).takeIf { arrived.isNotEmpty() }?.plus(" arrived"), files(sent.size).takeIf { sent.isNotEmpty() }?.plus(" sent"),
                    files(saved.size).takeIf { saved.isNotEmpty() }?.plus(" saved to this phone")).joinToString(", "),
                if (failed > 0) "${files(failed)} didn't finish. See Activity for what happened."
                else if (done == 1) "“${(arrived + sent + saved).single()}”" else if (sent.isEmpty() && saved.isEmpty()) "They're in your folder." else null,
                true
            )
        }
        arrived.clear(); sent.clear(); saved.clear(); failed = 0
        return notice
    }
}

/**
 * Short messages over the bottom of the screen: what is being done now ([doing]), how a file action ended, and each batch
 * of files that arrived or left. An error keeps its place when the next action works, so it can still be read and reported.
 */
@Composable
internal fun NoticesV2(files: FilesNotice?, transfers: TransferSnapshot, onOpenTransfers: () -> Unit, modifier: Modifier = Modifier, doing: String? = null) {
    var good by remember { mutableStateOf<AppNotice?>(null) }
    var bad by remember { mutableStateOf<AppNotice?>(null) }
    fun show(notice: AppNotice) { if (notice.done) good = notice else { bad = notice; good = null } }
    // Saved, so turning the phone doesn't say it again.
    var lastSeen by rememberSaveable { mutableStateOf(files?.id ?: 0L) }
    LaunchedEffect(files?.id) {
        val notice = files ?: return@LaunchedEffect
        // Going back to a place whose last message was already shown doesn't show it again.
        if (notice.id > lastSeen) { lastSeen = notice.id; show(AppNotice(notice.done, notice.title, notice.detail, code = notice.code)) }
    }
    val latest by rememberUpdatedState(transfers)
    LaunchedEffect(Unit) {
        val batches = TransferBatches(System.currentTimeMillis())
        // Between two files of one batch nothing may be running for a moment, so the end is waited for.
        snapshotFlow { latest }.collectLatest { if (!batches.take(it)) { delay(BATCH_END_MS); batches.summary()?.let { notice -> show(notice) } } }
    }
    // Most changes are done before anyone could read what they are.
    var slow by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(doing) { if (doing != null) delay(DOING_AFTER_MS); slow = doing }
    // An error stays long enough to read it and decide to report it.
    LaunchedEffect(good) { if (good != null) { delay(5_000); good = null } }
    LaunchedEffect(bad) { if (bad != null) { delay(ERROR_SHOWN_MS); bad = null } }
    if (good == null && bad == null && slow == null) return
    Column(modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        bad?.let { NoticeCard(it, { bad = null }, onOpenTransfers) }
        val now = slow
        if (now != null) DoingCard(now) else good?.let { NoticeCard(it, { good = null }, onOpenTransfers) }
    }
}

@Composable
private fun NoticeCard(notice: AppNotice, onDismiss: () -> Unit, onOpenTransfers: () -> Unit) {
    Box(Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Dismiss", onClick = onDismiss)) {
        GToast(if (notice.done) GToastKind.Success else GToastKind.Error, notice.title,
            // Files that didn't finish are reported from Activity, where "See" leads.
            problem = notice.problem(),
            message = notice.detail,
            actionLabel = "See".takeIf { notice.aboutTransfers }, onAction = { onDismiss(); onOpenTransfers() })
    }
}

/** What the app is doing with the drive right now. */
@Composable
private fun DoingCard(text: String) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(GraphiteRadius.Card)
    Row(
        Modifier.fillMaxWidth().hardShadow(c.hardShadow, GLift.Card, GraphiteRadius.Card).clip(shape).background(c.surface)
            .border(GraphiteStroke.Emphasis, c.outline, shape).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(Modifier.size(20.dp), color = c.primary, trackColor = c.surface2, strokeWidth = 2.dp)
        Text(text, style = EnablitTypographyV2.titleSmall, color = c.text)
    }
}

private const val DOING_AFTER_MS = 300L
private const val BATCH_END_MS = 3_000L
private const val ERROR_SHOWN_MS = 20_000L
