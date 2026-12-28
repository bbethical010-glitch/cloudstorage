package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidUiStateV2Test {
    @Test
    fun storageRoutingNeverTreatsMissingStorageAsAnEmptyFolder() {
        assertEquals(
            StorageAccessUiState.NOT_CONFIGURED,
            deriveStorageAccessUiState(
                hasSelectedUri = false,
                storageGrantValid = false,
                filesState = NativeFilesState()
            )
        )
    }

    @Test
    fun revokedGrantAndProviderFailureRouteToDisconnectedSurface() {
        assertEquals(
            StorageAccessUiState.DISCONNECTED,
            deriveStorageAccessUiState(
                hasSelectedUri = true,
                storageGrantValid = false,
                filesState = NativeFilesState()
            )
        )
        assertEquals(
            StorageAccessUiState.DISCONNECTED,
            deriveStorageAccessUiState(
                hasSelectedUri = true,
                storageGrantValid = true,
                filesState = NativeFilesState(
                    error = "provider unavailable",
                    errorKind = NativeFilesErrorKind.PROVIDER_UNAVAILABLE
                )
            )
        )
    }

    @Test
    fun anUnpluggedDriveIsNotShownAsReadyBecauseItsOldListIsStillThere() {
        for ((gone, expected) in listOf(true to StorageAccessUiState.DISCONNECTED, false to StorageAccessUiState.READY))
            assertEquals(expected, deriveStorageAccessUiState(hasSelectedUri = true, storageGrantValid = true,
                filesState = NativeFilesState(folder = emptyFolder()), driveGone = gone))
    }

    @Test
    fun loadingAndConfirmedEmptyAreDistinctFromFailure() {
        assertEquals(
            StorageAccessUiState.CHECKING,
            deriveStorageAccessUiState(
                hasSelectedUri = true,
                storageGrantValid = true,
                filesState = NativeFilesState(loading = true)
            )
        )
        assertEquals(
            StorageAccessUiState.READY,
            deriveStorageAccessUiState(
                hasSelectedUri = true,
                storageGrantValid = true,
                filesState = NativeFilesState(folder = emptyFolder())
            )
        )
        assertEquals(
            StorageAccessUiState.READY,
            deriveStorageAccessUiState(
                hasSelectedUri = true,
                storageGrantValid = true,
                filesState = NativeFilesState(
                    error = "listing failed",
                    errorKind = NativeFilesErrorKind.OPERATION_FAILED
                )
            )
        )
    }

    @Test
    fun homeDoesNotWaitForTheFileList() {
        fun state(lifecycle: HostLifecycleUiState, storage: StorageAccessUiState) =
            AndroidUiStateV2(lifecycle, storage, NativeFilesState(loading = true), TransferSnapshot())
        assertEquals(false, state(HostLifecycleUiState.RUNNING, StorageAccessUiState.CHECKING).dashboardLoading)
        assertEquals(true, state(HostLifecycleUiState.INITIALIZING, StorageAccessUiState.CHECKING).dashboardLoading)
    }

    @Test
    fun hostLifecycleDoesNotClaimStoppedBeforeTheSourceHasEmitted() {
        assertEquals(
            HostLifecycleUiState.INITIALIZING,
            hostLifecycleUiState(NodeStatus.STOPPED, initialized = false)
        )
        assertEquals(
            HostLifecycleUiState.STOPPED,
            hostLifecycleUiState(NodeStatus.STOPPED, initialized = true)
        )
        assertEquals(
            HostLifecycleUiState.RUNNING,
            hostLifecycleUiState(NodeStatus.ACTIVE, initialized = true)
        )
    }

    private fun emptyFolder() = NativeFolder(
        path = CanonicalStoragePath.parse(""),
        document = NativeDocument("root", "root", directory = true),
        entries = emptyList()
    )
}
