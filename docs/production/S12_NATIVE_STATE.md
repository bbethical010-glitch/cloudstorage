# S12 — Native node and transfer state

Checkpoint: `2026-10-11T22:47:16+0530`, session `20261004_025831`, omnirush main agent. Issue **C2-03**. Status **ACTIVE**: local implementation and verification pass; device/lifecycle/network acceptance is deferred by user direction. S12 source was published as `ecb4417a` and the follow-up evidence checkpoint is being published now. S11 remains published as `903a9e70`; S13 remains PENDING.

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
- `NativeTransfersInstrumentedTest` covers the actual notification/UI cancellation/completion projection when a target is available. It compiled but was not executed because no Android target exists.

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
- `NativeTransfersInstrumentedTest`: compiled, not executed; requires notification permission and a connected target.
- `NativeTransfersScreenshotTest`: 360dp/1.3 font-scale mixed waiting/interrupted outcomes; validated with the existing dashboard and Files screenshot cases.

## Final local verification

Environment: macOS 26.5.2 arm64, OpenJDK 17.0.15, Gradle 8.7, AGP 8.6.1, Kotlin 1.9.22, minSdk 26, compile/target SDK 35. APK **1.16/code16**.

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:bundleRelease :app:lintDebug :app:lintRelease :app:updateDebugScreenshotTest :app:validateDebugScreenshotTest --console=plain
python3 session/20261004_025831/verify_s04_artifacts.py
/Users/prathampandey/Library/Android/sdk/build-tools/35.0.0/apksigner verify --verbose app/build/outputs/apk/debug/app-debug.apk
git diff --check
```

Results: **232 app tests / 34 suites**, **30 relay tests / 4 suites**, zero app/relay failures/errors/skips; **3 host screenshot cases**, zero failures/errors/skips; debug/release lint **100/99 warnings and 2 information each, zero errors/fatals**; debug, instrumentation, unsigned release APK, release bundle and embedded asset parity PASS; debug APK v2 signature PASS. Relay/browser results are existing unchanged-module evidence; no new relay/browser source was changed.

Artifact checker source/resource/test/build digest over 309 files:

`b4fdb44d725e9b5a6b1dbd10014b02492e5cc6682aa3073dc2cf5386cdf9a1f8`

| Artifact | SHA-256 | Bytes |
| --- | --- | ---: |
| `app/build/outputs/apk/debug/app-debug.apk` | `ed0af4d2aebc3f91cf2c2a91ad03e2ad6cd8dcd634a44395b5c95430cffc5bb2` | 74,152,447 |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `bd892d1216d82c5c2eefe2a7e3bc9904cce574cd8dff7205fb9985448aef8619` | 1,040,349 |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | `a7a9eba96fbdbb6251bcc34f1849cebcaab141c5cd984023b50155c38654bcfe` | 65,355,102 |

The prior S11 1.15 debug APK is preserved locally as `app/build/outputs/apk/debug/app-debug-s11-1.15.apk`, SHA-256 `441d373e4764d804aab81451bcc88ce27f3d8cb5dbb4242a5aa259948438f656`. Generated artifacts/build outputs are not Git publication scope.

## Deferred target acceptance

Attempted:

```bash
adb devices -l
/Users/prathampandey/Library/Android/sdk/emulator/emulator -list-avds
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.NativeTransfersInstrumentedTest --console=plain
```

The target list remains empty. Gradle failed in 2s with `com.android.builder.testing.api.DeviceException: No connected devices!`; zero instrumentation cases executed. No emulator/system image download or SDK mutation was performed.

Completion requires a disposable API 26+ target and notification permission. Install matching APK/test APK 1.16, run `NativeTransfersInstrumentedTest`, then exercise notification denial/regrant, foreground/background/rotation/process kill, cancellation before/during/after provider publication, exact file hashes, full/slow storage, network loss, direct WebRTC/relay/HTTP paths, recipient disconnect and node stop/timeout/restart. Confirm UI/notification agreement, no duplicate terminal result, no automatic replay of interrupted work, correct local copy/readback and honest `NEEDS_REVIEW` on ambiguous publication. Record device/OS/provider/network/build identities and executed counts in the ledger. These checks are not closed by JVM, screenshot, lint or APK-build evidence.

No data-format migration or route contract change was introduced. The journal is new private app metadata and safely treats unfinished work as interrupted; it does not reconstruct or replay a transfer. Publication was authorized by the user for Render deployment; APK binaries/build caches/private `__agent__/` state remain excluded.
