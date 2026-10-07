# Production Repair Progress

Read the [master plan](../PRODUCTION_REPAIR_PLAN.md) and root [AGENTS.md](../../AGENTS.md) first. The master execution table is the only step-status authority.

## Resume pointer

- **Current implementation step:** none ACTIVE; S04 local implementation/checks complete, required Android verification deferred. S05 is the next PENDING step and has not started.
- **State:** S02, S03 and S04 DEFERRED_TESTS. S00 and S01 DONE. Deferred verification remains open in [DEVICE_TEST_LEDGER](DEVICE_TEST_LEDGER.md).
- **Acting session:** [20261004_025831](../../session/20261004_025831/handoff.md).
- **Agent / checkpoint:** omnirush main agent, `2026-10-07T07:10:05+0530` (same conversation/session).
- **Baseline:** `18ecc76d`, branch `main`.
- **Published repair commit:** `d81496cf72c2130dc6f149725d2a3f2b732df77a`, verified on origin/main; later handoff changes are documentation-only.
- **Product state:** NOT production-ready; C1-01/C1-02 repaired within S01's authoritative-validator scope. S02–S25 remain open.
- **Next action:** report the delivered S04 implementation. The next ordered implementation is S05 (offline byte persistence and identity-bound replay), still PENDING/unstarted. Required native verification follows [S04 APK procedure](APK_VERIFICATION_S04.md), preserving all S02/S03 checks. Final results/artifact/source identity: [S04 evidence](../../session/20261004_025831/s04_evidence.md); full route/role contract: [matrix](S04_AUTHORIZATION_MATRIX.md). No production approval.

### 2026-10-05 — User-authorized device verification deferral

User requested a durable document of remaining S02 tests and execution steps, then S03 implementation. Created [DEVICE_TEST_LEDGER](DEVICE_TEST_LEDGER.md) with D01–D06 and explicit attempted-versus-unexecuted status. Missing Android connection may defer verification; it does not mark a step DONE or waive known code/test failures. Prior S02 statements below are historical checkpoints, not a device pass or a waiver of any gaps found during final validation.

### 2026-10-07 — S03 implementation resumed

User authorized completing S03 changes before Android testing. Main agent resumes S03 in session `20261004_025831`; existing uncommitted repairs are preserved. Scope: owner/session/invite authority, authentication/start/reset callers, recovery and migration documentation, meaningful non-device checks. Required Android checks remain open, not passed; S03 stays ACTIVE until the non-device gates are reconciled.

Source-traced gaps in C1-04/C1-05: login/verify split credential checking from token issuance (reset/replacement race); `withOwnerGeneration` is unused during asynchronous listener startup; ordinary `stopServer()` deletes persisted sessions/invites and can throw before cleanup; media-preview capabilities are not revoked with their session; mandatory setup UI blocks access to recovery when legacy credentials are forgotten/corrupt; browser still offers remote signup and accepts validator 502/503 as authentication. Local implementation checkpoint: four new authority regressions reproduced and repaired; 14 production HTTP auth-route tests and 19 authority tests passed before the subsequent service/media/UI edits. Six browser regressions failed on pre-fix UI (remote signup offer, wrong validator method, 502/503 success and reset feedback); fixes and two positive/malformed-validator cases are now added. Startup/tunnel owner-generation gates, persistent orderly-stop policy, session-bound previews and explicit local reset recovery are implemented but await combined verification.

Next exact commands: `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:assembleRelease :app:lintRelease :app:compileDebugAndroidTestKotlin :relay:test :relay:build --console=plain`; in `ui/`, `npm run build && PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth`. No Android target exists (`adb devices -l` and `emulator -list-avds` empty on this attempt); required target behavior remains NOT RUN.

## S02 work card — deferred device verification

**Issues:** C1-03 and coupled C1-14. **Session/agent:** `20261004_025831`, omnirush main agent. Preserve all uncommitted S01 work.

- [x] S02.1 Traced identity/bootstrap/reconnect, response and stream routing, secret logs and endpoint trust; specified persistent credentials, migration/recovery/rotation.
- [x] S02.2 Reproduced duplicate-share-code takeover, cross-agent response injection and raw-envelope logging with production-route tests before implementation.
- [x] S02.3 Implemented authenticated Android/relay registration, connection-bound response/stream ownership, redacted logging and production cleartext/TLS configuration.
- [ ] S02.4 Verify adversarial/replay/rotation/restart/migration and Android protocol tests, configuration and relevant builds; revalidate affected S01 guarantees. **BLOCKED only at the required Android target/real handshake checks; local relay and build checks pass.**
- [x] S02.5 Reviewed full touched diff and documented protocol, rollout, credential custody, old-link migration, rotation and recovery semantics.
- [ ] S02.6 Record evidence and mark DONE only when all acceptance passes. Missing required runtime/device/infrastructure checks remain blockers.

**Deferred verification:** no connected Android device and no configured AVD. `adb devices -l` is empty; `emulator -list-avds` returned none; `./gradlew :app:connectedDebugAndroidTest --console=plain` fails with `No connected devices`. Completion procedures and future attempts are in `DEVICE_TEST_LEDGER.md`. S02 is DEFERRED_TESTS under the user exception; it is not production-approved.

## S03 work card — local changes complete; Android verification deferred

**Issues:** C1-04, C1-05. **Session/agent:** `20261004_025831`, omnirush main agent. S02 device checks remain open in the ledger while authorized S03 implementation proceeds.

