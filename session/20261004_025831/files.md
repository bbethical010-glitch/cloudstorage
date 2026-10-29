# Files

## Authentication reliability — 2026-10-29

- Android: `NodeSecurity.kt` lifetime read/write parity; `NodeAuthRoutes.kt` invitation denial codes; new `RelayControlRequests.kt` and tunnel wiring for bounded concurrency, reserved auth slots, deadlines and cancellation.
- Relay: `RelayServer.kt` pending disconnect and send-failure HTTP responses; new `RelayAuthFailureTest.kt`.
- Browser: `useConsoleSession.ts`, `WebConsoleV2.tsx`, legacy `WebConsole.tsx`, shared `ui/src/app/lib/authFailure.ts`; new `ui/tests/relay-auth/auth-recovery.spec.ts`.
- JVM regressions: `NodeAuthRoutesTest.kt`, `NodeSecurityBoundaryTest.kt`, new `RelayControlRequestsTest.kt`.
- Embedded output: `index-DheZpKny.js`/map and corresponding index HTML in `app/src/main/assets/web/` and `relay/src/main/resources/static/`.
- Evidence: S03/S08/S13, PROGRESS, device ledger and session handoff/state/timeline. APKs/JAR remain local ignored build outputs; exact hashes recorded in S08 evidence. `relay/relay-data/` excluded.

## Disposable Android target gate — 2026-10-19T19:58:38+0530

- Native source changed: `app/src/main/java/com/pratham/cloudstorage/UploadNotificationManager.kt` now serializes throttled progress and immediate terminal notification rendering with `transformLatest`; `app/src/main/java/com/pratham/cloudstorage/NativeTransfersScreen.kt` and `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/TransfersScreenV2.kt` retain truthful completion/cancellation wording.
- Instrumentation evidence changed: `app/src/androidTest/java/com/pratham/cloudstorage/NativeTransfersInstrumentedTest.kt` now reports the shared snapshot and observed notifications when terminal notification projection fails.
- Durable records updated: `docs/production/{PROGRESS,DEVICE_TEST_LEDGER,S12_NATIVE_STATE}.md` and `session/20261004_025831/{session_state,timeline,handoff}.md` record target `I2221`/Android 16/API 36, diagnostics 2/2 PASS, native transfer 1/1 FAIL, root-cause evidence and the reconnect/revalidation command.
- Target outputs were rebuilt/installed locally and remain ignored; current release/JAR/artifact-verifier identities are not refreshed after the native change. No APK/JAR publication, commit, push, deployment or secret/config change.

## V2 Phase 1 truthful state — 2026-10-19

- Runtime surfaces: `ui/src/app-v2/pages/WebConsoleV2.tsx`; `components/auth/ConnectScreenV2.tsx`; `components/layout/{SideNavV2,TopBarV2}.tsx`; `components/states/LoadingSkeletonV2.tsx`; `components/file-browser/FileDetailsInspectorV2.tsx`; `components/transfers/{TransfersActivityPageV2,FloatingTransferDockV2}.tsx`; `components/settings/SettingsViewV2.tsx`.
- Durable regressions: `ui/tests/relay-auth/ui-repair-phase1.spec.ts` and the expanded active-V2 policy guard in `ui-repair-source-policy.spec.ts`.
- Generated resources: current Vite assets `index-BkbNncSy.js`, `index-BkbNncSy.js.map`, `index-ouAhIO8K.css` and matching `index.html` files in `ui/dist/`, `app/src/main/assets/web/` and `relay/src/main/resources/static/`; current JS copies share SHA-256 `373ebfb1ab957b4665e7819fb79dc2e5bc8fbb7514767012bf130839f096e84f`.
- Evidence: `session/20261004_025831/ui_repair_evidence.md`, `docs/production/PROGRESS.md`, and the current session handoff/state/timeline. No Kotlin/relay source, credentials/config, infrastructure or live deployment was changed; local APK/AAB/JAR outputs were refreshed for artifact verification and were not published.

## V2 initial repair — 2026-10-19

