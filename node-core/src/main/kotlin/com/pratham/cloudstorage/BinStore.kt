package com.pratham.cloudstorage

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/** One deleted item waiting in the Bin. [originalPath] is canonical and storage-relative. */
data class BinEntry(
    val id: String,
    val name: String,
    val originalPath: String,
    val isDirectory: Boolean,
    val size: Long,
    val deletedAt: Long,
    /** Profile of the person who deleted it; null when unknown (the owner then sees it). */
    val deletedBy: String?,
    val deletedByName: String?,
    /** Identifies the storage folder the item came from, so a changed folder never shows another folder's Bin. */
    val rootKey: String,
)

/**
 * The storage moves behind the Bin. Bin items live at `.trash/<id>/<name>`: `.trash` is reserved by
 * [StorageAccessPolicy], so no ordinary file route can reach it. Implemented over SAF by [SafBinStorage].
 */
interface BinStorage {
    data class Item(val name: String, val isDirectory: Boolean, val size: Long)
    /** The item at [path], or null when it does not exist. */
    fun item(path: CanonicalStoragePath): Item?
    /** Moves the item at [path] into `.trash/<id>/`. False only when it surely did not move; an unknown outcome is thrown. */
    fun moveIntoBin(path: CanonicalStoragePath, id: String): Boolean
    /** Names in the folder at [parent], or null when that folder does not exist. */
    fun childNames(parent: CanonicalStoragePath): Set<String>?
    /** Moves `.trash/<id>/<name>` into [parent] (created if missing) as [newName]. False when nothing moved. */
    fun restore(id: String, name: String, parent: CanonicalStoragePath, newName: String): Boolean
    /** Erases `.trash/<id>` and everything in it. True when it is gone (or was already). */
    fun erase(id: String): Boolean
    /** Item folders in `.trash` with their last-modified time, for clean-up of folders the index lost. */
    fun binFolders(): List<Pair<String, Long>>
}

class BinItemNotFoundException : NoSuchElementException("Not in the Bin")
open class BinUnavailableException(message: String = "The storage could not move the item to the Bin", val code: String = "BIN_UNAVAILABLE") : IllegalStateException(message)
class BinFullException : BinUnavailableException("The Bin is full", "BIN_FULL")

/**
 * The Bin (owner decisions, 2026-12-15): every delete moves items here; they stay [RETENTION_MS] (30 days) and are
 * then erased; the owner sees and manages everything, other people only what they deleted themselves within the
 * folders they may use. The index is a small JSON file in the app's private storage, written atomically.
 */