- [x] S03.1 Traced every serving/registering path, local owner setup/reset, role-session/invite store, expiry, logout and restart/boot behavior; defined the owner bootstrap and migration contract.
- [x] S03.2 Added durable production-authority and HTTP auth/session lifecycle regressions for fresh host, remote signup, local setup, login, logout, reset, expiry, preference reload, concurrent invite/login/replacement and role-preserving verification. Actual Android restart/UI/storage cases remain in S03-D01/D02.
- [x] S03.3 Implemented mandatory local owner establishment, atomic password/session/invite persistence, complete revocation on logout/reset, start/boot gates, remote signup denial and role-preserving token reauthentication.
- [ ] S03.4 Local JVM/HTTP/browser negatives/recovery and debug/release builds/lint/test-APK compilation PASS; Android target verification remains NOT RUN in S03-D01/D02, so this gate is incomplete.
- [x] S03.5 Reviewed touched production auth/start/reset callers and documented migration, API compatibility, recovery, restart/expiry and rollback in [S03_OWNER_SESSION_CONTRACT](S03_OWNER_SESSION_CONTRACT.md).
- [ ] S03.6 Local evidence recorded below; status is DEFERRED_TESTS, not DONE. All required Android verification must pass before closure.

**Original S03 hypothesis, now repaired locally:** account creation was exposed as remote `/api/auth/signup`; service start trusted intent/persisted state instead of requiring an owner; logout/reset could leave role sessions or invites in separate stores; and reset lacked a deliberate local replacement flow. The implementation preserves a local first-run/recovery setup path; device/manual acceptance remains open.

### S02 investigation checkpoint

- Relay registers query-supplied share codes before any authentication and replaces the previous socket. Pending responses/stream channels are global request-ID maps without agent ownership. Both relay and Android log complete incoming envelopes; browser StorageAdapter diagnostics also need inspection.
- Existing random 10-character codes have no secret or verifiable ownership. Migration will issue a key-backed node ID rather than accept an unsafe first-claim pin for old IDs. No file/account data migration is required; old public links must be regenerated.
- Proposed protocol: persistent Android Keystore signing identity, self-certifying node ID, fresh per-connection challenge with domain/relay-origin binding, authenticated reconnect and connection-bound request/stream routing. Rotation/recovery contract and durable retirement handling are being designed before implementation.
- Added three actual-route regressions for unauthenticated duplicate registration, cross-agent known-request-ID injection and raw envelope logging; next command `./gradlew :relay:test --tests '*AgentRegistrationTest' --console=plain` against unchanged S01 runtime.
- `adb devices -l` returned no devices and `emulator -list-avds` returned none. Android Keystore instrumentation execution is a known required-verification blocker; continue local implementation/tests within S02.

### S02 implementation and verification checkpoint — 2026-10-05T01:00:00+0530

- **Root cause confirmed:** `/agent/connect` previously accepted query-supplied share codes and immediately replaced the active agent; response completion and stream routing were keyed only by request UUID. Relay and Android logged raw WebSocket envelopes, including possible credentials/content; Android accepted unrestricted cleartext relay URLs.
- **Protocol implemented:** Android `NodeIdentity` creates/persists a non-exportable P-256 signing key in `AndroidKeyStore`, derives a 64-character SHA-256 public-key node ID, signs a fresh relay challenge and supports explicit rotation. `RelayTunnelClient` waits for challenge authentication before status/heartbeat/forwarding, sends `nodeId` in the WebSocket URL, and redacts connection diagnostics. MainActivity/BootReceiver/ServerService use the Keystore identity instead of the old random share code. No storage/account migration; old public links require regeneration.
- **Relay hardening:** validates the self-certifying node ID and signature/expiry/challenge binding before registry insertion; same-key reconnect works; pending responses and streams are bound to their originating authenticated connection; disconnect cleanup cancels them. Cross-agent response/stream frames are ignored. Raw envelope, node ID, path, storage URI and exception detail logging was removed or reduced to safe classifications. Non-local cleartext relay URLs are rejected and Android network security config disallows cleartext by default.
- **Regression coverage:** on unchanged runtime, all three new `AgentRegistrationTest` cases failed: duplicate registration, cross-agent response injection and raw envelope logging. After implementation, the suite expanded to **6/6 passed**, including same-key reconnect, challenge replay and key rotation. Existing relay suite passed; final relay build passed. Durable test support is `relay/src/test/.../AgentRegistrationTest.kt` and `AgentTestSupport.kt`.
- **Android checks:** `./gradlew :app:compileDebugAndroidTestKotlin --console=plain` passed after adding the Compose BOM needed by the pre-existing unversioned `ui-test-junit4` dependency. `./gradlew :app:assembleDebug :app:testDebugUnitTest --console=plain` passed. `./gradlew :app:lintDebug --console=plain` passed with 90 pre-existing warnings and no errors. The new `NodeIdentityInstrumentedTest` covers Keystore persistence and rotation but `./gradlew :app:connectedDebugAndroidTest --console=plain` is BLOCKED: no connected devices and no configured AVD (`adb devices -l` empty; emulator list empty).
- **Client checks:** UI build and 4 existing relay-auth Chrome tests passed after C1-03 edits; `git diff --check` passed. Browser tests do not prove Android Keystore or actual WebSocket handshake; the relay JVM protocol suite covers the verifier.
- **Historical S02 acceptance blocker:** real Android Keystore/restart/rotation instrumentation and an Android-to-relay handshake require a connected Android device or configured emulator. Under the later user exception, S02 is now DEFERRED_TESTS and S03 implementation is authorized; no deferred check is treated as passed. No deployment, commit or push performed.

