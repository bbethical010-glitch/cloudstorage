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
    val canDelete: Boolean = false
)

data class NativeFileEntry(val path: CanonicalStoragePath, val document: NativeDocument)
data class NativeFolder(val path: CanonicalStoragePath, val document: NativeDocument, val entries: List<NativeFileEntry>)

/** Stable classification for truthful Android file-browser state rendering. */
enum class NativeFilesErrorKind {
    NO_STORAGE_SELECTED,
    OWNER_NOT_READY,
    ACCESS_REVOKED,
    PROVIDER_UNAVAILABLE,
    STALE_CONTEXT,
    OPERATION_FAILED
}

/** Only Android provider I/O is abstracted. Authorization, traversal and verification live below. */
interface NativeDocuments {
    fun root(): NativeDocument
    fun children(directory: NativeDocument): List<NativeDocument>
    fun createDirectory(parent: NativeDocument, name: String): NativeDocument
    fun rename(document: NativeDocument, name: String): NativeDocument
    fun delete(document: NativeDocument)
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
    private val checkAccess: (write: Boolean) -> Unit
) {
    companion object {
        const val MAX_CHILDREN = 10_000
        const val MAX_SELECTION = 100
        private const val MAX_DEPTH = 64
    }

    fun checkCurrent() = checkAccess(false)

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

    fun list(path: CanonicalStoragePath): NativeFolder {
        val directory = resolve(path)
        val entries = children(directory).map { NativeFileEntry(path.child(it.name), it) }
            .filter { StorageAccessPolicy.canAccess("OWNER", "", it.path.relative) }
            // SecureVault is turned off for now (2026-12-22): a SecureVault folder an older app made stays on the drive,
            // untouched, but is not listed. Its guards (VaultPathPolicy) still apply if it is reached directly.
            .filterNot { it.document.directory && it.path.relative == VaultPathPolicy.VAULT_FOLDER }
            .sortedWith(compareBy<NativeFileEntry> { !it.document.directory }.thenBy { it.document.name.lowercase() }.thenBy { it.document.name })
        checkAccess(false)
        return NativeFolder(path, directory, entries)
    }

    private fun current(entry: NativeFileEntry): NativeDocument {
        if (entry.path.segments.isEmpty()) throw NativeFileProblem("The selected root cannot be renamed or deleted.")
        val actual = resolve(entry.path)
        if (actual != entry.document) throw NativeFileProblem("The selected item changed. Refresh and select it again.")
        return actual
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

    fun createFolder(parent: CanonicalStoragePath, value: String) {
        val path = name(parent, value)
        val directory = resolve(parent)
        if (!directory.canCreate) throw NativeFileProblem("This provider does not allow creating folders here.")
        if (children(directory).any { it.name == value }) throw NativeFileProblem("A file or folder with that name already exists.")
        mutate {
            val created = documents.createDirectory(directory, value)
            if (created.name != value || !created.directory || resolve(path).id != created.id)
                throw NativeFileProblem("The provider changed the folder name or could not verify creation.")
        }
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

    fun rename(entry: NativeFileEntry, value: String) {
        val parent = CanonicalStoragePath.parse(entry.path.segments.dropLast(1).joinToString("/"))
        val destination = name(parent, value)
        val actual = current(entry)
        if (!actual.canRename) throw NativeFileProblem("The provider does not support renaming this item.")
        if (value == actual.name) return
        tree(entry, mutableSetOf(), mutableListOf())
        val directory = resolve(parent)
        if (children(directory).any { it.name == value }) throw NativeFileProblem("A file or folder with that name already exists.")
        current(entry)
        mutate {
            val renamed = documents.rename(actual, value)
            if (renamed.name != value || resolve(destination).id != renamed.id)
                throw NativeFileProblem("The provider did not confirm the requested name.")
        }
    }

    fun delete(entries: List<NativeFileEntry>) {
        if (entries.isEmpty() || entries.size > MAX_SELECTION) throw NativeFileProblem("Select 1–100 items to delete.")
        moveToBin?.let { bin -> moveSelectionToBin(entries, bin); return }
        val plan = mutableListOf<NativeFileEntry>()
        val seen = mutableSetOf<String>()
        entries.forEach { current(it); tree(it, seen, plan) }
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

    /** Moves each selected item (not ones inside another selected folder) to the Bin and checks it left its folder. */
    private fun moveSelectionToBin(entries: List<NativeFileEntry>, bin: (CanonicalStoragePath) -> Unit) {
        val selected = entries.distinctBy { it.path }
        val tops = selected.filter { entry -> selected.none { other -> other !== entry && other.path != entry.path && entry.path.isWithin(other.path) } }
        var moved = 0
        try {
            for (entry in tops) {
                val actual = current(entry)
                if (!actual.canDelete) throw NativeFileProblem("The provider does not support deleting this item.")
                mutate { bin(entry.path) }
                val parent = resolve(CanonicalStoragePath.parse(entry.path.segments.dropLast(1).joinToString("/")))
                if (children(parent).any { it.id == actual.id }) throw NativeFileProblem("The provider still reports a deleted item.")
                moved++
            }
        } catch (error: Exception) {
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
