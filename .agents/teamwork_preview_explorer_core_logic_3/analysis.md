# Core Logic Investigation: Vault Connection & Transfer Protocol Integration

## 1. Overview & Architecture Summary

Easy Storage Cloud connects Android storage nodes and Web Console (or peer Android) clients through a hybrid network architecture:
1. **WebRTC P2P Primary Transport**: Direct peer-to-peer connection between browser/client and Android node via two RTCDataChannels:
   - `control`: JSON RPC text channel for authentication, navigation, metadata, and status signaling.
   - `files`: Binary channel for chunked file streaming, archive uploads, and file downloads.
2. **Ktor Relay Gateway Server** (`relay/src/main/kotlin/com/pratham/cloudstorage/relay/RelayServer.kt`):
   - Brokers WebRTC signaling (`/signal/{shareCode}` for browsers, `/agent/connect` for Android nodes).
   - Serves as HTTP/WebSocket fallback proxy (`/api/*`) when direct P2P connectivity is blocked by symmetric NATs or firewalls.
3. **Embedded Android Ktor Node** (`ServerService.kt`):
   - Runs an embedded Ktor HTTP server on port 8080.
   - Enforces RBAC session authentication (`VaultRole`: `Owner`, `Manager`, `Editor`, `Viewer`).
   - Interacts with Android Storage Access Framework (SAF) via `DocumentFile` and `DocumentsContract`.

---

## 2. Comprehensive Protocol & Handshake Matrix

| Interface / Component | Primary Protocol | Binary Framing | Auth Mechanism | Handshake & Session Flow |
|---|---|---|---|---|
| **Web Console ↔ Android Node (P2P)** | WebRTC DataChannels (`control` & `files`) | 24-byte header: `16B UUID` + `8B Offset` + `Payload` | `Authorization: Bearer <token>` in JSON `req` envelope over `control` DC | WebRTC SDP Offer/Answer over Relay WS -> DataChannels Open -> Auth check via `/api/storage` |
| **Web Console ↔ Relay Fallback** | HTTP / WebSocket Proxy | 21-byte header: `16B UUID` + `1B Type (0)` + `4B SeqNum` + `Payload` | `Authorization: Bearer <token>` + `X-Node-Id: <shareCode>` header/query | Relay proxies HTTP request over WS to Android `RelayTunnelClient`, which executes on `http://127.0.0.1:8080` |
| **Android Client ↔ Remote Node (P2P)** | WebRTC DataChannel (`files`) | 21-byte header: `16B UUID` + `1B Type` + `4B SeqNum` + `Payload` | `POST /api/auth/login` JSON over DataChannel -> Stores `sessionToken` | WebRTC SDP Offer/Answer -> `performAuthHandshake()` -> Sets `CONNECTED` |
| **Android Node ↔ Relay Tunnel** | Ktor Client WebSocket (`/agent/connect`) | 21-byte header: `16B UUID` + `1B Type` + `4B SeqNum` + `Payload` | Node registers with `nodeId` (`shareCode`) | `RelayTunnelClient` connects to Relay -> verifies local Ktor ready -> sends `register` envelope |

---

## 3. Key Findings & Cross-Platform Inconsistencies

### Finding 1: Binary Streaming Protocol Heterogeneity & Header Corruption
- **Observation**:
  - `WebRTCPeer.kt` (`StreamingDownloadSession`, line 1023-1031) constructs binary download chunks with a **24-byte header**: `16-byte UUID` + `8-byte Offset (Long)` + `Payload`.
  - `P2PTransport.ts` (`handleFilesBinaryChunk`, lines 632-667) expects a 24-byte header for binary chunks, but checks `bytes[16]` against message type enum values (`MSG_TYPE_ACK`=3, `MSG_TYPE_ERROR`=4).
  - `RemoteNodeClient.kt` (`handleBinaryPacket`, line 475) expects a **21-byte header**: `16-byte UUID` + `1-byte Type` + `4-byte SeqNum`. When `RemoteNodeClient` connects to `WebRTCPeer.kt`, it reads payload starting at offset 21 instead of offset 24, inserting 3 bytes of header offset data into the start of every downloaded chunk and corrupting the file.
  - `RelayServer.kt` (lines 461-468) and `RelayTunnelClient.kt` (lines 470-478) construct and parse **21-byte headers** (`16B UUID + 1B Type + 4B SeqNum`) for streaming over the Relay fallback.