### S03 implementation and local verification checkpoint — 2026-10-05T03:20:00+0530

- **Root cause confirmed:** old `NodeSecurity` and `ServerService` maintained separate credential/session state; incomplete credentials could look like an account; remote signup could claim ownership; startup did not require local confirmation; role sessions and invites were not fully covered by reset/revocation.
- **Repair implemented locally:** `NodeSecurity` now owns versioned persistent owner state, generation-based session revocation, PBKDF2 credentials, local owner establishment, login/logout/expiry/reset, and persisted invite creation/list/redeem/revoke. `ServerService` no longer authenticates through its duplicate role-session map; startup and boot require `NodeSecurity.canServe`; `/api/auth/signup` is denied with `LOCAL_OWNER_SETUP_REQUIRED`; `MainActivity` provides local setup/reset flow.
- **Regression coverage:** `NodeSecurityLifecycleTest` covers malformed account state, legacy-store cleanup, independent logout, expiry, all-session reset, owner reset, persisted single-use invite redemption and serving gates. Focused and full `:app:testDebugUnitTest` passed.
- **Build evidence:** `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --console=plain` passed. `./gradlew :relay:test :relay:build --console=plain` passed. `git diff --check` passed. Existing compiler warnings remain; no lint errors were reported.
- **Device evidence:** S03-D01 and S03-D02 were added to `DEVICE_TEST_LEDGER.md` as NOT RUN. No Android device or AVD is available, so local tests do not establish Compose, service, restart, SAF or Android Keystore behavior.
- **Remaining S03 work:** review all auth route/API compatibility and password-replacement/recovery semantics, then execute or defer S03-D01/D02 with recorded evidence. Do not mark S03 DONE yet.
- **Additional security regression fixed:** `/api/auth/verify` token reauthentication now preserves the existing role instead of issuing an OWNER session for a valid invited/role token. `NodeSecurityLifecycleTest` covers the underlying role-preservation invariant.
- **Additional lifecycle coverage:** legacy SHA-256 owner migration requires local confirmation and upgrades to PBKDF2; password replacement revokes active sessions and invites before the new password can log in. Focused lifecycle tests pass after these additions.
- **Final local source fingerprints:** `fc390830d374150674849756de1202e07f9d2be8891b3d3ab7352282a1df42ce` RelayServer.kt; `8089ede5cf147d2366f73a7b8301115705f7fab1afe0f5587c4ccd68c6b4ccca` AgentRegistrationTest.kt; `c00b5a7578460ac319764b35367ca51743aa845a70fc3b5a6f3af1693bfd3f4c` AgentTestSupport.kt; `110b980da3797e628c69cd2adb9771193b6488cf1dd8392fab2f3714db8412ea` NodeIdentity.kt; `143da77501d5810bd5b287b98176a7b6cc01acfdc442c2611b4aee71a36f62e0` RelayTunnelClient.kt; `6c9b672e1a1e5bdc7e9c3f67c1e09243adbd765bade7fdf65cc0069d3ede088c` NodeIdentityInstrumentedTest.kt.

### S03 final local checkpoint — 2026-10-07T01:20:46+0530

- **Issues / tested state:** C1-04/C1-05; baseline `18ecc76d` plus this session's preserved uncommitted repairs. Exact S03 runtime fingerprints and commands: [S03 evidence](../../session/20261004_025831/s03_evidence.md).
- **Additional roots/fixes:** removed split credential-check/session-issue race; local setup now commits once without an unused session; role-token reuse cannot elevate/revive/refresh; malformed state fails closed. Actual auth routes extracted to `NodeAuthRoutes.kt` for production HTTP tests. Listener/tunnel start/reconnect checks owner generation; shutdown serializes listener publication/cancellation and no longer erases persisted invites/sessions. Preview capabilities revalidate their issuing session. Explicit native reset confirmation/recovery remains available even during blocked setup. Browser uses authenticated GET `/auth/me`, rejects 502/503/malformed/stale success and never offers remote signup.
- **Regression-before-fix:** 9 boundary tests initially had 4 failures; six browser bootstrap/validation cases initially failed. After fixes all pass. One additional browser positive test failed because its broad API mock intercepted Vite source modules; restricted the fixture to HTTP API paths, retained the same behavior assertions and reran successfully.
- **Final checks:** `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:assembleRelease :app:lintRelease :app:compileDebugAndroidTestKotlin :app:assembleDebugAndroidTest :relay:build --console=plain` PASS; **85 app tests, zero failures/errors/skips**, debug lint 90 warnings/release lint 89 warnings, no errors. Release APK is unsigned, not installed. `./gradlew :relay:test --rerun-tasks --console=plain` PASS; **22 tests, zero failures/errors/skips**. In `ui/`, `npm run build` PASS and `PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth` PASS (**12 tests**). Build is not TypeScript-wide proof; known bundling/compiler warnings remain tracked in S19/S23. `git diff --check` PASS.
- **Device evidence:** no target or AVD (`adb devices -l`, `emulator -list-avds` empty). Android tests/scenarios NOT RUN; test APK compilation is not execution. S03-D01/D02 and S02-D01–D06 remain open. [APK verification guide](APK_VERIFICATION_S02_S03.md) supplies install/instrumentation, first-run, roles/revocation/expiry, preview/reset, restart/upgrade/race/failure, handshake/rotation/adversarial/TLS/log checks and strict status decisions.
- **Review/compatibility:** route and authority tests use production implementation, not auth replicas. Preference doubles/controlled browser HTTP boundaries do not prove Android storage/Compose/service/SAF or real NAT. Migration invalidates legacy sessions/invites and requires local owner confirmation; ordinary transport restarts preserve new state until original expiry. No raw credentials/content introduced in touched logging. No deployment/commit/push.
- **Disposition:** S03 DEFERRED_TESTS by user exception, **not production-approved**. User explicitly authorized S04 implementation on 2026-10-07; no further step starts here.

