# Production Repair Plan — Single Source of Truth

Updated: 2026-10-19. Original baseline audited: `18ecc76d`. **There is no calendar deadline.**

**2026-12-09:** owner directed: the phone is unavailable for an extended period, so continue code fixes step by step with device tests deferred (S09 → DEFERRED_TESTS, S10 claimed). **2026-12-07:** owner authorized marking S08 DEFERRED_TESTS (device matrix pending) and claiming S09 for V2 revalidation. **Earlier repair:** user authorized Phase 0 and starting V2 UI repairs on 2026-10-19. S08 was ACTIVE again for current-entry regressions and auth/transport parity; S09–S25 remain open and require revalidation against V2. Earlier checkpoint claims are historical, not evidence for the current UI. See [UI repair plan](production/UI_TRUTHFULNESS_CONNECTIVITY_REPAIR_PLAN.md) and PROGRESS.

## Start here

1. Read root [`AGENTS.md`](../AGENTS.md).
2. Read this document, then [`production/PROGRESS.md`](production/PROGRESS.md).
3. Follow the session link in PROGRESS and inspect the current git diff.
4. Resume the active step. If none is active, start the first PENDING step in the execution table.

The [codebase report](../CODEBASE_REPORT.md) holds the original evidence and architecture. It is a dated baseline, not a live task board. The [old launch plan](PLAY_STORE_LAUNCH_PLAN.md) is superseded. This plan governs production remediation across future sessions and agents.

**Current status (2026-12-14):** S00/S01 DONE; S18 PENDING (parked by the owner on 2026-12-14 for the Graphite Signal redesign, which is the single ACTIVE work item; see [REDESIGN_PLAN](production/REDESIGN_PLAN.md) G0–G6); S08–S17 DEFERRED_TESTS (**S16 folder sync is an owner-approved v1 scope cut, 2026-12-09**) (S14 also needs the external cryptographic review before release) (implementation complete, device checks pending); S02–S07 and S19–S25 DEFERRED_TESTS with historical implementation/evidence records. Current local V2 checks are recorded in PROGRESS and do not validate all previous claims. Target/provider/network/cryptographic-review, infrastructure/CI and distribution acceptance remains open. Deferred status is not production approval.

## Non-negotiable execution rules

- Work on **one step at a time**, in table order. A step may span multiple files, layers, or sessions.
- Finish 100% of that step's acceptance criteria and the universal completion gate before marking DONE. User exception (2026-10-05): missing Android connection may defer verification and permit subsequent authorized implementation; log every affected check and completion procedure in [DEVICE_TEST_LEDGER](production/DEVICE_TEST_LEDGER.md). S03 was explicitly authorized on 2026-10-05; S04 implementation was authorized on 2026-10-07 after the S03 local implementation checkpoint; S05 planning/implementation was explicitly authorized on 2026-10-07 after S04's local delivery and the manual-guide follow-up.
- Use PENDING, ACTIVE, BLOCKED, DEFERRED_TESTS, or DONE. Check a step's box only when DONE. DEFERRED_TESTS preserves incomplete acceptance; it is not completion.
- ACTIVE/BLOCKED remains current except for the explicit device-test deferral above. Code/assertion failures, other missing infrastructure/credentials and unresolved decisions are not waived. A skipped or failed check is never a pass.
- Do not use deadline pressure, a percentage estimate, a successful build alone, hidden UI, a stub, or a TODO as completion evidence.
- Reproduce the root cause before fixing it. Test production code and actual contracts; tests of copied implementation logic or hardcoded expected state do not establish correctness.
- Test success, denial, failure, cleanup, and recovery as relevant. Document migrations and compatibility where stored data or client/server protocols change.
- Add minimal testing/instrumentation prerequisites inside the current step when needed. Record them; this does not authorize starting another backlog step.
- Every exposed feature must work honestly. A temporary safety guard is containment, not closure of the underlying feature. Permanent decommissioning requires an explicit user-approved scope decision and complete cleanup/migration; it cannot silently replace implementation.
- The former deadline-driven feature deferrals are recommendations, not approved scope cuts. Keep unresolved features tracked until implemented or explicitly decommissioned.
- Log discoveries immediately. Assign one of the three categories below and a repair step. If an earlier DONE step regresses, reopen it, preserve its evidence, and mark affected later completions PENDING for revalidation. Do not continue beyond the reopened step.
- Update PROGRESS and session notes before long commands and after meaningful edits/checks, at least every 30 minutes, and before yielding or ending a session.
- Git commits are not required to advance. Never commit, push, publish, or change live infrastructure merely because a checkbox is complete; follow the user's actual authorization for those operations.

