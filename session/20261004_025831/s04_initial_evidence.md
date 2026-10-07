# S04 initial repair evidence — 2026-10-07T01:39:40+0530

S04 C1-06/C1-07 is **ACTIVE and incomplete**. User authorized starting it after S03's local changes; S02/S03 remain DEFERRED_TESTS. This record proves only the initial canonical-path/session-identity slice, not the complete route/password/SAF/P2P acceptance matrix.

## Reproduction and implementation

Extracted the existing service's private/workspace rule into production `StorageAccessPolicy` without changing its behavior, and wired the service to it. `./gradlew :app:testDebugUnitTest --tests '*StorageAccessPolicyTest' --console=plain` then ran 5 tests/4 failures: relative/backslash paths bypassed protection, reserved-parent access was permitted, unsafe/foreign/internal paths were accepted, and invalid role strings authorized ordinary paths.

The shared policy now canonicalizes storage-relative paths, rejects traversal/URI/drive/control input and internal namespaces, applies segment-safe private/workspace identity, and denies unrecognized principals. The service's role helper no longer uses client `X-Peer-Id`; workspace IDs are derived from validated session hashes instead of display names. SAF resolver paths use the same canonicalizer. Listing/content/single-file download/preview paths check shared scope. Share download scope uses canonical segments rather than raw prefix matching. Seven policy regressions, including same-display-name isolation and share sibling/traversal boundaries, pass.

**Compatibility:** opaque session-scoped `profileId` replaces display-name workspace authority. Existing files were not moved/deleted; OWNER retains access. Stable persistent identity/mapping/client behavior remains S15 and must not be silently invented or auto-assigned. S04 still has open recursive archive, mutation/upload/session, search/guest, explicit route classifier and protected sharing work; see `docs/production/S04_AUTHORIZATION_MATRIX.md`.

## Final commands/results

- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:assembleRelease :app:lintRelease :app:compileDebugAndroidTestKotlin :relay:build --console=plain && git diff --check` — PASS. **92 app tests, zero failures/errors/skips**; debug/release APK builds/lint and Android test compilation pass. Release remains unsigned/uninstalled. Existing compiler/SDK XML version and lint warnings remain; no lint errors. Relay task up-to-date against the S03 forced rerun's 22 passing tests; no relay runtime edit in this slice.
- In `ui/`, `npm run build && PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth` — PASS, **12 tests**. Existing bundle/mixed-import warnings remain.
- `git diff --check` — final PASS. Earlier combined command built successfully but exited 2 for trailing whitespace on the edited App `/auth/me` line; removed the whitespace and reran final checks. This was not an application test failure or a pass at the failed checkpoint.
- Browser retry history: an initial simultaneous APK-proxy smoke server used Playwright's port 4175, so the suite refused to start. Stopped that server, ran proxy smoke on 4176 instead and retained the isolated suite configuration; subsequent full runs passed. No failed run was counted as a pass.
- Dedicated APK test proxy: local `:relay:run` plus `npm run dev -- --config vite.apk-verification.config.ts --port 4176`; `http://127.0.0.1:8787/health` and `http://127.0.0.1:4176/health` both returned **200 OK**. This proves the local health proxy, not Android handshake/P2P. Both servers were stopped afterward; no listeners remained on 8787/4175/4176.
- No Android target/AVD. S04-D01/D02 are NOT RUN planning entries; incomplete S04 code is not waived or called DEFERRED_TESTS completion.
- Workflow consistency check PASS: 13 workflow/session documents, 39 relative links, all 26 master rows, exactly one ACTIVE row (S04), correct DONE checkboxes and 64-character evidence fingerprints. Final `git diff --check` PASS; staged diff empty; no test servers left on 8787/4175/4176.
- No commits, pushes or deployments.

## Exact source fingerprints

```text
d12dc97ea7c1791613b83cc31971a78b5c3289fbd7ea8b5000921ef6e48bcbc6  app/.../StorageAccessPolicy.kt
8246f8739034e7ebdab19912a8eed318748f19c5d41d019e54cda821da130e2e  app/.../ServerService.kt
4e0850a55afe0179876203d0bcf1b7a47e33ab65e67717f26ae84cac9110eef0  app/.../NodeAuthRoutes.kt
831cb4337470cfb49e36bd4d34c87c6da05729a7ca50e9f5788ff54a98b9b5fa  app/.../StorageAccessPolicyTest.kt
```

Durable regression: `app/src/test/java/com/pratham/cloudstorage/StorageAccessPolicyTest.kt`. Actual Android storage/route/recursive/transport matrices are **not** proven by this pure policy suite. Generated app test/lint reports and browser test outputs are in the standard build/test-results locations.

## Exact next action

Read `ServerService.kt` recursive `addFolderToZip` helpers, `/download-folder`, `/download_folder`, `/download_bulk`, `/bulk_action`, manifests/archive extraction and both upload-session families. Add production regressions for unauthorized recursive members and source/destination mutation before implementing centralized route/role/path enforcement. Then implement password-protected shares/rate limiting and actual browser unlock/download flow. Keep S04 ACTIVE until all code/coverage is complete; use the matrix and ledger rather than treating this slice as closure.