### 2026-10-07T04:43:08+0530 — S04 completion, APK and Git push authorized

User requested the remaining S04 implementation, a new test APK and pushing required changes to `https://github.com/bbethical010-glitch/cloudstorage`. Verified origin already matches that repository; branch `main`, baseline `18ecc76d`, prior repairs/docs/tests uncommitted. Reusing this conversation's session and preserving existing work. Scope is S04 plus its verification/APK packaging and authorized Git publication; no live service deployment or S05 implementation. Next: complete central route/principal/path/archive/mutation authorization and protected sharing with durable production tests; build current assets/APK, inspect staged scope/secrets and push only required reviewed changes. Android runtime evidence remains subject to the existing deferral exception.

## S04 work card — local implementation complete; Android verification deferred

**Issues:** C1-06/C1-07. **Session/agent:** `20261004_025831`, omnirush main agent. User authorized implementation while S02/S03 Android checks remain deferred.

- [x] S04.1 Reproduced initial scope failures and traced every retained route, recursive/bulk/archive/write/upload/control and browser entry point, including stale-root and unfiltered activity-push disclosure.
- [x] S04.2 Added production gate/path/traversal/archive/work-binding/event/forwarding/share-authority and actual share-HTTP regressions, plus component and actual-app share browser tests; required native SAF/P2P execution remains explicitly deferred.
- [x] S04.3 Implemented centralized method/role/principal/path authorization, scoped recursive and in-flight work, root/grant invalidation, authenticated scoped metadata pushes, and real password/grant/expiry/revoke sharing.
- [ ] S04.4 Local JVM/HTTP/proxy/browser regressions, builds/lint and asset/signature checks PASS. Actual SAF/P2P boundaries remain NOT RUN in S04-D01/D02; this acceptance gate is incomplete.
- [x] S04.5 Reviewed source/test/asset/contract diff and documented compatibility, recovery, complete declared matrix and exact target procedures.
- [ ] S04.6 Local evidence recorded; DEFERRED_TESTS, never DONE until required native acceptance passes.
- [x] S04 delivery: fresh debug/test APKs identified; reviewed required repairs/assets/tests/docs committed/pushed to verified origin/main; remote runtime commit identity confirmed. Delivery does not close native acceptance.

**2026-10-07 initial S04 slice:** extracted the existing production storage-scope function unchanged, then ran `StorageAccessPolicyTest`: 5 tests/4 failures (relative/backslash bypass, reserved parent disclosure, unsafe/foreign/internal paths and unknown principals). Implemented shared canonical path parsing, segment-safe scope comparison, trusted-session-only role lookup, session-scoped workspace identity (no display-name authority), consistent SAF resolver normalization, listing filtering and explicit content/download/preview scope checks. Share download now uses canonical segment containment instead of raw string prefix.

**Important compatibility:** `/api/auth/me.profileId` is now an opaque session-scoped workspace ID; do not automatically assign display-name legacy private directories to callers. OWNER retains access to those files. Stable persistent profiles/mapping and their client UX remain S15; this is a security boundary, not a claim that S15 is implemented.

**2026-10-07 continuation in progress:** added production `NodeAuthorization` exact route/method/role classifier and final/source/destination/body path gate, `AuthorizedStorageTree` filtered ZIP and destructive preflight, `AuthorizedTarArchive` member validation before SAF writes, session/root/destination-bound uploads, search filtering before counts, and restricted local relay/P2P forwarding plus control-download ownership/credentials. Focused 7 central/traversal/archive tests and 4 forwarding tests PASS after correcting the HTTP fixture's missing JSON serializer (initial 2 failures were 406 instead of expected auth responses). Protected-share authority and browser flow are delegated to one worker with separate files; parent is integrating actual `NodeShareRoutes`/SAF storage and HTTP tests.

**2026-10-07T05:53 checkpoint:** remaining integration implemented, including actual SAF-backed share routes, 25 MiB staged uploads with failure/revocation cleanup, complete method/role classifications, scope-filtered activity HTTP/push and session-bound P2P controls. `sh61` compilation failed after a nullable path was used in an activity scope; corrected to the previously authorized canonical target. `sh62` passed 30/31 browser tests and reproduced a real root-router share redirect; fixed `Root.tsx`, retained the actual-app regression, and did not fabricate console authentication for public sharing. `sh63` full app unit suite PASS; `sh65` current UI build/Android asset refresh PASS; `sh64` final browser rerun in progress. Next full build/lint/relay/test-APK commands, final source/APK hashes and diff review. Required SAF/P2P device evidence remains unexecuted; no production approval.