class BinStore(
    private val indexFile: File,
    private val storage: BinStorage,
    private val rootKey: () -> String,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val gson = Gson()
    private val lock: Any = locks.getOrPut(indexFile.absolutePath) { Any() }

    /**
     * Everything in the Bin for the current storage folder, newest first. Read without the lock: a large move holds it
     * for a long time, and the index file is replaced in one step. Of several deleted in the same moment, the last comes first.
     */
    fun entries(): List<BinEntry> = read().filter { it.rootKey == rootKey() && it.id !in moving }.asReversed().sortedByDescending { it.deletedAt }

    /** What [principal] may see: everything for the owner, otherwise only their own deletions inside their scope. */
    fun visibleTo(principal: StoragePrincipal): List<BinEntry> = entries().filter { canManage(it, principal) }

    fun canManage(entry: BinEntry, principal: StoragePrincipal): Boolean =
        principal.session.role == "OWNER" ||
            (VaultRole.fromName(principal.session.role).has(VaultPermission.DELETE) &&
                entry.deletedBy == principal.profileId && principal.allows(entry.originalPath))

    fun expiresAt(entry: BinEntry): Long = entry.deletedAt + RETENTION_MS

    /**
     * Moves the item at [path] to the Bin. Throws [BinItemNotFoundException] or [BinUnavailableException].
     *
     * It is written down before it moves. The other way round, a full Bin, full storage or a phone that switched off in
     * between left the item in no folder and on no list. Now the worst is an entry for an item that is still in its place.
     */
    fun moveToBin(path: String, deletedBy: String?, deletedByName: String?): BinEntry = synchronized(lock) {
        val canonical = CanonicalStoragePath.parse(path)
        require(canonical.segments.isNotEmpty()) { "The main folder cannot be deleted" }
        require(!isBinPath(canonical)) { "Items already in the Bin are erased, not deleted again" }
        val item = storage.item(canonical) ?: throw BinItemNotFoundException()
        val id = newId()
        val entry = BinEntry(id, item.name, canonical.relative, item.isDirectory, item.size, clock(), deletedBy, deletedByName, rootKey())
        val before = read()
        if (before.size >= MAX_ENTRIES) throw BinFullException()
        moving += id // Not listed until it is there.
        try {
            write(before + entry)
            // If this throws, nobody knows whether it moved, so the entry stays.
            if (!storage.moveIntoBin(canonical, id)) {
                try { write(before) } catch (failure: Exception) { NodeLog.w("Bin", "An entry for an item that never moved stays (${failure::class.simpleName})") }
                throw BinUnavailableException()
            }
        } finally { moving -= id }
        entry
    }

    /** Puts the item back where it was (recreating missing folders). A clashing name gets " (restored)" added. */
    fun restore(id: String, principal: StoragePrincipal): String = synchronized(lock) {
        val entry = read().firstOrNull { it.id == id && it.rootKey == rootKey() && canManage(it, principal) } ?: throw BinItemNotFoundException()
        val original = CanonicalStoragePath.parse(entry.originalPath)
        val parent = CanonicalStoragePath.parse(original.segments.dropLast(1).joinToString("/"))
        val target = uniqueName(entry.name, storage.childNames(parent).orEmpty())
        val restoredPath = parent.child(target)
        principal.requirePath(restoredPath.relative)
        if (!storage.restore(entry.id, entry.name, parent, target)) throw BinUnavailableException()
        // The item is back whatever happens to its now-empty folder: a drive pulled out here must not leave it listed.
        try { storage.erase(entry.id) } catch (_: StorageNotAnsweringException) { }
        write(read().filterNot { it.id == id })
        restoredPath.relative
    }

    /** Erases one item for good. */
    fun erase(id: String, principal: StoragePrincipal) = synchronized(lock) {
        val entry = read().firstOrNull { it.id == id && it.rootKey == rootKey() && canManage(it, principal) } ?: throw BinItemNotFoundException()
        if (!storage.erase(entry.id)) throw BinUnavailableException()
        write(read().filterNot { it.id == id })
    }

    /** Erases everything [principal] may manage. Returns how many items were erased. */
    fun empty(principal: StoragePrincipal): Int = synchronized(lock) {
        val mine = read().filter { it.rootKey == rootKey() && canManage(it, principal) }
        val erased = mine.filter { storage.erase(it.id) }.map { it.id }.toSet()
        write(read().filterNot { it.id in erased })
        erased.size
    }

    /**
     * Erases items older than 30 days, and item folders the index no longer knows about (for example after a crash
     * between the move and the index write) once they are as old. Only folders named like Bin ids are touched:
     * anything else in `.trash` (such as older app versions' bulk deletes) is left alone.
     */
    fun purgeExpired(): Int = synchronized(lock) {
        val now = clock()
        val all = read()
        val expired = all.filter { it.rootKey == rootKey() && now - it.deletedAt >= RETENTION_MS }.filter { storage.erase(it.id) }.map { it.id }.toSet()
        val known = all.map { it.id }.toSet()
        // Saved before the drive is asked for its folders, which may fail: the index must not keep what is already erased.
        if (expired.isNotEmpty()) write(all.filterNot { it.id in expired })
        val orphans = storage.binFolders().filter { (id, modified) -> ID.matches(id) && id !in known && now - modified >= RETENTION_MS }
            .count { (id, _) -> storage.erase(id) }
        expired.size + orphans
    }

    private fun read(): List<BinEntry> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            gson.fromJson<List<BinEntry>>(indexFile.readText(), object : TypeToken<List<BinEntry>>() {}.type).orEmpty()
                .filter { ID.matches(it.id) && it.name.isNotBlank() }
        }.getOrElse { throw java.io.IOException("The Bin index is damaged") }
    }

    private fun write(entries: List<BinEntry>) {
        indexFile.parentFile?.mkdirs()
        val temporary = File(indexFile.parentFile, indexFile.name + ".tmp")
        // On the disk before it replaces the old list: a phone that switches off must not come back with an empty one.
        FileOutputStream(temporary).use { it.write(gson.toJson(entries).toByteArray(Charsets.UTF_8)); it.fd.sync() }
        Files.move(temporary.toPath(), indexFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    companion object {
        const val RETENTION_MS = 30L * 24 * 60 * 60 * 1000
        const val BIN_FOLDER = ".trash"
        const val MAX_ENTRIES = 10_000
        val ID = Regex("^[a-f0-9]{32}$")
        private val locks = ConcurrentHashMap<String, Any>()
        private val random = SecureRandom()
        /** Items on their way into the Bin right now. */
        private val moving: MutableSet<String> = ConcurrentHashMap.newKeySet()

        fun isBinPath(path: CanonicalStoragePath) = path.segments.firstOrNull()?.lowercase(java.util.Locale.ROOT) == BIN_FOLDER

        private fun newId(): String = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }

        /** "photo.jpg" → "photo (restored).jpg", then "photo (restored 2).jpg", … when the name is taken. */
        fun uniqueName(name: String, taken: Set<String>): String {
            if (name !in taken) return name
            val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
            val base = name.substring(0, dot); val extension = name.substring(dot)
            var attempt = 1
            while (true) {
                val candidate = if (attempt == 1) "$base (restored)$extension" else "$base (restored $attempt)$extension"
                if (candidate !in taken) return candidate
                attempt++
            }
        }
    }
}
