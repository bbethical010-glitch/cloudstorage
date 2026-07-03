# Handoff Report — Challenger 2 (Web Console & Transport Stream Verification)

## 1. Observation

Empirical testing was executed across Web Console compilation (`ui/`), route definitions (`routes.tsx`), binary header stream parsing (`p2pTransport.ts`), session token propagation (`StorageAdapter.ts`), and vault key persistence (`crypto.ts`). The findings are:

### 1. Production Compilation (`ui/`)
- Command: `npm run build` in `/Users/prathampandey/Desktop/AndroidCloudStorageApp/ui`
- Output: `built in 1.71s`, generated `dist/index.html`, `dist/assets/index-Bmj8aRbB.css`, `dist/assets/index-B45dfTbm.js`.
- Result: **PASS** — Clean production compilation without build errors.

### 2. Route Definitions (`routes.tsx`)
- Executed empirical route resolution tests with `createMemoryRouter` (React Router v7).
- Routes for `/owner/:shareCode`, `/OWNER/:shareCode`, `/editor/:shareCode`, `/EDITOR/:shareCode`, `/manager/:shareCode`, `/viewer/:shareCode`, `/admin/:shareCode` all resolve correctly because React Router v7 matches path segments case-insensitively.
- Result: **PASS** (with minor observation that redundant uppercase path entries like `OWNER` exist but do not cause failures).

### 3. P2P Transport Layer (`p2pTransport.ts`)
- **[CRITICAL BUG 1] Unhandled `RangeError` on Short Control/ACK/END Packets**:
  - Location: `ui/src/app/hooks/p2pTransport.ts:652`
  - Code: `if (msgType === MSG_TYPE_ACK || msgType === MSG_TYPE_ERROR || msgType === MSG_TYPE_END) { const payloadBytes = new Uint8Array(data, 21); ... }`
  - Observation: Line 644 only checks `if (data.byteLength < 17) return;`. When an ACK or END packet arrives with byte length between 17 and 20 (e.g. 17-byte header: 16B UUID + 1B MsgType), calling `new Uint8Array(data, 21)` throws `RangeError: Start offset 21 is outside the bounds of the buffer`. This unhandled exception crashes the DataChannel message handler.
  - Reproducer: `.agents/teamwork_preview_challenger_core_logic_2/test_p2p.mjs`

- **[CRITICAL BUG 2] Header Format Mismatch Between `uploadStream` and `handleFilesBinaryChunk` (Payload Data Corruption)**:
  - Location: `ui/src/app/hooks/p2pTransport.ts:457-461` vs `ui/src/app/hooks/p2pTransport.ts:677-683`
  - Code:
    - `uploadStream` constructs DATA packets with a 21-byte header: `16B UUID` + `1B Type(0)` + `4B SeqNum` + `Payload` (`startPacket.set(chunkSlice, 21)`).
    - `handleFilesBinaryChunk` receives DATA packets (`msgType === 0`) expecting a 25-byte header: `16B UUID` + `1B Type(0)` + `8B Offset` + `Payload` (`payload = new Uint8Array(data, 25)`).
  - Observation: When uploading files via P2P stream, the receiver parses the 4-byte sequence number plus the first 4 bytes of data as an 8-byte chunk offset, and strips the first 4 bytes from every chunk payload, causing severe payload data corruption.
  - Reproducer: `.agents/teamwork_preview_challenger_core_logic_2/test_p2p_mismatch.mjs`

### 4. Session Token Handling & Crypto (`StorageAdapter.ts` & `crypto.ts`)
- **[HIGH BUG 3] Missing Authorization Token on P2P API Requests**:
  - Location: `ui/src/app/lib/StorageAdapter.ts:26-236`
  - Observation: In `listFiles`, `deleteItem`, `renameItem`, `createFolder`, `moveItems`, and `getStorageStats`, when `apiFetch` (the P2P WebRTC transport fetch adapter) is passed, zero `Authorization: Bearer ${token}` headers are included in the request. `p2pTransport.fetch` does not automatically attach authorization headers. As a result, all P2P API calls fail authentication when the host node requires session tokens.
  - Reproducer: `.agents/teamwork_preview_challenger_core_logic_2/test_storage_adapter.mjs`

- **[HIGH BUG 4] Vault Key Persistence Broken Across Page Reloads**:
  - Location: `ui/src/app/lib/crypto.ts:15-33`
  - Code: `getVaultKey()` is a synchronous function returning `CryptoKey | null`. When restoring key from `sessionStorage` (`vault_raw_key`), it invokes `window.crypto.subtle.importKey(...)` which returns a Promise asynchronously. `getVaultKey()` returns immediately before the promise resolves, returning `null`.
  - Observation: On page reload, the first call to `getVaultKey()` returns `null`. `StorageAdapter.listFiles` immediately throws `VAULT_LOCKED` error, locking the vault despite valid keys stored in `sessionStorage`.
  - Reproducer: `.agents/teamwork_preview_challenger_core_logic_2/test_crypto_async_bug.mjs`

