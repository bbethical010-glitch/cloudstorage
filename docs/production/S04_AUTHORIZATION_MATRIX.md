# S04 authorization matrix and verification boundaries

Issues **C1-06/C1-07**. Step status belongs to the [master plan](../PRODUCTION_REPAIR_PLAN.md); current evidence and gaps belong to [PROGRESS](PROGRESS.md). Implementation and available local checks do **not** prove actual Android SAF or native P2P execution. See [device ledger](DEVICE_TEST_LEDGER.md), [manual S04 guide](APK_VERIFICATION_S04.md), [complete engineering APK procedure](APK_ENGINEERING_S04.md), [share contract](S04_SHARE_CONTRACT.md) and [completion evidence](../../session/20261004_025831/s04_evidence.md).

The initial 2026-10-07 repair reproduced four storage-policy failures; that history remains in [initial evidence](../../session/20261004_025831/s04_initial_evidence.md). The continuation replaces the incomplete prefix/permission interceptor with production `NodeAuthorization`, used by the same embedded HTTP server reached by relay and WebRTC forwarding.

## Invariants

- `NodeSecurity` validates the session; `StoragePrincipal` freezes its role, generation and opaque session-derived profile ID. `X-Peer-Id`, actor/display names and browser IDs never grant storage privileges. Unknown roles and unknown API method/route combinations deny by default.
- Storage-relative `CanonicalStoragePath` is used by authorization, traversal and SAF resolution. Leading slash/backslash/dot normalization is consistent; traversal, external schemes, drive/control paths and internal namespaces are rejected. Paths are not decoded a second time. Authorization includes effective child filenames, source and destination, every manifest/archive member and recursive subtree.
- OWNER can access legacy private files; other sessions cannot auto-claim a display-name directory. Stable profiles/mapping remain S15. No files are migrated, moved or deleted by this policy change.
- Private/Workspace containers at every depth are not a cross-user listing grant. Each namespace must be followed by the non-owner's exact authoritative profile ID as a complete segment. Ordinary operations cannot read/write `.Trash`, `.Profiles` or partial-upload files; dedicated trash access is OWNER-only.
- Root selection and persisted read/write grants are rechecked, including before/after provider reads and at subsequent write/mutation boundaries. Changing the selected root stops the listener/tunnel and marks the native node stopped. Old-root requests/work and share grants fail closed; provider/runtime behavior still requires target verification. Guest traversal begins at the supplied Public subtree, never its enclosing tree-grant root.
- Recursive downloads filter unauthorized children before bytes; destructive/rename/move operations preflight complete source trees and projected destination descendants before the first mutation. Bulk denial does not first create trash state.
- Search builds canonical paths from the actual tree traversal, never a provider URI or basename fallback. Scope filtering precedes name/size/date filters, totals and pagination. A failed/unready index returns visible `503 SEARCH_INDEX_UNAVAILABLE`, not a fabricated empty success.
- The v1 upload engine retains issuing session/generation/root/final-target bindings and durable journal identity. Legacy resumable/archive/raw upload paths remain explicit 410 containment while S06 completes adapter migration; no permission check is omitted. Archive/share authorization findings below describe the previously retained boundaries and remain relevant to any re-enabled adapter.
- Public shares freeze creator scope, type and permissions, require real password grants when protected, and invalidate on expiry/revoke/owner replacement/root loss. Shares/grants are memory-only: S13 owns persistence. Public capabilities never inherit OWNER's cross-profile override.
- Activity HTTP/push is OWNER/MANAGER only and scope-filtered. Unknown-scope historical events are OWNER-only. P2P pushes require a freshly revalidated session hash bound by authenticated requests; anonymous peers and spoofed display names cannot receive private filenames.

## Complete declared route/role matrix

All paths below are host paths. Relay `/api/*` and P2P requests reach the host gate; direct-local diagnostics also retain their original aliases. Every permitted storage cell additionally requires canonical scope, current root and appropriate issuing-work ownership.