- Parent runtime: `ui/src/app-v2/pages/WebConsoleV2.tsx`, new `lib/{useConsoleSession,consoleFiles}.ts`, `components/states/ErrorStateV2.tsx`; shared `ui/src/app/lib/upload/UploadManager.ts` request binding and queued-batch settlement.
- Integrated share worker: `pages/ShareLandingPageV2.tsx`, `components/shared/ShareModalV2.tsx`, new `lib/shareApi.ts`, associated `ui-repair-shares` spec/fixtures.
- Integrated dialog worker: `components/file-browser/{NewFolderModalV2,RenameModalV2,DeleteConfirmModalV2,MoveModalV2}.tsx`, `s08-owned-mutation-dialogs` spec/fixtures.
- Regression/typecheck work: `ui-repair-console.spec.ts`, `ui-repair-contract.ts`, `ui-repair-source-policy.spec.ts`, `ui/tsconfig.tests.json`, current-contract corrections in `owner-bootstrap.spec.ts`/`offline-queue.spec.ts`.
- Generated resources: current `index-CBr3G7zB.js`/map, `index-96Ef_jlZ.css` and matching index files in `app/src/main/assets/web/` and `relay/src/main/resources/static/`; old hashed generation replaced by the canonical packaging script.
- Workflow/evidence: master plan, PROGRESS, DEVICE_TEST_LEDGER, updated audit repair plan and these session files plus `ui_repair_evidence.md`. No package/lockfile, Kotlin/server source, credential/config, live infrastructure or APK/JAR publication changes.

## Inspected

- `CODEBASE_REPORT.md` — original architecture, audited defects and verification limits.
- `docs/PLAY_STORE_LAUNCH_PLAN.md` — former deadline/sequence, now superseded.
- `CLAUDE.md` — existing repo instruction entry point and outdated relay notes.
- Git status/log — preserve prior uncommitted work and record baseline.

## Changed or added in this task

- `docs/PRODUCTION_REPAIR_PLAN.md` — authoritative three-tier register, strict execution table and acceptance criteria.
- `docs/production/PROGRESS.md` — current/next action, checklist, completion evidence, decisions and external dependencies.
- `AGENTS.md` — automatic repository agent entry point and standing workflow rules.
- `README.md` — visible workflow discovery banner.
- `CLAUDE.md` — workflow entry and corrections to known-limitations claims.
- `CODEBASE_REPORT.md` — preserved audit, marked historical, removed active deadline instructions.
- `docs/PLAY_STORE_LAUNCH_PLAN.md` — preserved old plan behind an explicit superseded banner.
- `session/20261004_025831/{session_state,timeline,files,handoff}.md` — durable record for recovery.

## Runtime/generated artifacts

