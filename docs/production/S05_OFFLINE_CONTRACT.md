# S05 durable offline queue and resume contract

Issue C1-08; S05 DEFERRED_TESTS after its verified local implementation checkpoint. This is the implementation/verification contract, not production approval; exact [S05 evidence](../../session/20261004_025831/s05_evidence.md) records local passes and missing target execution. Earlier S02–S04 target checks remain independently deferred.

## Confirmed roots and regression baseline

Production `ActionQueue` v1 stores file metadata only, rebuilds empty files with a forged size, assigns to the read-only `webkitRelativePath` getter, resolves writes on request success before transaction commit, lists/replays every user's work against current headers, and retries ambiguous mutations. Its cancellation can race subsequent status writes. `ResumableUploadManager` uses only filename/size/mtime for persisted IDs and reads mutable global credentials rather than a frozen host/destination/source identity.

Real Chrome/IndexedDB regressions in `ui/tests/relay-auth/offline-queue.spec.ts` reproduce empty-body SHA-256 after reload, folder-deserialization exception/stall, cross-node/principal queue exposure, dispatch to another node, acknowledged-but-aborted enqueue, and legacy metadata still pending. Exact attempt history belongs in PROGRESS/session evidence. Tests import production exports; storage is the actual browser IndexedDB, not a replica.

## Identity and storage

- Persist a versioned action with explicit HTTPS/loopback origin, public node ID, authoritative profile ID, SHA-256 session identity, server storage context, canonical target/source paths and original file descriptors/content hashes. No bearer token/password is stored in IndexedDB.
- Current S04 profile IDs are session-scoped. Until S15 supplies stable accounts, queue/resume ownership is conservatively **session-scoped** as well: browser reload with the same valid session can recover; a new login cannot silently adopt prior work, even with the same display name. Node/account/session changes never list/replay another owner's queue. Original records remain isolated for the original session or explicit local discard.
- The server supplies a validated storage-context ID tied to the selected root/owner and current listener incarnation. A different root/listener context invalidates automatic replay and requires deliberate review/requeue; a path spelling alone cannot authorize writing into a replacement root.
- Store immutable Blob bytes plus name/type/mtime/relative path/SHA-256 using real structured cloning. Rehydrate only verified bytes; never fabricate size/content. Preserve folder paths and genuinely empty files.
- Bound durable offline storage: at most 25 MiB of bytes per action, 100 MiB total and 100 queued records, with at most 1,000 source files/action. These are offline buffering limits, not claimed universal transfer limits. Larger inputs or denied/full/evicted/corrupt storage require explicit reselection/online handling; never claim queued success after failed persistence.
- Enqueue/update/cancel acknowledge only transaction commit. Open failures clear cached promises so a later attempt can recover. Connection version changes are handled/closed, not left to stall upgrades.
- Files view provides explicit browser-wide **Discard local offline queues** for expired/other-node records whose session cannot return. It releases cached bytes without issuing foreign host mutations; sent effects are not undone. Legacy resume and current-identity terminal resume metadata have separate explicit cleanup controls. Late callbacks cannot reinsert missing action records.
- Legacy v1/unbound/metadata-only records are quarantined from replay and ordinary scoped listing. Report a count and offer explicit local discard/requeue from original selected files; never guess an owner or recover nonexistent bytes. New records whose bytes disappear/corrupt become NEEDS_RESELECTION; reselection must match all original paths/metadata/hashes before accepting bytes.

## Replay, conflicts and cancellation

- Revalidate host/session/storage context before replay. Freeze issuing headers and check current identity at every asynchronous boundary; identity change/session expiry aborts remaining requests. A connection label/event does not itself authorize replay.
- Use atomic IndexedDB action claims and an origin-wide browser lock when available, preventing two tabs from dispatching the same pending operation. FIFO is durable, including any retained reorder control.
- Persist REPLAYING **before** a request. After reload/interruption, look up a server receipt; do not blindly send again. Missing/ambiguous receipts become NEEDS_REVIEW, not automatic retries. Unknown network/server failures are not evidence that a mutation did not execute.
- Add a scoped offline-operation protocol with at most **4,096 per-listener receipts** keyed by issuing session/action ID and immutable descriptor. It uses the same canonical authorization/current-authority checks as S04. Duplicate IDs cannot mutate twice or change payload/destination; exhausted receipt capacity returns 429 rather than evicting safety state. Listener restart changes storage context, so lost receipts cannot authorize stale replay.
- Offline delete/rename requires explicit review of current state and a server-issued strong source revision; changed/replaced sources and occupied destinations return CONFLICT without mutation. Folder revisions include descendants; forbidden mixed trees deny before mutation. mkdir/new-file uploads refuse existing names instead of overwriting or inventing success.
- Queued uploads use bounded new-file staging with size/hash validation and per-file receipts. Folder-relative destinations are preserved; acknowledge each completed file before advancing. Partial batch progress is visible; an uncertain file is reviewed, not silently resent. This does not consolidate or close S06's broader legacy/resumable upload guarantees.
- Relay file PUT uses the existing 64 KiB binary stream/buffer path, preserving method/query/context/fingerprint/session headers and exact bytes below Android's 8 MiB frame cap. Generic Base64 RPC would break the declared buffering limit; the real relay and actual Android proxy→host-handler regressions cover a 7 MiB + 17 byte input. This is protocol integration, not S07 streaming consolidation.
- Cancel before dispatch removes bytes/work. During dispatch it aborts local I/O and requests scoped server cancellation; a committed or uncertain result is reported honestly. Stale replay callbacks cannot resurrect a cancelled record or mark unknown effects rolled back. Cleanup/discard releases cached bytes, and storage errors remain visible.
- An interrupted/cancelled folder batch may retain previously committed files or created parent directories. Inspect them; local discard/cancellation never claims rollback of those effects.
- UI exposes pending/replaying/completed, needs-reselection, needs-review, conflict and cancellation results. No permanent-failure toast for a retryable/unknown result; no swallowed quota/cancel/replay error or cosmetic-only reorder.

