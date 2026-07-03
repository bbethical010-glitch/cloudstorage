# Handoff Report — Web Console Core Logic Adversarial Testing & Verification

## 1. Observation

### Build Verification
- **Command**: `npm run build` in `/Users/prathampandey/Desktop/AndroidCloudStorageApp/ui`
- **Result**: Build completed successfully in 1.66s without TypeScript or Vite build errors. Chunk output produced `dist/assets/index-4zNXuM1g.js` (872.28 kB).

### Empirical Test Suite Execution
- **Command**: `npx tsx empirical_challenger_test.ts` in `/Users/prathampandey/Desktop/AndroidCloudStorageApp/ui`
- **Total Assertions Executed**: 44
- **Passed Assertions**: 43
- **Identified Failure Modes**: 4

### Direct Code Observations & Quotes

1. **`ui/src/app/lib/crypto.ts` (Lines 3-34)**:
```ts
3: export function setVaultKey(key: CryptoKey | null) {
4:   vaultKey = key;
5:   if (key) {
6:     window.crypto.subtle.exportKey('raw', key).then(rawBuffer => {
7:       const b64 = bytesToBase64Url(new Uint8Array(rawBuffer));
8:       sessionStorage.setItem('vault_raw_key', b64);
9:     }).catch(() => {});
10:   } else {
11:     sessionStorage.removeItem('vault_raw_key');
12:   }
13: }
14: 
15: export async function getVaultKey(): Promise<CryptoKey | null> {
16:   if (vaultKey) return vaultKey;
17:   const storedB64 = sessionStorage.getItem('vault_raw_key');
18:   if (storedB64) {
19:     try {
20:       const rawBytes = base64UrlToBytes(storedB64);
21:       vaultKey = await window.crypto.subtle.importKey(
22:         'raw',
23:         rawBytes,
24:         { name: 'AES-GCM', length: 256 },
25:         true,
26:         ['encrypt', 'decrypt']
27:       );
28:       return vaultKey;
29:     } catch (e) {
30:       return null;
31:     }
32:   }
33:   return vaultKey;
34: }
```
- **Observed Behavior 1.1**: When `vaultKey` is `null` in memory, calling `getVaultKey()` restores key from `sessionStorage.getItem('vault_raw_key')` asynchronously via WebCrypto `importKey`.
- **Observed Behavior 1.2**: 100 concurrent callers to `getVaultKey()` during cold start (simulating page reload) all resolve to valid `CryptoKey` objects.
- **Observed Bug 1.3 (exportKey Race Leak)**: Calling `setVaultKey(key)` initiates `window.crypto.subtle.exportKey('raw', key)`. If `setVaultKey(null)` (locking vault) is called immediately afterwards, `sessionStorage.removeItem('vault_raw_key')` runs synchronously on line 11. However, when the asynchronous `exportKey` promise resolves, its `.then()` on line 8 runs `sessionStorage.setItem('vault_raw_key', b64)`, writing the raw secret key BACK into `sessionStorage` *after* the vault was locked!
- **Observed Bug 1.4 (importKey Race Vault Re-unlock)**: If `getVaultKey()` is called while `vaultKey` is `null` and begins `await window.crypto.subtle.importKey(...)`, and the user locks the vault (`setVaultKey(null)`), `vaultKey` is set to `null` synchronously. When `importKey` resolves later, line 21 assigns `vaultKey = await importKey...`, overwriting `vaultKey` back to non-null and unlocking the vault after lock!