**Meaning of “100% done”:** every written acceptance criterion has affirmative, reproducible evidence; no known defect or skipped required check remains inside the step's scope. It is not a claim that software can be proven free of every possible bug.

## Universal completion gate

For each repair step S01 onward, use this ordered subtask sequence in PROGRESS:

1. **Reproduce and scope:** inspect actual entry points, state/protocol/storage dependencies; capture failing behavior and expected production behavior.
2. **Regression coverage:** add meaningful regression/integration tests against the affected production implementation. For visual-only work, use direct UI inspection/accessibility evidence instead of implementation-mirroring tests.
3. **Implement completely:** cover all affected entry points and transports, including validation, cancellation, cleanup, migration, and accurate user feedback where applicable.
4. **Verify:** regression passes; negative/recovery cases pass; relevant module builds/lint/typecheck/tests pass; required device/browser checks pass.
5. **Review and document:** inspect the full diff; update affected contracts/docs; remove temporary debugging; verify no credentials/file content are exposed by new logging.
6. **Close and hand off:** record commands, environment, results, evidence locations and remaining limitations; mark DONE only if all criteria pass; update the next-step pointer and session handoff.

If a gate is genuinely inapplicable, record why with scope-specific evidence. “No device”, “not enough time”, or “test framework missing” are blockers, never inapplicability reasons.

Each completion record must include: step and issue IDs; root cause; changed paths; production behavior; test/inspection commands and results; device/browser versions if used; migrations/rollback if relevant; diff review; completion timestamp. Keep evidence in the repository or a durable referenced CI artifact. Temporary files from the original audit are useful clues, not the only reproducible evidence.

## Three issue categories

This register covers **all known findings from the audit**, not a claim that undiscovered bugs do not exist. Issue state is derived from its owning repair step below; do not maintain a conflicting second status list.

### Category 1 — Critical: security, data integrity, and blocked core operations

These can expose private data, grant incorrect access, corrupt files, or prevent the main workflow. Fix these first. Security claims are in this category even when the defect appears in a screen.

| ID | Known issue and consequence | Evidence / starting point | Step |
| --- | --- | --- | --- |
| C1-01 | Relay accepts arbitrary session tokens by treating public account status as authentication; TURN validation also bypassed | Reproduced; `relay/.../RelayServer.kt` TURN/node routes, `ServerService.kt` auth/status | S01 |
| C1-02 | Anonymous node registry and all-node discovery reveal private IDs/metadata | Reproduced; relay `/nodes`, `/api/debug/registry`, `/api/nodes` | S01 |
| C1-03 | Unauthenticated agent with the same share code displaces the legitimate node | Reproduced; relay agent connect/registerAgent; Android `RelayTunnelClient.kt` | S02 |
| C1-04 | Fresh/reset host can register before establishing its local owner; remote signup can claim it | Source-traced; `MainActivity.kt` toggleNode/resetNodePassword, `ServerService.kt` signup | S03 |
| C1-05 | Logout/reset do not revoke separate role sessions; session state spans inconsistent stores | Source-traced; `NodeSecurity.kt`, ServerService role sessions/getSessionStatus/logout | S03 |
| C1-06 | Path/private-workspace rules are inconsistent across relative/absolute paths, content/download/ZIP/write routes; role fallback trusts X-Peer-Id | Source-traced; ServerService isPathAllowedForUser/getCallerRole/routePermissions | S04 |
| C1-07 | Share scope uses unsafe string prefix; password-protection control has no backend enforcement | Source-traced; ServerService share routes; web `ShareModal.tsx` | S04 |
| C1-08 | Offline uploads persist metadata without bytes; actions/resume metadata are not bound to node/account/destination | Actual queue serialization reproduced; `ActionQueue.ts`, `ResumableUploadManager.ts` | S05 |
| C1-09 | Duplicate resumable routes, literal shared temporary filenames, missing finalization, weak chunk validation and memory-only sessions | Source-traced; ServerService uploads handlers and browser upload managers | S06 |
| C1-10 | Relay download receiver registers too late: empty/truncated/hung streams; error/end/disconnect semantics are incomplete | Reproduced; relay forwardStreamingRequest/respondStreamingRelayResponse | S07 |
| C1-11 | Unbounded stream queues/Base64 payloads and whole-file/whole-archive browser buffering break large-file memory guarantees | Source-traced; relay activeStreams/proxy, WebConsole download, UploadManager Blob fallback | S07 |
| C1-12 | Current console never mounts WebRTC; writes queue waiting for events; direct/control download auth must be checked across transports | Source-traced; `useWebRTC.ts`, `WebConsole.tsx`, `WebRTCPeer.kt` control download methods | S08 |
| C1-13 | Fake Connected/encryption/timeout labels and nonempty-passkey vault unlock imply protections that do not exist | Source-traced; current WebConsole settings, VaultVisualScreen, connection indicators | S09 |
| C1-14 | Logs include full relay envelopes/raw tokens; permissive cleartext/custom endpoint handling needs production trust boundaries | Source-traced; RelayServer message logging, StorageAdapter diagnostic, manifest/ServerUtils | S02 |
| C1-15 | Active V2 console synthesizes sessions, substitutes fixture files and simulates mutations/transfers instead of consuming authoritative contracts | Current-entry source audit UI-C1/C2/C3/C8 in UI_TRUTHFULNESS_CONNECTIVITY_REPAIR_PLAN; baseline regressions in progress | S08 |
| C1-16 | V2 shares fabricate links/default passwords and use divergent public unlock/download contracts | Current-entry source audit UI-C4/C5/C6/C7; affects S04/S13 revalidation | S08 |

