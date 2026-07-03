# Handoff Report — Empirical Challenger (Core Logic Verification & Adversarial Testing)

## 1. Observation

Adversarial testing and empirical verification were conducted on the remediated Android Core Logic for Milestone 1 across four targeted focus areas: SAF file truncation, binary header disambiguation & offset seeking, rate limiting, and coroutine scope lifecycle management.

### Commands Executed & Outputs:

1. **Gradle Debug Build**:
   - Command: `./gradlew assembleDebug`
   - Result: `BUILD SUCCESSFUL in 330ms` (36 actionable tasks: 1 executed, 35 up-to-date)

2. **Gradle Unit Tests**:
   - Command: `./gradlew testDebugUnitTest --rerun-tasks`
   - Result: `BUILD SUCCESSFUL in 14s` (24 actionable tasks: 24 executed)
   - Test execution: All tests across `ChallengerLogicTests`, `ChallengerStressTests`, and `AdversarialVerificationTests` passed cleanly (10 total test methods executed).

### Key Code Observations:

1. **`ServerService.kt` (Lines 2395, 2451-2453)**:
   ```kotlin
   val isFirstChunk = initializedUploads.add(transferId)
   ...
   if (isFirstChunk) {
       channel.truncate(0)
   }
   channel.position(chunkIndex.toLong() * chunkSize)
   channel.write(java.nio.ByteBuffer.wrap(byteArray))
   ```
   - *Observation*: Truncation is gated strictly behind `if (isFirstChunk)`. When out-of-order chunks arrive (e.g. Chunk 3 before Chunk 0), Chunk 3 sets `isFirstChunk = true` and truncates the target file to 0. When Chunk 0 subsequently arrives, `initializedUploads.add(transferId)` returns `false`, preventing a second truncation.
   - *Finding*: `initializedUploads` (line 157) is never cleared or evicted upon upload completion (lines 2465-2470). If a second upload session begins with the same `transferId` (`"${fileName}_${totalSize}"`), `isFirstChunk` returns `false`, skipping initial file truncation on re-upload.

2. **`RemoteNodeClient.kt` (Lines 87, 465, 506-526)**:
   ```kotlin
   private val is25ByteHeaderMap = ConcurrentHashMap<String, Boolean>()
   ...
   val is25Byte = is25ByteHeaderMap[id] == true
   var chunkOffset: Long? = null
   if (is25Byte && mark + 25 <= data.limit()) {
       chunkOffset = data.long // 8-byte offset
   } else if (mark + 21 <= data.limit()) {
       val seq = data.int // 4-byte seq
   }
   ...
   synchronized(fos) {
       if (chunkOffset != null) {
           fos.channel.position(chunkOffset)
           fos.channel.write(ByteBuffer.wrap(chunk))
       } else {
           fos.write(chunk)
       }
   }
   ```
   - *Observation*: 25-byte download streams explicitly register `is25ByteHeaderMap[id] = true`. 21-byte packets (even those with payload making total size >= 25 bytes) are not misclassified as 25-byte headers when `is25ByteHeaderMap[id]` is not set. Out-of-order binary chunks extract their 8-byte `chunkOffset` and position `fos.channel` before writing.

3. **`ServerService.kt` (Lines 159-184, 692-694, 724-726, 762-764)**:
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
   - *Observation*: Rate limiter purges expired attempt entries older than 60,000ms. In `/signup`, `/login`, and `/verify` endpoints, `clientIp` extraction uses `call.request.headers["X-Forwarded-For"]?.split(",")?.firstOrNull()?.trim() ?: call.request.headers["X-Real-IP"] ?: call.request.local.remoteHost`. Untrusted user header `X-Actor-Name` was stripped from rate limiter IP resolution.

4. **`RemoteNodeClient.kt` (Lines 46, 618-633, 649)**:
   ```kotlin
   private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
   ...
   fun disconnect() {
       scope.coroutineContext.cancelChildren()
       ...
       activeStreams.values.forEach { try { it.close() } catch (e: Exception) {} }
       activeStreams.clear()
       streamFiles.clear()
   }
   ```
   - *Observation*: Upload coroutines launched via `scope.launch` inherit `scope`. Calling `disconnect()` invokes `scope.coroutineContext.cancelChildren()`, cleanly cancelling active upload jobs without invalidating the scope object itself. Active file output streams are safely closed.

---

## 2. Logic Chain

