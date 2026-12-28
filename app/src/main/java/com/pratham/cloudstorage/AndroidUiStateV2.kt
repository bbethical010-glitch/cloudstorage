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
    INVITE,
    STORAGE_CHOICE,
    SERVICE_RECORD
}

data class AndroidOperationErrorV2(
    val operation: AndroidOperationV2,
    val message: String,
    val kind: AndroidErrorKind = AndroidErrorCatalog.classify(operation, message),
    /** Says more than the general words for [kind], when the app knows more. */
    val why: String? = null,
    /** Class of the exception behind it, for a report. */
    val cause: String? = null
)

data class AndroidUiStateV2(
    val hostLifecycle: HostLifecycleUiState,
    val storage: StorageAccessUiState,
    val files: NativeFilesState,
    val transfers: TransferSnapshot,
    val operationError: AndroidOperationErrorV2? = null
) {
    /**
     * Home's placeholder shows only until the host's state is known. It does not wait for storage: "checking" lasts
     * until the whole folder is listed (seconds for thousands of items), and Home shows none of it. A folder that turns
     * out to be missing changes the weather when that is known.
     */
    val dashboardLoading: Boolean
        get() = hostLifecycle == HostLifecycleUiState.INITIALIZING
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
    filesState: NativeFilesState,
    /** The chosen drive is known to be unplugged ([PhoneDrive]). */
    driveGone: Boolean = false
): StorageAccessUiState = when {
    !hasSelectedUri -> StorageAccessUiState.NOT_CONFIGURED
    !storageGrantValid || driveGone -> StorageAccessUiState.DISCONNECTED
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
        HostReachability.REACHABLE -> "Your cloud is on. Open it from any browser."
        HostReachability.CONNECTING -> "Reconnecting. Your link may not work for a moment."
        HostReachability.RELAY_ERROR -> "Can't reach Enablit online. Trying again."
        HostReachability.LOCAL_ONLY -> "Only on your Wi-Fi right now."
        HostReachability.STARTING -> "Waking up…"
        HostReachability.OFFLINE -> "Your cloud is off."
    }
}

fun hostStatusText(isNodeRunning: Boolean, isNodeStarting: Boolean, tunnelStatus: String): HostStatusText = when {
    // P1 plain words; S09: "on"/"open it from any browser" only when the relay tunnel is really connected.
    isNodeStarting -> HostStatusText("Starting", "Waking up…", HostReachability.STARTING)
    !isNodeRunning -> HostStatusText("Off", "Your cloud is off. Tap the weather to start it.", HostReachability.OFFLINE)
    tunnelStatus == TunnelStatus.Connected.name ->
        HostStatusText("On", "Your cloud is on. Open it from any browser.", HostReachability.REACHABLE)
    tunnelStatus == TunnelStatus.Connecting.name || tunnelStatus == TunnelStatus.Reconnecting.name ->
        HostStatusText("Reconnecting", "Getting back online…", HostReachability.CONNECTING)
    tunnelStatus == TunnelStatus.Error.name ->
        HostStatusText("Reconnecting", "Can't reach Enablit online. Trying again.", HostReachability.RELAY_ERROR)
    else -> HostStatusText("Wi-Fi only", "Only on your Wi-Fi right now.", HostReachability.LOCAL_ONLY)
}

/** Human-readable name of the owner's SAF storage folder, e.g. "primary:Docs/Share" -> "Docs/Share". */
fun storageFolderLabel(lastPathSegment: String?): String {
    val segment = lastPathSegment?.trim().orEmpty()
    if (segment.isEmpty()) return "No folder chosen yet"
    return segment.substringAfter(':').ifBlank { segment }
}

/**
 * S12: progress caption for an active transfer. A percentage is shown only when the total size is known, and it
 * stops at 99% until the phone confirms the file is saved: never 100% or "done" early. While it saves, the caption
 * stays at 99% rather than saying "Waiting for your phone to confirm" (owner request 2026-12-22: a moving file shows
 * only that it is uploading).
 */
fun transferProgressCaption(bytesTransferred: Long, totalBytes: Long): String = when {
    totalBytes < 0 -> "In progress · size unknown"
    totalBytes == 0L -> "In progress"
    else -> "${((bytesTransferred.coerceAtLeast(0) * 100) / totalBytes).coerceIn(0, 99)}% done"
}
