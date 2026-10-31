# S08 — Browser Transport and Protocol/Auth Parity

This document records the S08 browser implementation boundary and local evidence. It does not replace the direct/TURN/relay browser-to-Android acceptance matrix; those target/network checks remain open until the deferred tests are resumed.

## 2026-11-01 — PR-15/19/20 user accounts and roles

User authorized local account management, permission distinctions, a rebuilt APK and GitHub publication. Starting source `c782cc6cf64ae98f5345197ab751144089f5095a`; only excluded runtime data was untracked. [S15 contract](S15_PROFILES_WORKSPACES.md) defines the updated capability matrix and compatibility rules.

- Android Settings now opens `UsersScreenV2` through `MainAppContainerV2`. It creates separate usernames/passwords and Viewer/Contributor/Manager roles, edits roles/usernames/passwords, removes users and copies the normal sign-in URL. Async storage work uses `ProfileManager.locally` owner-generation locking plus revision checks and truthful busy/error states.
- `NodeSecurity` authenticates credentialed accounts by unique case-insensitive human username while retaining stable-ID login, independent passwords, stable workspaces and immediate per-account session revocation. Owner/reserved and duplicate names are rejected; ambiguous legacy names fail closed.
- `VaultRole.Editor` remains the stored compatibility role but loses rename/move permission. Contributor can browse/download/upload new files/create folders; Manager additionally renames/moves/deletes and manages shares. Owner-only administration and private workspace restrictions remain server-enforced. Both web permission hooks now match this distinction.
- Header displays Contributor/Manager/Viewer from the validated principal. `useConsoleSession` binds candidate credentials to the node and invitation context: opening a different invitation clears the old candidate/role, while a valid same-invite reload only validates. Immediate context checking prevents typing into the previous form during an invitation-to-ordinary-login transition.
- Durable regressions: native `UsersInstrumentedTest`; JVM profile lifecycle/duplicate names/reserved names/restart/generation/API role gates; Playwright `user-roles.spec.ts` for header/action controls and cross-invitation role isolation/reload. Focused 11/11 browser tests passed. The first focused Android compile required an explicit Material3 FilterChip opt-in; the initial browser run found an icon-sensitive locator and the genuine form-transition race, both corrected before final checks.
- Device execution attempt: `./gradlew --no-daemon --console=plain :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.UsersInstrumentedTest` failed with `No connected devices!` after APK packaging; no instrumentation pass claimed. Completion procedure and user-reported PR-01–20 results (PR-12/16 skipped; PR-15/19/20 open) are in [DEVICE_TEST_LEDGER](DEVICE_TEST_LEDGER.md).

Final local verification (macOS arm64, Chrome via `PLAYWRIGHT_CHANNEL=chrome`, JDK 17/Gradle 8.7):

1. `PLAYWRIGHT_CHANNEL=chrome npm test` — typechecks, embedded packaging, **249/249 browser, 295/295 app JVM and 57/57 relay tests**, APK/AAB/JAR builds and lint PASS. The command initially exited 1 solely at final artifact freshness because Gradle reused the unchanged test APK.
2. `./gradlew --no-daemon --console=plain --rerun-tasks :app:assembleDebugAndroidTest` — PASS; regenerated the exact instrumentation APK.
3. `python3 scripts/verify_artifacts.py` — PASS, including all 601 tests (zero failures/errors/skips), debug/release lint (30/31 warnings, no errors), five byte-identical embedded assets, 16 KiB ELF alignment, 49 documents/273 resolved links and ordered status invariants.
4. `git diff --check` and staged diff check — PASS. No device test was executed; the failed device attempt above remains DEFERRED_TESTS.
5. `/Users/prathampandey/Library/Android/sdk/build-tools/35.0.0/apksigner verify --verbose app/build/outputs/apk/debug/app-debug.apk` — PASS, APK Signature Scheme v2, one signer. Artifact verifier passed again after the final evidence/document updates.

Tested source-set SHA-256: `a8f731b1a7c48fabea0bfdd1e94c44853f718d58b751db82497a34d8956e6a78` (224 build-input files, based on `c782cc6c` plus this repair). Generated JS/map: `index-DH4-8f2G.js` in Android and relay resources. Local artifacts:

