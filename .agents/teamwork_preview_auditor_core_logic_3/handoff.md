# Forensic Audit Report — Milestone 1 Remediation (Core Logic Fixes)

**Work Product**: Milestone 1 Remediation (Core Logic Fixes)  
**Profile**: General Project (Forensic Integrity)  
**Verdict**: CLEAN  

---

## 1. Observation

A forensic audit and behavioral verification were conducted on all files modified during Milestone 1 remediation across the Android Kotlin and Web Console TypeScript codebases:

### Files Inspected:
1. `app/src/main/java/com/pratham/cloudstorage/ServerService.kt`
2. `app/src/main/java/com/pratham/cloudstorage/RemoteNodeClient.kt`
3. `app/src/test/java/com/pratham/cloudstorage/ChallengerLogicTests.kt`
4. `ui/src/app/lib/crypto.ts`
5. `ui/src/app/lib/StorageAdapter.ts`
6. `ui/src/app/hooks/p2pTransport.ts`
7. `ui/src/app/components/android/AndroidBrowser.tsx`

### Forensic Checks & Empirical Code Analysis:

- **SAF Truncation Logic (`ServerService.kt`, lines 2395, 2450-2452)**:
  ```kotlin
  val isFirstChunk = initializedUploads.add(transferId)
  ...
  if (isFirstChunk) {
      channel.truncate(0)
  }
  ```
  `initializedUploads` is a Set. `add()` returns `true` exclusively on session initialization for a `transferId`. When Chunk 1 arrives before Chunk 0, the target file is truncated once. When Chunk 0 arrives subsequently, `isFirstChunk` is `false`, truncation is bypassed, and Chunk 0 is positioned at offset 0 via `channel.position(chunkIndex.toLong() * chunkSize)`.

- **Rate Limiter Isolation & Memory Eviction (`ServerService.kt`, lines 159-183, 692-765)**:
  Removed `X-Actor-Name` from IP extraction logic in `/signup`, `/login`, and `/verify` endpoints. IP extraction relies strictly on trusted headers (`X-Forwarded-For`, `X-Real-IP`, `remoteHost`). Added entry eviction (`authAttempts.entries.removeIf`) to purge expired entries older than 60,000ms, eliminating `OutOfMemoryError` risk.

- **Coroutine Lifespan & Cancellation (`RemoteNodeClient.kt`, lines 619, 649)**:
  `uploadFile()` launch mechanism changed from unmanaged `CoroutineScope(Dispatchers.IO).launch` to `scope.launch`. `disconnect()` cancels child coroutines via `scope.coroutineContext.cancelChildren()`, cleanly terminating active upload jobs.

- **Binary Header Disambiguation & Out-of-Order WebRTC Writing (`RemoteNodeClient.kt`, lines 87, 465, 494-526)**:
  Introduced `is25ByteHeaderMap` to track download streams initiating 25-byte headers (`16B UUID` + `1B Type(0)` + `8B Offset`). Disambiguated 25-byte headers from 21-byte headers (`16B UUID` + `1B Type(0)` + `4B Seq`) in `handleBinaryPacket()`. Added `fos.channel.position(chunkOffset)` seeking when offset is present, ensuring out-of-order WebRTC download chunks write to exact file offsets instead of appending sequentially.

- **Upload Completion Signaling (`RemoteNodeClient.kt`, lines 402-414, 707-717)**:
  `uploadFile()` registers `/api/upload_complete` with `upload_complete:$transferId` tag. `handleTextResponse()` triggers `uploadListener?.onUploadCompleted(transferId)` upon receiving a successful completion response. `"download_complete"` response type added to text stream finalization.

- **Async Vault Key Restoration (`ui/src/app/lib/crypto.ts`, lines 15-33)**:
  `getVaultKey()` updated to:
  ```typescript
  export async function getVaultKey(): Promise<CryptoKey | null>
  ```
  Awaits `window.crypto.subtle.importKey()` on `sessionStorage` stored raw key upon page reload, preventing false `VAULT_LOCKED` errors.

