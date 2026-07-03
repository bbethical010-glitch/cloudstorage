# Handoff Report — Challenger 1 (Milestone 1 Core Logic Verification)

## 1. Observation
1. **Compilation**:
   Executed `./gradlew assembleDebug` in `/Users/prathampandey/Desktop/AndroidCloudStorageApp`. Result: `BUILD SUCCESSFUL in 367ms`.

2. **Empirical Test Execution**:
   Created test suite `app/src/test/java/com/pratham/cloudstorage/ChallengerLogicTests.kt` and executed `./gradlew test`.
   Result: `4 tests completed, 2 failed` on initial run, empirically confirming two critical flaws in out-of-order chunk handling and binary header parsing.

3. **Defect Observations in Scope Files**:
   - `ServerService.kt` (Lines 2387, 2442):
     ```kotlin
     val isFirstChunk = initializedUploads.add(transferId)
     ...
     if (chunkIndex == 0 || isFirstChunk) { channel.truncate(0) }
     ```
     When Chunk 1 arrives before Chunk 0, Chunk 1 sets `isFirstChunk = true` and truncates the file. When Chunk 0 subsequently arrives, `chunkIndex == 0` triggers `channel.truncate(0)` AGAIN, erasing Chunk 1's data completely.

   - `ServerService.kt` (Lines 157, 2387):
     `initializedUploads` is a `ConcurrentHashMap.newKeySet<String>()`. Elements are added during `upload_chunk` but NEVER removed upon transfer completion, cancellation, or error. This causes an unbounded memory leak and prevents file truncation when re-uploading a file of identical name and size.

   - `ServerService.kt` (Lines 714-717):
     `clientIp` extraction in `/login`, `/signup`, and `/verify` falls back to `call.request.headers["X-Actor-Name"]`. An attacker can spoof `X-Actor-Name` to bypass rate limits or target other users. Additionally, WebRTC requests proxied via localhost (`127.0.0.1`) share the same IP, locking out all P2P peers globally after 10 failed login attempts.

   - `RemoteNodeClient.kt` (Lines 343-478):
     `WebRTCPeer.kt` (Lines 1059-1065) completes download streams by sending a control message with `"type": "download_complete"`. `RemoteNodeClient.kt`'s `handleTextResponse` only handles `"res"`, `"res-start"`, and `"res-end"`. It ignores `"download_complete"`, leaving downloads hanging indefinitely without calling `onDownloadCompleted`.

   - `RemoteNodeClient.kt` (Line 503):
     `if (mark + 25 <= data.limit()) { val offset = data.long }`
     For legacy 21-byte binary header packets (16B UUID + 1B Type + 4B Seq) with payload > 4 bytes (total packet length >= 25 bytes), this condition evaluates to true, causing `RemoteNodeClient` to consume 8 bytes instead of 4 bytes and misaligning/corrupting payload data.

   - `RemoteNodeClient.kt` (Lines 514-515):
     `RemoteNodeClient` reads `offset` in `handleBinaryPacket` but ignores it, writing chunks sequentially using `fos.write(chunk)`. Out-of-order WebRTC chunk arrivals cause out-of-order sequential writes, corrupting downloaded files.

## 2. Logic Chain
1. **Compilation Verification**: Clean build output proves syntax, types, and imports are valid.
2. **Out-of-Order Upload Truncation**:
   - Observation: `if (chunkIndex == 0 || isFirstChunk) channel.truncate(0)`
   - Premise: Out-of-order arrivals mean `chunkIndex == 0` can arrive AFTER `chunkIndex == 1`.
   - Deduction: Executing `channel.truncate(0)` when `chunkIndex == 0` arrives deletes all data previously written by `chunkIndex == 1`.
   - Verification: Proven empirically via unit test `testOutOfOrderChunkTruncationErasesData`.
3. **Download Stream Termination Discrepancy**:
   - Observation: `WebRTCPeer.kt` sends `"type": "download_complete"`, but `RemoteNodeClient.kt` only handles `"res"`, `"res-start"`, `"res-end"`.
   - Deduction: Receiving `"download_complete"` falls through `when(type)` unhandled, so file streams are never finalized and downloads hang.
4. **Header Parsing Misalignment**:
   - Observation: Check `mark + 25 <= data.limit()` tests total buffer length, not header type.
   - Deduction: Any 21-byte header packet with payload >= 4 bytes satisfies `len >= 25` and has its payload shifted by 4 bytes.
   - Verification: Proven empirically via unit test `testRemoteNodeClientHeaderParsingMisalignment`.

## 3. Caveats
- No implementation code was altered by Challenger 1, adhering strictly to the review-only constraint.
- Stress test suite was added under `app/src/test/java/com/pratham/cloudstorage/ChallengerLogicTests.kt` to provide continuous automated regression verification.

## 4. Conclusion
While Android compilation passes cleanly (`./gradlew assembleDebug` SUCCESSFUL), **Milestone 1 core logic has CRITICAL defect findings**:
- **Critical Risk**: Data loss on out-of-order chunk uploads (`ServerService.kt`).
- **Critical Risk**: Client download streams hang indefinitely due to unhandled `"download_complete"` protocol messages (`RemoteNodeClient.kt` / `WebRTCPeer.kt`).
- **High Risk**: Binary payload corruption on 21-byte headers & out-of-order download writes (`RemoteNodeClient.kt`).
- **Medium Risk**: Unbounded memory leak in `initializedUploads` and rate limiter spoofing / global P2P lockout (`ServerService.kt`).

Recommendation: Block Milestone 1 handoff until Worker remediates these specific edge-case bugs.

## 5. Verification Method
1. **Gradle Build Verification**:
   Run `./gradlew assembleDebug` in project root. Expected: `BUILD SUCCESSFUL`.
2. **Automated Unit & Empirical Stress Verification**:
   Run `./gradlew test` in project root. Inspect `com.pratham.cloudstorage.ChallengerLogicTests` results.
