# S03 local implementation evidence — 2026-10-07

Session `20261004_025831`; branch `main`, baseline `18ecc76d` plus uncommitted work. S03 C1-04/C1-05 is **DEFERRED_TESTS**, not DONE. User authorized S04 on 2026-10-07. Preserve earlier S01/S02 history.

## Commands/results

- First new boundary run: `./gradlew :app:testDebugUnitTest --tests '*NodeSecurityBoundaryTest' --console=plain` — 9 tests, 4 failures on prior runtime (local setup's extra commit/session, role-token elevation/revival, corrupt persisted-generation serving).
- After authority/route edits: focused NodeSecurity/NodeAuthRoutes command — PASS, 33 tests (14 HTTP + 19 authority). Later additions/final run include one extra boundary and one media capability test.
- First browser bootstrap run: in `ui/`, `PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --grep 'unconfigured owner|stored token validation|reset detected'` — 6 failures on prior UI.
- Intermediate combined browser run: 11 passes/1 positive-fixture failure. Broad `**/api/**` mock caught Vite source modules; constrained to actual HTTP API paths. Same positive behavior assertions then passed.
- Final Android/local build: `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:assembleRelease :app:lintRelease :app:compileDebugAndroidTestKotlin :app:assembleDebugAndroidTest :relay:build --console=plain` — PASS. 85 app tests, zero failures/errors/skips. Debug/release lint 90/89 warnings, no errors. Debug and instrumentation APK built; release APK unsigned. No APK installed/runtime pass claimed.
- Forced relay rerun: `./gradlew :relay:test --rerun-tasks --console=plain` — PASS, 22 tests, zero failures/errors/skips.
- Final browser: `(cd ui && npm run build && PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth)` — PASS, 12 browser tests. Vite 6.4.2/2,108 modules; existing mixed-import/bundle-size warnings retained.
- Early `git diff --check` — PASS. A later combined S04 checkpoint found trailing whitespace on the S03 App `/auth/me` edited line; it was removed and the final current-state check passed (see `s04_initial_evidence.md`). Preserve this failure history rather than treating the intermediate formatting check as a pass. No commit/push/deployment.
- `adb devices -l` / `emulator -list-avds` — empty; S02/S03 Android runtime scenarios NOT RUN.

Environment: macOS arm64, existing JDK17/Gradle8.4, Node/npm and installed Chrome/Playwright as in PROGRESS's S01 environment; no global tool/model/account change. Synthetic fixtures only. JVM tests use production authority/routes and a preference I/O double; browser tests mount production app/components with controlled network boundaries, not a real Android host.

Generated evidence: `app/build/test-results/testDebugUnitTest/`, `app/build/reports/tests/testDebugUnitTest/`, debug/release lint XML/HTML, `relay/build/test-results/test/`, `ui/test-results/`. Durable tests: NodeSecurityLifecycleTest, NodeSecurityBoundaryTest, NodeAuthRoutesTest, SessionMediaTokenTest and UI relay-auth/owner-bootstrap specs.

## Tested runtime SHA-256 before S04 edits

```text
45a60b73f30079bb45965ec510362637f6fe9acbbffc391fe1d94c8c9f1e696e  app/.../NodeSecurity.kt
d2c2d517c9d2d4f8c4eee493215301aea91c8f0240b2ca38e8a46d32c394cb2c  app/.../NodeAuthRoutes.kt
d26ea90a003d14f108da7d705d921d301f53b451cd560cf169b49a58f0e6bc69  app/.../SessionMediaToken.kt
8eb99adb0f5c472d99be0c2d98227f6a68fcbfd5022d795d0690b72f3b132fce  app/.../MainActivity.kt
dc5805bebf972ce5e8c2a89afda73cf5d088e32751ae0d390790ec2bc1a3a249  app/.../ServerService.kt
bb6f46c7add8c6f2404c33e318f4a9c12635a2436b7eae24726d598020f0de86  app/.../RelayTunnelClient.kt
d5c92f31592a08ef6501abf8e47d649b063ac1e22850a376cdaa00c6e6ca7552  ui/src/app/App.tsx
877a30ce7a7428f7639bbd28e31be2485f31feac337ab64b849b166d85e40d0d  ui/src/app/lib/apiUtils.ts
```

S04 may change shared files; rerun affected S01–S03 local regressions and preserve these dated fingerprints. Contract/migration/recovery: `docs/production/S03_OWNER_SESSION_CONTRACT.md`. APK execution procedures: `docs/production/APK_VERIFICATION_S02_S03.md`; authoritative attempts/status: `docs/production/DEVICE_TEST_LEDGER.md`.