### Category 2 — Production: functionality, reliability, operations, and release readiness

These determine whether the complete product behaves correctly, survives real environments, can be maintained, and can be distributed. Accessibility, privacy obligations, missing primary actions, and platform requirements are functional requirements, not ornamental issues.

| ID | Known issue / unresolved production gate | Evidence / starting point | Step |
| --- | --- | --- | --- |
| C2-01 | API 34 build target; long-running dataSync/boot model conflicts with modern Android constraints; no timeout handling | Manifest, Gradle, ServerService, BootReceiver; current policy/device verification required | S10 |
| C2-02 | Native Files tab does not list or manage files | `TouchFirstDashboard.kt`, current MainActivity | S11 |
| C2-03 | Native transfer view shows metrics/audit events; running flag is preference-driven; metrics/recovery need accurate state | MainActivity/TouchFirstDashboard, TransferManager/UploadNotificationManager | S12 |
| C2-04 | Invite hash parsing and GET-versus-POST redemption/verification disagree; duplicated auth gates and reload behavior | `App.tsx`, `WebConsole.tsx`, `ServerUtils.kt`, ServerService auth | S13 |
| C2-05 | Public-share URLs lack routable node identity; invites/shares disappear with process death; link listing/revoke contracts need validation | ShareLandingPage, ShareManager, ServerService invite/share records | S13 |
| C2-06 | Declared Android join links are not handled; QR scan only toasts; exposed scanner/provider flow needs device validation | MainActivity, manifest, github-pages/app-link docs | S13 |
| C2-07 | Encrypted vault is disconnected; fixed KDF salt/exported browser key and randomized filename operations need a complete reviewed format | `lib/crypto.ts`, StorageAdapter, VaultVisualScreen/VaultScreen | S14 |
| C2-08 | Profiles are hardcoded; ProfileManager is unwired; stable identity, private workspace isolation and credential storage need integration | WebConsole ProfilesScreen, ProfileManager, ServerService caller identity | S15 |
| C2-09 | Sync marks success after scanning/logging; no actual synchronization, conflict/deletion/error contract | `SyncManager.kt`, SyncDashboard/useSyncStatus | S16 |
| C2-10 | Canonical native app versus obsolete WebView/Capacitor/desktop shells is ambiguous; native remote-client engine is unreachable | Root settings, app/, android/, ios/, src-tauri/, RemoteNodeClient/P2PClientService | S17 |
| C2-11 | Free relay, placeholder Metered config/public TURN fallback, uncertain capacity/costs, ephemeral registry, single-instance state | render.yaml, relay/Dockerfile, RelayServer registries | S18 |
| C2-12 | Dependency advisory, incomplete native dependency review, tiny dockerignore, non-reproducible installs and asset drift | npm audit baseline, Gradle, Dockerfile, root build:ui, packaged assets | S19 |
| C2-13 | No CI/TS check/frontend test scripts; relay has no tests; multiple JVM suites only test replicas/constants | package scripts, existing JVM tests, absent workflow directory | S19 |
| C2-14 | Broad media/battery permissions and packaged AdMob/FCM require an actual data/permission inventory and appropriate disclosure/deletion behavior | Manifest, app dependencies, native settings | S20 |
| C2-15 | Unsigned AAB, missing application icon, unverified signing/upgrade and final 16 KB APK installation | Verified artifact/lint; ELF alignment alone passed | S20 |
| C2-16 | Privacy/support/store resources, verified app-link hosting, review access and Play account/test eligibility unverified | Reviewed release paths and external account/domain state | S21 |
| C2-17 | Real SAF, OEM lifecycle, browser/NAT, full-disk, retry/overwrite/media-range integrity and performance matrix untested | No device attached in original audit; CODEBASE_REPORT verification limitations | S22 |
| C2-18 | Loopback listener advertised as LAN-accessible; hardcoded/custom relay URLs and node scoping inconsistent | ServerService binding, ServerUtils URLs, consoleFetch callers | S17 |
| C2-19 | Functional accessibility/responsiveness, hardware back, touch targets, keyboard/screen-reader and font scaling need validation | Native canvas start control and current browser/native screens; not yet device-verified | S22 |