**B** = OWNER/MANAGER/EDITOR/VIEWER; **U** = OWNER/MANAGER/EDITOR; **M** = OWNER/MANAGER; **O** = OWNER; **P** = dedicated public authority, not a console-session bypass.

| Method / route | Role | Additional boundary / available production regression |
| --- | --- | --- |
| GET `/health`, `/api/health`, `/api/status` | Public health | Non-identifying liveness; status checks selected root. No file operation. |
| `/api/auth/*` declared GET/POST/DELETE combinations | P: S03 authority | Exact route exceptions only; owner-only invite management, role-preserving verify and session lifecycle covered by `NodeAuthRoutesTest`, `NodeSecurity*Test`. |
| GET `/api/guest/files` | P: configured guest access | Selected Public subtree only; traversal/private/internal children denied/filtered, current root required. Actual guest SAF listing is D01. |
| GET `/api/files`, `/api/search`, `/api/storage` | B | Listing children and canonical search results/counts filtered. Traversal/query production helpers and `ScopedSearchIndexTest`; provider reads D01. |
| GET `/api/offline/context`, `/api/offline/inspect`, `/api/offline/actions/{id}`; DELETE `/api/offline/actions/{id}` | B | Added by S05: authoritative listener/root context, strong scoped source revision, original-session receipts/cancellation. Actual handlers in `NodeOfflineRoutesTest`; target proof in S05 ledger. |
| POST `/api/offline/actions/{id}`; PUT `/api/offline/actions/{id}/file` | U for mkdir/rename/upload; M for delete | S05 operation-specific permission after central BROWSE gate; all source/destination/descendants scoped, current root/session per I/O, immutable receipt fingerprint and verified new-file staged bytes. [Offline contract](S05_OFFLINE_CONTRACT.md). |
| GET `/api/file-content`, `/api/media/token`, `/api/download` | B with DOWNLOAD | Exact final path; previews revalidate issuing session. Query aliases must agree. `StorageAccessPolicyTest`, `SessionMediaTokenTest`, central gate tests. |
| GET `/api/download-folder`, `/api/download_folder`, `/api/download_bulk` | B with DOWNLOAD | Each requested root and recursive member scoped; `AuthorizedStorageTree` production traversal regressions. Actual ZIP bytes D01. |
| POST `/api/folder`, `/api/mkdir`, `/api/rename` | U | Form parent/final child, old/id and new names; complete rename source and projected destination subtree preflight. Gate/form/tree tests; SAF mutations D01. |
| POST/DELETE `/api/delete`; POST `/api/folder_delete` | M | DELETE, all effective form/query paths and complete descendant preflight. No Editor delete proxy. |
| POST `/api/bulk_action` | U for move; M for delete | Strict JSON, every item source, destination and projected child. Full preflight before any move/trash mutation. |
| POST `/api/uploads/v1/init`; PUT/GET/POST/DELETE `/api/uploads/v1/{id}/...` | U | Versioned durable journal, actual filename/destination plus session/generation/root binding, bounded/hash-checked chunks and verified final proof. |
| Legacy `/api/uploads/init`, folder/raw/archive upload routes | U | Explicit `410 UPLOAD_CONTRACT_V1_REQUIRED` containment before mutation/buffering; any re-enabled adapter must retain the canonical path/work-binding and archive preflight rules documented here. |
| GET `/api/trash` | O | Dedicated internal management; ordinary internal paths remain denied. Native deletion/trash restoration correctness remains S06/S09. |
| POST/GET `/api/shares`; DELETE `/api/shares/{full-token}` | M | Only owner or valid creating-manager can list/revoke; fresh session transaction with consistent share→NodeSecurity lock order. Actual HTTP concurrency/management tests. |
| GET `/api/share/{token}/files`, `/download`; POST `/unlock`, `/upload` | P: share capability/grant | Password, scope, file versus directory, permission, expiry/revoke/generation; scoped listing and staged 25 MiB non-overwriting uploads with cleanup on failure/revoke. `PublicShareAccessTest` + actual `NodeShareRoutesTest`. |
| GET/POST/DELETE `/api/sync/folders`; GET `/api/sync/status`; POST `/api/sync/trigger` | O | No implicit global control; request paths checked. Actual sync functionality remains S16. |
| POST `/api/node/public`, `/api/peers/role` | O | Explicit OWNER rather than a permission proxy; peer role/display updates do not change token authority. |
| GET `/api/peers`, `/api/activity` | M | Peer metadata is privileged; activity requires allowed scope; `ScopedEventPolicy` production tests. Push delivery also requires live principal. |
| GET `/api/audit`, `/api/audit/export`, `/api/analytics/summary` and direct `/audit`, `/audit/export`, `/analytics/summary` | O | Browser/forwarded API paths and legacy direct-local aliases are mounted. No manager/private audit disclosure. |
| Unknown `/api`, `/api/*`, unsupported methods/suffixes | Deny | `404 UNKNOWN_API_ROUTE`; no SPA success for unknown API. HEAD uses GET's authorization policy; OPTIONS CORS preflight does no storage action. Handler-level HEAD behavior is verified on target, not inferred from the classifier. |