- S01 runtime/client changes: `relay/src/main/kotlin/com/pratham/cloudstorage/relay/{RelayServer,TurnCredentials}.kt`, `ui/src/app/components/web/{NodesPanel,WebConsole}.tsx`, `ui/src/app/hooks/useWebRTC.ts`.
- S01 tests/support: `relay/build.gradle.kts`, `relay/src/test/kotlin/com/pratham/cloudstorage/relay/RelaySessionAuthorizationTest.kt`, `ui/package.json`, `ui/package-lock.json`, `ui/playwright.relay-auth.config.ts`, `ui/tests/relay-auth/{authorization.spec.ts,fixture.tsx,fixture.html}`, root `.gitignore` (browser outputs).
- S01 contract docs: `docs/relay-runbook.md`, master plan, PROGRESS and these session records.
- S02 runtime/client/test paths: `relay/src/main/kotlin/com/pratham/cloudstorage/relay/RelayServer.kt`; `relay/src/test/kotlin/com/pratham/cloudstorage/relay/{AgentRegistrationTest,AgentTestSupport}.kt`; `app/src/main/java/com/pratham/cloudstorage/{NodeIdentity,RelayTunnelClient,MainActivity,BootReceiver,ServerService,ServerUtils,RelayDiagnostics}.kt`; `app/src/main/{AndroidManifest.xml,res/xml/network_security_config.xml}`; `app/src/debug/AndroidManifest.xml`; `app/src/androidTest/java/com/pratham/cloudstorage/NodeIdentityInstrumentedTest.kt`; `app/build.gradle.kts`; `ui/src/app/lib/StorageAdapter.ts`.
- S02 operational contract: `docs/relay-runbook.md` and the S02 work card/checkpoint in `docs/production/PROGRESS.md`.
- S03 runtime/auth paths: `app/src/main/java/com/pratham/cloudstorage/{NodeSecurity,ServerService,MainActivity,BootReceiver}.kt`.
- S03 durable regressions: `app/src/test/java/com/pratham/cloudstorage/{MemoryPreferences,NodeSecurityLifecycleTest}.kt`.
- S03 deferred device procedures: `docs/production/DEVICE_TEST_LEDGER.md` (S03-D01/D02).
- S03 continuation runtime: `app/.../{NodeSecurity,NodeAuthRoutes,SessionMediaToken,ServerService,MainActivity,RelayTunnelClient}.kt`; `ui/src/app/{App.tsx,lib/apiUtils.ts,components/web/WebConsole.tsx}`; app Ktor test-host prerequisite. Tests: `NodeSecurityBoundaryTest`, `NodeAuthRoutesTest`, `SessionMediaTokenTest`, expanded `MemoryPreferences` and UI `owner-bootstrap.spec.ts`.
- S03 contract/verification: `docs/production/{S03_OWNER_SESSION_CONTRACT,APK_VERIFICATION_S02_S03}.md`, expanded DEVICE_TEST_LEDGER, `ui/vite.apk-verification.config.ts` (local-only proxy) and `s03_evidence.md`.
- S04 initial runtime: `app/.../StorageAccessPolicy.kt`, shared `ServerService.kt` scope/identity/resolver guards and `NodeAuthRoutes.kt` authoritative profile ID. Regression: `StorageAccessPolicyTest.kt`. Matrix/evidence: `docs/production/S04_AUTHORIZATION_MATRIX.md`, `s04_initial_evidence.md`, PROGRESS/ledger/session notes.
- Historical initial-slice ignored outputs: app debug/release/test APKs and Gradle reports; relay distributions/test-work registry, `ui/dist`, `ui/test-results`, installed node dependencies. Android assets were not regenerated at that initial checkpoint. No deployed infrastructure changed.
- Prior audit built ignored Gradle outputs and temporary diagnostic scripts. They are not durable fix evidence; future repairs must establish their own checked-in regressions.
- Temporary `validate_esc_production_docs.py` under the approved omnirush temp directory checked links/IDs/statuses for S00. Results and reproducible invariants are recorded in PROGRESS; future agents need not depend on the temporary script remaining available.

## Final S04 continuation / publication scope

- Production authority/helpers: `app/src/main/java/com/pratham/cloudstorage/{NodeAuthorization,AuthorizedStorageOperations,StorageAccessPolicy,LocalForwardingPolicy,ScopedSearchIndex,PublicShareAccess,NodeShareRoutes,SafShareStorage}.kt` and integrated `ServerService`, `SearchIndexManager`, `MainActivity`, `PeerManager`, `WebRTCPeer`, `RelayTunnelClient`, `StreamingUploadProxy`.
- Durable tests: `NodeAuthorizationTest`, `AuthorizedStorageIoTest`, `StorageAccessPolicyTest`, `LocalForwardingPolicyTest`, `StreamingUploadProxyAuthorizationTest`, `ScopedSearchIndexTest`, `PublicShareAccessTest`, `NodeShareRoutesTest`; updated relay `RelaySessionAuthorizationTest`; browser public-share/management fixtures/specs under `ui/tests/relay-auth`.
- Browser: `App.tsx`, `components/Root.tsx`, `pages/ShareLandingPage.tsx`, `components/web/components/{ShareModal,ShareManager}.tsx`, `hooks/p2pTransport.ts` plus preserved S01–S03 callers.
- Current UI build refreshed `app/src/main/assets/web/` and `relay/src/main/resources/static/`; removes stale hashed asset generations and includes the current identical bundle/map/CSS/index/favicon. This packaging was explicitly requested with the fresh APK, not S17 closure.
- Contracts/handoff: `docs/production/{S04_AUTHORIZATION_MATRIX,S04_SHARE_CONTRACT,APK_VERIFICATION_S04,DEVICE_TEST_LEDGER,PROGRESS}.md`, master plan, session state/timeline/files/handoff, `s04_evidence.md` and read-only supplementary `verify_s04_artifacts.py`.
- Final ignored outputs: fresh debug/test/unsigned-release APKs, Gradle/lint/test reports, relay JAR/distributions, UI dist/Playwright outputs. Final hashes are in `s04_evidence.md`; source publication excludes APK binaries, caches, local credentials and private `__agent__/` state.
- `review_staged_s04.py` — read-only targeted index/forbidden-output/credential-pattern and staged embedded-asset parity check. Supplemental publication verification; actual regression proof remains in owning module tests.