### Category 3 — Ornamental: visual consistency and presentation polish

Work here starts only after Categories 1 and 2 have met their acceptance gates. If a visual finding prevents use or misrepresents security, move it to Category 1 or 2.

| ID | Known presentation debt / review area | Evidence / starting point | Step |
| --- | --- | --- | --- |
| C3-01 | Multiple themes/design systems, inconsistent spacing/typography/icons/layout | Native theme files, ui/styles, current screens; verify by rendering | S23 |
| C3-02 | Decorative motion, hover/pressed/loading treatment and visual transitions need a consistent finish | Existing motion/Compose UI; honor reduced motion established in functional acceptance | S23 |
| C3-03 | Nonfunctional lint/resource cleanup: unused assets/resources, formatting and stale visual remnants | Original release lint had 91 warnings; classify each rather than suppressing all | S23 |
| C3-04 | Docs/branding/version/license metadata conflict with current implementation; screenshots and explanatory copy need coherence | README, Overview, Technical/product/marketing docs, package metadata | S24 |

`app/...` source references mean `app/src/main/java/com/pratham/cloudstorage/`; relay source is `relay/src/main/kotlin/com/pratham/cloudstorage/relay/RelayServer.kt`; browser source is under `ui/src/app/`. Exact original line anchors are in CODEBASE_REPORT; use symbol search after edits.

## Strictly ordered execution checklist

**Status authority:** this table. **Detailed current work/evidence:** PROGRESS. At most one ACTIVE/BLOCKED implementation row; earlier DEFERRED_TESTS rows may be bypassed under the device-verification exception and remain release gates. A paused handoff can have zero ACTIVE rows with the next PENDING row identified in PROGRESS.

| Check | Step | Category | Task | Status |
| --- | --- | --- | --- | --- |
| [x] | S00 | Setup | Establish register, sequential gates, agent discovery and durable handoff | DONE |
| [x] | S01 | 1 | Correct relay session validation and private discovery | DONE |
| [ ] | S02 | 1 | Authenticate node registration/reconnect and protect transport/logging boundaries | DEFERRED_TESTS |
| [ ] | S03 | 1 | Establish local ownership and complete session/reset/revocation lifecycle | DEFERRED_TESTS |
| [ ] | S04 | 1 | Enforce canonical authorization and password/scope-safe public sharing | DEFERRED_TESTS |
| [ ] | S05 | 1 | Make offline action persistence and replay data-safe and identity-scoped | DEFERRED_TESTS |
| [ ] | S06 | 1 | Consolidate uploads with verified atomic completion and recovery | DEFERRED_TESTS |
| [ ] | S07 | 1 | Repair streaming integrity, cleanup, and bounded memory | DEFERRED_TESTS |
| [ ] | S08 | 1 | Restore transport-aware browser operations and protocol/auth parity | DEFERRED_TESTS |
| [ ] | S09 | 1 | Eliminate false security/state behavior; verify critical regressions together | DEFERRED_TESTS |
| [ ] | S10 | 2 | Migrate Android target/toolchain and prove production host lifecycle | DEFERRED_TESTS |
| [ ] | S11 | 2 | Complete native file browsing and management | DEFERRED_TESTS |
| [ ] | S12 | 2 | Wire accurate native node/transfer state and recovery | DEFERRED_TESTS |
| [ ] | S13 | 2 | Complete invitations, public links, deep links and scanner flows | DEFERRED_TESTS |
| [ ] | S14 | 2 | Complete encrypted-vault storage, unlock and key/data lifecycle | DEFERRED_TESTS |
| [ ] | S15 | 2 | Complete real profiles and stable workspace identity | DEFERRED_TESTS |
| [ ] | S16 | 2 | Complete real synchronization and conflict/recovery semantics | DEFERRED_TESTS |
| [ ] | S17 | 2 | Resolve supported surfaces, native remote access and endpoint/asset contracts | DEFERRED_TESTS |
| [ ] | S18 | 2 | Make relay/TURN deployment observable, durable and capacity-bounded | PENDING |
| [ ] | S19 | 2 | Establish reproducible CI, useful tests, type checks and dependency hygiene | DEFERRED_TESTS |
| [ ] | S20 | 2 | Complete permissions/privacy/SDK behavior and signed artifact readiness | DEFERRED_TESTS |
| [ ] | S21 | 2 | Complete store/reviewer/domain/account prerequisites | DEFERRED_TESTS |
| [ ] | S22 | 2 | Pass complete device/browser/network/accessibility acceptance | DEFERRED_TESTS |
| [ ] | S23 | 3 | Finish visual consistency, motion and benign resource/lint cleanup | DEFERRED_TESTS |
| [ ] | S24 | 3 | Reconcile documentation, branding, metadata and actual-product screenshots | DEFERRED_TESTS |
| [ ] | S25 | Final gate | Revalidate the exact production artifact and operational handoff | DEFERRED_TESTS |

