# Explorer 2 Handoff Report: Web Console Core Logic (Milestone 1)

## 1. Observation
The Web Console core logic resides in `/Users/prathampandey/Desktop/AndroidCloudStorageApp/ui/src/app/`. The following key observations were made directly during code inspection:

1. **Token Inconsistency**:
   - `ui/src/app/lib/StorageAdapter.ts`: Lines 53, 87, 116, 152, 189, 213 exclusively call `localStorage.getItem("cloud_storage_android_token") || ""`.
   - `ui/src/app/stores/useAuthStore.ts`: Lines 38-43 clear `cloud_storage_token`, `cloud_storage_android_token`, and `node_session_token`.
   - `ui/src/app/components/web/WebConsole.tsx`: Lines 247 & 258 inspect `sessionStorage.getItem('node_session_token') || localStorage.getItem('cloud_storage_token') || localStorage.getItem('cloud_storage_android_token')`.

2. **Vault Encryption Volatility**:
   - `ui/src/app/lib/crypto.ts`: Lines 1-5 store `export let vaultKey: CryptoKey | null = null;`.
   - `ui/src/app/lib/StorageAdapter.ts`: Lines 64-75 silently skip decryption when `getVaultKey()` is `null`, logging `console.error("Failed to decrypt item name", e)` instead of prompting re-authentication.

3. **Drag-and-Drop Traversal Unhandled Errors**:
   - `ui/src/app/components/web/WebConsole.tsx`: Lines 817-848 (`traverseFileTree`) invoke `item.file(successCallback)` and `dirReader.readEntries(successCallback)` without error callbacks, causing Promise hangs if a file/directory read fails.

4. **P2P Download Race Condition**:
   - `ui/src/app/hooks/p2pTransport.ts`: Lines 605-618 immediately execute `this.activeReceiver.complete(msg.sha256)` when `download_complete` arrives if `fileSize` is 0 or unstated, truncating binary chunks queued on the `files` channel.

5. **Missing Push Handler in Relay Transport**:
   - `ui/src/app/lib/p2p/RelayTransport.ts`: Lines 255-315 (`handleMessage`) handle `response` and `stream-response` but completely omit `msg.type === 'push'` handling, breaking real-time sync when connected via Relay.

6. **Status Polling Race Condition**:
   - `ui/src/app/hooks/console/useNodeStatus.ts`: Lines 69-92 listen for `agent-status` WS events while lines 96-99 poll HTTP status every 5 seconds, causing 404/504 HTTP poll responses to overwrite fresh WS `ONLINE` states.

---

## 2. Logic Chain
1. *From Obs 1*: Because `StorageAdapter.ts` only looks at `cloud_storage_android_token`, any Web Console user session (which stores tokens in `node_session_token` or `cloud_storage_token`) that triggers a direct HTTP fallback call in `StorageAdapter` will transmit `Authorization: Bearer ` (empty token), failing with `401 Unauthorized`.
2. *From Obs 2*: Because `vaultKey` is stored only in in-memory JS variable without key persistence or explicit `VaultLockedError` throwing, refreshing the browser or re-opening `/SecureVault` shows encrypted raw `.vault` filenames without prompting for unlock.
3. *From Obs 3*: Because `traverseFileTree` lacks error callbacks for file/dir read operations, an OS permission error or missing file during folder drag-and-drop leaves the Promise pending indefinitely, freezing the upload process.
4. *From Obs 4*: Because `p2pTransport.ts` assumes `fileSize > 0` before deferring completion, streaming folder downloads (where total size is 0 or unknown) complete instantly upon receiving `download_complete` on the control channel, truncating data chunks arriving on the files channel.
5. *From Obs 5*: Because `RelayTransport.ts` does not dispatch `p2p-push` events on receiving `type: 'push'`, all clients connected via Relay fallback lose real-time file updates and activity notifications.
6. *From Obs 6*: Because `useNodeStatus.ts` does not prioritize recent WebSocket `agent-status` events over HTTP status polling, stale HTTP 404/504 responses overwrite `ONLINE` state, causing status UI flickering.

---

## 3. Caveats
- Android native Kotlin code (`app/src/main/java/...`) was not examined as this scope is focused on Web Console Core Logic.
- Build & test verification for Web Console depends on `npm --prefix ui run build` or `cd ui && npm run build`.

---

## 4. Conclusion
The Web Console core logic suffers from key bugs across session/auth token management, vault key lifecycle, file transfer streaming, and real-time synchronization. Fixing these logic bugs (documented with proposed code fixes in `analysis.md`) will stabilize file transfers, prevent session drops, restore real-time sync under Relay mode, and eliminate UI status flickering for Milestone 1.

---

## 5. Verification Method
1. **Build Verification**:
   Run build command for Web Console:
   `cd ui && npm run build`
2. **File Inspection**:
   - Inspect `ui/src/app/lib/StorageAdapter.ts` for token retrieval using unified `getAuthToken()`.
   - Inspect `ui/src/app/components/web/WebConsole.tsx` for error callbacks in `traverseFileTree`.
   - Inspect `ui/src/app/hooks/p2pTransport.ts` for `isSizeKnown` check before completing downloads.
   - Inspect `ui/src/app/lib/p2p/RelayTransport.ts` for `msg.type === 'push'` event handling.
3. **Invalidation Conditions**:
   If direct `StorageAdapter` calls still use `localStorage.getItem("cloud_storage_android_token")` or `RelayTransport` ignores `type === 'push'`, verification fails.