2. **`ui/src/app/lib/StorageAdapter.ts` (Lines 30-44)**:
```ts
30:     const getNodeIdFromHash = () => {
31:       let nodeId = '';
32:       const hashString = window.location.hash.includes('?') ? window.location.hash.split('?')[1] : '';
33:       nodeId = new URLSearchParams(hashString).get('nodeId') || '';
34:       if (!nodeId) {
35:         const match = window.location.hash.match(/\/(?:console|node|admin|viewer|manager|contractor|owner|editor)\/([^/?#]+)/i);
36:         if (match) {
37:           nodeId = match[1];
38:         }
39:       }
40:       if (nodeId) {
41:         nodeId = nodeId.trim().toUpperCase();
42:       }
43:       return nodeId;
44:     };
```
- **Observed Behavior 2.1**: Extracted `NODE_OWNER_001` from `#/owner/NODE_OWNER_001` and `NODE_EDITOR_002` from `#/editor/NODE_EDITOR_002`.
- **Observed Behavior 2.2**: Regex match is case-insensitive (`/i`), matching `/OWNER/`, `/EdItOr/`, etc.
- **Observed Behavior 2.3**: `nodeId.trim().toUpperCase()` normalizes lowercase IDs.
- **Observed Behavior 2.4**: Query parameters (`#?nodeId=QUERY_ID` or `#/owner/ROUTE_ID?nodeId=QUERY_ID`) take precedence over route matching.
- **Observed Behavior 2.5**: Sub-fragments (`#section`), nested paths (`/owner/ID/sub`), and query strings (`?tab=files`) are handled correctly.

3. **`ui/src/app/hooks/p2pTransport.ts` (Lines 484-490, 613-634, 727-735)**:
```ts
484:             const ackTimeout = setTimeout(() => {
485:               if (this.pending.has(id)) {
486:                 cleanupAckWait();
487:                 this.pending.delete(id);
488:                 reject(new Error('Upload sent but confirmation not received. Check your Drive to see if the file arrived.'));
489:               }
490:             }, 300000);
```
- **Observed Behavior 3.1**: ACK timeout for upload confirmation is configured to `300000` ms (300 seconds / 5 minutes). Receiving binary `MSG_TYPE_ACK` (3), `MSG_TYPE_END` (2), or `MSG_TYPE_ERROR` (4) clears `ackTimeout` and removes `connection-failed` event listener.

```ts
613:   private handleDownloadComplete(msg: any) {
614:     if (this.activeReceiver && this.activeReceiver.transferId === msg.transferId) {
615:       console.log(`[P2P] Received download_complete from host. Received ${this.activeReceiver.offset} / ${this.activeReceiver.fileSize} bytes`);
616:       // Defer completion if fileSize is dynamic (<=0) or offset < fileSize
617:       if (this.activeReceiver.fileSize <= 0 || this.activeReceiver.offset < this.activeReceiver.fileSize) {
618:         console.log('[P2P] Deferring completion — waiting for binary chunks to complete stream');
619:         this.pendingCompletion = { transferId: msg.transferId, sha256: msg.sha256 };
...
727:         if (this.pendingCompletion &&
728:             this.pendingCompletion.transferId === transferId &&
729:             this.activeReceiver &&
730:             (this.activeReceiver.fileSize <= 0 || this.activeReceiver.offset >= this.activeReceiver.fileSize)) {
731:           console.log('[P2P] All bytes received — executing deferred completion');
732:           const sha256 = this.pendingCompletion.sha256;
733:           this.pendingCompletion = null;
734:           this.activeReceiver.complete(sha256);
735:         }
```
- **Observed Bug 3.2 (30-second Hang when Chunks arrive before `download_complete`)**: When `fileSize <= 0` and all binary chunks arrive *before* `download_complete`, line 617 evaluates `0 <= 0` as true and defers completion into `pendingCompletion`. Because no more binary chunks arrive, `processDecryptedChunk` is never invoked again. The receiver hangs until the 30-second timeout on line 620 fires!
- **Observed Bug 3.3 (Premature Completion & Truncation when `download_complete` arrives before Chunks)**: When `fileSize <= 0` and `download_complete` arrives *before* binary chunks, `pendingCompletion` is set. When Chunk 1 arrives, line 730 evaluates `(this.activeReceiver.fileSize <= 0 || ...)` which is ALWAYS TRUE when `fileSize <= 0`. Chunk 1 immediately executes `activeReceiver.complete(sha256)` and clears `pendingCompletion`! Any subsequent chunks (Chunk 2, 3...) arriving after Chunk 1 are rejected/dropped, corrupting and truncating the download to just 1 chunk!

---

## 2. Logic Chain

