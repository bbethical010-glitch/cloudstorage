# S05 evidence — local implementation verified; device tests deferred

## 2026-10-25 focused target follow-up

On disposable target `10BF780Z660049J` (`I2221`, Android 16/API 36), `OfflineStorageInstrumentedTest` passed **1/1** with an explicitly granted disposable SAF tree supplied through `s05_tree_uri`. The test verified exact provider bytes, empty and Unicode names, independent same-name staging, commit/abort isolation and test-owned-folder cleanup. The URI is intentionally omitted. S05-D01 now has focused real-provider evidence but remains `DEFERRED_TESTS` pending the supported-provider matrix and S05-D02 native/relay/browser interruption and recovery matrix.

Issue C1-08; checkpoint `2026-10-08T01:40:30+0530`, session `20261004_025831`, omnirush main agent, branch main. Published HEAD `9634419a54a67c9c84e2bc66ad28089b85a3b12e` plus preserved local S05/manual-guide changes. S05 **DEFERRED_TESTS**, not DONE. No new commit/push/deployment authorized or performed. Master/PROGRESS owns status; this checkpoint does not establish production approval.

## Root cause and intermediate evidence

- Six production ActionQueue Chrome regressions failed before fixes: lost bytes/folder getter exception, wrong node/principal listing/replay, request-success-before-commit and replayable legacy metadata.
- Added durable Blob/hash/metadata/transaction storage, immutable origin/node/profile/session/root/destination/source identity, leases/receipts/preconditions, conflict/reselection/cancellation/recovery/legacy controls; production scoped host/SAF handlers and real UI integration.
- Resume manager uses immutable context/source/transformation fingerprints, 1 MiB incremental hash reads, committed metadata/leases and cancellation/unknown-result handling. Existing legacy host chunk acknowledgements remain unconfirmed without final-file proof (S06).
- New relay offline upload regression failed before transport integration (`request` versus `stream-request-start`); declared 25 MiB uploads would exceed Android's 8 MiB generic-RPC frame limit. Fixed via existing 64 KiB binary transport. Real relay hash/sequence/authority and actual Android proxy→offline handler 7 MiB + 17 byte tests pass.
- Intermediate full browser suite 60/60 passed; later local-discard/crash/reselection/terminal-cleanup cases added. Strict offline-module typecheck initially exposed three nullability diagnostics, repaired before the passing run. Actual-console test first failed on accessible-name selection, then multiple unrelated alerts; fixed fixture locators and retained quota/review/replay assertions.
- Provider final-lookup/current-authority and relay declared oversize regressions failed before their guards. Unknown-length bodies are bounded by actual forwarded bytes, and pre-end failure sends agent staging abort.
- Guarded `PendingUpload.commit(Function0)` initially produced three `AbstractMethodError` failures in the 15-case focused host suite. `javap` showed the interface/DefaultImpls method existed but the anonymous test implementation lacked its generated delegate. `./gradlew :app:testDebugUnitTest --tests '*NodeOfflineRoutesTest' -Pkotlin.incremental=false --rerun-tasks --console=plain` passed 15/15 and regenerated that delegate. No ignored assertions or source workaround.
- A real 100 MiB full queue accepted another 25 MiB during reselection (FAIL); fixed global replacement capacity in the same transaction. Cancelling a settled resume restored its old in-memory lease and prevented explicit terminal cleanup (FAIL); status writes now preserve only the current transaction's lease and cannot recreate discarded metadata. Final browser regressions pass.
- Relay ambiguity regression failed 200 versus expected 400 before repair. Entry-count-only guard also failed. Temporary count/comma diagnostic proved repeated HTTP fields arrived as one comma-containing value; removed diagnostic and reject repeated/coalesced scalar authority before flattening. Test retains GET/POST/PUT/DELETE denial with zero forwarding, conflicting/duplicate node selectors and valid query-only/matching header-query forwarding.

## Final verification checkpoint