- **Impact**:
  - Downloading files between Android App A and Android App B over P2P results in corrupted files.
  - In `P2PTransport.ts`, when a 64-bit chunk offset has byte 16 equal to `3` or `4`, the browser misinterprets a binary file chunk as an ACK or ERROR frame, failing active uploads/downloads.

### Finding 2: Cross-Channel Race Conditions & Early Download Completion Truncation
- **Observation**:
  - In WebRTC P2P, binary file data is streamed on the `files` DataChannel while `download_complete` JSON signal is sent on the `control` DataChannel (`WebRTCPeer.kt` line 1058).
  - Because DataChannels operate independently, `download_complete` can arrive on `control` channel BEFORE the last binary chunks queued on `files` channel finish executing in JavaScript.
  - In `P2PTransport.ts` (lines 600-618), completion deferral checks `if (this.activeReceiver.fileSize > 0 && this.activeReceiver.offset < this.activeReceiver.fileSize)`. When `fileSize` is unknown (-1) (such as folder ZIP streaming or dynamic streams), `fileSize > 0` evaluates to `false`.
- **Impact**:
  - Folder ZIP downloads or dynamic streams are completed prematurely, causing truncated, unopenable ZIP files on the client.

### Finding 3: SAF Extraction Latency & Upload ACK Timeout Mismatch
- **Observation**:
  - `P2PTransport.ts` (lines 470-476) and `RelayTransport.ts` (lines 222-228) enforce a strict 120-second timeout waiting for the final ACK (`MSG_TYPE_ACK`) after sending all tar archive chunks.
  - On Android, `ServerService.kt` extracts uploaded `.tar` archives directly into SAF storage using `DocumentFile`. Extracting large archives (500MB+ or thousands of small files) can take 3 to 5 minutes due to Android SAF I/O overhead.
- **Impact**:
  - After 120 seconds, the browser throws an error: `"Upload sent but confirmation not received"`.
  - The user sees an error toast, even though the Android node is still successfully extracting files in the background.

### Finding 4: Role Route Navigation Kickout Bug
- **Observation**:
  - In `WebConsole.tsx` (line 434), upon successful authentication or role determination, the console navigates to `/${fetchedRole}/${shareCode}` (e.g. `/OWNER/E9455A2DC9` or `/EDITOR/E9455A2DC9`).
  - `routes.tsx` (lines 30-36) defines routes for:
    - `console/:shareCode`
    - `node/:shareCode`
    - `admin/:shareCode`
    - `manager/:shareCode`
    - `contributor/:shareCode`
    - `viewer/:shareCode`
  - `routes.tsx` is MISSING routes for `owner/:shareCode` and `editor/:shareCode`!
- **Impact**:
  - Any user authenticated as `OWNER` or `EDITOR` is routed to `/OWNER/:shareCode` or `/EDITOR/:shareCode`, hits the catch-all `*` wildcard route, and is immediately redirected to `/` (Android Dashboard), kicking them out of the Web Console!

### Finding 5: Token Storage Key Pollution & Hardcoded Localhost in StorageAdapter
- **Observation**:
  - `StorageAdapter.ts` fallback fetch calls (lines 54, 88, 117, 153, 190, 215) hardcode `fetch("http://127.0.0.1:8080" + endpoint)` AND read `localStorage.getItem("cloud_storage_android_token")`.
  - `useAuthStore.ts` and `WebConsole.tsx` store the active session token in `sessionStorage.getItem("node_session_token")` and `localStorage.getItem("cloud_storage_token")`.
- **Impact**:
  - Direct calls to `StorageAdapter` methods without passing `apiFetch` fail with network errors on remote browser sessions.

### Finding 6: Relay Agent Registration Race & Disconnect Flapping
- **Observation**:
  - In `RelayServer.kt` (lines 395-407), when an Android node reconnects (`RelayTunnelClient.kt`), `registerAgent` adds the new session and closes the previous session.
  - Closing the previous session triggers `unregisterAgent` for the old session. If execution overlaps, `unregisterAgent` evaluates `!agents.containsKey(shareCode)` during cleanup and broadcasts `{"type":"status","agentOnline":false}` to all browsers.