**Final-review findings (2026-10-07 continuation):** source review found (1) share creation acquired NodeSecurity before the share monitor while public access used the reverse order; fixed the lock order and added a 40-concurrent-request production HTTP regression; (2) SAF search constructed paths from provider URI text or a basename fallback, which could erase private ancestors and defeat result filtering. Replaced it with canonical traversal-derived `ScopedSearchIndex`, bounded/scoped search and visible unavailable-index failure; added actual production collector/query regressions. The prior build (134 app / 23 relay / 31 Chrome) passed before the latest search repair and must not be reused as its final evidence. Fresh combined build/tests next; Android execution still unavailable.

**2026-10-07T06:39:41+0530 — final S04 work resumed:** user requested completion and a clear standing report. Same session/agent claims the existing ACTIVE step, preserves prior repairs, and continues the already-authorized APK/Git publication. Latest search XML reports 3 passing cases, but final combined commands and artifacts will be verified directly rather than inferred from earlier background job identifiers. Next: review actual route/role/SAF/forwarding integration and current diff, repair any remaining implementation defect, run available gates, write final evidence/APK procedures and reconcile deferred target checks before publication.

**2026-10-07T06:54 checkpoint:** reproduced two new policy/query regressions (nested Private/Workspace bypass and lenient/duplicate bulk-download JSON), then repaired them. Extracted the existing ZIP copy boundary unchanged and reproduced two in-flight authorization failures; production `AuthorizedStorageIo` now rechecks before/after provider reads and before subsequent output. Integrated it into file/share/range/bulk/ZIP/archive copies and added current-authority mutation/chunk checks. Fixed guest subtree resolution restarting at the tree grant root, aligned legacy upload traversal with its authorized effective path, and made share management transactions consistently atomic. Reproduced same-client-UUID cached-upload collision and replaced relay/P2P buffers with unique files. The actual `StreamingUploadProxySession` now uses the shared URL/header policy. Its production-proxy/HTTP-gate regression passes after isolating Android logging I/O and declaring the loopback connector in the Ktor fixture (previous failures: unmocked Android Log and InvalidTestRequestException, not ignored). Next: final full build/lint/app+relay suites, Chrome suite, fresh artifact identities and documents. No native target pass or Git publication yet.

**Initial slice verification — 2026-10-07T01:39:40+0530:** final combined app unit/debug+release build/lint/Android-test compile and relay build command PASS; **92 app tests, zero failures/errors/skips**, including 7 scope regressions. UI build and 12 Chrome tests PASS; final `git diff --check` PASS. Earlier whitespace-check failure was fixed; one browser launch failed from a local proxy smoke server's port conflict, then reruns passed after isolation. Dedicated APK proxy health returned 200 at direct relay 8787 and proxied UI 4176; test servers were stopped. Exact commands/source fingerprints/failure history are in [S04 initial evidence](../../session/20261004_025831/s04_initial_evidence.md). The [route/role matrix](S04_AUTHORIZATION_MATRIX.md) explicitly marks unfinished archive/mutation/guest/search/upload/password/transport coverage; **S04 remains ACTIVE, not DONE**.

### S04 final local checkpoint — 2026-10-07T07:02:04+0530

- C1-06/C1-07 local implementation is complete: exact centralized route/method/role and canonical scope, nested private/internal boundaries, source/destination/recursive/TAR preflight, current-authority I/O/work bindings, Public-subtree guest resolution, scoped search/events/diagnostics, authenticated forwarding/controls and isolated binary upload buffers; real protected-sharing authority/SAF handlers/browser routing/management.
- Final combined Gradle command PASS: **144 app tests in 20 suites and 23 relay tests in 2 suites, zero failures/errors/skips**, debug/release/test APK builds, lintDebug 90 warnings/lintRelease 89 warnings and no errors. Unchanged relay tasks were up-to-date against current passing source, not unexecuted/no-source tests. UI build PASS; **31 Chrome browser tests PASS** with one worker. Existing engineering warnings/typecheck-wide work remain S19/S23.
- `verify_s04_artifacts.py` PASS: 5 byte-identical assets in UI/app/relay source trees, debug/release APKs and relay JAR; exact source-set digest and artifact hashes in [S04 evidence](../../session/20261004_025831/s04_evidence.md). Debug and instrumentation APK signatures verify (v2, one signer each). Release APK remains unsigned, not installed.
- No device/AVD is available. `connectedDebugAndroidTest` failed with `DeviceException: No connected devices!`; actual SAF/provider/grant/mutation/ZIP/Android P2P scenarios remain NOT RUN. Ledger S04-D01/D02 now has the complete [APK procedure](APK_VERIFICATION_S04.md), including use of the real hook/transport fixture without HTTP fallback. S02/S03 rows remain open.
- Reviewed actual scope/forwarding/share integration and earlier S01–S03 dependency changes; durable regression tests use production code. Final staging/secrets/remote review and Git publication are next. User authorized publication to the existing verified origin; no live deployment.
- **Disposition:** S04 DEFERRED_TESTS under the standing exception, not DONE or production-approved. S05 remains PENDING, unstarted. Historical ACTIVE statements above describe earlier checkpoints.

