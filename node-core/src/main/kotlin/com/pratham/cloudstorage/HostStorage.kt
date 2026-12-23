package com.pratham.cloudstorage

import java.io.InputStream
import java.io.OutputStream

/** One file or folder on the host's storage. Properties are read from the storage each time, so they stay current. */
interface HostNode {
    /** The storage's own address for this item. Shown in listings as `id`; never accepted back from a client. */
    val id: String
    val name: String?
    val isDirectory: Boolean
    val isFile: Boolean
    val size: Long
    val lastModified: Long
    /** The file type the storage reports, or null when it doesn't know. */
    val mimeType: String?
    fun exists(): Boolean
    fun canRead(): Boolean
    /** What is in this folder. Each item keeps the name, type, size and date it was listed with, so a walk costs one read per folder. Throws like [HostStorage.list]. */
    fun children(): List<HostNode>
    /** The direct child with exactly this name. */
    fun child(name: String): HostNode?
    fun input(): InputStream?
    /** Replaces the file's contents. */
    fun output(): OutputStream?
    fun createFolder(name: String): HostNode?
    fun createFile(mimeType: String, name: String): HostNode?
    fun renameTo(name: String): Boolean
    /** Moves this item from [parent] into [folder] without copying its contents. */
    fun moveTo(parent: HostNode, folder: HostNode): Boolean
    fun delete(): Boolean
    /** A JPEG picture of this file at most [maxPixels] on its longest side, or null when there is none to show. Never throws. */
    fun thumbnail(maxPixels: Int): ByteArray? = null
}

/** A row of a folder listing, read in one go: listing a big folder must not cost a storage call per file. */
data class HostEntry(val id: String, val name: String, val mimeType: String?, val isDirectory: Boolean, val size: Long, val lastModified: Long)

/**
 * The storage gave an answer about a folder that cannot be true, or none at all. Never treat it as an empty folder: the
 * files are most likely all there. Answered as 503 [CODE].
 */
class StorageNotAnsweringException : java.io.IOException("The storage is not answering") {
    companion object { const val CODE = "STORAGE_NOT_ANSWERING" }
}

data class HostCapacity(val totalBytes: Long, val freeBytes: Long)

/**
 * The drive or folder a node keeps online: a SAF tree on the phone, a plugged-in drive on a computer.
 * Every path handed to it has already passed [CanonicalStoragePath] and the caller's [StorageAccessPolicy] scope.
 */
interface HostStorage {
    /** Identifies the chosen drive or folder. Changing it invalidates links, uploads and Bin entries made for another one. */
    val rootId: String
    /** False once the owner chose another folder, access was withdrawn, or the drive is gone. */
    fun available(): Boolean
    /** What a signed-in person is told while [available] is false, as an error code. */
    val unavailableCode: String get() = "STORAGE_ROOT_CHANGED"
    fun root(): HostNode?
    /** The folder at [path] for [list], or null when nothing is there. */
    fun folderId(path: String): String?
    /** What is in a folder. Throws [StorageNotAnsweringException] rather than answering "empty" when that is not known to be true. */
    fun list(folderId: String): List<HostEntry>
    /** Total and free space for display. Zeros when the storage can't say. */
    fun capacity(): HostCapacity
    /** Free and total space of the file system itself, or null when unknown. */
    fun availableBytes(): Long?
    fun totalBytes(): Long?
    fun mimeTypeForExtension(extension: String): String?
    /** Whether [HostNode.thumbnail] can answer at all; the console asks for pictures only then. */
    val makesThumbnails: Boolean get() = false
}

/** The host's file search. Results are always filtered by the caller's scope. */
interface HostSearch {
    suspend fun buildIndex()
    fun startPeriodicRebuild(scope: kotlinx.coroutines.CoroutineScope)
    suspend fun refreshIfOlderThan(maxAgeMs: Long, timeoutMs: Long)
    /** A page of results and the total. Throws [SearchIndexUnavailableException] while there is no index. */
    fun search(query: SearchQuery, pathAllowed: (String) -> Boolean): Pair<List<IndexEntry>, Int>
    fun recent(limit: Int, pathAllowed: (String) -> Boolean): List<IndexEntry>
}

/** Walks exact names only, so a path can't reach outside [root]. */
fun resolveFilePath(root: HostNode, path: String): HostNode? {
    val segments = runCatching { CanonicalStoragePath.parse(path).segments }.getOrNull() ?: return null
    var current = root
    for (segment in segments) {
        if (segment == "." || segment == "..") return null
        // One lookup by name per segment. Listing the folder and asking each child its name cost thousands of
        // provider queries in a large folder: 13 s to read one photo from a 3 320-item camera roll (device run
        // 2026-12-22). The exact-name check keeps case-insensitive storage from answering for another spelling.
        current = current.child(segment)?.takeIf { it.name == segment } ?: return null
    }
    return current
}

/**
 * Walks from the supplied subtree, not the storage root: a guest path relative to Public must never restart at the
 * selected storage root.
 */
fun resolveSafePath(root: HostNode?, path: String?): HostNode? = root?.let { resolveFilePath(it, path.orEmpty()) }