| Artifact | SHA-256 |
| --- | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | `bc1df44b139daf3eceed57c2ec1b95109d566a7225491f477974f4b79ed58103` |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `97aea0a60204564f11312ff258626bb778d9b89f88fae35e1e58075626488d9e` |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | `2b26fe88e6570cc357ce7f69c142f081672900ef7c8c15e94bd1de54a8c89092` |
| `app/build/outputs/bundle/release/app-release.aab` | `d9c9255b9cbcfc99c8b3aab93a8e55c461a62e61c7bd61ef7aa2d69970c6e103` |
| `relay/build/libs/relay.jar` | `fe5752b482f43b537463acdcf0a3d10ac691b545f9c8f524f3c9fef4a5666b89` |

S08 remains ACTIVE; this is not production approval or confirmation of a live deployment. Next: publish the authorized source, install the exact debug APK and verify matching deployed browser assets with updated PR-15/19/20.

## Local verification — 2026-11-01 Android owner username contract

Human PR-08 exposed a real setup/auth mismatch: the active V2 Android setup sheet did not show a username and sent hardcoded `owner`, while web `/api/auth/verify` requires the username stored by local owner setup. The retained V2 onboarding path had the same hardcoded fallback. Both now collect, validate and submit the entered username; existing configured installs retain their stored username.

- Production change: `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/InitialStorageSetupSheetV2.kt` and `OnboardingScreenV2.kt` show Username and pass the trimmed value to the existing `onSetPassword`/`NodeSecurity.establishLocalOwner` contract.
- Regression: `app/src/androidTest/java/com/pratham/cloudstorage/InitialStorageSetupInstrumentedTest.kt` enters `alice` in the real setup sheet and asserts the callback receives `alice`, not `owner`. It compiled with the test APK but has not executed because no device is attached.
- `./gradlew --no-daemon --console=plain :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin` — PASS. Full browser/JVM/build gate and forced artifact freshness gate — PASS: browser **245/245**, app **290/290**, relay **57/57**, five-way assets, lint, 16 KiB alignment, 49 documents/268 links and ordered status invariants.
- `adb devices -l` has not provided a target in this session. Manual PR-08 retest is recorded as open above in `DEVICE_TEST_LEDGER.md`; no device pass is claimed.

Current 2026-11-01 artifact SHA-256:

| Artifact | SHA-256 |
| --- | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | `834a88ebe91a6e849f997fdc39475062b16f801e6c935057bec663fd42dbd8f8` |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `6afe305a473bce4fc4749a5e17ba28f79c9ee17ecddee5599a2dbb6f96088027` |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | `6bb2f15e4f5d5f734f2559dacd9107ad8000d6c2e32c90e4c4c5ad4e84fea908` |
| `app/build/outputs/bundle/release/app-release.aab` | `b7dbda3b5f52be30db35b7d314443b2ed433eb0224d46adc088984e43f249ddd` |
| `relay/build/libs/relay.jar` | `66cc5172a965b215570612ece9cfc32e581b88ccbb882c43f13382b084a2e522` |

## Historical local verification — 2026-10-29 authentication reliability details

Tested source: auth-repair commit `e4dea687ae1bda693af778b890de118ca7d0ab34`, pushed and verified on `origin/main` at `2026-10-29T23:57:31+0530`; verifier `SOURCE_SET_SHA256` = `414a17d31c9a022e14f9ba6bc1ffcd88ba62679284db0964b59cb6038693fc0f`. Environment: Darwin arm64, installed Chrome, repository npm dependencies/Gradle wrapper/API-35 SDK; `adb devices -l` reports no device.

Repairs:
- `NodeSecurity` now reads the same maximum invite lifetime it writes. The 30-day lockout regression failed before repair; existing supported long invitations recover without a password reset. Login/logout tests preserve the password fields, revoke only the caller token and reuse credentials after preference reload.
- `RelayControlRequests`, used by the real tunnel, reserves two auth and four other control slots; overload returns 503. Local forwarding has a 20-second deadline, bounded streamed response reading (1 MiB), connection-owned cancellation and checked send failures. Stalled storage no longer serializes all login/heartbeat/signaling work behind it. Streamed uploads/downloads retain their separate contracts.
- Relay agent disconnect completes pending control requests with 502 `NODE_DISCONNECTED`; closed-socket/I/O send races return that gateway error. The real relay disconnect regression previously failed with `JobCancellationException`.
- Active and legacy login surfaces distinguish temporary gateway/network errors from incorrect credentials, and offer explicit ordinary login for used invitations. Active logout removes the invite selector; temporary validation failure retains only an unauthenticated candidate for `GET /api/auth/me` retry. Invalid/revoked candidates clear; no automatic mutation retry or owner-role fallback.

