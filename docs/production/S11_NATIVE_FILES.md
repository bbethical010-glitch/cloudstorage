# S11 — Native files: implementation and verification

## 2026-10-25 focused target follow-up

On disposable target `10BF780Z660049J` (`I2221`, Android 16/API 36), `NativeFilesInstrumentedTest` passed **1/1** with an explicitly granted disposable SAF tree supplied through `s11_tree_uri`. It exercised the production repository/controller/Compose browse, create, nested empty state, Back navigation, selection, rename, delete-cancel, permanent delete and injected provider-denial path. The earlier stale test labels were aligned with current production copy in commit `54f2af18`. S11-D01 has focused evidence but remains `DEFERRED_TESTS` pending the provider matrix, grant/root races, full-disk and manual accessibility/lifecycle cases; S11-D02 remains open.

Checkpoint: `2026-10-11T20:32:41+0530`, session `20261004_025831`, omnirush main agent. Issue **C2-02**. Status **DEFERRED_TESTS**, not DONE. User authorized S11 with device checks postponed, then authorized a fresh APK and Git publication after local implementation/checks. S12 remains PENDING.

Publication `2026-10-11T20:46:10+0530`: S11 committed and pushed as **`903a9e70c253ecfc7e12bcd2745e872867d4d912`** (`feat: add guarded native file management`); HEAD and origin/main matched. APK/source identities below are unchanged. Subsequent user authorization starts S12; it does not close S11 target acceptance.

Before S12 packaging, preserved the exact S11 debug APK locally as `app/build/outputs/apk/debug/app-debug-s11-1.15.apk`; SHA-256 matches the S11 debug identity below. The generic `app-debug.apk` path may hold a later build.

## Root cause and implemented behavior

The canonical `TouchFirstDashboard.FilesScreen` only displayed a folder label and folder/scan buttons. It had no directory query, navigation, selection or file-management operations. Reusing `SafShareStorage.children()` would also have allowed failed provider traversal to look like an empty folder.

The Files tab now uses:

- `NativeFileRepository.kt`: canonical OWNER path policy, exact provider identities, traversal, capability checks, collisions and guarded create-folder/rename/delete/open operations.
- `SafNativeDocuments.kt`: actual `ContentResolver`/`DocumentsContract` queries and mutations. Null, loading, error and incomplete/ambiguous query results are explicit failures, not empty successes. Cursors close with `use`.
- `NativeFilesViewModel.kt`: captures selected-root and local-owner incarnation; checks current persisted read/write grants at provider boundaries; invalidates on root or owner changes. No running HTTP service or browser token is required.
- `NativeFilesController.kt`: background provider work, immutable observable state, stale-request suppression, selection/navigation, root reset and uncertain-result feedback. Mutations are not automatically retried.
- `NativeFilesScreen.kt`: real lazy listing, empty/loading/error states, folder chooser, refresh/up/hardware-back, selection, folder creation, rename, confirmed recursive deletion and external open with a temporary read-only URI grant. Selection-mode taps toggle selection. Dialogs and selections clear with replaced listings. Resuming the screen refreshes storage.

The existing Scan Doc/Scan QR entry points remain wired to MainActivity; their scanner/deep-link acceptance is still S13. This change does not implement vault encryption or label ordinary local files encrypted. S14 remains open.

### Bounds and mutation semantics

- Listing: at most 10,000 children per directory, failing explicitly beyond that limit; no silent truncation. Mutating tree: at most 10,000 total entries and 64 descendant levels. Selection: at most 100 items.
- Names: 1–255 UTF-8 bytes, no surrounding whitespace, separators, traversal/control characters or internal reserved paths. Canonical path length remains bounded by the shared policy.
- No overwrite on create/rename when the destination already exists. Provider-adjusted names or failed readback are not presented as requested success.
- Rename/delete require revalidation of selected provider identity and metadata. Entire selected subtrees are preflighted for reserved descendants and capabilities. Delete proceeds leaves first and verifies removals; partial failure reports how many removals were confirmed.
- Root/owner/grant changes stop further guarded calls; stale results cannot repopulate the new root. A provider call already dispatched can take effect on its original root. This is disclosed; switching roots/cancellation is not rollback. SAF does not supply a cross-process transaction for concurrent external filesystem changes.
- External viewing explicitly hands read access to another app. File opening does not grant write/persistable access; absent handlers/denied permission are reported. Revoke-after-handoff behavior belongs in device acceptance.
- No file bytes or credential payloads are logged; provider exception messages are not surfaced as raw diagnostics.

## Durable coverage and failure history

- `NativeFileRepositoryTest`: **16 tests** on production traversal/mutation code with an in-memory provider boundary. Nested/Unicode names, reserved paths, real successful actions, collisions, read-only denial, replaced identities, current-root checks, recursive preflight/deletion, partial failure, post-dispatch authority loss, adjusted names, size bounds, ambiguous/cyclic results and capability/metadata changes.
- `NativeFilesControllerTest`: **7 tests** on production controller. Navigation/back/selection, failed queries and recovery, denied mutations, delayed old-root results, redacted permission failures, stale selection rejection and interrupted actions without success/retry.
- `NativeFilesInstrumentedTest`: actual provider/repository/controller/Compose create/list/navigate/rename/delete and cancellation/denial UI, plus file-open byte comparison. **Compiled, not executed**. Requires explicitly supplied, already-granted disposable tree; no silent skip or automatic grant.
- `NativeFilesScreenScreenshotTest`: production Files content at 360dp width/1.3 font scale with fixture entries; host rendering only. Existing Home reference is unchanged. Two screenshot cases validated.

