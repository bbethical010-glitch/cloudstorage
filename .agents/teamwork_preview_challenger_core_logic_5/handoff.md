# Handoff Report — Challenger Core Logic 5 (Milestone 1 Remediation Empirical Verification)

## 1. Observation

Empirical verification of Milestone 1 Remediation was conducted using `./gradlew assembleDebug`, `./gradlew testDebugUnitTest`, `npm run build` in `ui/`, and custom empirical test harnesses in Kotlin (`app/src/test/java/com/pratham/cloudstorage/ChallengerRemediationVerificationTest.kt`) and Node.js (`ui/test_ui_remediation.mjs`).

### Build & Unit Test Results:
1. `./gradlew assembleDebug`: **BUILD SUCCESSFUL** (0 errors).
2. `./gradlew testDebugUnitTest`: **BUILD SUCCESSFUL** (All 11 unit tests passed, including 6 original tests and 5 new remediation verification tests).
3. `npm run build` in `ui/`: **SUCCESS** (vite v6.4.2 built in 1.79s, 0 errors).

---

### Empirical Verification of the 6 Core Areas:

#### Area 1: Out-of-order SAF Chunks — **PASS**
- **File**: `app/src/main/java/com/pratham/cloudstorage/ServerService.kt` lines 2395-2453
- **Observed Code**:
  ```kotlin
  val isFirstChunk = initializedUploads.add(transferId)
  ...
  synchronized(fileLocks.getOrPut(lockKey) { Any() }) {
      contentResolver.openFileDescriptor(fileUri, "rw")?.use { pfd ->
          java.io.FileOutputStream(pfd.fileDescriptor).channel.use { channel ->
              if (isFirstChunk) {
                  channel.truncate(0)
              }
              channel.position(chunkIndex.toLong() * chunkSize)
              channel.write(java.nio.ByteBuffer.wrap(byteArray))
              channel.force(true)
          }
      }
  }
  ```
- **Empirical Result**: Out-of-order chunk arrival test (`verifyOutOfOrderSafChunks`) passed. When Chunk 2 arrives first, the target file is truncated once at position 0, then Chunk 2 is written at offset 200. When Chunk 0 arrives second, `isFirstChunk` is `false`, bypassing `channel.truncate(0)`, and Chunk 0 is written at offset 0. The resulting file length is 300 bytes with zero data loss or corruption.

#### Area 2: Rate Limiter Eviction & Header Isolation — **PASS**
- **File**: `app/src/main/java/com/pratham/cloudstorage/ServerService.kt` lines 159-184, 692-765
- **Observed Code**:
  ```kotlin
  authAttempts.entries.removeIf { entry ->
      val attempts = entry.value
      synchronized(attempts) {
          while (attempts.isNotEmpty() && now - attempts.first() > 60_000) {
              attempts.removeFirst()
          }
          attempts.isEmpty()
      }
  }
  ```
- **Empirical Result**: `verifyRateLimiterEviction` passed. Outdated entries older than 60,000ms are evicted on every check via `removeIf`, preventing `OutOfMemoryError`. Unauthenticated user header `X-Actor-Name` was removed from IP resolution in `/signup`, `/login`, and `/verify`, enforcing client IP isolation.

#### Area 3: Coroutine Scope Cleanup & Binary Header Disambiguation — **PASS**
- **File**: `app/src/main/java/com/pratham/cloudstorage/RemoteNodeClient.kt` lines 506-526, 619, 649
- **Observed Code**:
  - `disconnect()` calls `scope.coroutineContext.cancelChildren()`, cleanly cancelling active upload jobs launched via `scope.launch`.
  - Binary packet handling uses `is25ByteHeaderMap[id] == true` to explicitly disambiguate 25-byte download headers (`16B UUID + 1B Type + 8B Offset`) from 21-byte headers with payload > 4 bytes.
  - Out-of-order download chunks use `fos.channel.position(chunkOffset)` seeking.
- **Empirical Result**: `verifyCoroutineScopeCleanup` and `verifyBinaryHeaderDisambiguation` passed.

#### Area 4: Async Vault Key Loading — **PASS**
- **File**: `ui/src/app/lib/crypto.ts` lines 15-34
- **Observed Code**:
  ```typescript
  export async function getVaultKey(): Promise<CryptoKey | null> {
    if (vaultKey) return vaultKey;
    const storedB64 = sessionStorage.getItem('vault_raw_key');
    if (storedB64) {
      try {
        const rawBytes = base64UrlToBytes(storedB64);
        vaultKey = await window.crypto.subtle.importKey(
          'raw',
          rawBytes,
          { name: 'AES-GCM', length: 256 },
          true,
          ['encrypt', 'decrypt']
        );
        return vaultKey;
      } catch (e) {
        return null;
      }
    }
    return vaultKey;
  }
  ```
- **Empirical Result**: `getVaultKey()` returns a Promise that correctly awaits key import. All callers across `StorageAdapter.ts`, `p2pTransport.ts`, and `AndroidBrowser.tsx` await `getVaultKey()`.

#### Area 5: Route Matching Regex Consistency — **FAIL**
- **Files**:
  - `ui/src/app/lib/StorageAdapter.ts` line 35:
    `const match = window.location.hash.match(/\/(?:console|node|admin|viewer|manager|contractor|owner|editor)\/([^/?#]+)/i);`
  - `ui/src/app/App.tsx` lines 145 & 490:
    `const match = window.location.hash.match(/\/(?:console|node|admin|viewer|manager|contributor)\/([^/?#]+)/);`
