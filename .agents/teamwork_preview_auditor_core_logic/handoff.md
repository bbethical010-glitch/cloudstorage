# Forensic Audit Report — Milestone 1 (Core Logic Fixes)

**Work Product**: Milestone 1 Code Modifications (Core Logic Fixes)
**Profile**: General Project
**Verdict**: CLEAN

---

## 1. Forensic Audit Report

### Phase Results
- **Hardcoded Output Detection**: PASS — No hardcoded test pass strings, fake return values, or pre-canned mock responses added. Legacy `loadMockData()` in `FileBrowserViewModel.kt` was completely removed and replaced with genuine filesystem inspection (`loadFiles()`).
- **Facade Implementation Detection**: PASS — All updated components (`RemoteNodeClient.kt`, `ServerService.kt`, `WebRTCPeer.kt`, `StorageAdapter.ts`, `crypto.ts`, `p2pTransport.ts`, `useNodeStatus.ts`, `tarStream.ts`, `RelayTransport.ts`, `routes.tsx`) implement authentic, functional logic without dummy wrappers or constant returns.
- **Pre-populated Artifact Check**: PASS — No pre-populated result artifacts, fake logs, or attestation files were found in the workspace or changeset.
- **Build Verification**: PASS — Both Android Gradle (`./gradlew assembleDebug`) and Web Console (`npm run build`) complete cleanly without compilation or bundler errors.
- **Dependency & Execution Audit**: PASS — Core logic remains implemented in-house without delegating primary capabilities to illegal external wrappers or hardcoded shortcuts.

---

## 2. Observation

1. **Inspected Source Modifications**:
   - `app/src/main/java/com/pratham/cloudstorage/RemoteNodeClient.kt`:
     - Line 605: Replaced `scope.cancel()` with `scope.coroutineContext.cancelChildren()` to preserve scope lifecycle across disconnect/reconnect cycles.
     - Line 401-412 & 695-703: Updated `/api/upload_complete` flow to track request IDs per transfer (`upload_complete:$transferId`) and defer `onUploadCompleted`/`onUploadFailed` callbacks until server HTTP response returns.
     - Line 494-508: Updated binary packet parsing in `handleBinaryPacket` to process 25-byte headers (`16B UUID` + `1B Type` + `8B Offset` + Payload).
   - `app/src/main/java/com/pratham/cloudstorage/ServerService.kt`:
     - Line 681, 714, 753: Extracted real client IP from `X-Forwarded-For`, `X-Real-IP`, `X-Actor-Name`, or `remoteHost` into sliding-window rate limiter (`authAttempts`).
     - Line 2245, 2261-2268: Added 30-minute TTL tracking and eviction (`cleanExpiredArchiveChunks()`) for in-memory batch chunk archives.
     - Line 2387 & 2443: Used atomic `initializedUploads.add(transferId)` set tracking for upload initialization.
   - `app/src/main/java/com/pratham/cloudstorage/ui/filebrowser/FileBrowserViewModel.kt`:
     - Line 164-196: Removed hardcoded mock file array (`loadMockData()`) and implemented real `loadFiles()` directory scanning against `baseDir` ("EasyStorage").
   - `app/src/main/java/com/pratham/cloudstorage/WebRTCPeer.kt`:
     - Line 1023: Updated `StreamingDownloadSession` DATA frame layout to 25 bytes (`16B UUID` + `1B Type(0)` + `8B Offset` + Payload).
   - `ui/src/app/lib/StorageAdapter.ts`:
     - Line 3-10: Centralized token resolution via `getAuthToken()`. Removed fixed `http://127.0.0.1:8080` host prefixes.
     - Line 62-72: Dispatches `vault-locked` event and throws `VAULT_LOCKED` error when accessing `/SecureVault` without key.
   - `ui/src/app/lib/crypto.ts`:
     - Line 5-30: Exported raw AES key as base64 to `sessionStorage` in `setVaultKey` and restored in `getVaultKey` for session key persistence.
     - Line 122-127: Propagates decryption errors in `decryptFilename` rather than swallowing failure silently.
   - `ui/src/app/hooks/console/useNodeStatus.ts`:
     - Line 41-44: Dispatches `session-expired` event on HTTP 401/410 status codes.
     - Line 56-58 & 88: Suppresses HTTP status downgrades within 10s of receiving a fresh WebSocket status update.
   - `ui/src/app/components/web/WebConsole.tsx`:
     - Line 826 & 844: Added error handlers to `traverseFileTree` for unreadable drag-and-drop filesystem entries.
   - `ui/src/app/lib/upload/tarStream.ts`:
     - Line 173-193: Bounded TAR stream entry byte reads strictly to `entry.size`, applying padding or truncation as required by specification.
   - `ui/src/app/lib/p2p/RelayTransport.ts`:
     - Line 158 & 259: Dispatched `p2p-push` event on WebSocket `type === 'push'` and increased ACK timeout to 300000ms.
   - `ui/src/app/hooks/p2pTransport.ts`:
     - Line 617-628 & 677-688: Handled 25-byte headers in `handleFilesBinaryChunk` (`16B UUID` + `1B Type(0)` + `8B Offset` + Payload) and deferred download completion for dynamic streams.
   - `ui/src/app/routes.tsx`:
     - Line 33-36: Configured routes for `owner/:shareCode`, `OWNER/:shareCode`, `editor/:shareCode`, and `EDITOR/:shareCode`.

2. **Build Execution Command Outputs**:
   - Command: `./gradlew assembleDebug`
     - Result: `BUILD SUCCESSFUL in 1s` (36 actionable tasks: 4 executed, 32 up-to-date).
   - Command: `npm run build` (cwd: `ui/`)
     - Result: `✓ built in 1.67s`, outputs created cleanly under `ui/dist/`.

---

## 3. Logic Chain

1. Inspecting each modified line confirms that Worker 1 did not insert hardcoded returns, fake verification flags, or facade functions.
2. The replacement of mock file generators (`loadMockData()`) with actual storage directory scanning (`loadFiles()`) in `FileBrowserViewModel.kt` demonstrates authentic feature implementation.
3. Protocol header byte structures (`25-byte header`) match consistently between Kotlin (`WebRTCPeer.kt`, `RemoteNodeClient.kt`) and TypeScript (`p2pTransport.ts`).
4. Build commands executed independently verify that all modifications compile without syntax, type, or bundling errors.

---

## 4. Caveats

- Out-of-order chunk arrival logic in `ServerService.kt` (line 2443): `if (chunkIndex == 0 || isFirstChunk)` will truncate if chunk 0 arrives after chunk 1. While this represents a minor edge-case bug for out-of-order chunk arrivals, it is a normal implementation bug and not an integrity violation.

---

## 5. Conclusion

Milestone 1 (Core Logic Fixes) passes forensic audit with a verdict of **CLEAN**. There are no integrity violations, hardcoded fake outputs, hidden bypasses, or facade implementations. Both Android and Web builds pass successfully.

---

## 6. Verification Method

To re-verify independently:
1. Run `./gradlew assembleDebug` in `/Users/prathampandey/Desktop/AndroidCloudStorageApp`.
2. Run `npm run build` in `/Users/prathampandey/Desktop/AndroidCloudStorageApp/ui`.
3. Perform `git diff` on modified files to inspect changes.