Executed checks:
1. Focused app auth/persistence/forwarder tests **32/32**, relay disconnect **1/1**; expanded browser recovery **14/14** across two runs. New browser waits were corrected to observe completed navigation/authoritative denial rather than transient checking UI.
2. `PLAYWRIGHT_CHANNEL=chrome npm test`: UI/test typechecks, embedded packaging, browser **245/245**, app **290/290** (46 suites), relay **57/57** (8 suites), Android-test compilation, APK/AAB/JAR builds and lint execution pass. The command initially exited 1 at lint-report freshness (Gradle left unchanged reports UP-TO-DATE).
3. `./gradlew --no-daemon --console=plain --rerun-tasks :app:lintDebug :app:lintRelease :app:assembleDebug :app:assembleDebugAndroidTest` — PASS. Forced actual report/artifact generation, without bypassing verification.
4. `python3 scripts/verify_artifacts.py` — PASS: all test evidence, lint (30 debug / 31 release warnings; no errors), five exact embedded assets across source and packages, four native libraries aligned to 16 KiB, 48 workflow/evidence documents and 256 links, ordered status invariants. `git diff --check` — PASS.

Current artifact SHA-256:

| Artifact | SHA-256 |
| --- | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | `334c191b8f270fb03ff0ec6e54013b17fe28443f0c156c28742d2be364bf7bb8` |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `e8e3620f5377e2649545ff3a4f84b25de29d1a55fd52cf937c6d6bfa3e573856` |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | `6a3b055eec801a05b5402366280b7636387225a62a5722b53b78ffb41c325c73` |
| `app/build/outputs/bundle/release/app-release.aab` | `7c6160b058f2c01e3fd850678bca062c218377c835af1293ed06818135e846de` |
| `relay/build/libs/relay.jar` | `1984fb6b814dc3a4e8ed03fca8e1b7a40ac4ef0d547a9a0ff348c6686edaea05` |

Diff review covers source, new tests, error bodies, cancellation and compatibility; no new secret logging or dependency changes. Deployment must include both host APK and relay/browser assets. Older APKs still reject invites above seven days. Exact live HTTP 500 provenance remains unconfirmed; device and live login/timeout recovery remain **DEFERRED_TESTS** in `DEVICE_TEST_LEDGER.md`. S08 remains **ACTIVE**.

## Historical local verification — 2026-10-26 Phase 7 checkpoint

Environment: Darwin arm64, installed Chrome channel, Node/npm lockfile installs, GNU Bash 5.3 for the security dispatcher, repository Gradle wrapper and Android build tools. `adb devices -l` returned no target, so no current Android or live browser-to-phone scenario was executed.

- `PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- ui-repair-phase7.spec.ts --workers=1` — PASS, **2/2**. The actual active components reject invalid pairing without creating a session or requesting files; the authenticated 390px console has no horizontal overflow and its My Files button is keyboard-reachable.
- `npm run typecheck && npm run typecheck:s19` in `ui/` — PASS.
- `npm run build:embedded` in `ui/` — PASS; current Vite assets packaged into both Android and relay resource trees.
- `PATH="/opt/homebrew/bin:$PATH" /opt/homebrew/bin/bash .agents/skills/security-audit/scripts/security-audit-dispatcher.sh .` — PASS, zero scanner failures, zero secret warnings and zero code-pattern errors. `npm run audit:high` exits 0; root has three moderate `uuid@7.0.3` advisories through Capacitor CLI/xcode tooling, while `ui/` reports zero vulnerabilities. No force fix was applied because npm proposes an incompatible/older CLI path.
- `PLAYWRIGHT_CHANNEL=chrome npm test` — PASS; browser **237/237**, app **285/285** in 45 suites, relay **55/55** in 7 suites, lint without errors/fatals, five-way embedded asset parity, 16 KB ELF alignment and document/link invariants.

Current local artifacts:

| Artifact | SHA-256 |
| --- | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | `b157b8b088a3d88c62a051005824704c8bb8e3fdac5b1d65250fb40cd4f1826d` |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `78074675243157da2d562319b16cb46071c913765a4e0b574469a47eaa1c14b6` |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | `7c20b958a7aa6ebeae628c8cf12d7c362524d7694a82128805837301fa00a65b` |
| `app/build/outputs/bundle/release/app-release.aab` | `baf58ac5ae9bcb26b9a27cc83e53d73bac28ce5a6b94ad054d3bdfa29aec1d8b` |
| `relay/build/libs/relay.jar` | `68d9fbe3ba95a15c630cc367be180e44e15a0b24c2cdcb125b1eea5ebd7113c6` |

S08 remains **ACTIVE**. Direct P2P, forced TURN/relay fallback against Android, interruption/reconnect, exact transport hashes, duplicate-mutation prevention after real interruption and the Android accessibility/device matrix remain open.

## Controller contract

`ui/src/app/lib/p2p/TransportController.ts` is the single browser routing authority used by `consoleFetch` and the production WebConsole.

- Same-origin authenticated `/api/*` control requests use the P2P control DataChannel when both channels are ready.
- P2P requests preserve the caller's `Authorization`, `X-Session-Token`, `X-Node-Id` and content headers. The relay-only `nodeId` query selector is removed from the P2P path because the authenticated Android peer already owns the node context.
- Idempotent reads may fall back to the authenticated relay HTTP route when the P2P channel closes or returns a transport-level 502/503/504. A real 401/403 response is returned unchanged and is never masked by fallback.
- Mutations are not retried after a P2P send failure. `AmbiguousMutationError` tells the caller that the operation may have reached the node and prevents duplicate delete/mkdir/rename/public-state writes.
- Large file-content/download paths are excluded from the small control protocol. They use `P2PTransport.downloadFile` and fall back to bounded relay HTTP streaming when the chunked P2P transfer fails.
- Versioned uploads and offline PUTs remain on their existing bounded S06 HTTP contracts; they are not buffered into a control request.
- The production console now mounts `useWebRTC` and displays `P2P`, `Relay fallback` or `Connecting` instead of a fabricated permanent Connected/WebRTC state. Offline queue selection requires browser offline state or unavailable transport.

## Local verification — 2026-10-11

Environment: Darwin arm64, repository UI dependencies, Playwright Chrome channel, repository Gradle wrapper, Android compile/build tools 34. No Android target, TURN path or live browser-to-phone scenario was executed.

- `npm run typecheck:offline` in `ui/` — PASS.
- `PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1 --grep "authoritative browser transport controller"` — PASS, 6/6.
- `PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1` — PASS, 79/79.
- `npm run build:embedded` in `ui/` — PASS; current Vite assets packaged into both Android and relay resource trees.
- `./gradlew :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:validateDebugScreenshotTest :relay:test :relay:build --console=plain` — PASS; 186 app tests/25 suites, 30 relay tests/4 suites, screenshot validation 1/1, debug/release lint 104/103 warnings with no errors, APKs and relay built.
- `python3 session/20261004_025831/verify_s04_artifacts.py` — PASS; five-way UI/app/relay/APK/JAR embedded asset parity, 28 workflow/evidence documents, 135 links and status invariants.
- `git diff --check` — PASS.
- Debug APK v2 signature verification — PASS.

Artifacts from the current local build:

| Artifact | SHA-256 |
| --- | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | `dce64441f62cfdb12c0eb8f946ce0728870172019687e8302706e392a281d13f` |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `85251368ba9d4e847c2cbd0dded7896842c6a4d88aa2903652848d8ff17b007f` |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | `e324a8c63d0a2ec6c4f442421cf924dd5e5f165292a9e9527843cc217eda5572` |
| `relay/build/libs/relay.jar` | `321f18ba09e7e41c4067e97b76eed248ed5b26569967f63a28a5f63a9dae6dec` |

Current runtime/resource/test/build source-set digest: `d018d1675d80856c2cb1fbb093a3f8c2a728eae568563130bafeb70f71157b09` over 282 files.

## Remaining S08 acceptance

S08 remains **ACTIVE**. The remaining proof is a real browser-to-Android matrix covering direct P2P, forced TURN/relay fallback, authenticated role denial parity, interruption/reconnect, exact control/download/upload hashes, and no duplicate mutation after an actual transport interruption. These target/network checks are separate from the local controller regressions above and are currently deferred under the repository's standing user exception.