- **Empirical Result** (`ui/test_ui_remediation.mjs`):
  - Testing `/#/owner/NODE123`: `StorageAdapter` returns `"NODE123"`, `App.tsx` returns `null`.
  - Testing `/#/editor/NODE123`: `StorageAdapter` returns `"NODE123"`, `App.tsx` returns `null`.
  - Testing `/#/contractor/NODE123`: `StorageAdapter` returns `"NODE123"`, `App.tsx` returns `null`.
  - Testing `/#/Console/NODE123`: `StorageAdapter` returns `"NODE123"`, `App.tsx` returns `null`.
- **Impact**: When users navigate via routes like `/#/owner/...`, `/#/editor/...`, `/#/contractor/...`, or mixed-case routes like `/#/Console/...`, `App.tsx` fails to extract `nodeId`, resulting in failure to initiate WebRTC P2P signaling and missing `X-Node-Id` request headers during remote authentication.

#### Area 6: P2P Dynamic Stream Completion — **FAIL**
- **File**: `ui/src/app/hooks/p2pTransport.ts` lines 617-628 & 727-735
- **Observed Code**:
  - `handleDownloadComplete`:
    ```typescript
    if (this.activeReceiver.fileSize <= 0 || this.activeReceiver.offset < this.activeReceiver.fileSize) {
      this.pendingCompletion = { transferId: msg.transferId, sha256: msg.sha256 };
      setTimeout(() => { ... }, 30000);
    }
    ```
- **Empirical Result** (`ui/test_ui_remediation.mjs`):
  - In dynamic streams (`fileSize <= 0`, e.g., `-1`), binary chunks arrive first, updating `activeReceiver.offset`. `pendingCompletion` is initially `null`, so `processDecryptedChunk` does NOT complete the stream.
  - When the host finishes sending data, it sends the `{ type: "download_complete", transferId, sha256 }` control text message.
  - `handleDownloadComplete` evaluates `this.activeReceiver.fileSize <= 0` as `true` and defers completion by setting `this.pendingCompletion` and starting a 30-second `setTimeout`.
  - Because all binary chunks have ALREADY arrived, no further chunks arrive on the binary channel, and `processDecryptedChunk` is NEVER called again.
  - The download remains uncompleted and stalled for **30 seconds** until the `setTimeout` callback fires!

---

## 2. Logic Chain

1. **Route Matching Logic**:
   - `StorageAdapter.ts` was updated by Worker 2 to include `owner`, `editor`, and `contractor` routes, along with the `/i` case-insensitive flag.
   - However, `App.tsx` lines 145 and 490 were NOT updated. `App.tsx` parses the URL hash to extract `nodeId` for both `p2pTargetNode` initialization and remote login HTTP headers (`X-Node-Id`).
   - Because `App.tsx` regex is missing `owner`, `editor`, `contractor`, and the `/i` flag, opening any of these URL paths causes `App.tsx` to fail `nodeId` resolution.

2. **Dynamic Stream Completion Logic**:
   - For streams with predetermined size (`fileSize > 0`), if `download_complete` arrives before the last binary chunk, completion is deferred until `processDecryptedChunk` receives `offset >= fileSize`.
   - For dynamic streams (`fileSize <= 0`), `handleDownloadComplete` unconditionally enters the deferred branch (`if (fileSize <= 0 || ...)`).
   - If `download_complete` arrives after all binary chunks have finished arriving, `processDecryptedChunk` will never be executed again.
   - The receiver is stuck in pending state until the 30-second fallback timer expires, resulting in a severe UX degradation (30-second download delay).

---

## 3. Caveats

- Android core logic (SAF chunk truncation, rate limiter eviction, coroutine cleanup, binary header disambiguation) and async vault key loading are fully verified and passing.
- The 2 failures identified are in the Web Console TypeScript codebase (`ui/src/app/App.tsx` and `ui/src/app/hooks/p2pTransport.ts`).

---

## 4. Conclusion

**Verdict**: **FAIL**

While Android core logic and Web Console crypto key restoration passed all verification checks, empirical testing revealed 2 failing findings in Web Console logic:
1. **Route Matching Failure**: `App.tsx` lines 145 and 490 do not match `owner`, `editor`, `contractor`, or case-variant routes supported by `StorageAdapter.ts`.
2. **Dynamic Stream Completion Stall**: P2P dynamic streams stall for 30 seconds when `download_complete` arrives after all binary chunks have arrived due to unconditional completion deferral in `handleDownloadComplete`.

---

## 5. Verification Method

To independently reproduce these findings:

1. **Run Android Verification Unit Tests**:
   ```bash
   ./gradlew testDebugUnitTest --rerun-tasks
   ```
   All 11 tests pass.

2. **Run Node Empirical UI Verification Harness**:
   ```bash
   cd ui && node test_ui_remediation.mjs
   ```
   Output confirms:
   - Route matching regex discrepancy between `StorageAdapter.ts` and `App.tsx`.
   - 30-second completion delay in P2P dynamic streams when `download_complete` arrives after binary chunks.
