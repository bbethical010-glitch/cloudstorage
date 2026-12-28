package com.pratham.cloudstorage

import java.io.IOException

/** Provider identity is retained alongside a canonical path; display names are never authority. */
data class NativeDocument(
    val id: String,
    val name: String,
    val directory: Boolean,
    val size: Long? = null,
    val modified: Long? = null,
    val mimeType: String = "application/octet-stream",
    val canCreate: Boolean = false,
    val canRename: Boolean = false,
    val canDelete: Boolean = false,
    val canMove: Boolean = false
)

data class NativeFileEntry(val path: CanonicalStoragePath, val document: NativeDocument)
data class NativeFolder(val path: CanonicalStoragePath, val document: NativeDocument, val entries: List<NativeFileEntry>) {
    /** This folder after a change here: without the entries at [gone], and with [added] in its place. */
    fun changed(gone: Set<String>, added: NativeFileEntry?): NativeFolder =
        if (gone.isEmpty() && added == null) this
        else copy(entries = (entries.filterNot { it.path.relative in gone || it.path == added?.path } +
            listOfNotNull(added?.takeIf { it.path.segments.dropLast(1) == path.segments })).sortedWith(ORDER))

    companion object {
        /** Folders first, then by name. */
        val ORDER = compareBy<NativeFileEntry> { !it.document.directory }.thenBy { it.document.name.lowercase() }.thenBy { it.document.name }
    }
}

/** Stable classification for truthful Android file-browser state rendering. */
enum class NativeFilesErrorKind {
    NO_STORAGE_SELECTED,
    OWNER_NOT_READY,
    ACCESS_REVOKED,
    PROVIDER_UNAVAILABLE,
    STALE_CONTEXT,
    OPERATION_FAILED,
    // Another device's files. What to say about them is in the problem's own words (OtherCloudWords).
    DEVICE_OFFLINE, DEVICE_SIGN_IN, DEVICE_NO_INTERNET, DEVICE_SERVICE_DOWN, DEVICE_DRIVE, DEVICE_REFUSED;

    /** The device itself can't be asked, so asking about another folder on it is no use either. */
    val cutOff: Boolean get() = this == DEVICE_OFFLINE || this == DEVICE_SIGN_IN || this == DEVICE_NO_INTERNET || this == DEVICE_SERVICE_DOWN || this == DEVICE_DRIVE
}

/** The files of one place, for [NativeFilesController]: this phone's folder, or another device's. Every call may block. */
interface FilesRepository {
    fun checkCurrent()
    fun list(path: CanonicalStoragePath): NativeFolder
    /** The new folder. */
    fun createFolder(parent: CanonicalStoragePath, value: String): NativeFileEntry
    /** The item under its new name. */
    fun rename(entry: NativeFileEntry, value: String): NativeFileEntry
    fun delete(entries: List<NativeFileEntry>)
    /** Into the folder [destination], under the same name. */
    fun move(entry: NativeFileEntry, destination: CanonicalStoragePath)
    /** [entry] as it is now, for one that came from Recent, a search or the favorites and not from [list]. */
    fun fresh(entry: NativeFileEntry): NativeFileEntry = entry
}

/** Only Android provider I/O is abstracted. Authorization, traversal and verification live below. */
interface NativeDocuments {
    fun root(): NativeDocument
    fun children(directory: NativeDocument): List<NativeDocument>
    fun createDirectory(parent: NativeDocument, name: String): NativeDocument
    fun rename(document: NativeDocument, name: String): NativeDocument
    fun delete(document: NativeDocument)
    /** [document] out of the folder [from] and into [to]; gives it back as it is there. */
    fun move(document: NativeDocument, from: NativeDocument, to: NativeDocument): NativeDocument
    fun readUri(document: NativeDocument): String
    /** [document] as it is now: one question to the provider, however large its folder is. Fails when it is gone. */
    fun reread(document: NativeDocument): NativeDocument
}

class NativeFileProblem(
    message: String,
    val kind: NativeFilesErrorKind = NativeFilesErrorKind.OPERATION_FAILED,
    cause: Throwable? = null
) : IOException(message, cause)