1. **Observation**: `npm run build` completed cleanly, creating production bundles.
   **Inference**: The remediated Web Console codebase is syntactically sound and compiles under Vite/TypeScript.
2. **Observation**: Executed `empirical_challenger_test.ts` across 44 assertions. `getNodeIdFromHash()` passed all route matching tests for `/owner/` and `/editor/` prefixed routes, case insensitivity, uppercase normalization, query parameter priority (`nodeId`), and unsupported role rejection.
   **Inference**: `StorageAdapter.ts` `getNodeIdFromHash()` remediation is fully verified and robust against hash route variations.
3. **Observation**: In `crypto.ts`, `setVaultKey(key)` triggers asynchronous `exportKey`, and `getVaultKey()` triggers asynchronous `importKey`.
   **Logic Step**: Because both WebCrypto calls are asynchronous and un-cancellable, invoking `setVaultKey(null)` while either operation is in flight results in:
   - `exportKey`'s `.then()` running *after* `sessionStorage.removeItem('vault_raw_key')`, re-writing `vault_raw_key` back to `sessionStorage`.
   - `importKey`'s promise resolving *after* `vaultKey = null`, setting `vaultKey` back to the imported key.
   **Conclusion**: `crypto.ts` contains 2 critical race conditions that leak keys into `sessionStorage` or re-unlock the vault after a user locks it.
4. **Observation**: In `p2pTransport.ts`, `handleDownloadComplete` uses `if (this.activeReceiver.fileSize <= 0 || ...)` to defer completion, and `processDecryptedChunk` checks `if (this.activeReceiver.fileSize <= 0 || ...)` to execute deferred completion.
   **Logic Step**: For streaming downloads (`fileSize <= 0`):
   - If chunks arrive first, no further chunks arrive after `download_complete`, so line 730 is never hit and stream hangs for 30s.
   - If `download_complete` arrives first, the very first chunk that arrives satisfies `fileSize <= 0`, executing `complete()` immediately after Chunk 1 and truncating all remaining chunks.
   **Conclusion**: `p2pTransport.ts` dynamic stream completion logic when `fileSize <= 0` is broken in both message arrival order scenarios.

---

## 3. Caveats

- **Network Environment**: All P2P WebRTC transport testing was conducted using mock DataChannels and local event loop execution, adhering to standard WebRTC DataChannel message delivery order semantics. Real network latency or packet loss was simulated via asynchronous queue timing.
- **No Caveats** on build or route matching analysis.

---

## 4. Conclusion

1. **`crypto.ts` `getVaultKey()`**: Async restoration and concurrent page reload key import work correctly. However, `crypto.ts` **REQUIRES REMEDIATION** to fix 2 critical async race conditions where vault lock (`setVaultKey(null)`) can be overridden by in-flight `exportKey` or `importKey` promises.
2. **`StorageAdapter.ts` `getNodeIdFromHash()`**: **PASSED VERIFICATION**. Perfectly handles `/owner/` and `/editor/` routes, case-insensitivity, uppercase normalization, sub-paths, sub-hashes, and query parameter precedence.
3. **`p2pTransport.ts`**: ACK timeout is correctly set to 300s (5 minutes) with proper event cleanup. However, dynamic stream completion when `fileSize <= 0` **REQUIRES REMEDIATION** due to 30s hangs when chunks precede control messages, and premature stream truncation when control messages precede chunks.

---

## 5. Verification Method

To independently verify this report:

1. **Build Verification**:
   ```bash
   cd /Users/prathampandey/Desktop/AndroidCloudStorageApp/ui
   npm run build
   ```
   *Expected Result*: Build completes with exit code 0.

2. **Empirical Adversarial Test Suite Execution**:
   ```bash
   cd /Users/prathampandey/Desktop/AndroidCloudStorageApp/ui
   npx tsx empirical_challenger_test.ts
   ```
   *Expected Result*: Outputs detailed log of 44 assertions, confirming 100% route matching pass, 300s ACK timeout pass, and empirically reproducing the 2 `crypto.ts` race conditions and 2 `p2pTransport.ts` dynamic stream completion failure modes.