Initial 16 tests and expanded 22 tests passed. Review then added `failedReadbackAfterCreateOrRenameReportsUncertainMutation`; it **failed before the fix** (`AssertionError`, 1 test/1 failure): a successful mutation followed by a denied verification query escaped as an ordinary read error. Moved verification inside the mutation uncertainty boundary. The full final suite passes including this test for both create and rename. The first large-text render exposed low-contrast text from the theme's pale primary; Files outlined/text actions now use on-surface text, with wrapping controls. Inspected the corrected reference PNG; no controls or filenames clipped in that sample.

## Local commands and results

Environment: macOS 26.5.2 arm64, Homebrew OpenJDK 17.0.15, Gradle 8.7, AGP 8.6.1, Kotlin Android plugin 1.9.22; canonical minSdk 26 / compileSdk 35 / targetSdk 35. APK **1.15 / code 15**.

```bash
./gradlew :app:testDebugUnitTest --tests '*NativeFile*Test' :app:compileDebugAndroidTestKotlin --console=plain
./gradlew :app:testDebugUnitTest --tests '*NativeFile*Test' :app:compileDebugAndroidTestKotlin :app:updateDebugScreenshotTest --console=plain
# Intentional reproduction before repair: FAILED 1/1
./gradlew :app:testDebugUnitTest --tests '*NativeFileRepositoryTest.failedReadbackAfterCreateOrRenameReportsUncertainMutation' --console=plain
# Final source, after repair: BUILD SUCCESSFUL in 1m 9s
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:lintDebug :app:lintRelease :app:bundleRelease :app:updateDebugScreenshotTest :app:validateDebugScreenshotTest --console=plain
python3 session/20261004_025831/verify_s04_artifacts.py
/Users/prathampandey/Library/Android/sdk/build-tools/35.0.0/apksigner verify --verbose app/build/outputs/apk/debug/app-debug.apk
git diff --check
```

Final app XML: **211 tests / 28 suites, zero failures/errors/skips**. Screenshot XML: **2 tests, zero failures/errors/skips**. Debug/release lint: **104/103 warnings, zero errors/fatals**, unchanged totals. Debug, instrumentation, unsigned release APK and release bundle built successfully. Debug APK v2 signature passes. Five embedded assets agree across UI, app, relay and existing packaged artifacts. Relay's existing 30-test result and browser's prior 86-case run are historical evidence; those unchanged modules were not rerun for this native-only change.

Test reports: `app/build/reports/tests/testDebugUnitTest/`, `app/build/test-results/validateDebugScreenshotTest/`, `app/build/reports/lint-results-{debug,release}.html`. Durable test sources and the inspected screenshot reference are in `app/src/`.

### Tested code and artifact identities

Built from `b56ddbac` plus the S11 working-tree changes, including version 1.15. `verify_s04_artifacts.py` source/resource/test/build digest (295 files):

`1d18904133e5cdf83b54904b4abfce787a874813cb5548df15f964ef4eaff521`

| Artifact | SHA-256 | Bytes |
| --- | --- | ---: |
| `app/build/outputs/apk/debug/app-debug.apk` | `441d373e4764d804aab81451bcc88ce27f3d8cb5dbb4242a5aa259948438f656` | 73,336,361 |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `c0d2636fe058608b0663886c41df7523876ad7a7de67762059e21ed6074d356d` | 1,016,256 |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | `43383092db3319495b0e246d343b52ac0cc582d9983c8a2adc0de642d9f5b03c` | 65,338,678 |

## Deferred acceptance and quick phone procedure

The connected-test command failed **`DeviceException: No connected devices!`**, in 31s. Zero instrumentation cases executed. `adb devices -l` and SDK `emulator -list-avds` were empty. No SDK download/AVD change performed. Exact completion commands and provider/failure matrix: [DEVICE_TEST_LEDGER, S11-D01/D02](DEVICE_TEST_LEDGER.md#s11--native-files--c2-02).

For a manual contribution with the debug APK:

1. Install/update APK 1.15 with the same signing identity. Establish the local owner from Home if needed. Choose a disposable folder containing nested folders, a readable text file and a Unicode filename.
2. With node sharing stopped, open Files. Compare listed names with Android's file manager; browse nested folders; use Up/hardware Back. Select using a checkbox/long press; Back clears selection before leaving the folder.
3. Create a folder, select it and rename it. Try an occupied name and an invalid name; originals must remain intact. Open a file in an external viewer and compare bytes/content.
4. Select disposable files/folders, cancel Delete once (no changes), then confirm permanent deletion. Confirm actual storage and refresh the browser owner console when sharing is running.
5. Change the selected root and refresh. The new root must not display old selection/entries or receive an old queued action. Report any in-progress-operation uncertainty rather than retrying blindly.
6. Record PASS/FAIL/NOT TESTED for each action, phone/OS/provider/build and actual error text. Full-disk, grant revocation, delayed providers, external-open grants, rotation/process death and accessibility remain separate engineering checks.

No persistent data format migration: uses existing selected-root/auth preferences and SAF grants. It does not copy/migrate files. Rollback can restore earlier UI/code, but successful user file mutations are not reversible by an APK downgrade. No API/relay/browser protocol change. Publication includes source/tests/reference/evidence only; generated APKs remain local build artifacts.