## Resume manager boundary

- Resume keys include origin/node/profile/session/storage context, canonical destination, exact source SHA-256/name/size/mtime/relative path and transformation identity. Old unbound fingerprints are never adopted.
- Freeze explicit headers/base URL, validate status/chunk identifiers and ownership, abort on pause/cancel/identity switch, and acknowledge metadata transactions only at commit. Return terminal/error signals without stranding a replay Promise.
- Exact source hashing uses pinned `@noble/hashes` SHA-256 with 1 MiB Blob reads. Resume records/leases are transaction-bound; two live tabs cannot initialize one fingerprint concurrently. Pause settles an outstanding transformation without sending its eventual bytes. Native caller freezes the transformation key/identity and stops if it changes; existing vault-format completion remains S14.
- The two existing host resumable registrations have incomplete finalization (S06). Sending all chunks is not completed-file proof. Retain honest paused/unconfirmed/error behavior until an authoritative matching completion receipt exists; do not invent final bytes or silently restart an unknown upload.

## Required verification

1. Browser reload: exact hashes/paths/metadata for ordinary, folder and zero-byte files; actual queued upload request bodies and destination effects.
2. Node/profile/session/root switches during enqueue, replay, each file/chunk, cancel and resume; no foreign list/mutation or old-header substitution.
3. Actual IndexedDB quota/denial/transaction abort/open recovery, corrupt/evicted bytes, reselection and legacy quarantine/discard; UI must reflect the result.
4. Crash after dispatch/before local acknowledgement, response loss, server receipt lookup/duplicate descriptor rejection, partial folder batch, two-tab claim, cancellation and durable reorder.
5. Source/destination conflicts, recursive/private/internal scopes, provider/root/session loss during native I/O and cleanup; production route/storage tests plus required actual target acceptance (defer only missing target evidence with exact ledger steps).
6. Affected browser auth regressions and UI/Android/relay build checks; source/artifact identities and diff/contract/logging review. DONE requires every acceptance/universal gate; S06 remains separately PENDING.

## Versioned host endpoints and compatibility

- GET `/api/offline/context`: authoritative node/profile/session digest, expiry/permissions and opaque listener/root `storageId` (`version: 1`). Never a client-selected profile or bearer-token echo.
- GET `/api/offline/inspect?path=...`: canonical scoped entry and strong framed provider-identity/metadata/recursive-content revision; bounds 10,000 entries, depth 64 and 100 MiB reviewed bytes. No provider URI is returned.
- POST `/api/offline/actions/{id}`: strict bounded JSON mkdir/delete/rename; operation-specific permissions, source revision for destructive work, no overwrite, immutable `X-Offline-Fingerprint`.
- PUT `/api/offline/actions/{id}/file?path=...&sha256=...&size=...`: exact <=25 MiB new-file body; verified provider-stage readback before publication; receipt includes acknowledged bytes/hash.
- GET/DELETE `/api/offline/actions/{id}`: original-session receipt lookup/scoped cancellation. Missing receipt is unknown, not permission to resend.
- Every endpoint except context requires exactly one matching `X-Storage-Context`; direct, relay and forwarded transports reach the same central principal/path gate. IDs/headers/query selectors/paths are bounded and unambiguous.
- Relay rejects repeated or comma-coalesced offline authority headers (`X-Storage-Context`, `X-Offline-Fingerprint`, `Authorization`, `X-Session-Token`, `X-Node-Id`) and duplicate/conflicting node selectors before flattening into its scalar envelope. A single query node or matching header/query pair remains supported; the host still validates the session and operation.
- Roll out the new browser, relay and host together. An older host fails context capture explicitly; old clients do not acquire the new protocol automatically. Legacy resumable route families are now explicit S06 containment (`410 UPLOAD_CONTRACT_V1_REQUIRED`); the v1 upload contract owns final-file completion proof. No runtime was deployed by source work.
- IndexedDB action/resume databases upgrade to v2. Old records remain quarantined until explicit discard; no owner/byte recovery is guessed. New login isolates previous session work. Downgrading to metadata-only queue code is not a safe recovery; use reviewed coordinated source/artifact rollback while preserving user files.
- Available local gates: `npm run typecheck:offline` checks the new TS modules strictly (repository-wide TS gate remains S19); `npm run build:embedded` packages matching Vite assets into app/relay, refusing unfamiliar generated-directory contents. Required actual target completion is in [S05 APK verification](APK_VERIFICATION_S05.md) and [device ledger](DEVICE_TEST_LEDGER.md).
