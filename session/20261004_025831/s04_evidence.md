# S04 final local implementation evidence

Issues C1-06/C1-07; acting agent omnirush; session `20261004_025831`; baseline `18ecc76d` on `main`, plus preserved S01–S04 repairs. Final local checkpoint `2026-10-07T07:02:04+0530`: **S04 DEFERRED_TESTS**, local implementation verified, native verification open, not production-approved. No subsequent implementation step is started.

## Root causes and implemented contract

- Prefix/header/display-name authority and mismatched path handling let alternate routes/recursive operations escape private scope. Production `NodeAuthorization` declares every retained method/role and effective request path, freezes the NodeSecurity principal and denies unknown API paths/methods. Shared canonical segments drive policy, recursive/archive traversal and actual resolution.
- Password protection was a UI-only flag and share prefix comparison admitted sibling paths. `PublicShareAccess` and mounted `NodeShareRoutes` now enforce salted PBKDF2 verification, bounded grants/rate limits, immutable creator/file/folder scope, permissions, expiry/revoke/owner/root invalidation, and scoped SAF I/O. Browser routing/unlock/uploads/management now use the actual capability contract.
- In-flight work/control/event/search authority was incomplete. Session/generation/root/final-target bindings, authenticated scoped event delivery, strict forwarding headers/URLs, control ownership and traversal-derived search paths now enforce the same scope.
- Final review reproduced additional nested-namespace, lenient bulk-query, per-buffer revocation and same-UUID cached-upload failures; these are repaired with durable production regressions. Guest nested resolution now starts at Public rather than its enclosing tree-grant root. Legacy chunk traversal uses the authorized effective destination. Mutation and archive I/O revalidate current authority.

Detailed route/role coverage and deferred boundaries: [matrix](../../docs/production/S04_AUTHORIZATION_MATRIX.md). Password/grant/limits/lifetime/compatibility: [share contract](../../docs/production/S04_SHARE_CONTRACT.md). Exact native completion steps are preserved in the [S04 engineering APK procedure](../../docs/production/APK_ENGINEERING_S04.md); the original [APK guide](../../docs/production/APK_VERIFICATION_S04.md) now contains the user's manual sharing steps. This link relocation does not change the historical execution record.

## Reproduction and failure history

Preserve [initial evidence](s04_initial_evidence.md), PROGRESS and timeline. The initial scope suite failed 4 of 5 tests before repair. Continuation failures included missing Gson in the HTTP fixture (406 instead of auth denials), nullable-path compilation, actual root-router redirect, invalid short fixture capability, and share→NodeSecurity lock-order inversion fixed with a 40-request production HTTP regression. Search previously guessed canonical paths from provider URI/basename; three production collector/query cases now cover real traversal path construction.

Final review on 2026-10-07:

1. `:app:testDebugUnitTest --tests '*StorageAccessPolicyTest' --tests '*NodeAuthorizationTest'` — 20 tests, 2 failures: nested private scope and lenient/duplicate bulk query JSON. Repaired policy/parser; the strict-query test's intermediate malformed-JSON exception-type mismatch was corrected without weakening rejection.
2. Existing ZIP copy was extracted unchanged into `AuthorizedStorageIo`; both new mid-provider-read/real-logout regressions failed. Per-buffer checks now prevent subsequent bytes after authority loss; success/empty byte preservation also passes. Retained read/ZIP/share/archive paths use this production helper.
3. `:app:testDebugUnitTest --tests '*LocalForwardingPolicyTest'` — 6 tests, 1 failure: identical transfer UUID overwrote another caller's cached bytes. Unique file allocation repairs it and is used by relay/P2P binary upload callers.
4. Actual `StreamingUploadProxySession`→production HTTP gate test initially failed from Android Log on JVM, then an undeclared loopback test connector (`InvalidTestRequestException`). Injected only logging I/O and declared the real loopback URL's virtual connector; production protocol/authority was retained. Viewer/spoofed-peer denial, editor authorized mutation and logout denial now pass.

These are failure records, not passed attempts. Retained tests under `app/src/test`, `relay/src/test`, and `ui/tests` are durable proof; the artifact checker is supplementary provenance checking.

## Final commands and results

Executed after final runtime edits, 2026-10-07, local macOS arm64:

```bash
npm run build:ui && cp -R "ui/dist/." "relay/src/main/resources/static/"
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:assembleRelease :app:lintRelease :app:compileDebugAndroidTestKotlin :app:assembleDebugAndroidTest :relay:test :relay:build --console=plain
```

Both PASS. App tests actually executed; unchanged relay build/test tasks were up-to-date from their current passing source state. Final full command repeated after the last guest duplicate-selector/current-root guard: `BUILD SUCCESSFUL in 37s`. Report totals and artifact identities below belong to that final source state.

In `ui/`: `PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1` — **PASS, 31/31 tests**, including real components/root router, share password/grant/expiry/scope/upload/download and management errors; controlled HTTP/WebRTC boundaries, not native Android/NAT execution. Vite 6.4.2 build PASS (2,108 modules); mixed-import/large-bundle warnings persist. No repository-wide TypeScript check exists; build/browser checks are not a TS-wide guarantee. CI/typecheck/dependency establishment remains S19.

`adb devices -l` and `emulator -list-avds` — empty. `./gradlew :app:connectedDebugAndroidTest --console=plain` — **FAILED: `com.android.builder.testing.api.DeviceException: No connected devices!`**. No instrumented or manual Android case executed. S02-D01–D06, S03-D01/D02 and S04-D01/D02 remain open.