Setup/final gate are workflow boundaries, not additional issue categories.

## Step specifications and acceptance criteria

All steps below inherit the universal completion gate. Subtasks are executed in its 1–6 order; add finer-grained checkboxes to PROGRESS before work begins.

### S00 — Durable production workflow

- Deliver all known audit findings in exactly three ordered categories and map each to a repair step.
- Establish root agent entry point, README/CLAUDE discovery, current progress, session state/timeline/files/handoff, and completion-record template.
- Supersede calendar-driven instructions; preserve original audit/history without presenting it as current status.
- **Accept:** links resolve; issue IDs/step IDs/mappings are consistent; status ordering is valid; no repair falsely marked complete; the exact next action can be followed without chat history.
- **Verify:** document/link/status consistency check and `git diff --check`; inspect staged/unstaged scope. Record results in PROGRESS before closing.

### S01 — Relay token validation and private discovery

- Reproduce arbitrary-token acceptance using actual relay routes and an Android-contract-faithful test agent.
- Use an endpoint that actually validates sessions; require appropriate role/scope, fail closed on malformed/downstream failures, and prevent stale caching from defeating revocation.
- Remove anonymous private-ID exposure while preserving legitimate health checks. Return only nodes authorized for the validated principal; define how node-local identity scopes discovery.
- **Accept:** anonymous/random/wrong-node requests and definitive invalid/expired/revoked responses from the authoritative validator are denied; private nodes never appear to unrelated users; legitimate owner flow succeeds; health remains usable. S03 separately owns the host's complete session-revocation lifecycle; do not treat a relay-only test as proof that host logout is fixed.
- **Verify:** durable relay integration tests plus Android endpoint contract tests as needed, relay build and relevant client checks. Add needed test support within this step.

### S02 — Agent identity, transport trust and logging

- Design/persist a node identity or registration credential whose ownership cannot be inferred from its public share code; define bootstrap, reconnect, rotation and migration.
- Update both Android and relay together. Prevent unauthorized duplicate registration and response/stream injection across agents. Bind pending messages to their originating authenticated agent.
- Redact tokens/passwords/content from logs; enforce intended HTTPS/WSS configuration with an explicitly limited local-development path.
- **Accept:** legitimate restart/reconnect works; node-ID knowledge cannot take over an existing identity; malformed/replayed/cross-agent messages fail closed; no secrets in captured logs; migration/recovery tested.
- **Verify:** two-agent adversarial integration, Android handshake tests, rotation/restart tests and release-network configuration inspection.

### S03 — Local owner and sessions

- Add mandatory on-device owner establishment before serving/registering, including every start path and boot handling.
- Unify credential/role-session lifetime, login verification, logout, reset and persistence. Reset cannot reopen remote ownership or retain old privileges.
- **Accept:** fresh/reset/unconfigured host cannot be claimed remotely; active and persisted sessions are revoked correctly; expiry/restart behave consistently; valid sessions retain only authorized roles.
- **Verify:** clean-install device/emulator flow, API session lifecycle and concurrency tests, old-state migration, native/app builds.

### S04 — Central authorization and share protection

- Resolve canonical paths once and enforce authenticated principal, role and storage scope for every listing/read/preview/media token/archive/write/move/delete/share route and transport.
- Remove header-derived privilege authority; use segment-safe shared-path boundaries and actual password verification/rate limiting.
- **Accept:** complete route/role matrix; private/sibling/traversal/cross-user access denied; authorized operations pass; shared-link password/expiry/revoke enforcement is real.
- **Verify:** HTTP and P2P forwarding integration tests, folder/archive boundary cases, share-password negative cases, actual SAF boundary checks.