Environment: macOS Darwin arm64; OpenJDK **17.0.15**, Node **22.23.2**, npm **10.9.8**, Playwright **1.63.0**, installed Google Chrome **155.0.8059.39**, Vite **6.4.2**, TypeScript **5.9.3**. Synthetic credentials/agents and disposable test bytes only; no live relay/TURN or user data used. Browser IndexedDB and actual production exports/console were exercised. JVM storage/preference I/O doubles do not prove native providers/Keystore.

### Commands and results

From `ui/`:

```bash
npm run typecheck:offline &&
PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1 &&
npm run build:embedded
```

- **PASS** strict offline modules/façade/resume manager typecheck; this is not repository-wide or React-component TypeScript proof (S19).
- **65/65 Chrome tests PASS**, one worker, 27.8s, no skipped cases. Includes 22 actual queue/IndexedDB cases, 12 resume cases and 31 prior auth/share/browser regressions.
- Vite build **PASS** (2,116 modules); matching app/relay assets packaged. Bundle warning remains: 748.10 kB JS / 227.41 kB gzip, above 500 kB. No warning suppression.

From repository root:

```bash
./gradlew :relay:test --tests '*OfflineUploadRelayTest' --console=plain
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug \
  :app:assembleRelease :app:lintRelease :app:compileDebugAndroidTestKotlin \
  :app:assembleDebugAndroidTest :relay:test :relay:build \
  -Pkotlin.incremental=false --console=plain
python3 session/20261004_025831/verify_s04_artifacts.py
```

- Focused relay **4/4 PASS**; final full relay **27 tests / 3 suites PASS**.
- Full app **162 tests / 21 suites PASS**, including 17 production offline route cases and actual buffering-proxy→offline-handler byte/receipt coverage.
- XML totals: **zero failures/errors/skips** in both modules. In the final combined command app unit tests were UP-TO-DATE against passing current behavioral source; relay tests reran after the ambiguity repair. Formatting-only app/caller edits do not add behavioral test claims.
- Debug/release host builds, Android-test compile/test APK and relay JAR/distributions **PASS** (combined command 33s).
- Debug lint **92 warnings**, release lint **91 warnings**, **no errors**. Existing compiler/deprecation/experimental-API warnings remain visible; later platform/engineering/presentation triage stays in its owning steps.
- Five byte-identical assets across `ui/dist`, app/relay resource trees, debug/release host APKs and relay JAR: HTML, favicon, CSS `index-OG9TGyiu.css`, JS `index-CsVOKntN.js`, matching source map.

```bash
"$HOME/Library/Android/sdk/build-tools/34.0.0/apksigner" verify --verbose app/build/outputs/apk/debug/app-debug.apk
"$HOME/Library/Android/sdk/build-tools/34.0.0/apksigner" verify --verbose app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
git diff --check
```

Both APK signatures **PASS**, v2 with one signer each; whitespace check **PASS**. Release APK remains unsigned and is not installable as-is. Debug host APK is the normal manual-install artifact; instrumentation APK is only for engineering tests.

After status/handoff reconciliation, checker **PASS**: **21 workflow/evidence documents, 119 local links** resolve; 26 ordered step/checkbox invariants hold (**2 DONE, 4 DEFERRED_TESTS, 20 PENDING**, no active step). `git diff --check` PASS; staged diff empty. Private `__agent__/` remains untracked and preserved.

### Exact tested source and local artifacts

Source-set SHA-256 **`ec6891aa1761935d065ace7650502729814bb7c86dfc2544fa76c8783c5d6c63`** over **264 runtime/resource/test/build files**. Reproduce with the read-only checker above, including path-framed source hashes, strict offline config and embedded packaging script. No runtime edits after these final checks. Evidence/workflow Markdown edits are outside the runtime digest.