Environment: OpenJDK 17.0.15; Node 22.23.2; npm 10.9.8; Playwright 1.63.0; installed Google Chrome 155.0.8059.39. Android build SDK tools available locally; no configured target. Tests use synthetic local fixtures; no live service deployment/provider credentials.

## Artifact and review record

Run `python3 session/20261004_025831/verify_s04_artifacts.py` after build to aggregate actual XML/lint results, verify exact UI/app/relay/APK/JAR asset equality, fingerprint the source set and verify workflow links/status invariants. Debug and test APK signatures must separately pass SDK `apksigner verify --verbose`. The release APK is unsigned; compilation is not production signing/install proof.

**Final artifact checker PASS:** 144 app tests/20 suites; 23 relay tests/2 suites; failures/errors/skips all zero. Debug lint 90 warnings, release lint 89, errors/fatal zero. Five byte-identical embedded assets across current UI/app/relay trees, both APKs and relay JAR. Workflow links and ordered master checkbox/status invariants pass; recheck after final documentation/publication records.

**Source set SHA-256:** `4dc471ce07c7f54f0a3efba93df35c6a4a97432dd9a1cf6c0836b946e1b80c83` — 249 runtime/resource/test/build files, path + per-file SHA-256 hashed in sorted order by the retained checker. This fingerprints the tested implementation independently of later documentation-only commits.

| Artifact | Bytes | SHA-256 | Signing / execution |
| --- | ---: | --- | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | 75,111,880 | `68ee595b17c3444d08f24df50bc8501cde7fd187cc189f9cd9577d30d610edd3` | Debug signature verified; NOT installed/run |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | 999,073 | `58c90ed0eae1ecd3c1bf0fd9e2294966214035941971002e2b3d1c3b82513b18` | Debug signature verified; instrumentation NOT RUN |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | 65,381,191 | `77a39a3ede14a6505d417230eee3e37480b152944236eb8ac1ab154ea26ff857` | Unsigned; NOT installed/run |

SDK build-tools 34.0.0 `apksigner verify --verbose` PASS for debug and test APK (v2, one signer each). Android execution's final repeated command after the last build failed only because no connected devices (`BUILD FAILED in 836ms`); no target test is claimed skipped-as-pass. APKs are generated local outputs, not credentials or source publication. Every later rebuild must update identity; historical hashes are not reused.

**Review:** source/test/contract/embedded-asset diff reviewed, earlier S01–S03 guarantees revalidated through retained suites, no temporary debugging retained and no raw credentials/grants/passwords introduced in new logging. Staged/secrets/remote/publication outcomes follow in the operational record; publication does not change native acceptance.

## Compatibility and remaining acceptance

- Opaque provisional profile IDs are session-scoped. No automatic legacy display-name workspace claims or file migration/deletion; OWNER retains legacy access. Private/Workspace namespaces are enforced at every depth. S15 owns stable persistent profile mapping.
- Shares/grants are memory-only, lost on listener/process reconstruction; creator logout alone does not revoke. Owner reset/replacement/root loss, expiry and explicit revoke invalidate access. Legacy password-ignoring records cannot become protected by inference; create new links.
- Ordinary public new-file uploads are limited to 25 MiB, no overwrite/resumable/folder-archive success promised. S06/S07/S08/S13 retain their distinct full transfer/transport/persistence guarantees.
- Actual SAF/provider/grant/root-switch/byte/mutation and native P2P behavior remain NOT RUN. [Ledger](../../docs/production/DEVICE_TEST_LEDGER.md) owns deferred outcomes; every case in the complete engineering APK procedure must pass before S04 DONE. Manual results contribute only observed subcases. An observed code/assertion defect cannot use the device exception.
- Coordinated app/relay/browser rollback must preserve the repaired authority; restoring the old prefix/password-ignoring implementation reopens C1-06/C1-07.

## Publication checkpoint

User explicitly authorized the fresh APK and pushing required repairs to `https://github.com/bbethical010-glitch/cloudstorage`. Existing origin matches; remote main was `18ecc76d532c5f18dbde5b23d11abdb4bc1068f0` at final pre-publication review. Intended publication includes dependency-connected S01–S04 code, regression support, workflow/evidence and regenerated embedded assets. Git publication is being completed separately from the DEFERRED_TESTS implementation status; later outcome is recorded in the session timeline and follow-up handoff.

Pre-commit review: `git status --short --branch`, full relevant source/test/contract diff, staged stat/numstat, `git log --oneline -10`, remote identity/tracking and fetch reviewed. `git diff --cached --check` PASS. `python3 session/20261004_025831/review_staged_s04.py` PASS for 101 added/modified staged files, current indexed bytes, forbidden private/generated credential/output paths and high-confidence credential patterns; both indexed asset trees contain exactly the five tested UI files with no stale generations. This is a targeted publication check, not a substitute for S19's wider dependency/CI work. Private `__agent__/`, local properties, credentials, build caches, node modules and APK binaries are not staged. Source-set/artifact hashes remain unchanged.

**Executed publication — 2026-10-07T07:10:05+0530:** `git commit -m "fix: enforce node authorization and protected sharing"` PASS; runtime repair commit `d81496cf72c2130dc6f149725d2a3f2b732df77a` (110 changed paths, includes preserved dependency-connected earlier repairs). `git push origin main` PASS. `git rev-parse HEAD` and `git ls-remote --heads origin main` both returned that exact commit. The handoff publication record is a later documentation-only descendant; tested runtime/resource/test/build bytes and APK fingerprints remain unchanged. Required source/asset/test/docs are published; APK binaries remain at the recorded local paths. No live deployment or Android-runtime pass is implied.
