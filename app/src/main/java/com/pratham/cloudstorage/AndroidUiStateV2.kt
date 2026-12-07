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
    PASSWORD_RESET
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
