# Capture a connection failure from the Android app

## On your phone

1. Install the **1.14 (version code 14) debug APK** from `app/build/outputs/apk/debug/app-debug.apk` as an update to the existing app.
2. Open **Home → View logs** (in the Node health card), or **Settings → Logs & diagnostics**.
3. Optionally tap **Clear logs** to start a fresh capture. Go **Back**, then Stop/Start the node and reproduce the connection error. Wait about 20–30 seconds so the failed attempt/retry is captured.
4. Return to **View logs** without force-closing the app.
5. Either:
   - **Copy logs** → paste the entire report into your message; or
   - **Download logs (.txt)** → choose **Downloads** in Android's file picker → **Save** → wait for **Logs saved** → attach that `.txt` file.
6. Include what you tapped and whether the error appeared immediately or after waiting. The report already includes app/Android/device versions, current network type and UTC timestamps.

You can capture this failure with the currently configured relay, even if it cannot connect. Log export requires no successful relay connection, laptop or storage-node permission. Cancelling the file picker keeps the captured logs. A save failure is displayed with a retry/copy option; it is not reported as success.

## What is captured

- App version/build type, Android version/model, process-log start time, Wi-Fi/cellular/VPN/validated/metered network snapshot.
- Configured relay **origin** (scheme, host, port), service tunnel status, owner readiness, storage-selection/grant booleans. The saved running preference is labelled as a request, not proof of liveness.
- Node start/stop, foreground notification, local server startup, health checks, DNS, socket connect, TLS version/cipher, HTTP status, WebSocket open/first-frame category, challenge received/signed/auth sent/connected, retry and disconnect stages.
- Nested exception **classes and code locations**, not arbitrary exception messages. HTTP/auth bodies, keys/signatures/nonces, tokens/passwords, node IDs, request headers, file contents/names/SAF URIs and URL paths/queries are omitted/redacted. This is curated application diagnostics, not raw device logcat.

Events are live, newest first in the UI and oldest first in exports. The buffer is bounded to **200 events / 96 KiB UTF-8**, with a per-event length bound. It remains available through screen navigation and node Stop/Start within the same process. **It resets if Android kills the process, the app crashes or you force-stop it. Export before closing the app.** Nothing is automatically uploaded. Download captures an immutable report when tapped; events received while the picker is open belong to the next export. Exports use app-scoped ViewModel state to survive Activity rotation; writing uses the IO dispatcher and only reports success after flush/close.

## Phone evidence and repair — 2026-10-10

The supplied report came from a realme RMX3998 running Android 16/API 36 on validated metered cellular data with APK 1.13. It shows:

- Local foreground service and port 8080 startup succeeded.
- DNS resolution and TLS 1.3 succeeded.
- Attempt 1 health request reached TLS/HTTP2 but exceeded the app's hard 8-second timeout at 7.886 seconds while the hosted relay was waking.
- Attempt 1 WebSocket upgrade then timed out after approximately 11.27 seconds before the challenge arrived; the app exposed `Error` and a connection-failure toast even though the retry loop was still active.
- Attempt 2 health returned HTTP 200 in 5.847 seconds; the WebSocket opened, delivered `agent_challenge` in 98 ms, signed/authenticated successfully, and reached `Connected`.

Root cause: a recoverable Render cold-start/cellular latency window was classified and displayed as a terminal failure. Authentication, DNS, TLS, storage grant and owner setup all succeeded in the same report.

Repair in APK 1.14: health timeout increased from 8 to 30 seconds; relay OkHttp connect/read/write timeouts are 45 seconds; retryable connection failures transition to `Reconnecting` instead of `Error` while the existing retry loop runs. Endpoint-policy failures remain terminal. Added `RelayConnectionPolicyTest` to preserve the retry-status contract.

## Local verification — 2026-10-10

Code state: `a995a964` plus the diagnostics/screenshot/cold-start repair working-tree changes, runtime/resource/test/build source-set digest `738115e7a8014b0e86cf47b71436d82345882cdce38c55da0ec8f8677695575c` (280 files). Environment: Darwin arm64, Homebrew OpenJDK 17.0.15, repository Gradle wrapper 8.7, Android compile SDK/build tools 34.

- `./gradlew :app:testDebugUnitTest --tests '*DiagnosticReportTest' :app:assembleDebug :app:assembleDebugAndroidTest --console=plain` — PASS; 7 diagnostics tests verify secret omission, malformed endpoints, Unicode/count/byte bounds, concurrent capture, immutable snapshots, root-cause locations, exact UTF-8 exports and null/write/flush/close provider failures. Initial compile found private Activity preference constants; shared existing keys and reran successfully.
- `./gradlew :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:validateDebugScreenshotTest :relay:test :relay:build --console=plain` — PASS. **186 app tests / 25 suites**, **30 relay tests / 4 suites**, zero test failures/errors/skips. Host screenshot validation is 1/1; debug/release lint: **104/103 warnings, no errors**. Debug, unsigned release and instrumentation APKs built.
- `python3 session/20261004_025831/verify_s04_artifacts.py` — PASS for current app reports, embedded asset parity and 26 workflow/evidence documents / 136 links / status invariants. Its 30 relay tests are retained earlier results; no relay/browser runtime changed in this task.
- `/Users/prathampandey/Library/Android/sdk/build-tools/34.0.0/apksigner verify --verbose app/build/outputs/apk/debug/app-debug.apk` — PASS, v2 signature. Output metadata confirms `1.14` / `14`.
- `git diff --check` — PASS.
- `adb devices -l` — no devices. `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.DiagnosticsInstrumentedTest --console=plain` — **FAILED**, `DeviceException: No connected devices!`, zero native tests executed. Phone clipboard/document picker/lifecycle/rendering behavior remains **DEFERRED_TESTS**, recorded as S07-D03 in [DEVICE_TEST_LEDGER](DEVICE_TEST_LEDGER.md).

Artifacts (SHA-256):

| Artifact | SHA-256 |
| --- | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | `51e731e7d206d93accda65d4b14aaf84b85699e25acd651654577f077a1c7ba8` |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `85251368ba9d4e847c2cbd0dded7896842c6a4d88aa2903652848d8ff17b007f` |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | `39058de79650af65cc800a0465dadc49cf7693368bd10b57adae5090196dd603` |

This build contains the cold-start repair identified from the supplied phone report. S07-D01/D02 streaming matrix and full S07-D03 device procedure remain deferred at the user's request; the supplied report is partial startup evidence, not stream acceptance. Earlier deferred verification remains open.