| Artifact | Bytes | SHA-256 |
| --- | ---: | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | 75,111,880 | `ecaef10b294b7aa7ee84f9c5ece0d9cc59128c719d39de633351c6779acc37de` |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | 1,004,516 | `4ac4dd381bbfe38973cc8bf5b6c88ed94a8e5bc989a493b170733e62058da7d9` |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | 65,451,643 | `4bd9abcb65b07dfe9cc206f567ed341d1af249592f8400bdc3536248104cb523` |
| `relay/build/libs/relay.jar` | 1,358,833 | `a1ca0dea8f11761b5f0d37cbbd48efe8838794cca591a8dcdea697ee9b5c94cb` |

Use the matching local relay build, not an older deployed relay. Prior `s04_evidence.md` hashes are historical and remain preserved. Build outputs/reports are local generated evidence, not published binaries.

## Acceptance mapping and remaining native verification

| S05 guarantee | Executed local evidence | Remaining target evidence |
| --- | --- | --- |
| Exact reload bytes, folder/empty source and honest reselection | Real Chrome IndexedDB/source hashes and queued request bodies; exact proxy/host hash; staged provider readback gate | S05-D01 actual SAF staged/final bytes/names/provider cleanup |
| Node/session/profile/root/source/destination-bound work and resume | Queue/resume switch/async-boundary cases, fresh context validation, host central path/role guards, scoped receipts and source revisions | S05-D02 installed root/grant/session/transformation changes during I/O |
| Crash/retry cannot silently duplicate or misapply mutations | Realm-reload crash, lost-reply receipt reconciliation, immutable duplicate IDs, FIFO/partial files, live tabs/lease fencing and conflict cases | S05-D02 installed interruption/restart and separately forced native P2P |
| Explicit quota/cancel/error/legacy recovery | Actual IndexedDB open/abort/quota paths, UI error/review, cancellation late replies, local discard, exact reselection/capacity, legacy quarantine, terminal cleanup | S05-D01/D02 real provider failures/full disk/authority loss and cleanup |

Latest availability: `"$HOME/Library/Android/sdk/platform-tools/adb" devices -l` printed only `List of devices attached`; `"$HOME/Library/Android/sdk/emulator/emulator" -list-avds` returned none.

```bash
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.OfflineStorageInstrumentedTest \
  --console=plain
```

**DEVICE-BLOCKED**, repeated after final build: `com.android.builder.testing.api.DeviceException: No connected devices!`, `BUILD FAILED in 12s`. **Zero native tests executed.** No SAF URI was supplied because no target/granted tree exists. Once a target is available, select/grant a disposable tree and supply the URI argument from [S05 D01](../../docs/production/APK_VERIFICATION_S05.md#s05-d01--actual-saf-provider-instrumentation); the test otherwise fails instead of skipping. S05-D02 and every earlier S02–S04 group remain unchecked in the [ledger](../../docs/production/DEVICE_TEST_LEDGER.md).

## Review, compatibility and disposition

- Reviewed current diff/new host/SAF/receipt/context/store/replay/resume/relay handlers and real callers/tests. Temporary relay diagnostic removed. New offline handlers/modules do not log credentials, provider URI or source bytes; public response metadata omits internal provider identity.
- IndexedDB v2 quarantines unbound metadata; no invented empty bytes or guessed stable accounts. Current authoritative profile/queue ownership is session-scoped until S15. Listener restart changes storage incarnation, preserving conservative no-resend behavior when memory receipts disappear.
- Protocol requires coordinated browser/host/relay rollout; source work did not deploy a hosted endpoint. Preserve files during rollback; restoring the old metadata-only queue is not a safe recovery. Complete limits/migration/cleanup semantics are in the [offline contract](../../docs/production/S05_OFFLINE_CONTRACT.md).
- Retained resumable endpoints still lack final-file proof and are reported unconfirmed; S06 remains PENDING. Vault completion remains S14. These are explicit existing dependencies, not hidden S05 successes or permanent feature removals.
- S05 **DEFERRED_TESTS** under the standing missing-target exception; implementation/local regression/build/review gates have evidence, actual native acceptance has none. No manual result, production approval, new Git publication or live operation. S06 is the next PENDING step and is unclaimed; wait for explicit authorization before implementing it.