`NodeAuthorizationTest` covers every declared role family and HEAD policy, unknown/spoofed controls, strict bounded/duplicate-key JSON, form/manifest/bulk/final paths, root replacement/recovery, event visibility, recursive and TAR/work-binding boundaries. These tests execute production gates/helpers with storage fixtures, **not** copied authorization implementations or actual SAF providers.

## Forwarding and public browser verification

- `LocalForwardingPolicy` restricts relay/P2P (including `StreamingUploadProxySession`) to loopback APIs/diagnostics, rejects foreign URL/ambiguous query and duplicate headers, removes hop/peer/actor overrides and preserves session/share credentials. Actual binary proxy→production HTTP gate tests verify role/forged-peer/logout denial. Unique upload buffers prevent client-UUID cross-peer collisions. `AuthorizedStorageIoTest` covers exact/empty bytes, provider-read authority loss and real NodeSecurity logout during a stream.
- Download metadata/resume/progress/cancel state is bound to the real browser connection, exact path and original credentials. Metadata and resume both make authenticated local requests; collisions cannot overwrite another control binding. Connection cleanup clears owned transfers and session bindings.
- Relay integration tests exercise actual HTTP/WebSocket forwarding of a share grant to a selected synthetic host and preserve denial without console login. Relay CORS permits `X-Share-Access`, target/batch headers. Synthetic host boundaries are not Android-client execution.
- Browser tests mount real share components, verify grant/expiry/revoke/scope/byte upload and isolated HTTP download-anchor bytes, and exercise the actual app root router anonymously. Share management copies the server's full node-bearing link, revokes the full capability, and reports list/clipboard failures honestly.
- No plaintext password appears in URL, grant state, logs or persisted browser storage. Public fetch does not inject an unrelated console session. Folder ZIP/download-all, overwrites and resumable/large public uploads are not represented as implemented buttons; ordinary shared-folder uploads are bounded new files only.

## Remaining verification, compatibility and recovery

S04-D01/D02 remain **NOT RUN**. Native SAF/provider/root-grant behavior, every real route mutation/archive byte case and real Android WebRTC controls require the disposable installed APK. The ledger and engineering APK procedure specify exact positive/negative/recovery work and evidence. Manual sharing contributes only the observed subcases. Any behavioral failure reopens implementation; only missing target verification may be deferred.

A newly authenticated session has a new provisional profile ID (S15 mapping is later). Memory-only shares are lost on listener/process reconstruction; ordinary creator logout alone does not revoke an existing share. Owner reset/replacement, root loss/change, expiry and explicit revoke invalidate it. Existing passwords/flags cannot be inferred from the legacy password-ignoring share map; generate new links.

Previous S01–S03 regressions are included in combined checks. The dated S04 delivery did not include S05; the subsequent explicitly authorized S05 additions above preserve this central gate and have independent evidence. No live deployment, release-signing setup or permanent feature decommission follows from source repair. Roll back only as a coordinated app/relay/browser change; restoring the previous interceptor/share map reopens C1-06/C1-07 and is not a safe production rollback.
