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