## Manual verification documentation follow-up — 2026-10-07

- Inspected actual phone controls in `MainActivity.kt`, `TouchFirstDashboard.kt`, `ServerUtils.kt`; browser owner/invite entry in `App.tsx`, `routes.tsx`, `WebConsole.tsx`; public access/management in `ShareLandingPage.tsx`, `ShareModal.tsx`, `ShareManager.tsx`. No source changes.
- `docs/production/APK_VERIFICATION_S02_S03.md` and `APK_VERIFICATION_S04.md` — normal Android APK install, local setup/folder/start, phone role-link handoff, separate owner login, laptop download/scoped-link/password/revoke/upload checks, simple result forms. Actual controls/limitations are stated without ADB prerequisites or fabricated passes.
- `docs/production/APK_ENGINEERING_S02_S03.md` and `APK_ENGINEERING_S04.md` — relocated full original acceptance procedures; retain all developer-tool commands, destructive-test cautions, adversarial/TLS/provider/P2P/race/failure prerequisites and evidence. S04 adds the existing S13 invite redemption dependency.
- `docs/production/DEVICE_TEST_LEDGER.md` — manual entry/results mapping plus concise grouped summaries linking complete engineering procedures; preserves all ten unchecked rows, missing-device failures and artifact/source identity.
- Master plan, PROGRESS, S04 matrix/share contract, `s04_evidence.md` and session records — synchronized manual versus complete-engineering pointers; historical evidence and step statuses preserved.
- Runtime/resource/test/build files, packaged assets and APK bytes remain unchanged. No new target execution, build, deployment or publication in this documentation follow-up; private `__agent__/` preserved.

## S05 authorized implementation — 2026-10-07

- Production browser entry/callers: `ui/src/app/components/web/console/ActionQueue.ts`, `WebConsole.tsx`, `components/android/AndroidBrowser.tsx`, `lib/upload/ResumableUploadManager.ts`.
- New durable modules: `ui/src/app/lib/offline/{BrowserStore,OfflineContext,OfflineQueueStore,OfflineReplay,SourceHash}.ts`; source/identity/transaction/receipts/leases/review/reselection/legacy/cancel/explicit local cleanup.
- Host: new `app/src/main/java/com/pratham/cloudstorage/{OfflineOperations,NodeOfflineRoutes,SafOfflineStorage}.kt`; integrated NodeAuthorization/ServerService; ShareStorage/SAF stage readback/provider identity/exact name reuse.
- Relay: new offline PUT binary-stream dispatch, actual body bounds/agent abort, context/fingerprint CORS and pre-flattening repeated/coalesced authority/node-selector validation in `RelayServer.kt`; actual abort cleanup in `RelayTunnelClient.kt`, existing transport retained.
- Durable regressions: new `NodeOfflineRoutesTest.kt`, expanded actual `StreamingUploadProxyAuthorizationTest.kt`, new relay `OfflineUploadRelayTest.kt`, Chrome `offline-queue.spec.ts`/`resumable-identity.spec.ts`; new actual-target `OfflineStorageInstrumentedTest.kt` (not executed yet).
- Minimal verification/packaging prerequisites: pinned `@noble/hashes`/TypeScript in UI package/lock, `tsconfig.offline.json`, `scripts/package-embedded.mjs`, updated read-only artifact source-set inputs. Current `index-CsVOKntN` UI assets repackaged in both app/relay; ignored current APK/build/test/lint outputs have their own final identities in `s05_evidence.md`.
- Contracts/evidence: `docs/production/{S05_OFFLINE_CONTRACT,APK_VERIFICATION_S05,DEVICE_TEST_LEDGER,PROGRESS,S04_AUTHORIZATION_MATRIX}.md`, master/status/session records and new `s05_evidence.md`. Existing manual/engineering guides and prior evidence preserved. No publication, deployed service change or S06 consolidation.
- Final S05 disposition: DEFERRED_TESTS (native command fails no connected target); local suites/builds/assets/signatures verified, no temporary diagnostics retained. Full provider/installed transport acceptance remains in twelve open ledger groups across S02–S05. S06 next PENDING/unclaimed.