**2026-10-07T07:10:05+0530 delivery:** committed required preserved S01–S04 repairs, tests, embedded assets and workflow/evidence as `d81496cf72c2130dc6f149725d2a3f2b732df77a` (`fix: enforce node authorization and protected sharing`). `git push origin main` PASS; `git ls-remote --heads origin main` returned the identical hash. No runtime/source changes after final checks; only this publication handoff follows. Private local agent state was preserved outside the commit; generated APKs remain available at their recorded local paths. Fresh APK signatures/source-set/asset hashes are unchanged. No live deployment or Android-runtime pass.

## S00 checklist

- [x] Re-read the original audit and verify repository status/baseline.
- [x] Create three-tier issue register and ordered production acceptance gates.
- [x] Add root AGENTS and README/CLAUDE discovery paths.
- [x] Supersede old deadline instructions and update the audit entry point.
- [x] Create durable session state/timeline/files/handoff.
- [x] Validate links, issue/step mapping, sequential status and whitespace.
- [x] Record completion evidence and exact S01 resume action.

## S01 work card — completed repair

**Issues:** C1-01, C1-02. **Goal:** validate real sessions and eliminate unauthorized private-node discovery using the actual relay/Android contract.

**Starting files:**

- `relay/build.gradle.kts` — relay test dependencies added in this step.
- `relay/src/main/kotlin/com/pratham/cloudstorage/relay/RelayServer.kt` — `/api/nodes`, `/api/turn-credentials`, `/nodes`, `/api/debug/registry`, validation cache and registry.
- `app/src/main/java/com/pratham/cloudstorage/ServerService.kt` — public `/api/auth/status` versus authenticated `/api/auth/me` and role sessions.
- `ui/src/app/components/web/NodesPanel.tsx` and actual TURN credential callers — compatibility expectations; locate any changed paths first.

**First actions:** run `git status --short --branch` and inspect the current diff; read those handlers and module test configuration; design a durable integration regression that sends a random token and expects denial, plus a valid scoped owner and cross-node negative case. Use synthetic local agents. The original audit's temporary script is optional reference, not required infrastructure.

**Implementation constraints:** define node-local identity scope explicitly; account existence is not authentication; downstream failures/malformed responses deny access; caches must not silently extend revoked access; generic health checks can remain public without private identifiers. Security repairs must preserve valid owner behavior.

**Ordered subtasks:**

- [x] S01.1 Traced original contract: public `/api/auth/status` is unconditional 200; `/api/auth/me` validates real sessions. Both relay endpoints used the former; nodes additionally broadcast tokens across unrelated agents and cached success for 60 seconds.
- [x] S01.2 Added actual HTTP/WebSocket relay integration regressions. After adding a heartbeat-processing barrier, all three failed on unchanged runtime: arbitrary-token node listing, arbitrary-token TURN authorization, and owner-only node scope. Initial unbarriered discovery test passed spuriously due to empty registry; corrected fixture rather than trusting it.
- [x] S01.3 Implemented selected-node session validation, ownership-scoped discovery, protected diagnostics and compatible client requests. Browser race/credential reuse regressions reproduced then repaired; strict JSON response parsing regression reproduced then repaired.
- [x] S01.4 Ran invalid/malformed/wrong-node/downstream-failure tests, authoritative expired/revoked denial, legitimate owner checks, browser checks and affected builds. Full host revocation belongs to S03.
- [x] S01.5 Reviewed source/tests/build/lockfile/contract diff, updated runbook and recorded coordinated client rollout/rollback behavior.
- [x] S01.6 Completion evidence below; S01 DONE. S02 remains PENDING at handoff.

**Remaining S01 blockers:** none. Broader device/NAT/session-lifecycle checks retain their explicitly separate acceptance steps; S01's contract-faithful relay tests and actual-component browser checks have executed.

### S01 implementation checkpoint

- Shared selected-node validator calls existing Android `/api/auth/me`; requires a well-formed identity/role/BROWSE response and applies endpoint roles. Node metadata permits MANAGER/OWNER, diagnostics OWNER, TURN all authenticated roles (matches current UI permissions).
- No positive token cache or credential broadcast. Explicit X-Node-Id required; ambiguous credentials/node selectors rejected; downstream errors/timeout/replacement fail closed; auth-derived responses no-store.
- `/nodes` remains a public code-entry page without registry IDs. Metadata/diagnostics return only the validated node. Native auth/revocation and agent registration fixes remain in S03/S02 respectively.
- Updated NodesPanel caller to send its explicit node ID; fixed TURN callback's stale shareCode dependency and CORS session-header allowance. Extracted existing Metered call behind a provider boundary to verify credential issuance only after authentication without external network calls.
- Historical intermediate checkpoint: original three regressions passed; expanded role/revocation/malformed-response/missing-header/offline/timeout/provider/CORS tests were awaiting execution. Subsequent results and final completion are recorded below.

### S01 verification checkpoint — 2026-10-04T03:48:43+0530

