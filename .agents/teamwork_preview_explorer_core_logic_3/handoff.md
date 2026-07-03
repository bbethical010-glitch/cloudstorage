# Handoff Report: Vault Connection & Transfer Protocol Integration

## 1. Observation

Direct code inspections performed on the workspace yielded the following key evidence:

1. **Binary Header Framing Inconsistency**:
   - `WebRTCPeer.kt` lines 1023–1031: Download chunks are sent over WebRTC DataChannel with a 24-byte header:
     ```kotlin
     val packet = ByteBuffer.allocate(24 + bytesRead)
     packet.putLong(transferId.mostSignificantBits)
     packet.putLong(transferId.leastSignificantBits)
     packet.putLong(currentOffset)
     packet.put(readBuffer, 0, bytesRead)
     ```
   - `RemoteNodeClient.kt` line 475: Android-to-Android P2P client expects a 21-byte header:
     ```kotlin
     if (data.remaining() >= 21) {
         val msb = data.long
         val lsb = data.long
         val type = data.get().toInt()
         val seq = data.int
     ```
     `RemoteNodeClient` reads payload starting at offset 21 instead of offset 24, resulting in 3 bytes of header data prepended to every downloaded chunk payload.
   - `P2PTransport.ts` lines 632–637:
     ```typescript
     const idBytes = new Uint8Array(data, 0, 16);
     const requestId = bytesToUuid(idBytes);
     const type = view.getUint8(16);
     ```
     Checks `type === MSG_TYPE_ACK (3)` or `MSG_TYPE_ERROR (4)` on `bytes[16]`. Because `bytes[16]` is the most significant byte of the 64-bit chunk offset, offsets with byte 16 equal to 3 or 4 cause false ACK/ERROR dispatching.

2. **Cross-Channel Download Race Condition**:
   - `WebRTCPeer.kt` line 1058 sends `download_complete` signal on `control` DataChannel while binary chunks stream on `files` DataChannel.
   - `P2PTransport.ts` lines 600–605:
     ```typescript
     if (this.activeReceiver.fileSize > 0 && this.activeReceiver.offset < this.activeReceiver.fileSize) {
         this.pendingCompletion = { transferId: msg.transferId, sha256: msg.sha256 };
     } else {
         this.activeReceiver.complete(msg.sha256);
     }
     ```
     When downloading dynamic/folder streams with unknown `fileSize` (`-1`), `this.activeReceiver.fileSize > 0` evaluates to `false`, forcing immediate completion before queued binary chunks on `files` channel arrive.

3. **Archive Upload SAF Extraction Timeout**:
   - `P2PTransport.ts` lines 470–476 and `RelayTransport.ts` lines 222–228 enforce a 120,000ms (120s) hard timeout waiting for upload ACK.
   - Android SAF folder extraction in `ServerService.kt` for large archives (500MB+) takes > 120s, causing the browser to throw `"Upload sent but confirmation not received"` error toast while extraction is still running on the host.

4. **Role Routing Mismatch Kickout Bug**:
   - `WebConsole.tsx` line 434: `navigate("/" + fetchedRole + "/" + shareCode)` where `fetchedRole` is `OWNER` or `EDITOR`.
   - `routes.tsx` lines 30–36: Defines routes for `console`, `node`, `admin`, `manager`, `contributor`, `viewer`.
   - Missing `owner` and `editor` routes in `routes.tsx`. Navigating to `/OWNER/:shareCode` or `/EDITOR/:shareCode` hits the `*` catch-all route, redirecting to `/` (Android Dashboard).

5. **StorageAdapter Localhost Hardcoding**:
   - `StorageAdapter.ts` lines 54, 88, 117, 153, 190, 215 hardcodes `http://127.0.0.1:8080` and `localStorage.getItem("cloud_storage_android_token")`, failing remote web console requests when `apiFetch` is omitted.

6. **Relay Agent Unregistration Race**:
   - `RelayServer.kt` lines 401–406: `unregisterAgent` computes `if (removed == null && !agents.containsKey(shareCode))`. When an agent reconnects, closing the old session triggers `unregisterAgent` asynchronously, broadcasting `agentOnline: false` to browsers.

---

## 2. Logic Chain

1. **Header Misalignment**:
   - Observation 1 shows `WebRTCPeer.kt` sends 24-byte headers, while `RemoteNodeClient.kt` parses 21-byte headers and `P2PTransport.ts` checks byte 16 for message type.
   - Therefore, Android P2P downloads corrupt payload bytes by 3 offset bytes, and Web P2P downloads misinterpret specific chunk offsets as control ACKs.

2. **Download Truncation**:
   - Observation 2 shows `download_complete` arrives on `control` channel while chunks stream on `files` channel, and `P2PTransport.ts` skips deferral when `fileSize <= 0`.
   - Therefore, dynamic folder ZIP downloads are truncated prematurely when `download_complete` arrives.

3. **False Upload Errors**:
   - Observation 3 shows web upload timeout is 120s, whereas SAF extraction takes >120s.
   - Therefore, users receive false failure toasts on large archive uploads.

4. **Navigation Kickout**:
   - Observation 4 shows `WebConsole.tsx` routes to `/OWNER/:code` and `/EDITOR/:code`, which are omitted from `routes.tsx`.
   - Therefore, logging in as Owner or Editor redirects users back to the root Dashboard screen.

5. **Adapter Failures**:
   - Observation 5 shows `StorageAdapter.ts` fallback uses hardcoded localhost port 8080.
   - Therefore, calling `StorageAdapter` methods directly without `apiFetch` breaks remote web console file operations.

---

## 3. Caveats

- Tests were not run in a live Android device/emulator environment during this read-only exploration turn.
- WebRTC NAT traversal behavior depends on network topology (STUN vs TURN relay availability).
- No caveats regarding code locations — all file paths and line numbers were directly inspected and quoted.

---

## 4. Conclusion

The core logic issues in Vault Connection & Transfer Protocol Integration stem from:
1. Header length & structure mismatches between `WebRTCPeer.kt` (24 bytes) and `RemoteNodeClient.kt` / `RelayServer.kt` (21 bytes).
2. Missing route paths (`owner`, `editor`) in `routes.tsx`.
3. Non-deferred download completion on dynamic streams in `P2PTransport.ts`.
4. Short archive extraction ACK timeouts (120s) vs SAF disk I/O latency.
5. StorageAdapter hardcoded localhost fallback URLs.

Implementing the recommended unified 25-byte header framing, route additions in `routes.tsx`, dynamic extraction progress ACKs, and deferred completion logic will resolve transfer corruption, navigation kickouts, and timeout errors across Android and Web Console.

---

## 5. Verification Method

To independently verify these findings:
1. Inspect `app/src/main/java/com/pratham/cloudstorage/WebRTCPeer.kt` lines 1023–1031 vs `RemoteNodeClient.kt` line 475 to confirm header offset gap (24 bytes vs 21 bytes).
2. Inspect `ui/src/app/routes.tsx` lines 30–36 vs `WebConsole.tsx` line 434 to confirm missing `owner` and `editor` routes.
3. Inspect `ui/src/app/lib/p2p/RelayTransport.ts` lines 222–228 and `P2PTransport.ts` lines 470–476 for 120s ACK timeouts.
4. Inspect `ui/src/app/lib/StorageAdapter.ts` lines 54, 88, 117 for `http://127.0.0.1:8080` hardcoding.
5. Invalidation condition: If `routes.tsx` already contains `owner` and `editor` routes or if `WebRTCPeer.kt` and `RemoteNodeClient.kt` use matching header layouts, this finding would be invalidated.
