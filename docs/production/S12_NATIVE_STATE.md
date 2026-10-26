# S12 — Native node and transfer state

## 2026-10-25 focused target follow-up

After the notification projection repair, the exact direct `NativeTransfersInstrumentedTest` rerun on `10BF780Z660049J` (`I2221`, Android 16/API 36) passed **1/1** with notification permission and the API-36 notification app-op provisioned. This revalidates the focused cancellation/terminal-notification assertion that previously failed; it does not close process-recovery, foreground/background, provider/network or the full transfer matrix. The prior failure and logcat evidence remain historical evidence below. S12-D01 is `DEFERRED_TESTS`, not DONE.

## 2026-10-24 Phase 3 continuation

Native transfer producers now carry expected/actual integrity evidence through the shared tracker: remote downloads pass host SHA-256 completion metadata, native downloads are not surfaced until final-file verification succeeds, versioned remote uploads begin tracking only after host acceptance and complete with verified bytes/hash proof, and legacy/raw successful responses without final-file proof remain `NEEDS_REVIEW`. Legacy notification adapters pass known received sizes when available and use review state when publication evidence is absent. The Android source was updated and native unit assertions were expanded, but this container cannot run the app Gradle gate because `local.properties` points to the unavailable host SDK `/Users/prathampandey/Library/Android/sdk`; device and instrumentation evidence remains open. Browser/relay evidence is recorded in `PROGRESS.md` and the session handoff.

Checkpoint: `2026-10-20T11:43:14+0530`, session `20261004_025831`, omnirush main agent. Issue **C2-03**. Status **ACTIVE**: local implementation and verification pass; the first disposable Android target run exposed a notification projection race, a focused ordering mitigation was added, and exact target revalidation is currently blocked because the target disconnected. S12 source remains uncommitted/unpublished in the current V2 repair. S13 remains PENDING.

## Latest 2026-10-20 local checkpoint

- Focused root-cause review found that terminal transfer children and the `native-transfers` group summary were changed in the same render. `UploadNotificationManager.kt` now cancels the summary before publishing terminal children so an API-36/OEM notification manager cannot remove the terminal child during the same render pass. This remains a hypothesis until `NativeTransfersInstrumentedTest` passes on a target.
- Current local checks passed: app **279 JVM tests / 44 suites**, relay **55 tests / 7 suites**, focused Phase 2/controller/UI browser **58/58**, debug/release lint with no errors/fatals, forced current debug/test/release/AAB/JAR rebuild, `python3 scripts/verify_artifacts.py`, and `git diff --check`.
- Exact artifact identities are recorded in [DEVICE_TEST_LEDGER](DEVICE_TEST_LEDGER.md). `adb devices -l` currently reports no connected target, so no install or native rerun was performed after this ordering change. The previous `I2221` native result remains **1 failure**, not a pass.

## Root causes

- The Transfers tab rendered recent audit events and generic CPU/RAM/ping/I/O metrics, not actual transfer jobs.
- `TransferManager` removed failed jobs, treated byte count reaching the total as success, used unsynchronized aggregate counters, and had no restart/recovery semantics.
- `UploadNotificationManager` held a separate upload/card state, so UI, notifications and producers could disagree.
- Upload/download producers could leave rows active after provider failure, DataChannel closure, missing acknowledgements, cancellation or process death. P2P client host-download bookkeeping could also select a partial cache copy after a failed persistence copy.
- Node startup set persisted running state before the local service had successfully published; stale relay callbacks could update state after stop/replacement. Health labels used zero/idle defaults and process-uptime-derived CPU values rather than clearly defined measurements.

## Implemented behavior

### Shared transfer state

`TransferManager.kt` now provides one synchronized `TransferTracker` and immutable `TransferSnapshot` for producers, the native Transfers UI and notifications. Each row has source, direction, bytes, optional total, recent rate, capability-aware cancellation and an explicit state:

`ACTIVE`, `WAITING`, `VERIFYING`, `CANCEL_REQUESTED`, `COMPLETED`, `FAILED`, `CANCELLED`, `INTERRUPTED`, `NEEDS_REVIEW`.

Reaching the declared byte count never completes a row. Only an explicit producer terminal result does. Unknown totals remain unknown. Progress is monotonic and capped for known totals. Duplicate starts cannot reset an active row; duplicate terminal callbacks are ignored. A resumed transport can rebind its current cancellation callback without resetting progress.

### Restart and durable metadata

`FileTransferJournal` stores bounded, private metadata only: IDs, sanitized display names, source/direction, byte counters and terminal/interrupted state. It stores no credentials, full paths or file bytes. Journal writes are temporary-file + fsync + atomic replace. Unfinished rows loaded after process death become `INTERRUPTED` and cannot be automatically cancelled or replayed. Journal corruption/capacity/write errors appear in the shared snapshot warning while the current in-process state remains visible.