- Expanded suite passed 16/16, then review added malformed JSON/duplicate-key cases: one regression failed (lenient Gson accepted non-JSON identity with 200). Switched the validator to strict JsonReader, duplicate-field and UTF-8 validation; all 16 tests passed again.
- Added minimal Playwright support and actual-component browser tests. First run: 1 pass/3 failures, reproducing stale node metadata after a node switch, cached TURN reuse after denial, and delayed TURN acceptance after session replacement. Added abort/identity handling in NodesPanel; TURN credentials are awaited per attempt, never reused on failure, and discarded after session replacement. Second run: 4/4 passed.
- Browser download hit ENOSPC; used already-installed Google Chrome 154.0.8037.95 instead. No user files/cache removed. A Gradle invocation unexpectedly redownloaded its wrapper and timed out at 120s; retry completed successfully in 56s. These failures are not counted as passes.
- Environment: macOS arm64, JDK 17.0.15, Node 22.23.2, npm 10.9.8, Playwright 1.63.0, Google Chrome 154.0.8037.95. Tests use synthetic credentials only and no live relay/TURN.
- Reverified unchanged Android `ServerService.kt` `extractSessionToken`, `getSessionStatus`, `/api/auth/me` response and VaultRole permission use. S01 explicitly permits contract-faithful agents; device session lifecycle/NAT tests are not this relay authorization criterion and remain in their owning steps. No claim of host logout or full P2P behavior.
- Updated `docs/relay-runbook.md` with endpoint roles, node-local scope, failure semantics, migration/rollback and repeatable test commands. Final builds/diff review pending.

## Completion records

### S01 — completed 2026-10-04T03:53:45+0530

- **Issues / session:** C1-01 and C1-02; omnirush main agent, session `20261004_025831`.
- **Tested code state:** `18ecc76d` plus uncommitted S01 paths in [session files](../../session/20261004_025831/files.md). Runtime/test SHA-256 fingerprints are recorded below; no application edits followed the final successful runs.
- **Root cause:** relay treated public account-existence HTTP 200 as session proof, broadcast credentials to unrelated agents and cached acceptance for 60 seconds. Public diagnostics/listing exposed node IDs; successful discovery returned the whole durable registry.
- **Repair:** selected-node `/api/auth/me` validation, strict bounded identity parsing, endpoint role gates, no successful-token cache or fanout, same-connection check, timeout/failure denial, private scoped metadata and diagnostics, retained generic health. Client supplies node ID, discards stale discovery responses, and requests TURN per current node/session attempt without cached fallback.
- **Regression-before-fix evidence:** three original HTTP/WebSocket tests failed on unchanged relay after correcting the heartbeat fixture race. Later strict-JSON case failed with 200 instead of 502; three actual-component browser cases failed for stale metadata/credentials. All are retained in durable test suites and pass after fixes.
- **Final commands:**
  - `./gradlew :relay:build --console=plain` — PASS, including **16 tests, 0 failures/errors/skips**, distributions built. Also passed focused `./gradlew :relay:test --tests '*RelaySessionAuthorizationTest' --console=plain` after strict parser repair.
  - In `ui/`, `npm run build` — PASS, Vite 6.4.2, 2,108 modules. Existing bundle-size/mixed-import warnings remain tracked by later engineering work.
  - In `ui/`, `PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth` — PASS, **4 tests**, including anonymous reconnect, proper request headers, owner success, denied role, expired credential feedback/recovery, node switch and delayed credential response.
  - `git diff --check` — PASS; `git diff --cached --stat` empty. Full touched runtime/client/test/dependency/contract diff reviewed; no new raw credential/provider-URL logging.
