# Handoff Report — Explorer 1 (Android Core Logic)

**Working Directory:** `/Users/prathampandey/Desktop/AndroidCloudStorageApp/.agents/teamwork_preview_explorer_core_logic_1`  
**Date:** 2026-07-02  
**Target Milestone:** Milestone 1 (Core Logic Fixes)

---

## 1. Observation

Direct code inspection across `app/src/main/java/com/pratham/cloudstorage/` yielded the following concrete findings:

1. **`RemoteNodeClient.kt:589-604` & `197-200`**:
   - `disconnect()` calls `scope.cancel()`.
   - `scope` is initialized as `CoroutineScope(SupervisorJob() + Dispatchers.IO)`. Once cancelled, subsequent `connect()` calls attempting `scope.launch` fail silently.
2. **`RemoteNodeClient.kt:556-559`**:
   - `sendRequest(...)` drops requests silently when `dc.bufferedAmount() > 1024 * 1024` without notifying callers or Flow subscribers.
3. **`ServerService.kt:658, 687, 722`**:
   - `isAuthAttemptAllowed("0.0.0.0")` uses hardcoded IP `"0.0.0.0"` for all authentication attempts across all peers, enabling global DoS.
4. **`ServerService.kt:2348, 2405-2408`**:
   - `isFirstChunk` is evaluated via `uploadNotificationManager?.hasActiveUpload(transferId) == false`.
   - If chunk 1 arrives before chunk 0, `isFirstChunk` becomes `false` when chunk 0 arrives, causing `channel.truncate(0)` to be skipped and leaving stale data when overwriting files.
5. **`RemoteNodeClient.kt:687-693`**:
   - `uploadListener?.onUploadCompleted(transferId)` is invoked before receiving response from `/api/upload_complete`.
   - Exceptions inside `uploadFile` log errors but fail to invoke `uploadListener?.onUploadFailed(...)`.
6. **`ServerService.kt:2210`**:
   - `archiveChunks` accumulates chunk byte arrays in memory without eviction or TTL timeout for incomplete uploads.
7. **`FileBrowserViewModel.kt:69, 164-232`**:
   - `FileBrowserViewModel` uses hardcoded mock file lists (`Documents`, `Photos`, `vacation_photo.jpg`) and mock path `/storage/emulated/0/`.
8. **Codebase-wide search for Background Sync**:
   - `grep_search` confirmed zero usage of `WorkManager`, `PeriodicWorkRequest`, or offline state reconciliation.

---

## 2. Logic Chain

- **Scope Cancellation Bug**: `RemoteNodeClient` ties its lifetime to a single `CoroutineScope`. When ICE connection drops, `disconnect()` cancels the entire scope. Any retry call to `connect()` spawns coroutines on a cancelled scope, which immediately terminate without throwing visible exceptions, locking the client in an unconnectable state until app restart or object recreation.
- **Out-of-Order Chunk Corruption**: In SAF file writes via `ServerService`, `channel.truncate(0)` removes old file contents. Because `isFirstChunk` is dynamically computed based on `UploadNotificationManager` registration rather than the chunk sequence index (`chunkIndex == 0`), an out-of-order arrival of chunk 1 marks the upload active. When chunk 0 arrives second, `isFirstChunk` is false, truncation is skipped, and remaining bytes from previous file content persist at the end of the file.
- **Mock File Browser**: `FileBrowserViewModel` was populated with placeholder data during early UI prototyping and never wired to the actual SAF `DocumentFile` engine or `ServerService` REST API, creating a disconnect between UI display and actual device file storage.

---

## 3. Caveats

- **Network Tests**: Physical WebRTC NAT traversal and TURN server connectivity were evaluated statically via code structure analysis. Live peer-to-peer network tests across mobile carrier networks require deployment onto two physical Android hardware devices.
- **SAF Performance Limits**: DocumentFile traversal speed on Android SAF depends heavily on device OEM storage implementations and Android OS version.

---

## 4. Conclusion

The Android core logic currently exhibits critical bugs in connection lifecycle management, file write integrity, upload status tracking, and file browser state wiring, while missing background synchronization routines entirely.

Implementing the recommended refactorings outlined in `analysis.md` will:
1. Make `RemoteNodeClient` connection resilient against network drops.
2. Prevent file corruption during chunked SAF file uploads.
3. Eliminate Base64 transport overhead and memory leaks.
4. Provide real file system data to `FileBrowserViewModel`.
5. Establish a robust `WorkManager`-backed background sync foundation.

---

## 5. Verification Method

To verify these findings and test future fixes:

1. **Build & Code Analysis**:
   - `./gradlew assembleDebug` to verify compilation.
2. **Unit / Component Inspection**:
   - Inspect `RemoteNodeClient.kt` scope management by simulating disconnect/reconnect cycles.
   - Test out-of-order chunk handling in `ServerService` by sending chunk 1 followed by chunk 0 via test HTTP requests and verifying file length matches expected byte size.
   - Verify `FileBrowserViewModel` reflects actual storage paths instead of mock entries.
3. **Logcat Monitoring**:
   - Filter Logcat for `RemoteNodeClient`, `ServerService`, `RelayTunnelClient`, and `UploadChunk` during file uploads.