### S05 — Durable offline operations

- Preserve bytes safely using supported browser storage/handles with quota/reselection behavior; bind queued work and resume identity to node, account, destination and source.
- Define interrupted replay/idempotency/cancel behavior and mutation conflict handling. Migrate or reject old metadata-only records without synthesizing empty uploads.
- **Accept:** browser reload retains exact file bytes or honestly requires reselection; switching account/node never replays another queue; crash/retry cannot silently duplicate/destructively misapply work; quota/cancel errors are explicit.
- **Verify:** real IndexedDB/browser reload tests using file hashes, identity changes, storage denial/quota, interrupted replay; regression exercises actual ActionQueue exports.

### S06 — Upload correctness

- Select one versioned upload contract and remove overlapping handlers; use unique staging, bounded validated chunks, safe provider I/O and integrity-checked finalization.
- Implement resume persistence, overwrite safety, cancellation and stale-partial cleanup; include empty files, root paths, folder structure and name preservation/collision rules.
- **Accept:** only verified complete bytes become the final destination; failed overwrites preserve originals; concurrent uploads cannot share temporary files; restart/retry/cancel/full disk produce deterministic results.
- **Verify:** end-to-end upload/download hashes over chunk boundaries, Unicode/spaces, duplicate names, concurrent jobs, SAF failures and process death; test every retained upload mode.

### S07 — Stream integrity and memory bounds

- Register streams before requesting them; propagate terminal errors/disconnects; enforce sequence/length/integrity and request ownership; bound queue/body sizes and timeouts.
- Use a production browser download/upload fallback strategy with measured memory bounds. Unsupported large operations must fail before data loss with explicit limits.
- **Accept:** immediate/delayed/empty/large/concurrent streams preserve exact bytes; slow consumer and abrupt disconnect do not leak/hang; no error body presented as a completed file; declared memory/size bounds hold.
- **Verify:** durable burst-race regression, fault-injected streaming tests, supported-browser file hashes and resource measurements at the declared limits.

### S08 — Browser transport and core operations

- Mount one authoritative connection controller; implement shared authenticated HTTP/P2P routing and fallback; reconcile auth/request state.
- Bind control/download/resume protocols to the same validated session; check downstream status before treating a response as file content.
- **Accept:** owner performs every core operation on direct and forced-relay paths; online writes execute; offline actions follow the safe queue contract; reconnect/session failure changes actual UI state; no duplicate mutation after fallback.
- **Verify:** actual browser-to-Android workflow, direct/TURN/HTTP fallback and interruption tests, hash checks, role-denial parity and accurate status assertions.

### S09 — Truthful critical UI and combined critical gate

- Replace fake unlock/status/protection controls with implementation-backed behavior. Until S14 is complete, expose an honest unavailable/locked vault state without successful unlock or upload claims; C2-07 remains open.
- Correct “all transfers encrypted”, timeout, connection and privacy claims against measured active paths; remove sensitive diagnostic output from retained UI paths.
- **Accept:** no false security success or fabricated Connected state; every security switch enforces its stated effect or clearly remains unavailable; S01–S08 regressions pass together.
- **Verify:** browser/native inspection with real success/denial/offline states plus the combined critical regression suite. Containment here does not close advanced-feature implementation steps.

### S10 — Android platform/lifecycle

- Recheck current Play/API requirements and adopt a supported toolchain; verify platform docs previously unavailable in the audit environment.
- Implement a justified foreground-service model, timeout/user-stop handling, boot/process recovery, notification permissions and bounded wake-lock behavior.
- **Accept:** serving promise matches actual supported lifecycle on current Android; timeout/OS kill/reboot recover honestly and safely; storage/auth gates survive; no FGS crash or falsely persistent online state.
- **Verify:** clean and upgraded installs on target/minimum versions, real API 35/36 lifecycle/Doze/boot tests, lint/build, manifest/declaration review. Do not substitute a different service type merely to evade restrictions.

### S11 — Native files

- Wire actual listing/navigation/selection/file actions, SAF errors, folder changes and refresh into native UI using authorized production operations.
- **Accept:** displayed files match storage; retained actions work; loading/empty/denied/unavailable states and back navigation work; root change cannot continue writing into a stale root.
- **Verify:** device tests on supported providers with nested/large directories, full-disk/revoked-grant cases and browser-visible consistency.

### S12 — Native node and transfer state