- **Evidence locations:** `relay/build/reports/tests/test/index.html`, `relay/build/test-results/test/TEST-com.pratham.cloudstorage.relay.RelaySessionAuthorizationTest.xml`, `ui/test-results/`; these are generated. Durable tests live in relay `RelaySessionAuthorizationTest.kt` and `ui/tests/relay-auth/authorization.spec.ts`, runnable using the [runbook](../relay-runbook.md#local-authorization-verification).
- **Environment:** macOS arm64; JDK 17.0.15; Gradle 8.4; Node 22.23.2/npm 10.9.8; Playwright 1.63.0 with installed Chrome 154.0.8037.95. Local synthetic fixtures only; provider invocation observed through an injected boundary, production missing-configuration path exercised with empty environment. Download/cache timeout failures and subsequent recovery are preserved above.
- **Android contract evidence:** inspected unchanged `ServerService.kt` `extractSessionToken`, `getSessionStatus`, `/api/auth/me` and `VaultRole.kt`; existing endpoint emits the role/profile/permission shape tested by the relay fixture. No new Android handler/session protocol was introduced, so no additional Android endpoint implementation test was needed for this relay-only criterion. Host logout/reset behavior is expressly S03, P2P/NAT integration S08/S18/S22. Browser tests exercise production component/hook logic with controlled network/WebRTC boundaries, not actual NAT traversal. Repository-wide TS/lint/CI establishment remains S19; the applicable existing build and added behavioral gates passed.
- **Acceptance reconciliation:**
  - Anonymous/random/missing/conflicting credentials: denied without calling the TURN provider; malformed node selectors rejected before forwarding.
  - Wrong-node tokens: denied by the selected validator; unrelated agents receive no credentials.
  - Definitive invalid/expired/revoked responses: 401/403/410 are denied immediately on the next request; role changes observed with no positive cache.
  - Malformed/downstream/unavailable conditions: bad JSON, duplicate identity fields, Base64, missing fields/permissions, unknown roles, failure statuses, offline/disconnected nodes and timeout deny access; timeout and UI failures recover on subsequent valid requests.
  - Private discovery: owner receives only own node; public landing/health reveal no IDs; diagnostics require OWNER; MANAGER discovery remains supported.
  - Legitimate owner and client: scoped node/diagnostics and provider-success paths pass; correct browser headers, role-denial feedback and stale-result cleanup pass.
- **Migration / rollback:** no persisted data migration. Roll out browser and relay together; external callers must add X-Node-Id. The Dockerfile builds browser sources into relay resources. Native/other packaged asset coordination is already tracked in S17. Rolling back the authorization fix reopens the vulnerability; prefer updating incompatible clients.
- **Outstanding in-scope work:** NONE. S01 DONE; S02 PENDING, not begun. Overall production release still blocked on remaining plan steps.

**Tested-source SHA-256:**

```text
f3e01e963f20aed145cde20695121796933b4f48843168eead0da448f9755257  relay/.../RelayServer.kt
a4de0b27e92f3a7282d77016b823526e36befb03cc200c5d7a3627f720930d79  relay/.../TurnCredentials.kt
2eeb4f7d0e669ba38d7408a6faa4e8234b428c2ff6b67e8345aa72331fac79fc  relay/.../RelaySessionAuthorizationTest.kt
353ac31240408423ab50c3f0f80216a2d899286ddf66be0c9cae9db3632e07da  ui/src/app/components/web/NodesPanel.tsx
1234131f3ce2ef9e146e2c3ffc2b614bb2f3b77863c6ad10974aedb1ff400417  ui/src/app/hooks/useWebRTC.ts
1b7c321455da2bfcbd3b94f642a64a4470f4b1539b733966625d85e81d3bc79c  ui/tests/relay-auth/authorization.spec.ts
```

### S00 — completed 2026-10-04T03:09:13+0530

- **Scope:** production workflow setup, not application remediation. Issues C1-01 onward remain open through their PENDING owning steps.
- **Agent/session:** omnirush main agent; `20261004_025831`.
- **Tested state:** baseline `18ecc76d` plus this conversation's uncommitted documentation changes; no runtime source changes. Changed paths are recorded in [session files](../../session/20261004_025831/files.md).
- **Deliverables:** 37 unique findings (14 critical, 19 production, 4 ornamental); 26 ordered specifications S00–S25, including setup/final gate; explicit acceptance/verification for every step; shared status authority; detailed next-step card and completion template; root discovery and durable handoff.
- **Validation command:** `python3 /var/folders/mb/8qdywjmd4nq7cf2klvvl28cr0000gn/T/omnirush/validate_esc_production_docs.py`.
- **Result:** PASS — 11 documents checked, 23 relative links resolved before adding this completion record; all 37 IDs unique/mapped to the correct category/step; all 26 step specifications present/in order; valid single-active-step and checkbox/status invariants; progress/session/archive/discovery pointers consistent; no trailing whitespace in new workflow records. This temporary checker is supplementary; the count/mapping/status rules and acceptance are recorded here and in the master plan for independent rechecking.
- **Other checks:** `git diff --check` PASS; `git status --short --branch` and diff scope reviewed; `git diff --cached --stat` empty. Manual review confirmed the old timeline is visibly superseded and new features cannot be silently abandoned to close a step.
- **Final state recheck:** reran the documentation checker and `git diff --check` after closing S00: PASS, 24 relative links resolve; one DONE row (S00), 25 PENDING rows, first unfinished S01; handoff and PROGRESS agree.
- **Required runtime/device tests for S00:** inapplicable because S00 changes documentation only. Actual application steps retain their required runtime/device gates.
- **Outstanding S00 work:** none. Next: S01.1, reproduce real relay authorization/discovery behavior and define the production contract before implementation.

### Template for future completed steps

```text
Step / issue IDs:
Completed at / acting session:
Baseline and tested revision (commit plus uncommitted paths if applicable):
Root cause and agreed production behavior:
Changed files:
Regression evidence before the fix:
Commands / environments / results after the fix:
Device/browser/manual evidence, if required:
Migration / compatibility / rollback:
Acceptance criteria: list each criterion and its evidence.
Diff review / documentation updates:
Outstanding in-scope work: must be NONE to mark DONE.
Next step and exact resume action:
```

## Decision log

### 2026-10-04 — User superseded the one-month launch target

- Prioritize complete production repairs in three categories, from critical to ornamental.
- Finish and verify each ordered step before moving to the next.
- Keep repository-readable state current across agent/session handoffs.
- Original deadline-driven feature deferrals are not automatic permission to remove features. Containment and fully implemented/decommissioned completion are distinct.

## Known external dependencies

No dependency below is claimed satisfied. When its step becomes active, missing evidence blocks that step:

- Physical devices/emulators for SAF, OEM lifecycle, current Android and 16 KB installation.
- Supported desktop/mobile browsers and separate/strict-NAT network paths.
- Production relay/TURN access, budget, domains and persistence/retention decisions.
- Signing-key custody, Play Console account/verification/testing status, support/privacy hosting.
- Vault recovery/data-format and sync conflict/deletion decisions; document before irreversible migrations.

## Original audit results — historical, not post-fix evidence

- `./gradlew :app:testDebugUnitTest :app:lintRelease :app:bundleRelease :relay:build --console=plain` passed; 50 JVM tests, 91 lint warnings; relay test task had NO-SOURCE.
- UI production build passed; npm production audit reported one high-severity package finding.
- Generated AAB unsigned; 64-bit WebRTC ELF alignment passed, complete 16 KB installation unverified.
- No device attached in the original audit.
- Relay token/discovery/takeover and streaming defects reproduced locally; actual queue serialization discarded bytes.
- Full context: [CODEBASE_REPORT.md](../../CODEBASE_REPORT.md). Re-run relevant checks after each repair; never reuse these as proof a fix works.