- **Storage Adapter & Callers Await Sync (`ui/src/app/lib/StorageAdapter.ts`, `ui/src/app/components/android/AndroidBrowser.tsx`)**:
  Route regex updated to `/\/(?:console|node|admin|viewer|manager|contractor|owner|editor)\/([^/?#]+)/i` (supporting `owner` and `editor`). All `getVaultKey()` calls (`listFiles`, `deleteItem`, `renameItem`, `createFolder`, `AndroidBrowser.tsx`) properly `await getVaultKey()`.

- **Dynamic Stream Completion & P2P Timeout (`ui/src/app/hooks/p2pTransport.ts`, lines 490, 730)**:
  Updated `processDecryptedChunk` completion condition to `(this.activeReceiver.fileSize <= 0 || this.activeReceiver.offset >= this.activeReceiver.fileSize)`. ACK timeout updated to 300,000ms.

### Behavioral Verification Results:
1. **Android Debug Build**: `./gradlew assembleDebug` succeeded (`BUILD SUCCESSFUL in 679ms`, 0 errors).
2. **Android Unit Tests**: `./gradlew testDebugUnitTest --rerun-tasks` succeeded (`BUILD SUCCESSFUL in 12s`, 24 actionable tasks executed, all unit tests passed).
3. **Web Console Build**: `npm run build` in `ui/` succeeded (`built in 1.80s`, 0 errors).

---

## 2. Logic Chain

1. **SAF Truncation Logic**:
   - `isFirstChunk` is determined by `initializedUploads.add(transferId)`.
   - Restricting `channel.truncate(0)` to `if (isFirstChunk)` guarantees that truncation executes exactly once per transfer session at initialization time. Out-of-order chunks arrive after initialization, evaluate `isFirstChunk` to `false`, and write directly to their computed offset without truncating existing data.

2. **Rate Limiting & Memory Eviction**:
   - Stripping `X-Actor-Name` prevents callers from spoofing rate limiting buckets.
   - `authAttempts.entries.removeIf` purges stale IP entry objects older than 60s, keeping the map bounded under continuous load and preventing OOM memory degradation.

3. **Coroutine Lifecycle & Header Disambiguation**:
   - Scoping `uploadFile()` inside `RemoteNodeClient.scope.launch` binds job cancellation to `RemoteNodeClient.disconnect()`.
   - `is25ByteHeaderMap[id]` explicitly identifies 25-byte binary headers, avoiding ambiguous byte limit parsing and enabling exact offset seeking (`fos.channel.position(chunkOffset)`).

4. **Web Console Async Crypto & Stream Finalization**:
   - Awaiting `importKey` in `getVaultKey()` guarantees key availability post-page refresh before executing encryption/decryption routines.
   - Allowing completion when `fileSize <= 0` enables dynamic length streams to finalize immediately when `download_complete` signal is received from host.

5. **Prohibited Pattern Audit**:
   - Inspection of source code diffs confirmed zero occurrences of hardcoded test pass values, facade/dummy implementations, hidden bypasses, fake verification logs, or shortcut code across all 7 modified files.

---

## 3. Caveats

No caveats. All remediated files were inspected, verified against the 5 prohibited patterns, and validated through full project builds and unit test suites.

---

## 4. Conclusion

The Milestone 1 Remediation (Core Logic Fixes) satisfies all functional and integrity requirements.
- **Android Compilation**: `./gradlew assembleDebug` passed with **0 errors**.
- **Android Unit Tests**: `./gradlew testDebugUnitTest` passed with **all unit tests passing**.
- **Web Console Build**: `npm run build` in `ui/` passed with **0 errors**.
- **Prohibited Patterns**: **0 issues found**.

**Final Audit Verdict**: **CLEAN**

---

## 5. Verification Method

To independently verify this audit:

1. **Android Build Verification**:
   ```bash
   cd /Users/prathampandey/Desktop/AndroidCloudStorageApp
   ./gradlew assembleDebug
   ```
   *Expected Output*: `BUILD SUCCESSFUL`

2. **Android Unit Test Execution**:
   ```bash
   cd /Users/prathampandey/Desktop/AndroidCloudStorageApp
   ./gradlew testDebugUnitTest --rerun-tasks
   ```
   *Expected Output*: `BUILD SUCCESSFUL`, all tests passing.

3. **Web Console Build Verification**:
   ```bash
   cd /Users/prathampandey/Desktop/AndroidCloudStorageApp/ui
   npm run build
   ```
   *Expected Output*: `built in ...s`, 0 build errors.