### Native UI and notifications

- `NativeTransfersScreen.kt` replaced the audit-event queue with actual pending/history rows, explicit terminal wording, unknown totals, recent rate, cancellation confirmation and clear-finished-history.
- `UploadNotificationManager.kt` is now a projection of the shared snapshot. Notifications use private visibility, bounded tagged IDs, an explicit Transfers deep link, real cancellation actions only when a producer callback exists, and summary counts from the same rows. It does not claim encrypted transfer or recipient persistence.
- `TransferCancelReceiver` is non-exported and requests cancellation through the shared state machine; producer acknowledgement determines `CANCELLED`, while failed/ambiguous cancellation becomes `NEEDS_REVIEW`.
- `NativeTransfersInstrumentedTest` covers the actual notification/UI cancellation/completion projection. Its first target execution failed when the terminal notification disappeared after cancellation; the 2026-10-25 rerun passed after the projection repair. The test still reports the shared snapshot and observed notifications in its failure message.

### Producer and storage integration

- `VerifiedUploadStore` observes chunk receipt, verification, publishing, completed, failed and uncertain publication states. `NativeUploadProgress` binds these to the shared tracker. Store cancellation invokes the real durable cancel path after rechecking the current owner/root and never publishes cancelled bytes.
- Offline and public-share upload routes report received bytes, verification and terminal/uncertain results.
- `TrackedDownloadResponse.kt` wraps local HTTP file/ZIP responses. It tracks bytes written, rejects length mismatches, and distinguishes completion, failure, cancellation and interruption. It never claims remote persistence.
- WebRTC download sessions check channel state/send results, reserve ranges before synchronous acknowledgements, bound backpressure and acknowledgement waits, validate known lengths, verify completion signaling, and report terminal outcomes once. Replaced sessions cannot finish or fail the current resumed row. P2P remote uploads use response status for terminal state.
- `NativeDownloadFile.kt` persists remote downloads to a private app directory using unique staging, exact-size checks and readback hashing; it never overwrites an existing destination or falls back to an unverified cache file.

### Node lifecycle and metrics

- Node running preference is written only after the local Ktor server publishes successfully. Startup, stopping, active and error are distinct; startup failure cleans through the common stop path. Relay callbacks are revision-scoped and cannot revive a stopped/replaced node. Host transfers are interrupted on node stop.
- Node notification shows actual local service state, relay state and a Stop action; the Transfers notification summary opens the Transfers tab.
- CPU is a process CPU delta (100% = one core), memory is process PSS, network is UID RX+TX delta, and relay health is the last HTTP health-check duration. “Not sampled”, “Unavailable”, “Disconnected” and “Not measured” are preserved rather than fabricated zeros. The Home copy defines these meanings.

## Regression coverage

- `TransferManagerTest`: original defects reproduced before replacement: **2/2 failures** (failed row disappeared; explicit completion count stayed zero). Final tests cover retained failures, explicit completion, idempotence and no byte-count completion.
- `TransferTrackerTest`: empty/unknown totals, monotonic progress, duplicate starts, terminal idempotence, cancellation request/ack/failure, concurrent jobs, restart interruption, journal failure warning, stale rates, bounded history, clear-history and resumed cancellation rebind.
- `NativeUploadProgressTest`: verified-store chunk/waiting/verification/completion mapping, provider failure, lost publication response and real durable cancellation.
- `TrackedDownloadResponseTest`: known/unknown HTTP lengths, explicit failure after partial bytes and no false completion.
- `NativeDownloadFileTest`: exact bytes, unique destinations, no overwrite, wrong-size and unavailable-destination cleanup.
- `NativeMetricSamplerTest`: first-sample unknown, delta CPU/network rates, idle zero CPU and unsupported/reset traffic.
- Existing `VerifiedUploadStoreTest` and route suites remain green.
- `NativeTransfersInstrumentedTest`: the focused target rerun passed **1/1** after the `transformLatest` projection fix; the broader S12 lifecycle/transport matrix remains open.
- `NativeTransfersScreenshotTest`: 360dp/1.3 font-scale mixed waiting/interrupted outcomes; validated with the existing dashboard and Files screenshot cases.

## Final local verification

