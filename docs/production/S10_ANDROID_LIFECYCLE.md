# S10 Android Platform and Lifecycle Evidence

**Status:** `ACTIVE` / first local implementation slice; not production approval.

**Checkpoint:** 2026-10-11T04:30:15+0530, session `20261004_025831`, branch `main`.

## Root causes addressed

The canonical Android `:app` target was compiling/targeting SDK 34 although SDK 35 and SDK 36 are installed locally. Lifecycle tracing also found:

- `ServerService` returned `START_STICKY`, allowing a process restart with no trustworthy intent, owner generation, SAF root or identity context.
- The UI persisted `node_was_running=true` before the foreground service had activated.
- `BootReceiver` trusted the persisted running flag without rechecking the current SAF permission or notification visibility.
- The node service acquired a 24-hour partial wake lock for its entire lifetime.
- Service startup exceptions could leave stale running state and no explicit lifecycle error state.
- The P2P client service had no explicit restart policy.

## Local implementation slice

- Upgraded the Android Gradle Plugin from 8.5.2 to 8.6.1 and canonical `:app` `compileSdk`/`targetSdk` from 34 to 35.
- Added pure `AndroidLifecyclePolicy` decisions requiring current owner readiness, selected SAF root, valid persisted SAF read/write grant, secure identity and enabled notifications before boot recovery.
- `BootReceiver` now applies those gates and logs the exact skip reason.
- `ServerService` and `P2PClientService` now use `START_NOT_STICKY`; unknown/process-restart commands are not treated as a valid serving request.
- Added API 35 foreground-service timeout callbacks that publish an error state, stop the node, clear persisted running state and remove the foreground notification.
- Service-start failures clear running state and publish `NodeStatus.ERROR`.
- The UI uses service status for current liveness, keeps a distinct starting state, and does not persist “running” until service activation.
- Direct service starts reject disabled notifications as well as the UI and boot paths.
- Removed the 24-hour node wake lock. The `WAKE_LOCK` permission remains for the separate bounded P2P transfer service; the node no longer holds one for its full serving lifetime.
- Replaced two SDK-35-only `removeLast()` calls with minSdk-compatible indexed removal after lint surfaced the API-level collision.

## Durable local regression

`app/src/test/java/com/pratham/cloudstorage/AndroidLifecyclePolicyTest.kt` covers:

- valid boot recovery;
- each missing owner/storage/grant/identity/notification gate;
- an unrequested running state; and
- refusal to reconstruct a service after process death from stale state.

Focused test result: **2 policy tests passed**. Full app XML result: **188 tests / 26 suites, 0 failures, 0 errors, 0 skipped**.

## Verification

Commands run against the current S10 working tree:

```text
./gradlew :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin \
  :app:lintDebug :app:validateDebugScreenshotTest --console=plain
PASS

./gradlew :app:assembleDebug :app:assembleRelease :app:lintRelease \
  :app:bundleRelease --console=plain
PASS

python3 session/20261004_025831/verify_s04_artifacts.py
PASS; 188 app tests/26 suites, 30 relay tests/4 suites, \
lint 104/103 warnings with no errors, screenshot validation 1/1, \
five-way asset parity, 29 workflow/evidence documents and 139 links

git diff --check
PASS
```

The built APK manifest reports `compileSdkVersion=35`, `targetSdkVersion=35`, and platform build version 35. Debug APK v2 signature verification passed.

## Artifact identities

| Artifact | SHA-256 |
|---|---|
| Debug APK `app/build/outputs/apk/debug/app-debug.apk` | `7b87fda3048ab61ffc1815872dc089e072489bedc254d925313d197dce27730e` |
| Instrumentation APK `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `85251368ba9d4e847c2cbd0dded7896842c6a4d88aa2903652848d8ff17b007f` |
| Unsigned release APK `app/build/outputs/apk/release/app-release-unsigned.apk` | `20241b56539883b941e48a04e3cd91f1ddaf08d997a98a7c105a1953fba0b66b` |
| Relay JAR `relay/build/libs/relay.jar` | `4e581014d3016f0f572413733d635e3458c88387ea51e25a0b4a387d82bf7ff5` |

Source/resource/test/build digest: `632f6b9a7f5672bd16161ea5e28e8b74ba231e1b4f5e6040a3998be2f7976567` over 285 files.

Fresh debug rebuild:

```text
./gradlew :app:assembleDebug --rerun-tasks --console=plain
BUILD SUCCESSFUL
```

Fresh debug APK SHA-256: `7b87fda3048ab61ffc1815872dc089e072489bedc254d925313d197dce27730e`.
APK v2 signature verification passed.

## 2026-12-09 — revalidation after specialUse and the wake lock

- **Service type:**
  - `ServerService` is `specialUse` (owner-approved 2026-12-07): no 6 h/24 h limit, and it may be started from `BOOT_COMPLETED` on Android 15+. Both were verified against developer.android.com (FGS timeouts; Android 15 behavior changes).
  - Device P1/P2 passed on 2026-12-07 (Android 16): `types=0x40000000`, no stop with a 60 s dataSync limit.
  - `P2PClientService` stays `dataSync` (bounded client transfers, `onTimeout` handled).
- **Boot:** with `dataSync`, Android 15+ boot recovery threw `ForegroundServiceStartNotAllowedException`. `specialUse` is not restricted. `BootRecoveryServiceTypeTest` pins this and the existing authority gates (owner, storage grant, identity, notifications; no START_STICKY reconstruction).
- **No FGS crash:** a refused `startForeground` is caught in both services. The node then shows ERROR and stops instead of crashing.
- **Wake lock:** partial, timeout-bounded (10 min, refreshed every 15 s). It is held while charging with the tunnel up, or during node work plus 30 s, and released on stop. It is ineffective unless the app is exempt from battery optimization on aggressive OEMs (vivo evidence); the Home card asks the owner.
- **Still device-only:** real reboot recovery (P10), a refused-start error state (P11), Doze with screen off on battery (P4), and an upgraded install from 1.18 store builds.

## Open acceptance

- No Android device or configured emulator is available. API 35/36 install, foreground-service timeout, Doze, boot, notification permission and process-kill behavior remain unexecuted.
- S02–S09 target checks remain `DEFERRED_TESTS` in `DEVICE_TEST_LEDGER.md`.
- S10 remains `ACTIVE`; this evidence covers source tracing, local policy regressions, build/lint/screenshot/artifact checks only.