## S11 native Files — 2026-10-11

- Runtime: `app/src/main/java/com/pratham/cloudstorage/{NativeFileRepository,SafNativeDocuments,NativeFilesController,NativeFilesViewModel,NativeFilesScreen}.kt`; Files tab integration in `TouchFirstDashboard.kt`; APK 1.15/code15 in `app/build.gradle.kts`.
- Tests: `app/src/test/java/com/pratham/cloudstorage/{NativeFileRepositoryTest,NativeFilesControllerTest}.kt` (23 new JVM cases); `app/src/androidTest/java/com/pratham/cloudstorage/NativeFilesInstrumentedTest.kt` (real provider/Compose, compiled/unexecuted).
- Host rendering: `app/src/screenshotTest/kotlin/com/pratham/cloudstorage/NativeFilesScreenScreenshotTest.kt` and generated Files reference PNG under `app/src/screenshotTestDebug/reference/com/pratham/cloudstorage/NativeFilesScreenScreenshotTest/`; original Home reference unchanged.
- Evidence/workflow: `docs/production/S11_NATIVE_FILES.md`, DEVICE_TEST_LEDGER, PROGRESS, master plan and session state/timeline/files/handoff. S11 DEFERRED_TESTS; S12 PENDING.
- Generated local artifacts: debug/release/test APKs and bundle, unit/screenshot/lint reports under `app/build/`; exact identities in S11 evidence. APKs/build caches/private `__agent__/` excluded from user-authorized source publication.

## S12 native node/transfer state — 2026-10-11

- Shared state/storage: `app/src/main/java/com/pratham/cloudstorage/{TransferManager,NativeUploadProgress,NativeDownloadFile,NativeMetricSampler,TrackedDownloadResponse}.kt`; native UI `NativeTransfersScreen.kt`; notification projection/receiver `UploadNotificationManager.kt`; manifest cancel receiver.
- Lifecycle/producers: `MainActivity.kt`, `ServerService.kt`, `P2PClientService.kt`, `WebRTCPeer.kt`, `NodeOfflineRoutes.kt`, `NodeShareRoutes.kt`, `VerifiedUploadStore.kt`.
- Tests: `TransferManagerTest.kt`, `TransferTrackerTest.kt`, `NativeUploadProgressTest.kt`, `TrackedDownloadResponseTest.kt`, `NativeDownloadFileTest.kt`, `NativeMetricSamplerTest.kt`; target `NativeTransfersInstrumentedTest.kt` compiled/unexecuted.
- Host render: `NativeTransfersScreenshotTest.kt` and reference PNG; updated dashboard screenshot fixture/reference for truthful unsampled metric defaults.
- Evidence/workflow: `docs/production/S12_NATIVE_STATE.md`, DEVICE_TEST_LEDGER, PROGRESS and session state/timeline/handoff. S12 ACTIVE; S13 PENDING.
- APK 1.16/build outputs remain local and ignored; S11 1.15 debug APK preserved separately; no S12 source publication yet.
