# Files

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