- **Impact**:
  - Browsers receive transient `agentOnline: false` signals, tearing down active WebRTC channels and triggering backoff loops.

### Finding 7: Android RemoteNodeClient Unrecovered 401 Session Expiry
- **Observation**:
  - In `RemoteNodeClient.kt` (`handleTextResponse`, lines 393-398), receiving HTTP 401 Unauthorized from a remote node transitions `_connectionStatus` to `ERROR` without attempting to re-authenticate using saved credentials.
- **Impact**:
  - Peer-to-peer connections between Android devices stall permanently on session expiration.

---

## 4. Concrete Fix Strategies & Recommendations

### Strategy 1: Unified Binary Framing Header Standard
- **Unified Header Definition**:
  Standardize all binary frame headers across WebRTC P2P DataChannels, Relay WebSocket proxy, and Android `RemoteNodeClient` to a single 25-byte binary structure:
  - Bytes 0..15 (16 bytes): Request / Transfer UUID (`msb` + `lsb`)
  - Byte 16 (1 byte): Frame Message Type (`0` = DATA, `1` = START, `2` = END, `3` = ACK, `4` = ERROR)
  - Bytes 17..24 (8 bytes): Chunk Offset (Big-Endian Uint64)
  - Bytes 25..end: Raw Payload bytes
- **Benefits**:
  - Disambiguates `msgType` from `offset` in `P2PTransport.ts`.
  - Prevents 3-byte header offset corruption in `RemoteNodeClient.kt`.
  - Ensures seamless binary streaming across P2P and Relay fallback.

### Strategy 2: Absolute Completion Deferral for Streamed Downloads
- **Fix in `P2PTransport.ts`**:
  - Modify `handleDownloadComplete`: Defer execution of `activeReceiver.complete(sha256)` until all binary chunks for `transferId` have been written to disk/memory, REGARDLESS of whether `fileSize` is known or `-1`.
  - Add explicit `MSG_TYPE_END` frame on binary `files` channel at the conclusion of download streaming from `WebRTCPeer.kt`.

### Strategy 3: Dynamic SAF Extraction Heartbeats & Extended ACK Timeouts
- **Fix in `WebRTCPeer.kt` & `ServerService.kt`**:
  - During archive extraction, send periodic progress signals over `control` channel: `{"type": "extracting_progress", "uploadId": "...", "extracted": 150, "total": 1000}`.
  - Extend client ACK timeout in `P2PTransport.ts` and `RelayTransport.ts` to 300 seconds (5 minutes) when receiving `extracting` status updates.

### Strategy 4: Route Definition Alignment in `routes.tsx`
- **Fix in `routes.tsx`**:
  Add explicit routes for `owner` and `editor`:
  ```typescript
  { path: "owner/:shareCode", Component: WebConsole },
  { path: "editor/:shareCode", Component: WebConsole },
  ```
  And normalize `fetchedRole` to lowercase when constructing navigation paths in `WebConsole.tsx`.

### Strategy 5: Unify StorageAdapter & Token Resolution
- **Fix in `StorageAdapter.ts`**:
  - Remove hardcoded `http://127.0.0.1:8080` URLs.
  - Use a centralized `resolveApiFetch()` helper that uses `apiFetch` or falls back to relative `/api/*` requests with token from `sessionStorage.getItem("node_session_token") || localStorage.getItem("cloud_storage_token")`.

### Strategy 6: Atomic Agent Registration in Relay Server
- **Fix in `RelayServer.kt`**:
  - Update `unregisterAgent` to check session identity atomically: `agents.remove(shareCode, session)`.
  - Broadcast `agentOnline: false` ONLY if `agents.containsKey(shareCode)` is false AFTER atomic removal.

### Strategy 7: Auto Re-authentication in `RemoteNodeClient.kt`
- **Fix in `RemoteNodeClient.kt`**:
  - On HTTP 401 response, automatically invoke `performAuthHandshake()` over DataChannel. If re-auth succeeds, retry the pending request.
