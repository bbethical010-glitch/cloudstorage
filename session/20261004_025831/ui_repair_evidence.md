# V2 Phase 0 and Phase 1 — Local Evidence

Checkpoint: 2026-10-19T14:32:19+0530. Agent: omnirush, same session. Authority: S08 ACTIVE in the master plan; this is not S08 completion or production approval.

## Scope and tested state

- User authorized Phase 0 and starting UI repairs. Baseline HEAD: `8ea41971335c3c2205a52c7c2a79fdb5ff29be82`, branch `main`; changes remain uncommitted/unpublished.
- Actual web entry: `ui/index.html` → `mainV2.tsx` → `AppV2` → V2 console/public-share routes. New console/public-share tests exercise these routes, not a replacement app.
- Environment: macOS; Node 22.23.2, npm 10.9.8, installed Chrome 155.0.8059.82 via `PLAYWRIGHT_CHANNEL=chrome`.
- Production bundle: `ui/dist/assets/index-BkbNncSy.js`, SHA-256 `373ebfb1ab957b4665e7819fb79dc2e5bc8fbb7514767012bf130839f096e84f`. The Android and relay resource copies have the identical digest.
- No Kotlin/relay server implementation, dependencies, account configuration, infrastructure or signing configuration was changed. Embedded web resources were regenerated. Local APK/AAB/JAR outputs were refreshed for artifact verification; none was published, installed or deployed.

## Reproductions and actual repairs

| Boundary | Initial evidence | Current bounded behavior |
| --- | --- | --- |
| V2 console | Original 15 regressions all failed | Cached credentials require `/api/auth/me`; bridge presence and six-digit codes cannot mint sessions. Validated node ID and original token bind requests. |
| File reads/writes | Fixture substitution and swallowed mutation errors | Complete bounded pagination is validated; real loading/error/retry replaces demo data. Mutations reject on failure and refresh the host listing after success. Move uses `/api/move`, not rename-as-move. |
| Transfers | Timers and unauthenticated anchor download | Every upload entry reuses real v1 upload context/chunks/final proof; injectable request enforces the validated session and cancellation. Downloads check status, bounded bytes and declared length before producing a browser attachment. |
| Sharing | Original 9 share tests failed | Only confirmed server capabilities can be displayed/copied. Blank password by default; exact unlock endpoint/password; header grants; malformed scope/permission/expiry and clipboard errors stay errors. |
| Mutation dialogs | Four isolated rejection baselines failed | 27 tests cover retained drafts/errors, explicit retry, duplicate prevention, stale callbacks and supplied-only destinations. Unsupported guest-permission behavior is explained, not claimed applied. |
| Source guard | Four original policy failures | Reachable V2 modules are checked for fixture-list substitution, synthetic session auth, random share capabilities, default share passwords and timer-completed transfers. Fixtures/private paths are excluded; detector demonstrations do not substitute for behavior tests. |
| Phase 1 truthful state | Active V2 surfaces contained fabricated device, storage, speed, transport/security and privacy claims | ConnectScreen, WebConsole, SideNav, TopBar, loading, inspector, transfer and dock surfaces now use nullable, unknown or host-confirmed values. Actual-entry regressions cover unauthenticated defaults, authenticated telemetry and empty transfer state; the active-V2 source guard rejects the reviewed fabricated defaults. |

Key runtime paths: `ui/src/app-v2/pages/{WebConsoleV2,ShareLandingPageV2}.tsx`, `ui/src/app-v2/lib/{useConsoleSession,consoleFiles,shareApi}.ts`, the four V2 mutation dialogs, `ShareModalV2.tsx`, `ErrorStateV2.tsx`, and shared `ui/src/app/lib/upload/UploadManager.ts`.

Durable regressions: `ui/tests/relay-auth/ui-repair-{console,shares,phase1,source-policy}.spec.ts`, associated contract/modal fixtures, and `s08-owned-mutation-dialogs.spec.ts`/fixtures. Strict test typechecking now includes these plus modified owner-bootstrap/offline tests.

## Checks

Working directory for npm commands: `ui/`.

| Command | Actual result |
| --- | --- |
| `PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- ui-repair-console.spec.ts --workers=1` before parent runtime edits | 15 failed; intended red baseline recorded in PROGRESS. |
| Initial combined V2/dialog/policy command | 92/92 passed in 56.4s before 13 additional console cases. |
| `PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1` final Phase 1 run | **219/219 passed**, 1.3m; no failures or skips. Includes 28 actual-entry console, 34 share, 27 dialog, 3 Phase 1 state/telemetry, 17 source-policy/detector cases plus 110 existing regressions. |
| `npm run typecheck` | PASS. |
| `npm run typecheck:s19` | PASS; expanded strict coverage, no suppression. |
| `npm run build:embedded` | PASS; Vite built 81 modules and packaged both canonical consumers. |
| `./gradlew :app:testDebugUnitTest :app:lintRelease :app:bundleRelease :relay:build --console=plain` | PASS; app 279 JVM tests/44 suites, relay 55 tests/7 suites, release lint and unsigned release bundle/relay build. |
| `./gradlew :app:lintDebug --console=plain` | PASS; debug lint has 29 warnings and 1 information, no errors/fatals. |
| `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:bundleRelease --console=plain` plus `./gradlew :app:assembleDebugAndroidTest --rerun-tasks --console=plain` | PASS; local debug, Android-test, release APK and AAB outputs refreshed with current embedded web assets. No device execution. |
| `python3 scripts/verify_artifacts.py` | PASS; 279 app tests, 55 relay tests, 219 browser tests, 5 byte-identical UI/app/relay assets, current APK/AAB/JAR asset checks, 16 KB ELF alignment, 48 workflow/evidence documents and 253 local links. |
| `git diff --check` from repository root | PASS. |
| `shasum -a 256` on the three bundle copies listed above | All equal to `373ebfb1ab957b4665e7819fb79dc2e5bc8fbb7514767012bf130839f096e84f`. |
| Android instrumentation, real phone/browser/network tests and deployed service checks | NOT RUN in this slice; previous results are not new evidence. |

