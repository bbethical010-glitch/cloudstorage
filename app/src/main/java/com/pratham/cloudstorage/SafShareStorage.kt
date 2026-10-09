package com.pratham.cloudstorage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.IOException
import java.net.URI
import java.util.UUID

/** Exact-segment traversal inside the persisted selected SAF tree; never accepts a client document URI. */
class SafShareStorage(private val context: Context, private val rootUri: Uri) : ShareStorage {
    internal fun resolve(path: CanonicalStoragePath): DocumentFile? {
        var doc = DocumentFile.fromTreeUri(context, rootUri) ?: return null
        for (segment in path.segments) doc = doc.listFiles().firstOrNull { it.name == segment } ?: return null
        return doc
    }
    private fun metadata(file: DocumentFile, path: CanonicalStoragePath) = ShareStorage.Entry(file.name ?: "Storage", path.relative, file.isDirectory, file.length(), file.lastModified(), file.uri.toString())
    override fun entry(path: CanonicalStoragePath): ShareStorage.Entry? = resolve(path)?.let { metadata(it, path) }
    override fun children(path: CanonicalStoragePath): List<ShareStorage.Entry> = resolve(path)?.listFiles()?.mapNotNull { file ->
        file.name?.let { metadata(file, path.child(it)) }
    }.orEmpty()
    override fun input(path: CanonicalStoragePath) = resolve(path)?.let { if (it.isFile) context.contentResolver.openInputStream(it.uri) else null }
    override fun stage(parent: CanonicalStoragePath, name: String): ShareStorage.PendingUpload? {
        parent.child(name) // Require exactly one safe child.
        val directory = resolve(parent) ?: return null
        if (!directory.isDirectory || directory.findFile(name) != null) return null
        val temporary = directory.createFile("application/octet-stream", ".partial_share_${UUID.randomUUID()}") ?: return null
        val output = context.contentResolver.openOutputStream(temporary.uri, "w") ?: run { temporary.delete(); throw IOException("Cannot open staged share file") }
        return object : ShareStorage.PendingUpload {
            override val identity: String get() = temporary.uri.toString()
            private var published = false
            override val output = output
            override fun input() = context.contentResolver.openInputStream(temporary.uri)
            override fun commit(): Boolean = commit { true }
            override fun commit(allowed: () -> Boolean): Boolean = synchronized(directory.uri.toString().intern()) {
                if (!allowed()) throw StorageDeniedException()
                if (directory.findFile(name) != null) return false
                if (!allowed()) throw StorageDeniedException() // Lookup itself may block or lose authority.
                if (!temporary.renameTo(name)) return false
                published = true
                // A post-publication denial is unknown/completed effect, never confirmed cancellation.
                try { if (!allowed()) throw IOException("Publication requires review") }
                catch (_: Exception) { throw IOException("Publication requires review") }
                temporary.name == name && directory.findFile(name)?.uri == temporary.uri
            }
            override fun abort() {
                runCatching { output.close() }
                if (!published && !temporary.delete()) throw IOException("Staged cleanup unconfirmed")
            }
        }
    }
}

/** Forwarded Host/Referer are not URL authority. Allow only configured or explicit loopback origins. */
fun trustedShareOrigin(requestOrigin: String?, configuredRelay: String): String {
    fun origin(raw: String): String {
        val uri = URI(raw)
        require(uri.userInfo == null && uri.host != null && uri.fragment == null && uri.query == null)
        require(uri.scheme == "https" || (uri.scheme == "http" && uri.host in setOf("127.0.0.1", "localhost", "::1")))
        return "${uri.scheme}://${uri.rawAuthority}"
    }
    val configured = origin(configuredRelay)
    val selected = requestOrigin?.let { runCatching { origin(it) }.getOrNull() }
    if (selected != null) {
        val host = URI(selected).host
        if (selected == configured || host in setOf("127.0.0.1", "localhost", "::1")) return selected
    }
    return configured
}
