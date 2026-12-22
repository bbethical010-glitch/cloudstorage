package com.pratham.cloudstorage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile

/** Uses the same selected-root traversal and hidden staged uploads as protected sharing. */
class SafOfflineStorage(private val context: Context, private val rootUri: Uri) : OfflineStorage {
    private val storage = SafShareStorage(context, rootUri)
    override fun entry(path: CanonicalStoragePath) = storage.entry(path)
    override fun children(path: CanonicalStoragePath) = storage.children(path)
    override fun input(path: CanonicalStoragePath) = storage.input(path)
    override fun stage(parent: CanonicalStoragePath, name: String) = storage.stage(parent, name)
    override fun discardStaged(identity: String, target: CanonicalStoragePath): Boolean {
        if (storage.entry(target) != null) return false
        val document = DocumentFile.fromSingleUri(context, Uri.parse(identity)) ?: return false
        return !document.isDirectory && document.delete()
    }
    override fun mkdir(path: CanonicalStoragePath): Boolean = mkdir(path) {}
    override fun mkdir(path: CanonicalStoragePath, beforeMutation: () -> Unit): Boolean {
        beforeMutation()
        require(path.segments.isNotEmpty())
        val parent = CanonicalStoragePath.parse(path.segments.dropLast(1).joinToString("/"))
        val directory = storage.resolve(parent) ?: return false
        if (!directory.isDirectory || SafChildren.find(context, directory, path.segments.last()) != null) return false
        beforeMutation()
        val created = directory.createDirectory(path.segments.last()) ?: return false
        if (created.name != path.segments.last()) { created.delete(); return false }
        return true
    }
    override fun rename(source: CanonicalStoragePath, destination: CanonicalStoragePath): Boolean = rename(source, destination) {}
    override fun rename(source: CanonicalStoragePath, destination: CanonicalStoragePath, beforeMutation: () -> Unit): Boolean {
        beforeMutation()
        if (storage.entry(destination) != null || source.segments.dropLast(1) != destination.segments.dropLast(1)) return false
        val original = storage.resolve(source) ?: return false
        val identity = original.uri
        beforeMutation()
        // Re-resolve after validation so a replaced provider document cannot be renamed.
        if (storage.resolve(source)?.uri != identity || storage.entry(destination) != null) throw OfflineConflict()
        beforeMutation()
        return original.renameTo(destination.segments.last()) && original.name == destination.segments.last() && storage.resolve(destination)?.uri == original.uri
    }
    override fun delete(path: CanonicalStoragePath): Boolean = delete(path) {}
    override fun delete(path: CanonicalStoragePath, beforeMutation: () -> Unit): Boolean {
        beforeMutation()
        val original = storage.resolve(path) ?: return false
        val identity = original.uri
        beforeMutation()
        if (storage.resolve(path)?.uri != identity) throw OfflineConflict()
        beforeMutation()
        return original.delete()
    }
    /** Replayed offline deletes move to the Bin (kept 30 days) like every other delete, under the person who queued them. */
    override fun delete(path: CanonicalStoragePath, beforeMutation: () -> Unit, principal: StoragePrincipal?): Boolean {
        beforeMutation()
        val original = storage.resolve(path) ?: return false
        val identity = original.uri
        beforeMutation()
        if (storage.resolve(path)?.uri != identity) throw OfflineConflict()
        beforeMutation()
        return try {
            NodeBin.store(context, rootUri).moveToBin(path.relative, principal?.profileId, principal?.session?.displayName)
            true
        } catch (_: BinUnavailableException) { false } catch (_: BinItemNotFoundException) { false }
    }
}