/** Local owner only; each instance is bound to one root/owner incarnation by [checkAccess]. */
class NativeFileRepository(
    private val documents: NativeDocuments,
    /** When given, deleting moves items to the shared Bin (kept 30 days) instead of erasing them. */
    private val moveToBin: ((CanonicalStoragePath) -> Unit)? = null,
    /** Told about every change that worked: the item as it was, and as it is now (null when it went to the Bin). */
    private val done: (action: AuditAction, old: NativeFileEntry?, new: NativeFileEntry?) -> Unit = { _, _, _ -> },
    private val checkAccess: (write: Boolean) -> Unit
) : FilesRepository {
    companion object {
        const val MAX_CHILDREN = 10_000
        const val MAX_SELECTION = 100
        private const val MAX_DEPTH = 64
    }

    /** The folders this instance has listed. */
    private val listed = java.util.concurrent.ConcurrentHashMap<String, NativeDocument>()

    override fun checkCurrent() = checkAccess(false)

    private fun allowed(path: CanonicalStoragePath) {
        if (!StorageAccessPolicy.canAccess("OWNER", "", path.relative))
            throw NativeFileProblem("This path is reserved for internal storage. No operation was started.")
    }

    private fun <T> read(block: () -> T): T {
        checkAccess(false)
        return block().also { checkAccess(false) }
    }

    private fun children(directory: NativeDocument): List<NativeDocument> = read {
        if (!directory.directory) throw NativeFileProblem("This location is not a folder. Go Up or refresh.")
        val result = documents.children(directory)
        if (result.size > MAX_CHILDREN) throw NativeFileProblem("Folder exceeds the 10,000 entry limit. Choose a smaller folder.")
        if (result.map { it.id }.distinct().size != result.size || result.map { it.name }.distinct().size != result.size)
            throw NativeFileProblem("The provider returned ambiguous entries. Refresh or choose another folder.")
        result.forEach {
            if (it.id.isBlank()) throw NativeFileProblem("The provider returned an invalid document.")
            CanonicalStoragePath.parse("").child(it.name)
        }
        result
    }

    private fun resolve(path: CanonicalStoragePath): NativeDocument {
        allowed(path)
        var current = read { documents.root() }
        val seen = mutableSetOf(current.id)
        path.segments.forEach { name ->
            current = children(current).singleOrNull { it.name == name }
                ?: throw NativeFileProblem("File or folder is no longer available. Refresh or go Up.")
            if (!seen.add(current.id)) throw NativeFileProblem("The provider returned a cyclic folder hierarchy.")
        }
        return current
    }

    /**
     * The folder at [path]. One listed here before is asked about alone: finding it from the top reads every folder on
     * the way, which takes seconds when one of them holds thousands of files.
     */
    private fun folder(path: CanonicalStoragePath): NativeDocument {
        allowed(path)
        val known = listed[path.relative] ?: return resolve(path)
        val now = try { read { documents.reread(known) } } catch (error: java.io.IOException) { null } catch (error: IllegalArgumentException) { null }
        return now?.takeIf { it.id == known.id && it.name == known.name && it.directory } ?: resolve(path)
    }

    override fun list(path: CanonicalStoragePath): NativeFolder {
        val directory = resolve(path)
        val entries = children(directory).map { NativeFileEntry(path.child(it.name), it) }
            .filter { StorageAccessPolicy.canAccess("OWNER", "", it.path.relative) }
            // SecureVault is turned off for now (2026-12-22): a SecureVault folder an older app made stays on the drive,
            // untouched, but is not listed. Its guards (VaultPathPolicy) still apply if it is reached directly.
            .filterNot { it.document.directory && it.path.relative == VaultPathPolicy.VAULT_FOLDER }
            .sortedWith(NativeFolder.ORDER)
        checkAccess(false)
        listed[path.relative] = directory
        return NativeFolder(path, directory, entries)
    }

    /** [entry] as it is now, found in [siblings]: its folder, freshly read. */
    private fun current(entry: NativeFileEntry, siblings: List<NativeDocument>): NativeDocument {
        allowed(entry.path)
        val actual = siblings.singleOrNull { it.name == entry.path.segments.last() }
            ?: throw NativeFileProblem("File or folder is no longer available. Refresh or go Up.")
        if (actual != entry.document) throw NativeFileProblem("The selected item changed. Refresh and select it again.")
        return actual
    }

    private fun parent(entry: NativeFileEntry): CanonicalStoragePath {
        if (entry.path.segments.isEmpty()) throw NativeFileProblem("The selected root cannot be renamed or deleted.")
        return CanonicalStoragePath.parse(entry.path.segments.dropLast(1).joinToString("/"))
    }

    private fun name(parent: CanonicalStoragePath, value: String): CanonicalStoragePath {
        if (value.isBlank() || value != value.trim() || value.toByteArray(Charsets.UTF_8).size > 255)
            throw NativeFileProblem("Use a name of 1–255 UTF-8 bytes without surrounding spaces.")
        val destination = try { parent.child(value) } catch (_: IllegalArgumentException) {
            throw NativeFileProblem("Names cannot contain path separators, control characters, . or ...")
        }
        allowed(destination)
        return destination
    }

    /** Once sent to a provider, a mutation exception has an unknown/partial outcome; never retry. */
    private fun <T> mutate(block: () -> T): T {
        checkAccess(true)
        return try {
            block().also { checkAccess(true) }
        } catch (error: Exception) {
            throw NativeFileProblem("The provider did not confirm the operation. It may have changed files; refresh the original folder before retrying.", cause = error)
        }
    }

    /** The new folder. */
    override fun createFolder(parent: CanonicalStoragePath, value: String): NativeFileEntry {
        val path = name(parent, value)
        val directory = folder(parent)
        if (!directory.canCreate) throw NativeFileProblem("This provider does not allow creating folders here.")
        if (children(directory).any { it.name == value }) throw NativeFileProblem("A file or folder with that name already exists.")
        return mutate {
            val created = documents.createDirectory(directory, value)
            if (created.name != value || !created.directory || documents.reread(created).id != created.id)
                throw NativeFileProblem("The provider changed the folder name or could not verify creation.")
            NativeFileEntry(path, created)
        }.also { done(AuditAction.FOLDER_CREATE, null, it) }
    }

    /** Preflight the whole subtree so internal/auth/staging files cannot be mutated indirectly. */
    private fun tree(entry: NativeFileEntry, seen: MutableSet<String>, out: MutableList<NativeFileEntry>, depth: Int = 0) {
        allowed(entry.path)
        if (depth > MAX_DEPTH || out.size >= MAX_CHILDREN || !seen.add(entry.document.id))
            throw NativeFileProblem("Folder operation exceeds the tree limit or contains a cycle. Manage a smaller selection.")
        out += entry
        if (entry.document.directory) children(entry.document).forEach {
            tree(NativeFileEntry(entry.path.child(it.name), it), seen, out, depth + 1)
        }
    }

    /** The item under its new name. */
    override fun rename(entry: NativeFileEntry, value: String): NativeFileEntry {
        val parent = parent(entry)
        val destination = name(parent, value)
        val siblings = children(folder(parent))
        val actual = current(entry, siblings)
        if (!actual.canRename) throw NativeFileProblem("The provider does not support renaming this item.")
        if (value == actual.name) return entry
        if (siblings.any { it.name == value }) throw NativeFileProblem("A file or folder with that name already exists.")
        tree(entry, mutableSetOf(), mutableListOf())
        if (read { documents.reread(actual) } != actual) throw NativeFileProblem("The selected item changed. Refresh and select it again.")
        return mutate {
            val renamed = documents.rename(actual, value)
            if (renamed.name != value || documents.reread(renamed).id != renamed.id)
                throw NativeFileProblem("The provider did not confirm the requested name.")
            NativeFileEntry(destination, renamed)
        }.also { done(AuditAction.FILE_RENAME, entry, it) }
    }

    override fun move(entry: NativeFileEntry, destination: CanonicalStoragePath) {
        val from = parent(entry)
        if (destination == from) throw NativeFileProblem("It is already in this folder.")
        if (destination.isWithin(entry.path)) throw NativeFileProblem("A folder can't be moved into itself.")
        if (VaultPathPolicy.isInVault(destination) || VaultPathPolicy.isInVault(entry.path)) throw NativeFileProblem(VaultPathPolicy.NATIVE_WRITE_MESSAGE)
        val target = name(destination, entry.document.name)
        val source = folder(from)
        val actual = current(entry, children(source))
        if (!actual.canMove) throw NativeFileProblem("This drive can't move files from one folder to another.")
        val into = folder(destination)
        if (children(into).any { it.name == actual.name }) throw NativeFileProblem("That folder already has something called “${actual.name}”.")
        tree(entry, mutableSetOf(), mutableListOf())
        if (read { documents.reread(actual) } != actual) throw NativeFileProblem("The selected item changed. Refresh and select it again.")
        val moved = mutate {
            documents.move(actual, source, into).also {
                if (it.name != actual.name || it.directory != actual.directory) throw NativeFileProblem("The provider did not confirm the move.")
            }
        }
        done(AuditAction.FILE_MOVE, entry, NativeFileEntry(target, moved))
    }

    /** Asked about by its own address first; found from the top when that no longer answers (a folder above it was renamed, say). */
    override fun fresh(entry: NativeFileEntry): NativeFileEntry {
        allowed(entry.path)
        val now = try { read { documents.reread(entry.document) } } catch (error: java.io.IOException) { null } catch (error: IllegalArgumentException) { null }
        return NativeFileEntry(entry.path, now?.takeIf { it.name == entry.path.segments.last() } ?: resolve(entry.path))
    }

    override fun delete(entries: List<NativeFileEntry>) {
        if (entries.isEmpty() || entries.size > MAX_SELECTION) throw NativeFileProblem("Select 1–100 items to delete.")
        moveToBin?.let { bin -> moveSelectionToBin(entries, bin); return }
        val plan = mutableListOf<NativeFileEntry>()
        val seen = mutableSetOf<String>()
        entries.groupBy(::parent).forEach { (parent, inside) ->
            val siblings = children(folder(parent))
            inside.forEach { current(it, siblings); tree(it, seen, plan) }
        }
        if (plan.any { !it.document.canDelete }) throw NativeFileProblem("The provider does not support deleting every selected item.")
        var confirmed = 0
        try {
            // Leaves first; never issue a recursive provider delete on an unchecked/new child.
            for (entry in plan.asReversed()) {
                val actual = resolve(entry.path)
                // Directory timestamps change as their children are removed. Identity must not.
                if (actual.id != entry.document.id || actual.directory != entry.document.directory ||
                    (!actual.directory && actual != entry.document)) throw NativeFileProblem("Selection changed during deletion.")
                if (actual.directory && children(actual).isNotEmpty()) throw NativeFileProblem("Folder changed during deletion.")
                mutate { documents.delete(actual) }
                val parent = resolve(CanonicalStoragePath.parse(entry.path.segments.dropLast(1).joinToString("/")))
                if (children(parent).any { it.id == actual.id || it.name == actual.name })
                    throw NativeFileProblem("The provider still reports a deleted item.")
                confirmed++
            }
        } catch (error: Exception) {
            throw NativeFileProblem("Deletion stopped: $confirmed item(s) confirmed removed. Other changes may be unconfirmed. Refresh the original folder before retrying.", cause = error)
        }
    }

    /** Moves each selected item (not ones inside another selected folder) to the Bin and checks that they left their folder, reading it once before and once after. */
    private fun moveSelectionToBin(entries: List<NativeFileEntry>, bin: (CanonicalStoragePath) -> Unit) {
        val selected = entries.distinctBy { it.path }
        val tops = selected.filter { entry -> selected.none { other -> other !== entry && other.path != entry.path && entry.path.isWithin(other.path) } }
        var moved = 0
        try {
            for ((parent, inside) in tops.groupBy(::parent)) {
                val directory = folder(parent)
                val siblings = children(directory)
                val actual = inside.map { current(it, siblings) }
                if (actual.any { !it.canDelete }) throw NativeFileProblem("The provider does not support deleting this item.")
                for (entry in inside) { mutate { bin(entry.path) }; moved++ }
                val ids = actual.mapTo(HashSet()) { it.id }
                val left = children(directory).count { it.id in ids }
                if (left > 0) { moved -= left; throw NativeFileProblem("The provider still reports a deleted item.") }
                inside.forEach { done(if (it.document.directory) AuditAction.FOLDER_DELETE else AuditAction.FILE_DELETE, it, null) }
            }
        } catch (error: Exception) {
            if (error.cause is BinFullException) // [mutate] wraps what went wrong.
                throw NativeFileProblem("The Bin is full: $moved item(s) moved. Empty the Bin, then try again.", cause = error)
            throw NativeFileProblem("Moving to the Bin stopped: $moved item(s) moved. Refresh the folder before trying again.", cause = error)
        }
    }

    /** [entry] came from [list] of this same root, so asking about it alone is enough; its folder may hold thousands. */
    fun open(entry: NativeFileEntry): String {
        allowed(entry.path)
        val actual = read { documents.reread(entry.document) }
        if (actual != entry.document) throw NativeFileProblem("The selected item changed. Refresh and select it again.")
        if (actual.directory) throw NativeFileProblem("Open a folder inside the file browser.")
        return read { documents.readUri(actual) }
    }
}