Environment: macOS 26.5.2 arm64, OpenJDK 17.0.15, Gradle 8.7, AGP 8.6.1, Kotlin 1.9.22, minSdk 26, compile/target SDK 35. Current working APK **1.18/code18**.

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:bundleRelease :app:lintDebug :app:lintRelease :app:updateDebugScreenshotTest :app:validateDebugScreenshotTest --console=plain
python3 session/20261004_025831/verify_s04_artifacts.py
/Users/prathampandey/Library/Android/sdk/build-tools/35.0.0/apksigner verify --verbose app/build/outputs/apk/debug/app-debug.apk
git diff --check
```

Results from the previous 1.16 checkpoint: **232 app tests / 34 suites**, **30 relay tests / 4 suites**, zero app/relay failures/errors/skips; **3 host screenshot cases**, zero failures/errors/skips; debug/release lint **100/99 warnings and 2 information each, zero errors/fatals**; debug, instrumentation, unsigned release APK, release bundle and embedded asset parity PASS; debug APK v2 signature PASS. Current refresh after the native edits: app **279 JVM tests / 44 suites**, relay **55 tests / 7 suites**, existing browser evidence **219/219**, debug/release lint **29/30 warnings plus 1 information**, regenerated debug/test/release/AAB/JAR artifacts, `python3 scripts/verify_artifacts.py` PASS and `git diff --check` PASS. The browser count is carried from the verified Phase 1 Chrome run; no new browser run was needed for this native-only change.

Current artifact identities from the refresh:

| Artifact | SHA-256 |
| --- | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | `21f66989a2ecad0d26be76e30cb9d7793ef4a84f7cd53d08b2045079fb19fae1` |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `853422968ca89b48adad16ad03c2b03c45efb013adae015d61592333ad2d8162` |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | `6602db8647d09e57df484842f64c060224425c29d9339d78f3e52c02fda75639` |
| `app/build/outputs/bundle/release/app-release.aab` | `6d508d6efb66e78797bc820924d22aafa3dada99f2112cc6766be74bfcb3102b` |
| `relay/build/libs/relay.jar` | `243c75f77cd7d3da34e856e87112ca90af0977044eff7e7ea6b70827ad81a185` |

Artifact checker source/resource/test/build digest over 309 files:

`b4fdb44d725e9b5a6b1dbd10014b02492e5cc6682aa3073dc2cf5386cdf9a1f8`

| Artifact | SHA-256 | Bytes |
| --- | --- | ---: |
| `app/build/outputs/apk/debug/app-debug.apk` | `ed0af4d2aebc3f91cf2c2a91ad03e2ad6cd8dcd634a44395b5c95430cffc5bb2` | 74,152,447 |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `bd892d1216d82c5c2eefe2a7e3bc9904cce574cd8dff7205fb9985448aef8619` | 1,040,349 |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | `a7a9eba96fbdbb6251bcc34f1849cebcaab141c5cd984023b50155c38654bcfe` | 65,355,102 |

The prior S11 1.15 debug APK is preserved locally as `app/build/outputs/apk/debug/app-debug-s11-1.15.apk`, SHA-256 `441d373e4764d804aab81451bcc88ce27f3d8cb5dbb4242a5aa259948438f656`. Generated artifacts/build outputs are not Git publication scope.

## Target acceptance and current failure

Attempted:

```bash
adb devices -l
/Users/prathampandey/Library/Android/sdk/emulator/emulator -list-avds
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.NativeTransfersInstrumentedTest --console=plain
```

The historical target list was empty and Gradle failed in 2s with `com.android.builder.testing.api.DeviceException: No connected devices!`; zero instrumentation cases executed. On 2026-10-19, target `10BF780Z660049J` (`I2221`, Android 16/API 36) was attached. `DiagnosticsInstrumentedTest` passed 2/2 via the direct runner. `NativeTransfersInstrumentedTest` executed 1/1 and failed: the tracker reached `CANCELLED`, but `NotificationManager.activeNotifications` was empty after the terminal transition. Logcat showed a terminal enqueue followed by cancellation by a stale sampled empty snapshot. `UploadNotificationManager` now uses `transformLatest` to cancel stale delayed renders; the device disconnected before rerun. No emulator/system image download or SDK mutation was performed.

Completion requires a disposable API 26+ target and notification permission/app-op. Reconnect the target, install matching current APK/test APK 1.18, run the direct `NativeTransfersInstrumentedTest` and `DiagnosticsInstrumentedTest`, then exercise notification denial/regrant, foreground/background/rotation/process kill, cancellation before/during/after provider publication, exact file hashes, full/slow storage, network loss, direct WebRTC/relay/HTTP paths, recipient disconnect and node stop/timeout/restart. Confirm UI/notification agreement, no duplicate terminal result, no automatic replay of interrupted work, correct local copy/readback and honest `NEEDS_REVIEW` on ambiguous publication. Record device/OS/provider/network/build identities and executed counts in the ledger. These checks are not closed by JVM, screenshot, lint or APK-build evidence.

No data-format migration or route contract change was introduced. The journal is new private app metadata and safely treats unfinished work as interrupted; it does not reconstruct or replay a transfer. Publication was authorized by the user for Render deployment; APK binaries/build caches/private `__agent__/` state remain excluded.