- Consume authoritative service/transfer state rather than persisted running flags/audit-event approximations; reconcile recreation/process death.
- Show accurate bytes/progress/completion/failure/cancel, notification actions and honest metrics with documented meanings.
- **Accept:** UI and notification agree with actual job/node state across activity/service lifecycle; completed/failed/cancelled transfers are not stuck or falsely reported.
- **Verify:** simultaneous native/web transfers, rotation/background/re-entry/process termination, failure/cancel tests and metric-source inspection.

### S13 — Invitations, links and scanners

- Publish one versioned invite/share URL and redemption contract; resolve node identity, unify auth gates, and persist intended expiry/revoke state safely.
- Complete the retained public shared-folder archive download flow; S04's removal of the nonfunctional Download All button is temporary truthful containment, not approved decommission. Larger/resumable public upload and overwrite behavior also depend on S06–S08's verified transfer contract.
- Handle fresh/reused Android intents and association files; validate QR payloads and actual scanner/camera/provider flows.
- **Accept:** fresh browser/device opens the intended host and authorized scope; expired/revoked/redeemed-limited links fail correctly after restart; malformed links cannot navigate to privileged/untrusted actions; scan results perform the documented action.
- **Verify:** fresh-session browser and Android deep-link/QR tests, node restart/expiry/concurrent redemption, public share routing and share listing/revoke contracts.

### S14 — Production encrypted vault

- Define an authenticated, versioned file/name encryption format, per-vault key derivation, unlock verification, key lifetime and explicit recovery/loss semantics; review the design before migrating user data.
- Integrate create/list/upload/download/rename/delete and supported resume/preview paths; never re-encrypt a filename to locate an existing randomly encrypted name.
- **Accept:** wrong passkey/tampering denied; plaintext cannot leak through alternate paths; keys clear on lock/logout; cross-session/device round trips and migration preserve data; recovery limitations communicated accurately.
- **Verify:** known-vector/tamper tests, end-to-end encrypted file hashes, key lifecycle and storage inspection, interrupted migration tests and documented cryptographic review. Missing review/evidence leaves the step BLOCKED.

### S15 — Profiles and workspaces

- Integrate real profile management with stable IDs, protected credential metadata, transaction-safe persistence and immediate role/deletion revocation.
- **Accept:** duplicate/changing display names cannot change identity or access another workspace; owner safeguards and role limits hold; private metadata is never served as ordinary shared files; restart preserves authorized state.
- **Verify:** multi-user API/native/browser tests, concurrent profile updates, password/role changes and migration/restart; reuse S04 boundary coverage.

### S16 — Synchronization

- Specify direction, source/destination, scheduling, conflict, deletion, metered-network and retry semantics; implement actual transfer/commit work.
- **Accept:** SYNCED means destination content is verified; failures/conflicts never count as success; process restart/retry is idempotent; no unintended destructive propagation.
- **Verify:** two-endpoint changed/deleted/conflicting-file tests, offline/full disk/process death/WorkManager cases and real destination hashes.

### S17 — Supported surfaces, endpoints and assets

- Record which native/web/Capacitor/desktop surfaces are supported; preserve unfamiliar work. Complete the exposed native remote-client flow or obtain an explicit decommission decision.
- Reconcile loopback/LAN exposure, custom relay configuration, advertised URLs, node/header scoping and coordinated asset/protocol versions.
- **Accept:** every advertised endpoint is reachable and authorized from its intended context; shipped surfaces have working entry points; a clean build packages the intended matching assets; unsupported wrappers are clearly documented and cannot be confused with the canonical release artifact.
- **Verify:** clean-build/install/browser smoke, custom endpoint and LAN tests, native remote client lifecycle if retained, artifact version/provenance comparison.

### S18 — Production relay/TURN operations

- Configure intended managed TURN and relay deployment, retention/durability, limits, health/metrics/alerts and recovery; measure costs/capacity.
- Specify a supported single-instance or correctly routed multi-instance topology rather than assuming shared connection state.
- **Accept:** configured deployment survives restarts with declared semantics; secrets are protected; load/backpressure stays bounded; alerts detect failures; rollback/recovery demonstrated; actual hosting choices and credentials available.
- **Verify:** controlled deployment smoke/load/restart/rollback and TURN-required network tests. Missing infrastructure access is a recorded blocker.

### S19 — Reproducible engineering checks

- Add useful CI/typecheck/lint/test commands and replace misleading test-only replicas with production coverage; retain meaningful existing tests.
- Triage/update router/native dependencies; lock reproducible installs/build inputs; tighten Docker context; verify generated asset handling.
- **Accept:** clean environment reproduces builds/tests; CI catches real auth/transfer regressions; no unexplained high-severity applicable finding or hidden compiler error; dependency changes have compatibility evidence.
- **Verify:** clean CI-equivalent run, negative-test demonstration, dependency audit, container build/smoke and client/relay artifact compatibility.

