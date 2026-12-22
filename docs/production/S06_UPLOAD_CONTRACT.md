# S06 — Versioned Upload Contract

Status belongs to the [master plan](../PRODUCTION_REPAIR_PLAN.md) and current evidence belongs to [PROGRESS](PROGRESS.md). This contract records the local S06 implementation boundary; it is not production approval and does not replace the required Android/SAF/P2P checks in [DEVICE_TEST_LEDGER](DEVICE_TEST_LEDGER.md).

## Contract version

All new resumable callers use `/api/uploads/v1`. The host implementation is mounted by `NodeVerifiedUploadRoutes` and persists its journal under `filesDir/upload-journal-v1`.

| Method | Route | Required proof/behavior |
| --- | --- | --- |
| `GET` | `/api/uploads/v1/context` | Current authenticated node/session/root identity and `UPLOAD` permission. Callers must bind subsequent work to this context. |
| `POST` | `/api/uploads/v1/init` | Strict JSON: `version`, `filename`, `targetPath`, `totalSize`, `totalChunks`, `chunkSize`, full-file `sha256`, and caller `fingerprint`. Existing destinations are rejected; they are never deleted implicitly. |
| `PUT` | `/api/uploads/v1/{64-hex-id}/chunk?chunkIndex=N` | One bounded body, exact expected length, lower-case `X-Chunk-Sha256`, current authority before/during/after provider I/O, and idempotent matching retry. |
| `GET` | `/api/uploads/v1/{64-hex-id}/status` | Durable journal state and acknowledged chunk hashes. Chunk acknowledgement alone is never final-file proof. |
| `POST` | `/api/uploads/v1/{64-hex-id}/complete` | Stages unique bytes, verifies the assembled hash and provider readback, commits only into an unoccupied destination, then verifies final readback. |
| `DELETE` | `/api/uploads/v1/{64-hex-id}` | Cancels only the bound work and confirms cleanup. An uncertain cleanup/publication result remains reviewable. |

`totalSize` may be zero. Empty files still send one zero-length chunk with the SHA-256 of the empty byte sequence. Chunk size is bounded to 5 MiB by the host; the native WebRTC caller uses 64 KiB requests to remain below DataChannel/JSON limits. Names are canonical segment-preserving UTF-8 paths; parent traversal, external paths, duplicate parameters and scope escapes are rejected.

## Caller migration

- Browser batch uploads (`UploadManager`) capture `/v1/context`, send every file independently, validate the returned upload identity and every chunk acknowledgement, and report `success` only after the final proof matches path, fingerprint, SHA-256 and byte count.
- Browser resumable uploads (`ResumableUploadManager`) capture `/v1/context` rather than the offline queue context. Resume identity includes the stable host storage identity, session/generation, destination, source hash, file metadata and transformation identity. Legacy metadata is quarantined and never adopted.
- Native `RemoteNodeClient` uses the same context/init/chunk/complete proof sequence over the authenticated DataChannel. It waits for each response before progressing and calls completion only after matching final proof.
- Old in-process resumable registrations were removed. Legacy `/api/uploads/init`, `/api/uploads/{id}/...`, folder-manifest, archive and raw chunk callers are currently rejected at the host boundary with `410 UPLOAD_CONTRACT_V1_REQUIRED`; the remaining archive/stream adapter migration is still open in S06 and S08. This explicit response prevents silent data mutation while compatibility work remains tracked.
- Relay/P2P forwarding now rejects those legacy upload paths before allocating a stream buffer and returns `UPLOAD_CONTRACT_V1_REQUIRED` through the transport error/response boundary. The generic stream helpers remain present only as compatibility surfaces; no current production caller may use them for upload publication until it supplies the v1 context/init/chunk/proof sequence.

## Recovery and collision rules

- Journal and chunk files are uniquely keyed by owner identity plus fingerprint and are fsynced before acknowledgement.
- The current product exposes no explicit overwrite command. An occupied final destination is therefore a conflict; there is no implicit overwrite or delete, which preserves the original during failed/repeated uploads. If a future product surface adds replacement, it must introduce a separately authorized, atomic replace contract rather than changing this conflict behavior implicitly.
- Provider/full-disk/authority failure before publication retains a resumable journal and removes only unpublished staging when cleanup is confirmed. A publication or cleanup response that is uncertain becomes `NEEDS_REVIEW`/`PUBLICATION_UNCONFIRMED` and is never automatically resent or destructively cleaned.
- The journal keeps at most 512 receipts. When it is full, the oldest cleanly `COMPLETED` or `CANCELLED` receipts are removed; unfinished ones, and any with an error, never are. A repeated upload whose receipt is gone meets the saved file and gets a conflict. If nothing can be removed, `init` answers 429.
- `init` and `chunk` touch only the private journal and take a lock per upload; `complete`, `cancel` and `status` also take the node's file mutex.
- Restart recovery reads the durable journal. `VERIFYING`/`PUBLISHING` work is converted to review state rather than being guessed complete. Stale provider partials require the provider-specific recovery check; no process-death result is counted as verified until that check is executed.

## Compatibility and rollback

The v1 contract is additive in the current local source while existing public/native transport procedures are being migrated. Rolling back only the browser or native caller would produce the explicit v1-required response and must not be used as a production rollout. Rollback must restore the matching host/caller pair and preserve the v1 journal directory. No deployment or publication has occurred for this S06 work.
