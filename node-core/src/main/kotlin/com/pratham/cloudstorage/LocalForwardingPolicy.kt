package com.pratham.cloudstorage

import java.net.URI

/** Relay/P2P forwarding may reach only declared local API routes, never arbitrary URLs. */
object LocalForwardingPolicy {
    /** Set by this device itself on what it asks its own server for the direct link: the id the transfer is listed under. Never taken from outside. */
    const val DIRECT_REQUEST = "X-Enablit-Direct"
    private val legacyUploadPath = Regex("^/api/(upload_chunk|upload_complete|folder_manifest|folder_complete|upload/archive(?:/chunk)?)(?:$|/)")

    /** Legacy upload streams must fail before buffering; only the versioned v1 caller may send bytes. */
    fun requireUploadContract(path: String) {
        if (legacyUploadPath.matches(path) || (path.startsWith("/api/uploads/") && !path.startsWith("/api/uploads/v1/"))) {
            throw IllegalArgumentException("UPLOAD_CONTRACT_V1_REQUIRED")
        }
    }

    fun uploadFile(directory: java.io.File, transferId: java.util.UUID): java.io.File =
        java.io.File.createTempFile("upload_${transferId}_", ".tar", directory)

    fun url(path: String, query: String = "", port: Int = DEFAULT_PORT): String {
        require(path.startsWith('/') && !path.startsWith("//") && '\\' !in path && '#' !in path && path.none { it.isISOControl() })
        requireUploadContract(path)
        require(query.none { it.isISOControl() } && '#' !in query && '?' !in query)
        val parsed = URI(path)
        require(parsed.scheme == null && parsed.rawAuthority == null)
        require(parsed.rawPath.startsWith("/api/") || parsed.rawPath in setOf("/audit", "/audit/export", "/analytics/summary"))
        require(parsed.rawPath.split('/').none { it == "." || it == ".." })
        require(parsed.rawQuery == null || query.isEmpty()) { "Ambiguous query" }
        val suffix = if (query.isEmpty()) "" else "?$query"
        return "http://127.0.0.1:$port$path$suffix"
    }
    fun sessionToken(headers: Map<String, String>): String? {
        val safe = headers(headers)
        val bearer = safe.entries.firstOrNull { it.key.equals("Authorization", true) }?.value?.let {
            if (!it.startsWith("Bearer ", true)) return null
            it.substring(7).trim()
        }
        val session = safe.entries.firstOrNull { it.key.equals("X-Session-Token", true) }?.value
        if (bearer != null && session != null && bearer != session) return null
        return (bearer ?: session)?.takeIf { it.isNotBlank() }
    }
    fun headers(headers: Map<String, String>): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val seen = mutableSetOf<String>()
        for ((key, value) in headers) {
            require(key.matches(Regex("[A-Za-z0-9!#$%&'*+.^_`|~-]+")) && value.none { it == '\r' || it == '\n' || it == '\u0000' })
            val normalized = key.lowercase(java.util.Locale.ROOT)
            require(seen.add(normalized)) { "Ambiguous forwarding header" }
            if (normalized !in setOf("host", "content-length", "connection", "transfer-encoding", "upgrade", "keep-alive", "proxy-authorization", "proxy-authenticate", "te", "trailer", "x-node-id", "x-peer-id", "x-actor-name", DIRECT_REQUEST.lowercase(java.util.Locale.ROOT))) result[key] = value
        }
        return result
    }
}

data class DownloadControlBinding(val browserId: String, val path: String, val headers: Map<String, String>) {
    fun permits(browser: String, requestPath: String): Boolean = browser == browserId && path == requestPath
}
