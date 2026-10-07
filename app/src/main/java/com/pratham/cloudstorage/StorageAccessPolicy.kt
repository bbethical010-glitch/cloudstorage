package com.pratham.cloudstorage

import java.security.MessageDigest
import java.util.Locale

/** Storage-relative identity. Never URL-decode again after Ktor parsed the request. */
data class CanonicalStoragePath private constructor(val segments: List<String>) {
    val relative: String get() = segments.joinToString("/")
    fun isWithin(parent: CanonicalStoragePath): Boolean =
        segments.size >= parent.segments.size && segments.take(parent.segments.size) == parent.segments

    fun child(name: String): CanonicalStoragePath {
        require(name.isNotBlank() && '/' !in name && '\\' !in name && name != "." && name != "..") { "Invalid child name" }
        return parse(if (relative.isEmpty()) name else "$relative/$name")
    }

    companion object {
        fun parse(raw: String): CanonicalStoragePath {
            require(raw.length <= 4096 && raw.none { it.isISOControl() }) { "Invalid storage path" }
            val normalized = raw.replace('\\', '/')
            require(!Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(normalized.trimStart('/'))) { "External paths are not storage-relative" }
            val parts = normalized.split('/').filter { it.isNotEmpty() && it != "." }
            require(parts.none { it == ".." }) { "Path traversal is not allowed" }
            return CanonicalStoragePath(parts)
        }
    }
}

/** Fail-closed scope policy shared by handlers and SAF resolution. */
object StorageAccessPolicy {
    private val roles = setOf("VIEWER", "EDITOR", "MANAGER", "OWNER")
    private val reserved = setOf(".trash", ".vaultcryptosettings", ".profiles", ".nodeauthsettings")

    fun canAccess(role: String, profileId: String, path: String): Boolean = runCatching {
        if (role !in roles) return false
        val canonical = CanonicalStoragePath.parse(path)
        if (canonical.segments.any { it.lowercase(Locale.ROOT) in reserved || it.startsWith(".partial_", ignoreCase = true) }) return false
        if (role == "OWNER") return true
        canonical.segments.withIndex().all { (index, segment) ->
            segment.lowercase(Locale.ROOT) !in setOf("private", "workspace") ||
                (profileId.isNotBlank() && canonical.segments.getOrNull(index + 1) == profileId)
        }
    }.getOrDefault(false)

    /** Until S15 wires persistent profiles, never trust a client-chosen display name as identity.
     * Session-scoped workspace IDs survive reconnect/restart but not a new session. OWNER retains
     * access to legacy files; no automatic migration/claim of display-name workspaces is allowed.
     */
    fun profileId(session: SecuritySession): String = profileId(session.tokenHash)

    fun profileId(tokenHash: String): String = "session_" + MessageDigest.getInstance("SHA-256")
        .digest(tokenHash.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