### S20 — Privacy, permissions and artifacts

- Inventory actual data/SDK behavior, retain only justified permissions/SDKs, and implement required consent/privacy/deletion/reset behavior for the final identity model.
- Configure protected signing, application icon and production variants; prove install/upgrade and 16 KB packaging/runtime on the actual AAB-derived APK.
- **Accept:** declarations match measured behavior; user controls work; signing identity is stable/protected; no debug-only surface in release; upgrade preserves files/configuration and performs documented auth migrations.
- **Verify:** signed artifact/signature inspection, fresh/upgrade/reinstall as appropriate, permission denial/deletion tests and 16 KB device/emulator verification.

### S21 — Distribution prerequisites

- Prepare actual-product privacy/support/deletion URLs, domain associations, required store materials/declarations and deterministic reviewer access.
- Verify current account/testing/policy requirements using live authoritative sources and actual Play Console state.
- **Accept:** resources are live/correct, reviewers can exercise supported flows, declarations/account/testing prerequisites are satisfied; credentials/domain ownership confirmed without putting secrets in notes.
- **Verify:** link/domain checks, reviewer dry run, store checklist evidence and actual closed-test eligibility if applicable. Publication is a separate user-authorized operation.

### S22 — Full functional acceptance

- Execute the audit's Android/SAF/browser/network/file/access/lifecycle matrix against production-configured builds; define measured supported limits.
- Include TalkBack/screen reader, keyboard/focus, font scaling, narrow screens, hardware back, touch-target and reduced-motion behavior.
- **Accept:** all declared supported cases pass; no open critical/functional regression, crash, ANR, corrupt transfer or inaccessible primary control; failure modes are visible and recoverable.
- **Verify:** durable matrix with device/OS/browser/build IDs, commands/manual steps, expected/actual results and evidence. Missing coverage blocks completion.

### S23 — Ornamental finish

- Apply a coherent visual system to retained screens, assets and icons; polish decorative motion and interaction treatment without changing established semantics.
- Resolve only benign lint/resource findings; classify and return functional/security findings to their proper step.
- **Accept:** consistent actual-device/browser visual review; accessibility/functionality preserved; no unexplained production warnings in touched presentation code.
- **Verify:** before/after rendered states across approved sizes/themes; targeted lint/build and affected acceptance checks. No unit tests merely asserting CSS strings.

### S24 — Documentation and branding

- Reconcile public README/product/technical/marketing docs, privacy wording, versions/package/license metadata and screenshots against shipped behavior.
- **Accept:** one accurate architecture/setup/operations story; claims match implementation and measured limits; screenshots show the actual release; all relevant links work; stale plans clearly historical.
- **Verify:** clean-machine setup walkthrough, cross-document/link review and rendered listing/docs inspection. Preserve historical evidence as dated history.

### S25 — Final production readiness gate

- Re-run integrated gates against the exact signed artifact and intended endpoints; verify earlier fixes after all subsequent changes and complete operating/support handoff.
- **Accept:** S00–S24 DONE with valid evidence; no open in-scope defect, skipped matrix cell, required secret/access dependency or unapproved scope cut; incident/rollback/recovery procedures exercised.
- **Verify:** final signed-artifact/device/browser acceptance, CI/build provenance, operational readiness and complete issue-to-evidence reconciliation. Record READY FOR PRODUCTION only here; publishing remains an explicit operation.

## Resuming, adding work and preserving evidence

**2026-10-08 S06 authorization:** user explicitly requested starting S06 implementation after the S05 local checkpoint. S06 is ACTIVE in session `20261004_025831`; S02–S05 target acceptance remains deferred. This authorizes implementation/verification, not Git publication or live deployment. The earlier completion summary's S06-unclaimed statement is superseded by this authorization.

- On every resume, compare notes with `git status --short --branch` and the diff. Existing uncommitted work may belong to the user or a previous agent; investigate before modifying it.
- Claim the current step in PROGRESS before editing code. Record the acting agent/session and timestamp. Do not run competing implementations of the same step.
- Store regression fixtures/tests with their owning modules. Never depend solely on a temp-directory script that may disappear.
- A new finding gets a stable C1/C2/C3 ID, evidence label, expected behavior, affected files and an owning step. Reorder explicitly in the decision log if a new critical issue requires it; keep historical IDs stable.
- Do not erase failed checks from history. Record the failure, cause, fix and later passing result separately.
- At handoff, name the exact next command/file/test, state what is unverified, list changed/generated files, and describe blockers precisely. Another agent should not need this conversation.
