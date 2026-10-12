package com.pratham.cloudstorage

/**
 * Represents a file or directory on a remote node.
 */
data class RemoteFile(
    val id: String,
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long = 0,
    val lastModified: Long = 0,
    val mimeType: String? = null
)

/**
 * Status of a connection to a remote node.
 */
enum class RemoteConnectionStatus {
    IDLE,
    CONNECTING,
    AUTHENTICATING,
    CONNECTED,
    DISCONNECTED,
    ERROR
}

class RemoteClientConfig(
    val nodeId: String,
    val relayBaseUrl: String,
    val username: String,
    val password: String
)

object RemoteClientContract {
    fun create(
        nodeId: String,
        relayBaseUrl: String,
        username: String,
        password: String
    ): RemoteClientConfig {
        val normalizedNodeId = normalizeNodeId(nodeId)
            ?: throw IllegalArgumentException("A 64-character node identity is required")
        val normalizedRelay = normalizeRelayBaseUrl(relayBaseUrl)
        require(isAllowedRelayBaseUrl(normalizedRelay)) {
            "Relay endpoint must use HTTPS, or HTTP on a local development host"
        }
        require(username.trim().isNotEmpty()) { "Username is required" }
        require(password.isNotEmpty()) { "Password is required" }
        return RemoteClientConfig(
            nodeId = normalizedNodeId,
            relayBaseUrl = normalizedRelay,
            username = username.trim(),
            password = password
        )
    }
}

data class RemoteClientSnapshot(
    val status: RemoteConnectionStatus = RemoteConnectionStatus.IDLE,
    val error: String? = null,
    val files: List<RemoteFile> = emptyList(),
    val currentPath: String = "",
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val downloads: List<CompletedDownload> = emptyList()
)

/**
 * Sort modes for file listing.
 */
enum class SortMode {
    NAME_ASC,
    NAME_DESC,
    SIZE_ASC,
    SIZE_DESC,
    DATE_DESC
}

/**
 * Remote node storage statistics.
 */
data class StorageStats(
    val total: Long = 0,
    val used: Long = 0,
    val free: Long = 0
)

/**
 * Represents a completed download from a remote vault.
 */
data class CompletedDownload(
    val requestId: String,
    val name: String,
    val remotePath: String,
    val localFile: java.io.File,
    val size: Long,
    val timestamp: Long = System.currentTimeMillis()
)
