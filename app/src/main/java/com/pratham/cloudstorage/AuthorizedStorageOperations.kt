package com.pratham.cloudstorage

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream

/** Shared production copy boundary; authority is supplied by the issuing request. */
object AuthorizedStorageIo {
    fun copy(source: InputStream, sink: OutputStream, path: String, allowed: (String) -> Boolean, maxBytes: Long = Long.MAX_VALUE): Long {
        require(maxBytes >= 0)
        val buffer = ByteArray(64 * 1024)
        var copied = 0L
        while (copied < maxBytes) {
            if (!allowed(path)) throw StorageDeniedException()
            val read = source.read(buffer, 0, minOf(buffer.size.toLong(), maxBytes - copied).toInt())
            // Provider reads can block across logout/reset/root replacement.
            if (!allowed(path)) throw StorageDeniedException()
            if (read < 0) break
            sink.write(buffer, 0, read)
            copied += read
        }
        if (!allowed(path)) throw StorageDeniedException()
        return copied
    }
}

/** Generic traversal used by real SAF ZIP/mutation operations; fixtures supply only storage I/O. */
object AuthorizedStorageTree {
    fun <T> visible(root: T, basePath: CanonicalStoragePath, children: (T) -> List<T>, name: (T) -> String?, directory: (T) -> Boolean, allowed: (String) -> Boolean): List<Pair<T, CanonicalStoragePath>> {
        val result = mutableListOf<Pair<T, CanonicalStoragePath>>()
        fun walk(node: T, path: CanonicalStoragePath, depth: Int) {
            require(depth <= 64 && result.size < 100_000) { "Storage traversal limit reached" }
            if (!allowed(path.relative)) return
            result += node to path
            if (directory(node)) children(node).forEach { child ->
                val childName = name(child) ?: return@forEach
                walk(child, path.child(childName), depth + 1)
            }
        }
        walk(root, basePath, 0)
        return result
    }
    fun <T> requireComplete(root: T, basePath: CanonicalStoragePath, children: (T) -> List<T>, name: (T) -> String?, directory: (T) -> Boolean, allowed: (String) -> Boolean) {
        var count = 0
        fun walk(node: T, path: CanonicalStoragePath, depth: Int) {
            require(depth <= 64 && ++count <= 100_000) { "Storage traversal limit reached" }
            if (!allowed(path.relative)) throw StorageDeniedException()
            if (directory(node)) children(node).forEach { child -> walk(child, path.child(name(child) ?: throw StorageDeniedException()), depth + 1) }
        }
        walk(root, basePath, 0)
    }
}

/** Validate the entire archive before any destination directory/file is created. */
object AuthorizedTarArchive {
    fun validate(file: File, basePath: CanonicalStoragePath, allowed: (String) -> Boolean) {
        var entries = 0
        var bytes = 0L
        file.inputStream().buffered().use { input -> TarArchiveInputStream(input).use { tar ->
            var entry = tar.nextTarEntry
            while (entry != null) {
                require(++entries <= 10_000 && entry.size >= 0 && entry.size <= 5L * 1024 * 1024 * 1024) { "Archive limit exceeded" }
                require(entry.isDirectory || entry.isFile) { "Archive links and special entries are not permitted" }
                require(!entry.isSymbolicLink && !entry.isLink && tar.canReadEntryData(entry)) { "Unsupported archive entry" }
                val relative = CanonicalStoragePath.parse(entry.name)
                require(!entry.name.startsWith('/') && !entry.name.startsWith('\\') && relative.segments.isNotEmpty() && relative.segments.size <= 32 && entry.name.length <= 512) { "Invalid archive path" }
                val full = CanonicalStoragePath.parse(listOf(basePath.relative, relative.relative).filter { it.isNotEmpty() }.joinToString("/"))
                if (!allowed(full.relative)) throw StorageDeniedException()
                bytes = Math.addExact(bytes, entry.size)
                require(bytes <= 5L * 1024 * 1024 * 1024) { "Archive limit exceeded" }
                entry = tar.nextTarEntry
            }
        } }
    }
}

/** In-flight objects cannot be accessed merely by knowing another client's upload ID. */
/** Unknown-scope legacy events are owner-only; peer/display-name input never selects visibility. */
object ScopedEventPolicy {
    fun permits(session: SecuritySession, paths: List<String>?, roles: Set<String>): Boolean {
        if (session.role !in roles) return false
        if (session.role == "OWNER") return true
        if (paths == null) return false
        val principal = StoragePrincipal(session)
        return paths.all { principal.allows(it) }
    }
}

data class StorageWorkBinding(val sessionHash: String, val generation: String, val rootIdentity: String, val target: CanonicalStoragePath) {
    fun permits(principal: StoragePrincipal, root: String, path: CanonicalStoragePath): Boolean =
        principal.session.tokenHash == sessionHash && principal.session.generation == generation && root == rootIdentity && path == target && principal.allows(path.relative)
}