- **[MEDIUM BUG 5] Malformed Authorization Header on Unauthenticated HTTP Requests**:
  - Location: `ui/src/app/lib/StorageAdapter.ts:3-10, 64, 100, 130, 168, 205, 229`
  - Observation: When no session token is stored, `getAuthToken()` returns `''`. Direct HTTP fetch calls attach `headers: { Authorization: 'Bearer ' }` (with a trailing space and empty string), causing malformed header errors on server endpoints instead of omitting the header or throwing an unauthenticated error.

---

## 2. Logic Chain

1. **Production Compilation**: Executed `npm run build` in `ui/`. Vite transformed 2209 modules and emitted minified dist bundles without warnings or errors.
2. **Short Binary Frame Exception**: `p2pTransport.ts` handles control/ACK frames assuming all non-DATA frames have at least 21 bytes (`16B UUID` + `1B Type` + `4B SeqNum`). When an ACK/END frame is sent with fewer than 21 bytes (e.g. 17 bytes), creating `new Uint8Array(data, 21)` fails at array buffer instantiation with `RangeError: Start offset 21 is outside the bounds of the buffer`.
3. **Stream Payload Mismatch**: In `p2pTransport.ts`, `uploadStream` uses a 21-byte header (`16B UUID` + `1B Type` + `4B SeqNum`) for `MSG_TYPE_DATA` (0). `handleFilesBinaryChunk` was updated to parse 25-byte headers (`16B UUID` + `1B Type` + `8B Offset`) for `MSG_TYPE_DATA` (0). This mismatch causes `handleFilesBinaryChunk` to slice payloads starting at offset 25 instead of 21, stripping the first 4 bytes of data from every chunk.
4. **P2P API Auth Omission**: `StorageAdapter.ts` only sets `Authorization: Bearer ${token}` inside the `else` block (when `apiFetch` is undefined). When operating in WebRTC/P2P mode (`apiFetch` provided), `StorageAdapter` passes request options without an `Authorization` header, and `p2pTransport.fetch` passes options as-is. P2P API requests thus lack auth credentials.
5. **Vault Key Restore Failure**: `crypto.ts` exports synchronous `getVaultKey(): CryptoKey | null`. Because Web Crypto `crypto.subtle.importKey` is asynchronous, `getVaultKey()` cannot populate `vaultKey` synchronously during initial execution after a page refresh, returning `null` to callers.

---

## 3. Caveats

- Android native compilation was previously verified by Worker 1 (`./gradlew assembleDebug` passed).
- All reported bugs were empirically reproduced via isolated JS test harnesses executed against actual codebase modules.

---

## 4. Conclusion

Web Console production build succeeds cleanly. However, **VERDICT: FAIL / BLOCKED**.
Milestone 1 transport stream integrity and session token handling contain 4 critical/high bugs:
1. `RangeError` exception in `p2pTransport.ts` on short ACK/END frames.
2. Binary header offset mismatch between `uploadStream` (21B) and `handleFilesBinaryChunk` (25B) corrupting P2P file uploads.
3. Missing `Authorization` token headers in `StorageAdapter.ts` for all P2P API requests.
4. Broken synchronous vault key restoration in `crypto.ts` locking out users on page reload.

---

## 5. Verification Method

To verify these findings independently, execute the test scripts created in the challenger working directory:

1. **Web Build Verification**:
   ```bash
   cd /Users/prathampandey/Desktop/AndroidCloudStorageApp/ui && npm run build
   ```
2. **P2P Binary Header Exceptions & Mismatch Verification**:
   ```bash
   node /Users/prathampandey/Desktop/AndroidCloudStorageApp/.agents/teamwork_preview_challenger_core_logic_2/test_p2p.mjs
   node /Users/prathampandey/Desktop/AndroidCloudStorageApp/.agents/teamwork_preview_challenger_core_logic_2/test_p2p_mismatch.mjs
   ```
3. **StorageAdapter Token & Crypto Key Verification**:
   ```bash
   node /Users/prathampandey/Desktop/AndroidCloudStorageApp/.agents/teamwork_preview_challenger_core_logic_2/test_storage_adapter_bundled.mjs
   node /Users/prathampandey/Desktop/AndroidCloudStorageApp/.agents/teamwork_preview_challenger_core_logic_2/test_crypto_async_bug_bundled.mjs
   ```
