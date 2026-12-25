package com.pratham.cloudstorage.ui_v2.copy

import androidx.compose.ui.graphics.vector.ImageVector
import com.pratham.cloudstorage.AuditAction
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.AuditLogger
import com.pratham.cloudstorage.AuditStatus
import com.pratham.cloudstorage.TransferItem
import com.pratham.cloudstorage.TransferSource
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import java.util.Calendar

/** One line of the history: what one person did, once or several times in a row. */
data class HistoryRow(val key: String, val icon: ImageVector, val title: String, val place: String?, val at: Long, val count: Int)

/** Changes this close together, of the same kind and by the same person, are one line: nobody reads 3,000 of them. */
private const val TOGETHER_MS = 30 * 60_000L

/** [events], newest first, in plain words. [owner] is what the owner is called; they read "You". */
internal fun historyRows(events: List<AuditEvent>, owner: String?, most: Int = 60): List<HistoryRow> {
    val groups = mutableListOf<MutableList<AuditEvent>>()
    for (event in events) {
        if (event.status != AuditStatus.SUCCESS && event.action != AuditAction.LOGIN_FAILURE) continue
        val last = groups.lastOrNull()?.last()
        if (last != null && last.actor == event.actor && last.action == event.action && last.path.isEmpty() == event.path.isEmpty() &&
            last.timestamp - event.timestamp in 0..TOGETHER_MS && sameDay(last.timestamp, event.timestamp)) groups.last() += event
        else if (groups.size == most) break
        else groups += mutableListOf(event)
    }
    return groups.map { it.row(owner) }
}

/** Files saved [here] from another device or sent to one. The history of this device's own drive doesn't have them. */
internal fun deviceRows(done: List<TransferItem>, here: String = "this phone"): List<HistoryRow> = done.filter { it.source == TransferSource.OTHER_DEVICE && it.status == TransferStatus.COMPLETED }.map {
    if (it.isDownload) HistoryRow("transfer:${it.id}", Lucide.Download, "You saved ${it.filename}" + it.scope.device?.let { from -> " from $from" }.orEmpty(), "To $here", it.lastUpdateMs, 1)
    else HistoryRow("transfer:${it.id}", Lucide.Upload, "You sent ${it.filename}" + it.scope.device?.let { to -> " to $to" }.orEmpty(), if (it.scope.device == null) "To another device" else "From $here", it.lastUpdateMs, 1)
}

private fun sameDay(a: Long, b: Long): Boolean {
    val one = Calendar.getInstance().apply { timeInMillis = a }
    val two = Calendar.getInstance().apply { timeInMillis = b }
    return one.get(Calendar.YEAR) == two.get(Calendar.YEAR) && one.get(Calendar.DAY_OF_YEAR) == two.get(Calendar.DAY_OF_YEAR)
}

/** What a file or folder is called. The whole drive has no name, and someone's private folder has a code for one. */
private fun spoken(path: String): String {
    val parts = path.split('/').filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> "the whole drive"
        parts.size == 2 && parts[0].lowercase() in setOf("private", "workspace") -> "a private folder"
        else -> parts.last()
    }
}

private fun List<AuditEvent>.row(owner: String?): HistoryRow {
    val newest = first()
    // Opening one file three times is still one file.
    val paths = map { it.path }.distinct()
    val many = paths.size > 1
    val name = spoken(newest.path)
    fun files(verb: String) = if (many) "$verb ${paths.size} files" else "$verb $name"
    fun things(verb: String) = if (many) "$verb ${paths.size} items" else "$verb $name"
    // Exhaustive, so a new event needs words before it compiles.
    val (icon, what) = when (newest.action) {
        AuditAction.FILE_UPLOAD -> Lucide.Upload to files("added")
        // A browser asks for a file in the same way to show it and to save it.
        AuditAction.FILE_DOWNLOAD -> Lucide.Eye to files("opened")
        AuditAction.FILE_DELETE -> Lucide.Trash2 to things("deleted")
        AuditAction.FILE_RENAME -> Lucide.Pencil to if (many) "renamed ${paths.size} items" else "renamed something to $name"
        AuditAction.FOLDER_CREATE -> Lucide.FolderPlus to if (many) "made ${paths.size} folders" else "made the folder $name"
        AuditAction.FOLDER_DELETE -> Lucide.FolderX to if (many) "deleted ${paths.size} folders" else "deleted the folder $name"
        AuditAction.FILE_MOVE -> Lucide.FolderInput to things("moved")
        AuditAction.FILE_RESTORE -> Lucide.RotateCcw to things("put back")
        AuditAction.BIN_EMPTY -> Lucide.Trash2 to "emptied the Bin"
        AuditAction.LOGIN_SUCCESS -> Lucide.User to "signed in"
        AuditAction.LOGIN_FAILURE -> Lucide.Lock to "tried to sign in"
        // Someone was invited when there is no file it is about.
        AuditAction.SHARE_CREATED -> if (newest.path.isEmpty()) Lucide.Users to "made an invitation" else Lucide.Link to things("made a link to")
        AuditAction.SHARE_REVOKED -> Lucide.Link2Off to "stopped a share link"
    }
    val who = when {
        newest.actor.equals(owner, ignoreCase = true) -> "You"
        newest.actor.isBlank() -> AuditLogger.LINK_VISITOR
        else -> newest.actor
    }
    val folders = map { it.path.substringBeforeLast('/', "") }.distinct()
    val place = when {
        newest.action == AuditAction.LOGIN_SUCCESS -> "From a browser or another device"
        newest.path.isEmpty() -> null
        else -> folders.singleOrNull()?.takeIf { it.isNotEmpty() }?.let { "In ${spoken(it)}" }
    }
    return HistoryRow(newest.id, icon, "$who $what", place, newest.timestamp, size)
}