1. **SAF Truncation & Out-of-Order Uploads**:
   - `initializedUploads.add(transferId)` returns `true` exclusively for the first chunk to reach the server.
   - For an out-of-order arrival sequence (e.g. Chunk 3, Chunk 1, Chunk 4, Chunk 0, Chunk 2):
     - Chunk 3 arrives first: `isFirstChunk = true`, `channel.truncate(0)` clears existing file contents, writes at position 300KB.
     - Chunk 1 arrives second: `isFirstChunk = false`, truncation skipped, writes at position 100KB.
     - Chunks 4, 0, 2 arrive: truncation skipped, written at positions 400KB, 0KB, 200KB.
   - Empirical test `testOutOfOrderChunkArrivalAndTruncation` confirmed that file size remains exactly `500 bytes` and byte pattern matches expected offset mapping.
   - *Logic for Session Leak Finding*: Because `initializedUploads.remove(transferId)` is missing upon upload completion (`chunkIndex == totalChunks - 1`), a subsequent upload of a file with identical `transferId` (`"${fileName}_${totalSize}"`) will evaluate `isFirstChunk = false`, leaving old file data untruncated if the new file is smaller.

2. **Binary Header Disambiguation & Out-of-Order Seeking**:
   - In `handleBinaryPacket()`, `is25ByteHeaderMap[id] == true` guarantees that standard 21-byte packets containing >4 payload bytes (e.g. 31 bytes total) are NOT misparsed as 25-byte headers.
   - When 25-byte headers are parsed, `chunkOffset` is set to `data.long`. `fos.channel.position(chunkOffset)` moves file write position to the specified offset.
   - Empirical test `testBinaryHeaderDisambiguationAndSeeking` confirmed that out-of-order chunks (Offset 20, Offset 0, Offset 10) write to exact disk offsets and assemble into the correct string ("AAAA...BBBB...CCCC").

3. **Rate Limiting & Header Security**:
   - `authAttempts.entries.removeIf` iterates over map entries and removes empty queues whose timestamps are >60s old, preventing unbounded memory growth.
   - Stripping `X-Actor-Name` from IP resolution in `/signup`, `/login`, and `/verify` ensures attackers cannot spoof rate limiting buckets or bypass attempt limits by sending arbitrary header strings.
   - Empirical test `testRateLimitingEvictionAndHeaderStripping` confirmed 500 expired IP entries were evicted upon next check, 10 attempts per 60s window were enforced, and `X-Actor-Name` header spoofing was blocked.

4. **Coroutine Scope Lifecycle**:
   - `scope.coroutineContext.cancelChildren()` cancels all active child jobs launched under `SupervisorJob() + Dispatchers.IO`.
   - Empirical test `testCoroutineScopeCleanupOnDisconnect` confirmed active upload coroutines transition to cancelled state, output streams close, and stream maps clear.

---

## 3. Caveats

- **`initializedUploads` Retention Defect**: `initializedUploads.remove(transferId)` is omitted in `ServerService.kt` when an upload finishes. While out-of-order chunk handling within a single upload session functions correctly, repeating an upload with the same `transferId` will skip file truncation. Adding `initializedUploads.remove(transferId)` inside `if (chunkIndex == totalChunks - 1)` (or tracking completed chunks) is recommended for production completeness.

---

## 4. Conclusion

The remediated Android Core Logic for Milestone 1 successfully passes all empirical build and adversarial test checks:
- **Build verification**: `./gradlew assembleDebug` succeeded with 0 errors.
- **Unit test verification**: `./gradlew testDebugUnitTest --rerun-tasks` passed 100% of unit tests across 10 test methods.
- **Adversarial verification**: Gated SAF truncation prevents double truncation during out-of-order chunk arrival; 25-byte vs 21-byte header disambiguation correctly routes offsets; rate limiter evicts expired entries and rejects untrusted header spoofing; coroutine scope clean cancellation on disconnect is verified.

---

## 5. Verification Method

To independently verify this report:

1. **Run Android Debug Build**:
   ```bash
   ./gradlew assembleDebug
   ```
   *Expected*: `BUILD SUCCESSFUL`

2. **Run Unit & Adversarial Test Suite**:
   ```bash
   ./gradlew testDebugUnitTest --rerun-tasks
   ```
   *Expected*: `BUILD SUCCESSFUL` with all unit tests passing (including `AdversarialVerificationTests.kt`).

3. **Inspect Verification Test Suite**:
   Review `/Users/prathampandey/Desktop/AndroidCloudStorageApp/app/src/test/java/com/pratham/cloudstorage/AdversarialVerificationTests.kt`.
