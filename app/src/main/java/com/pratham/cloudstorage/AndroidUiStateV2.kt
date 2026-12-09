package com.pratham.cloudstorage

/** Host lifecycle values exposed to Compose instead of inferred from a persisted preference. */
enum class HostLifecycleUiState {
    INITIALIZING,
    STOPPED,
    STARTING,
    RUNNING,
    STOPPING,
    ERROR
}

/** SAF/provider state used to choose between checking, files and disconnected surfaces. */
enum class StorageAccessUiState {
    CHECKING,
    READY,
    NOT_CONFIGURED,
    DISCONNECTED;

    val isUnavailable: Boolean
        get() = this == NOT_CONFIGURED || this == DISCONNECTED
}

enum class AndroidOperationV2 {
    HOST_START,
    HOST_STOP,
    OWNER_SETUP,
    FILE_LISTING,
    UPLOAD,
    DOWNLOAD,
    QR_SCAN,
    REMOTE_CONNECTION,
    RELAY_ENDPOINT,
    PASSWORD_RESET,
    INVITE
}

data class AndroidOperationErrorV2(
    val operation: AndroidOperationV2,
    val message: String,
    val kind: AndroidErrorKind = AndroidErrorCatalog.classify(operation, message)
)

data class AndroidUiStateV2(
    val hostLifecycle: HostLifecycleUiState,
    val storage: StorageAccessUiState,
    val files: NativeFilesState,
    val remote: RemoteClientSnapshot,
    val transfers: TransferSnapshot,
    val operationError: AndroidOperationErrorV2? = null
) {
    /** Dashboard skeleton is only valid while the real host/storage state is being resolved. */
    val dashboardLoading: Boolean
        get() = hostLifecycle == HostLifecycleUiState.INITIALIZING || storage == StorageAccessUiState.CHECKING
}

fun hostLifecycleUiState(status: NodeStatus, initialized: Boolean): HostLifecycleUiState =
    if (!initialized) HostLifecycleUiState.INITIALIZING else when (status) {
        NodeStatus.STOPPED -> HostLifecycleUiState.STOPPED
        NodeStatus.STARTING -> HostLifecycleUiState.STARTING
        NodeStatus.ACTIVE -> HostLifecycleUiState.RUNNING
        NodeStatus.STOPPING -> HostLifecycleUiState.STOPPING
        NodeStatus.ERROR -> HostLifecycleUiState.ERROR
    }

fun deriveStorageAccessUiState(
    hasSelectedUri: Boolean,
    storageGrantValid: Boolean,
    filesState: NativeFilesState
): StorageAccessUiState = when {
    !hasSelectedUri -> StorageAccessUiState.NOT_CONFIGURED
    !storageGrantValid -> StorageAccessUiState.DISCONNECTED
    filesState.errorKind == NativeFilesErrorKind.ACCESS_REVOKED -> StorageAccessUiState.DISCONNECTED
    filesState.errorKind == NativeFilesErrorKind.PROVIDER_UNAVAILABLE -> StorageAccessUiState.DISCONNECTED
    filesState.error != null -> StorageAccessUiState.READY
    filesState.folder != null && !filesState.loading -> StorageAccessUiState.READY
    else -> StorageAccessUiState.CHECKING
}

/**
 * Host status shown on Home (S09: no fabricated Connected state). "ONLINE" means the relay tunnel
 * is actually connected, so a browser can reach the node; a running node with the tunnel down
 * says so instead of claiming it is ready.
 */
enum class HostReachability { OFFLINE, STARTING, CONNECTING, REACHABLE, RELAY_ERROR, LOCAL_ONLY }

data class HostStatusText(val badge: String, val line: String, val reachability: HostReachability) {
    /** Same state as [line], worded for the ongoing node notification (S12: UI and notification agree). */
    val notification: String get() = when (reachability) {
        HostReachability.REACHABLE -> "Online — reachable from your browser"
        HostReachability.CONNECTING -> "Running — connecting to the relay…"
        HostReachability.RELAY_ERROR -> "Running — relay unreachable, retrying"
        HostReachability.LOCAL_ONLY -> "Running — remote access off"
        HostReachability.STARTING -> "Starting…"
        HostReachability.OFFLINE -> "Stopped"
    }
}

fun hostStatusText(isNodeRunning: Boolean, isNodeStarting: Boolean, tunnelStatus: String): HostStatusText = when {
    isNodeStarting -> HostStatusText("STARTING…", "STARTING THE NODE…", HostReachability.STARTING)
    !isNodeRunning -> HostStatusText("OFFLINE", "DEVICE OFFLINE • TAP TO START", HostReachability.OFFLINE)
    tunnelStatus == TunnelStatus.Connected.name ->
        HostStatusText("ONLINE", "ONLINE • REACHABLE FROM YOUR BROWSER", HostReachability.REACHABLE)
    tunnelStatus == TunnelStatus.Connecting.name || tunnelStatus == TunnelStatus.Reconnecting.name ->
        HostStatusText("CONNECTING…", "RUNNING • CONNECTING TO RELAY…", HostReachability.CONNECTING)
    tunnelStatus == TunnelStatus.Error.name ->
        HostStatusText("RELAY ERROR", "RUNNING • RELAY UNREACHABLE", HostReachability.RELAY_ERROR)
    else -> HostStatusText("LOCAL ONLY", "RUNNING • REMOTE ACCESS OFF", HostReachability.LOCAL_ONLY)
}

/** Human-readable name of the owner's SAF storage folder, e.g. "primary:Docs/Share" -> "Docs/Share". */
fun storageFolderLabel(lastPathSegment: String?): String {
    val segment = lastPathSegment?.trim().orEmpty()
    if (segment.isEmpty()) return "No storage folder selected"
    return segment.substringAfter(':').ifBlank { segment }
}

/**
 * S12: progress caption for an active transfer. A percentage is shown only when the total size is
 * known; all bytes received is "awaiting completion confirmation" (not success) until the host proves it.
 */
fun transferProgressCaption(bytesTransferred: Long, totalBytes: Long): String = when {
    totalBytes < 0 -> "IN PROGRESS • SIZE UNKNOWN"
    bytesTransferred >= totalBytes -> "AWAITING COMPLETION CONFIRMATION"
    totalBytes == 0L -> "IN PROGRESS"
    else -> "${((bytesTransferred.coerceAtLeast(0) * 100) / totalBytes).coerceIn(0, 99)}% IN PROGRESS"
}
