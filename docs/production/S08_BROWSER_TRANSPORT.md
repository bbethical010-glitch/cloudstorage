# S08 — Browser Transport and Protocol/Auth Parity

This document records the S08 browser implementation boundary and local evidence. It does not replace the direct/TURN/relay browser-to-Android acceptance matrix; those target/network checks remain open until the deferred tests are resumed.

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