Playwright emits local test output under `ui/test-results/` and JUnit at `ui/playwright-report/relay-auth-junit.xml`; durable tests and this command/result record remain the reproducible evidence if reports are overwritten.

## Failure history and review decisions

- Additional console coverage initially produced 24/28 passes. The held-validation case found a real StrictMode cleanup race: an obsolete request's `finally` could dismiss the newer auth-pending state. Generation-bound cleanup fixes it. The other three failures were two error-text filters and the refresh button's missing accessible name; filters now recognize actual invalid/incomplete messages, and Refresh Directory is explicitly named.
- The first full run was 209/215. The invite validator incorrectly assumed hex; current `NodeSecurity.createInvite` uses 24 random bytes encoded as 32 base64url characters. Fixed that real compatibility bug. Two old fixtures omitted required profile/pagination fields, and owner-setup interception required an obsolete query instead of matching the header-scoped endpoint. Updated those API mocks to current server shapes without weakening production validation or assertions.
- Two public-share `page.goto` calls timed out waiting for page load. New API-only suites now isolate external Google font requests; they assert actual UI/API outcomes rather than depending on remote presentation hosts. Focused recovery run was 67/67; final full run was 215/215.
- Expanding strict checks to the older offline suite exposed two existing implicit-any callback parameters. Added explicit annotations; the final typecheck/build chain passes. No tests were skipped or checks suppressed.
- Reviewed request ownership, auth cleanup, share URL/protection checks, guarded downloads, mutation error paths, scope-partitioned queue reads, actual v1 uploader reuse, old-test compatibility and intended generated resources. No new logging of credentials or file contents. No secret/config inputs were read for this repair.

## Limits and remaining work — not waived

1. **Phase 1 local slice is verified, not S08-complete.** The reviewed V2 surfaces no longer use the audited fabricated defaults/claims, and the Phase 1 source/actual-entry checks pass. Navigation fallthrough and broader truthfulness/security review remain open.
2. **S08 remains ACTIVE.** V2 still does not mount the WebRTC hook/controller lifecycle authoritatively. Current retry performs a real authenticated listing request, not a verified full direct/relay reconnect. The `relay`/`offline` assignments are bounded UI states for the current request path, not a completed transport state model. Next integrate events, node/session lifecycle and configured endpoints without duplicate mutation fallback.
3. **Transfers remain incomplete.** UI cancellation aborts local requests and reports host-side uncertainty; it does not prove remote rollback/partial cleanup. Full resume/recovery/parallel/cross-device lifecycle and failed-transfer history UX need owning-phase tests. Console downloads currently have an explicit 64 MiB file bound, not a measured universal-memory guarantee or full large-file sink implementation. A browser attachment/completed receive does not prove disk durability.
4. **Encrypted vault remains an integration gate.** This console rejects vault uploads, encrypted-folder creation and format-unaware moves instead of writing plaintext through the ordinary uploader. This is temporary containment, not feature decommissioning or S14 completion. Key-aware individual downloads/listing are not device/crypto-reviewed acceptance.
5. **Compatibility and advanced surfaces:** custom public share-origin configuration, public write/archive UI, role/profile/sync/vault screens, code-to-node pairing and legacy-surface classification remain open. Six-digit code-only login now explicitly asks for the full node link; no undocumented pairing protocol was invented.
6. **No target/infrastructure acceptance:** Android state/skeleton changes, SAF/OEM behavior, native/direct/TURN paths, deployed relay, clipboard/file sinks on supported browsers, accessibility, APK installation/signing acceptance and hosted CI are not established by local builds or mocked browser APIs. Local 16 KB ELF alignment and artifact checks pass; preserve every prior ledger row.

## Exact resume action

Continue Phase 2 within S08: inspect `ui/src/app-v2/pages/WebConsoleV2.tsx`, `ui/src/app-v2/lib/useWebRTC.ts` and `ui/src/app-v2/lib/TransportController.ts`; map authoritative session/node/endpoint events into the V2 connection state without presenting an HTTP listing as proof of direct transport. Add regressions for connecting, direct-ready, relay fallback, denial, disconnect, stale-event cleanup and retry ownership before changing the lifecycle.

The completed Phase 1 verification was run from `ui/`: `npm run typecheck && npm run typecheck:s19`, `PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1`, `npm run build:embedded`, `git diff --check`, and the three current bundle hash comparisons. Keep real-target steps in `docs/production/DEVICE_TEST_LEDGER.md`; do not reuse older APK/JAR hashes for these new assets. No preview/dev server was deliberately left running after Playwright.
