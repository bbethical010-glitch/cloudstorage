# Deferred Android Verification Ledger

## 2026-12-28, people under 18 — DEFERRED_TESTS

- **Why open:** no phone and no Windows PC was used, and Firebase and the live service can't be tried in the JVM tests. Needs an APK of `feature/under-18-setup`, a phone with Android 13 or newer, one with Android 8 to 12, a Mac and a Windows PC. See [UNDER_18](UNDER_18.md).
- [ ] **U1 New phone, adult:** the question comes before the name; nothing is chosen; the links open the Privacy Policy and the Terms; the phone appears in the dashboard only after setup.
- [ ] **U2 New phone, under 18:** the parent's part, then the cloud opens from another network. The phone never appears in the dashboard, also after a day and a restart.
- [ ] **U3 Update over an installed app with the cloud on:** the cloud stays on, the question comes once. "Someone under 18": the phone's row in the dashboard goes.
- [ ] **U4 Without internet in U3:** the app says that the record wasn't deleted, the report can be sent, and the row goes later by itself.
- [ ] **U5 Firebase:** a fresh install makes no push token before an adult answers with notifications allowed; turning notifications off deletes it (a test message no longer arrives); under 18 there is none.
- [ ] **U6 Android 8 to 12:** the app asks "Tell you when your cloud stops?", and a message arrives only after yes.
- [ ] **U7 Taking the agreement back:** the cloud goes off, stays off after a restart of the phone, the files are on the drive, and turning it on asks again.
- [ ] **U8 Computers, Mac and Windows:** U1 to U4 and U7 there, with the installed app, also when it starts with the computer; both links open in the browser.
- [ ] **U9 Screen reader and large text:** TalkBack and VoiceOver read the two choices and the two boxes with their state; nothing is cut off at the largest text size.

## 2026-12-24, Android 16 as the target — DEFERRED_TESTS

- **Why open:** no phone was connected, and the emulator image on the Mac is gone. Needs a phone with **Android 16** (the vivo I2221 has it), the APK of `feature/android-16-target`, and example files only. Never `connectedAndroidTest` on that phone. See [ANDROID_16](ANDROID_16.md).
- [ ] **Back** closes only the thing on top, by gesture and by button: the sort menu in Files, a file's menu, "Invite someone", "Report this problem", a delete question, an opened file, a folder inside a folder, the QR scanner. On Home it leaves the app, and the cloud stays on.
- [ ] **Edges:** nothing lies under the status bar or the navigation bar, light and dark, with gestures and with three buttons.
- [ ] **The cloud:** turn on, notification with Stop, screen off for 15 minutes, open it from another network, turn off; restart the phone and see what the app says.
- [ ] **Update over the installed app:** accounts, drive and link are still there.
- [ ] **Folder sync** of a large folder while the cloud is on runs to its end, or goes on by itself later.
- [ ] **A tablet with Android 16:** the QR scanner in both orientations.

## 2026-11-10 — physical-device evidence received, reconciliation in progress

- **Source of evidence:** user-supplied root `DEVICE_TEST_LEDGER.md`, last updated **2026-11-04 19:54:00 UTC+05:30**. It reports a Realme RMX3998 running Android 16 and an installed debug host APK SHA-256 `017fd6f8243acb8b0528e1f79e0ad2d93440c9f0eb0e4f96cafe56c8ce4a49b3`, which matches the November 3 repair candidate. The matching instrumentation APK was unavailable and the browser/relay deployment revision was not recorded, so this is partial target evidence only.
- **Confirmed repair evidence:** PR-52 reports denied and granted camera flows without process death, including return from the QR viewfinder. PR-28 reports a relay transport reset no longer terminates the Android process and reconnects. PR-27/62 report a 1 MiB upload with a matching hash and no recurrence of the former WebSocket-reader crash.
- **Potential owner-setup security regression:** PR-05 reports that a fresh setup displayed pre-populated `admin` credentials. Because this is inconsistent with the intended local-owner contract and the ledger does not include a sanitized clean-state procedure or screenshots, reproduce it first on an authorized disposable reset/installation. If confirmed, it is an S03 defect and takes priority over non-security follow-up.
- **Open defect evidence:** the same ledger reports relay uploads at 3 MiB and 7 MiB still end in `RELAY_TRANSPORT_RESET`; it does not establish finalization, cleanup, retry, size limits, download hash, or behavior across matching direct/TURN/relay paths. This is an active S06/S07 correctness/reliability investigation, not a pass for large transfers.
- **Deployment-provenance blocker:** the ledger reports that the browser reached during PR-36 and PR-47/48 lacked the V2 Active Public Shares and Encrypted Vault settings. The current source contains those surfaces, but the ledger does not identify the deployed browser bundle or relay JAR. Do not call this a regression in the committed source or a pass for share/vault acceptance. First prove that APK, browser bundle and relay are from one revision; then repeat listing/revocation and vault configure/unlock/wrong-passphrase/lock tests.
- **Other reported outcomes:** several host lifecycle, role, SAF/file, small-transfer and public-share scenarios passed on the physical target, while destructive, infrastructure-operator, second-node/network-topology, release-signing and human sensory-accessibility cases remain blocked or untested. These results narrow follow-up work but do not close the owning production steps or S22.
- **Next procedure:** the original root ledger was merged into this file in redacted form (below) and removed on 2026-12-05. Use the November 3 ADB runbook with a matching deployment, capture only redacted evidence, reproduce the large-transfer threshold, and append exact outcomes here.

### 2026-11-04 user-run matrix (redacted import of root ledger)

- **Device:** Realme RMX3998, Android 16 (API 36), arm64-v8a.
- **Artifacts:**

  | Artifact | SHA-256 | Status |
  |---|---|---|
  | Debug host APK | `017fd6f8243acb8b0528e1f79e0ad2d93440c9f0eb0e4f96cafe56c8ce4a49b3` | MATCH (installed with `adb install -r`) |
  | Instrumentation APK | `97aea0a60204564f11312ff258626bb778d9b89f88fae35e1e58075626488d9e` | MISSING |
  | Unsigned release APK | `0f3e57ffe340a0099a43d5b674f3d6fd13ba903ff1f1e6683bc17bb643f016cb` | MISSING |

- **Matrix statuses:**
  - PASS: 01–03, 06–09, 11, 13–17, 19–21, 23–26, 28–30, 32–35, 37, 45, 49, 51–53, 55–57, 60.
  - BLOCKED (human): 04, 10, 12, 18, 43, 44, 46, 58, 59, 64–69.
  - FAIL/FINDING: 05 (fresh setup pre-populates default owner credentials).
  - PARTIAL: 27 (1 MiB passes; 3–7 MiB end in `RELAY_TRANSPORT_RESET`), 36 (no active-shares UI seen), 62 (throughput limited by resets at ≥3 MiB).
  - NOT TESTED: 22, 31, 42, 50, 54, 61, 70–72.
  - FAIL/UNSUPPORTED: 38 (no offline ServiceWorker).
  - NOT SUPPORTED: 39–41, 63.
  - UNSUPPORTED/GAP: 47, 48 (no vault UI seen; deployment provenance unknown).
- **Human-intervention categories:** destructive (PR-04, 10, 18); physical network switching (PR-42, 43, 67); relay operator (PR-46, 64–68); sensory accessibility (PR-58, 59); release signing (PR-01, 69).
- **Scenario records:**
  - **PR-52** (2026-11-04 19:37:34 +05:30): denying camera permission shows "QR SCAN FAILED / Camera permission is required…" with RETRY and DISMISS; the process does not die. Granting it opens the viewfinder; Back returns cleanly. PASS.
  - **PR-27/28/62** (19:48:30): the process survived the transfer (monitored 120 s). A 1,048,576 B file uploaded with matching SHA-256 `30e14955ebf1352266dc2ff8067e68104607e750abb9d3b36582b8af909fcb58`. 3 MiB and 7 MiB uploads over the Render-hosted relay ended in `RELAY_TRANSPORT_RESET` class=`SocketException`; the tunnel reconnected in 2.1 s.
  - **PR-36/47/48** (19:52:38): Android Settings shows USERS & ACCESS, OWNER CREDENTIALS, LOCAL WI-FI GUEST ACCESS, HARDWARE MEMORY MODE, RELAY GATEWAY ENDPOINT and APP FEATURE TOUR. The web console nav reached had no Device Settings, Active Public Shares or Encrypted Vault.
- **Redaction:** device serial, node ID, PID, host path, storage folder name, UI bounds, usernames and relay hostname removed 2026-12-05.
- **Status:** user-reported partial evidence; closes no step.

### 2026-12-05 — DEFERRED_TESTS: relay upload reset capture (S08 Day 1)
- **Why:** `RelayUploadResetReproTest` (5 cases: 3 MiB and 7 MiB single chunks, 7 × 1 MiB, a 20 ms/frame slow agent, and a 22 s agent stall) passes on the JVM relay. The relay framing and session handling do not reproduce `RELAY_TRANSPORT_RESET`, so the reset needs device-side evidence.
- **Procedure (manual, separate device):** install the same candidate APK, connect it through the Render relay, run `adb logcat -c`, then capture `adb logcat -v threadtime` while uploading 1 MiB, then 3 MiB, then 7 MiB files from the web console. Stop the capture 30 s after each `RELAY_TRANSPORT_RESET` or after success.
- **Evidence to send back (redacted):** for each size, the timestamps of the upload start, the last received binary frame, the last ping/pong or heartbeat, the `RELAY_TRANSPORT_RESET` line with its exception class and message, and the reconnect. Note any `StreamingUploadProxySession` or SAF write lines and how long they took, plus the browser's HTTP status for the failing chunk. Remove the device serial, node ID, usernames, relay hostname and file paths.
- **Update 2026-12-06 (check 1, JVM):** `app/src/test/.../RelayTunnelFloodTest.kt` runs the app's OkHttp tunnel settings and the real `StreamingUploadProxySession.handlePacket` inline against a fake relay flooding 7 MiB in 64 KiB packets. Fast (5 ms/packet), slow (150 ms/packet), 8 s and 14 s single stalls survive; 20 s and 40 s single stalls drop the tunnel with `SocketException: Broken pipe` (relay side: closed without close frame) while heartbeats keep arriving every ~5 s. A single frame-loop pause of roughly 15–20 s or more is enough to reproduce the device's exception class. The device must still show whether such a pause happens. Procedure for checks 2 (logcat through Render) and 4 (local relay over `adb reverse`): `session/20261205_161848/phone-checks.md`. Status remains DEFERRED_TESTS.

### 2026-12-07 — Device run: relay upload reset reproduced with the screen off (S08)
- **Setup:** vivo V2544, Android 16 (SDK 36), USB to the dev Mac (SDK adb 36.0.2), mobile data. Debug APK 1.18 built from HEAD 5aa539b9 (sha256 7fb8e2dd…f901), the same commit whose console (`index-D4jruRtx.js`) Render serves. The vendor log filter hid `Log.d`, so `log.tag.RelayDebug`/`log.tag.RelayTunnelClient` were set to D for the run and cleared afterwards. Redacted captures: `session/20261205_161848/device-20261207/`.
- **Screen on, app in foreground, through Render:** 1 MiB, 3 MiB (one 11 s stream) and 7 MiB (two streams) all PASS. No tunnel drop, heartbeats every 5.0 s, max GC pause 0.1 ms.
- **Screen off, app in background:**
  - First attempt: HTTP 409. This was a test artifact: an identical file was re-uploaded in the same session, and `VerifiedUploadStore.initialize` returned the completed record, then `receive` threw `UploadConflict`. The tunnel stayed up.
  - Second attempt, new file: FAIL with HTTP 502. Timeline:
    - The app wrote no log lines for about 23 s after the screen went off, including no heartbeats.
    - Then: `ERROR RELAY_CONNECTION cause[0]=java.net.SocketException at=SocketInputStream.socketRead0`, `RELAY_TRANSPORT_RESET class=SocketException`, and a reconnect 2 s later.
    - Chunk 0 (5 MiB) was fully received and forwarding began. Heartbeats stopped again after 14:12:59, and the browser got 502, which matches the relay's `NODE_DISCONNECTED` path in `unregisterAgent`.
    - During the silence: `isFrozen=false`, Doze inactive, `mWakefulness=Asleep`, system-wide `Wake Locks: size=0`, and no heartbeat for more than 84 s.
- **Interpretation (root-cause candidate, not yet verified by a fix):**
  - With the screen off, the host node holds no partial wake lock. `ServerService`/`RelayTunnelClient` acquire none; only the WebRTC/P2P paths do. The CPU therefore suspends, and the tunnel's heartbeats, pongs and frame loop stop.
  - The connection is dropped. On wake, the read fails with `SocketException` and in-flight relay requests return 502.
  - This matches check 1, where a frame-loop stall of 20 s or more dropped the tunnel with `SocketException`.
  - The 2026-11-03 failure is consistent with this but cannot be confirmed, because its screen state was not recorded.
- **Not run:** check 4 (local relay). Render passed with the screen on, so the comparison was not needed to classify this failure.
- **Status:** DEFERRED_TESTS. The upload reset is not fixed; re-test after a wake-lock fix with the screen off.

### 2026-12-07 (later) — Fix verified on device: wake lock + background-activity exemption (S08)
- **Change (uncommitted):**
  - `NodeWakeLock.kt` adds a partial wake lock with a 10 min timeout, refreshed every 15 s. It is held while charging and the tunnel is up or reconnecting, and on battery only while node work is in flight plus a 30 s grace period. Node work means local HTTP calls (app-level intercept) and relay upload streams; work tokens expire after 30 min.
  - `BackgroundAccessCardV2` shows a Home card while the node runs and the app is not exempt from battery optimization. It opens `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`; no new manifest permission.
  - Typed error screens: web console `uploadErrors.ts`, extended `classifyRequestFailure` and `ErrorStateV2`; native `AndroidErrorCatalog`, `RelayIssueCardV2`, and the error card now shows kind and guidance.
- **Wake lock alone: FAIL.** Same vivo V2544 / Android 16 phone, charging over USB, screen off.
  - The vendor background manager froze the app within seconds of screen-off, even with its foreground service running.
  - `dumpsys power` showed `NodeHostWakeLock DISABLED … mIsFrozen`, while AOSP `isFrozen=false`. There were no heartbeats for more than 70 s, then `RELAY_TRANSPORT_RESET class=SocketException`.
  - The 409 seen in this run was a re-upload of an already completed file, not part of the failure.
- **With the battery-optimization exemption** (first via adb for diagnosis, then removed and set by the owner through the new card):
  - Screen off for 70 s idle: heartbeats every 5 s, lock `ACQ … LONG`.
  - **7 MiB upload through Render with the screen off: PASS.** Both chunks were received and saved, with 0 tunnel resets, a max heartbeat gap of 5.0 s, `NODE_WAKE_LOCK held reason=charging backgroundExempt=true`, and `mWakefulness=Asleep`.
- **Simulated battery** (`dumpsys battery unplug`, still on the USB cable, then reset):
  - The first build churned the lock about every 2 s under console polling. The 30 s grace period fixed that: no churn on re-run.
  - The lock was released while idle, and heartbeats continued for 75 s.
  - This is not a true unplugged test; USB can prevent deep sleep.
- **Not yet verified:**
  - A real unplugged screen-off run.
  - Other OEMs.
  - The new web-console error screens over Render, which needs a deploy.
  - Check 4 (local relay).
- **Evidence:** `session/20261205_161848/device-20261207/fix*-charging-screenoff.*`, redacted.
- **Status:** the fix is verified on one device while charging. Keep the item open for an unplugged run and a second device.

- **Status:** DEFERRED_TESTS; not run.

## 2026-12-11 — DEFERRED_TESTS: push notifications (FCM)

- **Change:**
  - App: `firebase-messaging` (BoM 33.7.0, no Analytics) and a `PushMessagingService` (manifest). The check-in carries `fcmToken` only while notifications are allowed. There's a new "Cloud status" channel.
  - Backend: migration `0003_push.sql`. The API Worker stores or removes tokens. The admin Worker sends FCM HTTP v1 messages through a Web Crypto RS256 OAuth flow (`FCM_SERVICE_ACCOUNT`, FCM role only). The offline alert cron fires 10 min after the relay reports a node offline, at most once per outage and per 6 h, and can be switched off in Remote config. Dashboard: Phones has a Push column and Send test (step-up, audited).
- **Evidence so far:** 68 backend tests (JWT verified against the public key, token caching, retry, UNREGISTERED cleanup, alert timing and caps, token storage on check-in). App unit tests, including the payload with `fcmToken`. Migration applied and both Workers deployed on 12-11.
- **Update 12-11:** the owner created Firebase project `enablit-12b9b` and set `FCM_SERVICE_ACCOUNT` on the admin Worker. `app/google-services.json` was replaced, and the debug APK builds against sender `641815971040`.
- **Not run:** anything on a device (no phone connected). Tests P11–P13 in `FINAL_TEST_PLAN.md`.
- **Status:** DEFERRED_TESTS.

## 2026-12-11 — DEFERRED_TESTS: relay ↔ control backend link

- **Change:** the relay (`ControlPlaneLink.kt`) reports node online/offline to `POST /v1/relay/events` (batched every 10 s, bounded queue, retried with backoff) and polls `GET /v1/relay/blocklist` every 5 min, both HMAC-signed with `CONTROL_API_HMAC_SECRET`. Before proxying, blocked nodes get 403 `node_blocked`, blocked share links 410 `share_blocked`, and a remote-access pause 503 `remote_access_paused`; browser signaling to a blocked node is refused. Agents stay connected (no reconnect loops). Fails open: unset config, backend errors or a blocklist older than 30 min block nothing.
- **Evidence so far:** relay suite 74/74 including `ControlPlaneLinkTest` (7) and `ControlPlaneRelayIntegrationTest` (2); openssl-computed HMAC vectors verified by both the relay test and `backend/test/android-contract.test.ts`.
- **Not run:** live link; it needs the secret in the Render dashboard and a relay deploy. Test P8b in `FINAL_TEST_PLAN.md`.
- **Status:** DEFERRED_TESTS.

## 2026-12-11 — DEFERRED_TESTS: control backend check-in from the app

- **Change:** the app checks in with the Cloudflare control API (`ControlPlane.kt`): signed with the existing node key through the domain-separated `NodeIdentity.signControlCheckin` (`control-checkin-v1`), every 6 h via WorkManager (KEEP) and on node start (at most once per 10 min), only after local owner setup. Remote config drives a Home notice card and the relay kill switch (pause only on a confirmed `remote_access_enabled: false`; a pause lapses after 24 h without confirmation; errors never pause).
- **Evidence so far:** JVM tests `ControlCheckinProtocolTest` (6) and `ControlPolicyTest` (7) pass; a fixed openssl P-256 vector is verified by both the Kotlin test and `backend/test/android-contract.test.ts`, so the canonical text, body hash and DER signature agree byte for byte.
- **Not run:** a real check-in from a phone; `adb devices -l` returned no device on 12-11. Tests P8 and P10 in `FINAL_TEST_PLAN.md`.
- **Status:** DEFERRED_TESTS.

## 2026-12-11 (evening) — Device run: control backend, push, permissions and lifecycle (vivo V2544, Android 16)

- **Setup:** debug 1.18/code18 from `126f0957` (SHA-256 `fd06ca80…8e8e8`), `install -r` over the 12-07 build with the owner kept, USB power, mobile data. The owner used the phone during the run. Full table and redacted event log: `session/20261211_200556/`.
- **PASS:**
  - P8: `CONTROL_CHECKIN … status=200` on the first token and the first periodic run; the dashboard database lists the phone (code 18, SDK 36, notifications on); a node start within 10 min sent nothing.
  - P14 (send to everyone): the campaign reached the phone 3 s after sending, posted on the "Announcements" channel (seen in `dumpsys notification`).
  - A4 / B9 (permission path): with notifications denied, start is refused (`UI_NODE_START_BLOCKED notifications_disabled`) and opens the app's notification settings; no crash.
  - A7, B1, B2 (25 heartbeats over 125 s with the 60 s dataSync override; override deleted), B6 on vivo ("Autostart" copy; Open settings works).
  - S09/H4 truthful status through two real DNS outages: "Connection to the relay dropped" / Reconnecting until the tunnel connected.
- **PARTIAL:** P15 (a service alert arrived in 12 s with the app in the foreground; its "Cloud status" channel follows from the code path but was not observed, and the background case was not run), P11 (token stored; Send test not run), A5 (library 16 KiB-aligned and uncompressed; device uses 4 KiB pages), A6 (`bmgr` refuses backup; device transfer not tested), B12 (`am kill` and a recents swipe leave the node running; Stop from the notification not tested).
- **FAIL / defects:**
  - **D7 (A8):** the Diagnostics screen is not reachable from the V2 UI, and error messages tell users to "Open View logs", which does not exist.
  - **D8:** the app re-posts every old transfer notification from earlier runs (four "Upload: Completed", one "Upload: Interrupted") whenever the transfer list changes: at launch (20:06:18) and again at 20:35:25, after the owner had cleared them.
- **Not run:** P13. With notifications off the node cannot start, so only the 6 h periodic check-in can report it, and WorkManager did not run early when forced. Notifications were re-granted afterwards, so the next periodic run does not test P13. Consequence to note: after a user turns notifications off, the dashboard keeps showing Push: On and keeps sending for up to 6 h.
- **Observed, unexplained:** at 20:35:25 a 33 MiB upload record appeared in Transfers as "Waiting for sender" (0 B) with no upload, chunk or stream event in the node log. The owner was using the phone, so it may be theirs. Re-check with L3 (truthful recovery).
- **Also not run:** P10, P16, the single-phone "[Test]" send, instrumented tests (restarting the process would have stopped the owner's transfer), and everything listed under "Not run" in the session summary.
- **Status:** DEFERRED_TESTS. D7 and D8 are recorded for repair.
- **Follow-up fixes (same evening), device re-check pending (the phone disconnected before install):**
  - **D7:** Settings has a "Logs & diagnostics" card with VIEW LOGS, which opens the existing Diagnostics screen (Back returns to Settings). Error messages now say "Open Settings → View logs". `AndroidErrorCatalogTest` (6) passes with the new wording.
  - **D8:** on the first render in a process, saved transfer history is a baseline: only active transfers and outcomes from the last 15 min are posted. Outcomes that happen while notifications are off are not replayed when they are turned back on. `TransferNotificationPolicyTest` (4).
  - App unit tests 378/378, lint, debug APK (SHA-256 `4333c8c4…`) and test APK build. Re-check on the phone: A8 (open Settings → View logs, copy the report) and L5 (relaunch the app; no old "Upload: Completed" notifications).

## 2026-11-03 — live tester feedback repair retest remains open

- Consolidated execution instructions for the next ADB-capable agent are in [`ADB_DEVICE_EXECUTION_RUNBOOK.md`](ADB_DEVICE_EXECUTION_RUNBOOK.md). It binds the current artifact hashes to direct instrumentation commands, critical repair scenarios, the PR-01–PR-72 matrix, evidence rules and cleanup.
- The supplied [TESTER_FEEDBACK_LIVE](../../TESTER_FEEDBACK_LIVE.md) reports PR-27/28/62 large-upload/WebSocket-reset process death, PR-52 camera `SecurityException`, PR-36 missing manual share revocation, and PR-47/48 missing vault passkey controls. Those observations are preserved as the baseline failure; the repaired source has not been retested on the supplied phone.
- Local repair: relay WebSocket reader failures are contained as reconnectable transport errors; both document and QR camera actions request `CAMERA` at runtime before launch; active V2 Settings lists/revokes host-confirmed public shares; active V2 Settings configures/unlocks the existing versioned vault metadata contract with memory-only keys and explicit legacy/corrupt states.
- Current local candidate: `app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `017fd6f8243acb8b0528e1f79e0ad2d93440c9f0eb0e4f96cafe56c8ce4a49b3`; Android-test APK SHA-256 `97aea0a60204564f11312ff258626bb778d9b89f88fae35e1e58075626488d9e`; matching relay JAR SHA-256 `72c55825bd88b81a212813c34b367fb5ecb3212f22c6a916bdf72f656262f623`. Local browser **252/252**, app JVM **297**, relay **57**, lint, embedded parity and artifact verification pass. Release artifacts: unsigned APK `0f3e57ffe340a0099a43d5b674f3d6fd13ba903ff1f1e6683bc17bb643f016cb`, AAB `7cd7716aec4353acd6a8e82ac2390855951eccc0be4129c903e2325ba3817c72`.
- Target attempt after the repair: `adb devices -l` returned only `List of devices attached`; zero device tests executed. This is deferred verification, not a repair pass.
- Completion on the supplied Realme RMX3998 / Android 16 target: install the exact APK, clear/reinstall only with owner authorization if needed, deny `CAMERA`, tap Document Scanner and QR Scanner and confirm a recoverable permission message/no process death; grant `CAMERA` and confirm the scanner launches and cancellation returns safely. Upload/download `large_7mib_17b.bin` and a larger boundary file over the deployed matching relay while observing `logcat` for process death; interrupt/reconnect and verify host service remains alive, staged upload status is explicit, no duplicate/final partial publication occurs, and hashes match. Create a public share, open Settings → Active Public Shares in the authenticated V2 console, revoke it, and confirm the old link returns revoked/expired. Open Settings → Encrypted Vault, configure a passphrase on an empty disposable root, reload/unlock with the correct passphrase, reject a wrong passphrase, lock/logout and confirm the key is cleared; do not use legacy SecureVault data without a reviewed migration.
- Required evidence: phone model/Android/browser/network, exact APK and deployed relay/browser identities, permission denial/grant results, pre/post process PID or logcat crash evidence, transfer status/bytes/SHA-256 and cleanup, share revoke response/link result, vault metadata state/unlock/lock result. Record failures and later retests here; do not mark PR-27/28/36/47/48/52/62 or their owning engineering gates PASS from local checks.

## 2026-11-01 — user report through PR-20

- User reports PR-01–PR-20 passed except PR-15, PR-19 and PR-20; PR-12 and PR-16 were explicitly skipped and remain NOT TESTED. Environment/build details were not supplied with this report; this is user-reported manual evidence, not independent closure of the grouped engineering checks.
- PR-15: user requests separate persistent user IDs/passwords with Android management and assigned Viewer/Contributor/Manager roles. PR-19/20: Viewer display works; Contributor/Manager may both display Editor, with unclear capability distinctions. These three cases remain FAIL/OPEN pending repair/retest.
- Current target attempt: `adb devices -l` returned only the header. New native user-management UI/instrumentation and live browser-to-phone tests remain DEFERRED_TESTS until a target is available.
- Execution attempt: `./gradlew --no-daemon --console=plain :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.UsersInstrumentedTest` built both APKs, then failed with `DeviceException: No connected devices!`. Zero device tests executed. Completion: connect/unlock an Android target and authorize USB debugging; rerun this exact command, then execute updated PR-15/19/20 against matching installed APK/deployed browser assets. Include separate passwords, duplicate username denial, restart persistence, role downgrade/password reset/removal revocation, Manager-versus-Contributor file/share actions and same-tab invitation switching/reload. Record environment, source/artifact identity and actual results. PR-12/16 still need their separate manual checks.
- Verified local candidate for this retest: debug APK SHA-256 `bc1df44b139daf3eceed57c2ec1b95109d566a7225491f477974f4b79ed58103`, test APK `97aea0a60204564f11312ff258626bb778d9b89f88fae35e1e58075626488d9e`; full commands/source identity in [S08 evidence](S08_BROWSER_TRANSPORT.md). All 601 local browser/JVM tests pass; this does not execute the deferred native or live deployment checks.

Updated: 2026-10-29 (auth reliability follow-up; prior Android attempts preserved). Owner: production repair workflow. See [PROGRESS](PROGRESS.md), [S13 evidence](S13_INVITATIONS_LINKS.md) and [master plan](../PRODUCTION_REPAIR_PLAN.md).

## 2026-11-01 — human PR-08 owner username failure and repair

- Tester report: PR-01 through PR-07 of [PRODUCTION_TEST_RUNBOOK](PRODUCTION_TEST_RUNBOOK.md) completed successfully. PR-08 failed when starting the node and opening the web console: the browser asked for a username, but the Android setup flow had never asked the tester to choose one, so web authentication failed.
- Reproduction from source: active V2 `InitialStorageSetupSheetV2` collected only password/confirmation and called `onSetPassword("owner", password)`. The server's owner login correctly verifies the configured username, so the Android/browser setup contract was inconsistent.
- Repair: the active V2 setup now shows a Username field, validates 1–64 non-control characters, trims it and sends it to `NodeSecurity.establishLocalOwner`. The retained V2 onboarding path was aligned too. Added `InitialStorageSetupInstrumentedTest` to submit `alice` through the production Compose sheet and assert that exact username reaches the owner callback.
- Local verification: focused app JVM tests and Android-test compilation passed; full local gate passed browser **245/245**, app JVM **290/290**, relay **57/57**, APK/AAB builds, lint and artifact verification. The new instrumented test has not run on a device. Current debug APK SHA-256: `834a88ebe91a6e849f997fdc39475062b16f801e6c935057bec663fd42dbd8f8`.
- Retest steps: install this exact APK on a disposable/fresh setup, confirm the Android screen visibly asks for Username, enter a non-`owner` value such as `alice`, finish setup, start the node, and log in from the web console with `alice` plus the same password. Then try the wrong username and correct password; access must be denied. Record phone model, Android version, browser, exact APK hash and result. This manual retest remains open until executed.

## 2026-10-29 — login/logout and tunnel recovery: DEFERRED_TESTS

- Environment attempt: `adb devices -l` returned only the header; no target available. Local auth and tunnel/browser tests are not live failure provenance. The exact reported HTTP 500 needs a redacted response error code and correlated host/relay exception class; do not save passwords, session tokens or request bodies.
- Completion: install `app/build/outputs/apk/debug/app-debug.apk` from this checkpoint, update deployed relay/browser artifacts with operator authorization, and record APK/relay hashes. Create a 30-day invite, restart the host, then sign in, log out and sign in from a fresh browser with the same credentials. Repeat with OWNER/MANAGER single-use and EDITOR reusable invites; verify wrong/missing credentials deny, the consumed-link error is specific, and explicit ordinary login has the account role.
- Run a slow folder/file request during another browser's login; verify login/heartbeat/signaling remain responsive. Disconnect/reconnect the Android network during login and `/api/auth/me`: verify prompt gateway failure, accurate error copy, explicit retry recovery and no replayed invite mutation. Verify revoked tokens fail on retry and old logout tokens stay revoked. Include forced relay and direct/TURN paths and record actual statuses.
- If HTTP 500 persists, capture only failing path, status, stable redacted error code/exception class, deployed revision and timestamp; correlate the deployed relay and Android logs before attributing it to the repaired persistence/disconnect paths. No current live 500/504 success is claimed.

## 2026-10-26 — Phase 7 device-gate status

- `adb devices -l` returned only `List of devices attached`; no Android target was available for this Phase 7 checkpoint. No install, instrumentation, TalkBack, font-scale, lifecycle, SAF, QR, remote-connection or native transfer result is claimed for the current artifacts.
- The browser-side Phase 7 actual-entry regression passes **2/2** and the canonical installed-Chrome gate passes **237/237**. This is local browser evidence only and does not replace the deferred Android or live-network matrix.
- Completion when a target is available: install the exact current debug and Android-test APKs, grant `POST_NOTIFICATIONS` plus the API-36 `POST_NOTIFICATION` app-op, run `DiagnosticsInstrumentedTest`, `NodeIdentityInstrumentedTest`, `NativeTransfersInstrumentedTest`, `OfflineStorageInstrumentedTest` with a disposable SAF URI and `NativeFilesInstrumentedTest` with a disposable SAF URI; then repeat onboarding, host stop/restart, storage dismount/reconnect, QR/remote, direct/TURN/relay, interruption/recovery, TalkBack and 1.3 font-scale checks. Preserve exact counts, serial, artifact hashes and failures here before changing any deferred row.

## 2026-10-25 — Phase 5 device/provider checkpoint and Phase 6 route contract

- Target: ADB serial `10BF780Z660049J`, model `I2221`, Android 16/API 36, `arm64-v8a`; current user 0. Current debug APK SHA-256 was `62f11903cc02993568c3261dd48dd499595a11257a265afe5dd295a88598316f`; matching instrumentation APK SHA-256 was `78074675243157da2d562319b16cb46071c913765a4e0b574469a47eaa1c14b6`. The disposable SAF tree URI is intentionally omitted.
- The exact current debug/test APKs were installed. Notification permission and the API-36 `POST_NOTIFICATION` app-op were provisioned before instrumentation.
- Direct instrumentation results: `DiagnosticsInstrumentedTest` **2/2 PASS**; `NodeIdentityInstrumentedTest` **1/1 PASS**; `NativeTransfersInstrumentedTest` **1/1 PASS**; `OfflineStorageInstrumentedTest` with `s05_tree_uri` **1/1 PASS**; `NativeFilesInstrumentedTest` with `s11_tree_uri` **1/1 PASS**. The provider tests exercised real SAF bytes, Unicode/empty files, isolated staging/abort cleanup, Compose browse/create/navigation/rename/delete/cancel and provider-denial rendering.
- The `NativeFilesInstrumentedTest` initially exposed stale assertions against old labels (`New folder`, `This folder is empty.`, `Up`, `Delete permanently`). Those assertions were aligned with the current production UI (`New Folder`, `This folder is empty`, `Back`, and the current confirmation action) and the test then passed. This correction is committed as `54f2af18`.
- Manual device smoke: fresh owner setup completed with the disposable folder already granted; Dashboard showed `OFFLINE` before start, transitioned through `CONNECTING` to `CONNECTED` after `START YOUR CLOUD`, and returned to `OFFLINE` after stop. Files opened, displayed the root and confirmed empty `SecureVault`, exposed `New Folder` with `Upload a file`/`Refresh files` content descriptions, and nested-folder hardware back returned to the root. A 1.3 font-scale launch check completed without a crash and the setting was restored to `1.0`. TalkBack was not enabled on this target, so audio navigation remains unexecuted.
- These are focused target results, not full production acceptance. S05-D01 and S11-D01 now have real-provider focused PASS evidence but their broader provider/matrix groups remain `DEFERRED_TESTS`; S05-D02, S11-D02, S12-D02 and the live browser-to-phone/native transport matrices remain open. The prior S12 notification failure is preserved; the focused rerun now passes after the projection repair.
- Phase 6 browser route contract: retained visible `Shared with Me`, `Recent`, `Favorites` and `Bin / Trash` entries now land on explicit unavailable screens instead of silently showing My Files. The route-coverage test passes **1/1**; the installed-Chrome suite passes **235/235**. This is truthful containment, not a permanent feature removal.

## 2026-10-20 — exact Phase 2 package built; target unavailable for revalidation

- The active V2 Phase 2 source and embedded assets were rebuilt from the current working tree. The focused installed-Chrome Phase 2/controller/UI command passed **58/58**; UI typechecks, embedded packaging, forced debug/test/release/AAB/relay artifact rebuild, lint, `python3 scripts/verify_artifacts.py` and `git diff --check` passed.
- The remaining native notification repair was narrowed to grouped-notification ordering: `UploadNotificationManager.kt` now cancels the active group summary before posting terminal children. This is a targeted hypothesis based on the prior API-36 observation; it is **not device-verified** and does not replace the earlier failed native result.
- The exact rebuilt local artifacts are: debug APK `d949f159e2d4746d31f50a34d9d5056e9471920d6b208ee8b2b8f5ae34546807`, Android-test APK `853422968ca89b48adad16ad03c2b03c45efb013adae015d61592333ad2d8162`, unsigned release APK `283f3a1dace4665dff7ba0990c7d97eba8b8c21e2fdda3aa8450a0c53897e917`, AAB `af3b809bd20071802acd9e826756d2cd4dfdb5ea503b100817bf5d37e663fe5c`, and relay JAR `a9b1604ce6046908af0fa4caaccd8a8e4d3189dc3c991313309d9986248e0a8c`.
- Revalidation could not start: `adb devices -l` returned only `List of devices attached`; the prior serial `10BF780Z660049J` is no longer connected. Consequently no APK install, permission provisioning or instrumentation result exists for these exact artifacts. S12-D01 remains **FAIL/OPEN** and Phase 2 device/live-network acceptance remains **NOT RUN**.
- Completion procedure when a disposable target is available: install both exact APKs; grant `POST_NOTIFICATIONS` and `POST_NOTIFICATION` app-op; independently run `DiagnosticsInstrumentedTest`, `NodeIdentityInstrumentedTest` and `NativeTransfersInstrumentedTest`; preserve executed counts and any notification evidence; then continue SAF and browser-to-phone direct/relay/retry/offline checks.

## 2026-10-19 — current V2 repair verification limits

- Current-entry console/public-share browser API-boundary regressions and neighboring suites pass locally (219/219); UI/test typechecks and embedded resource build pass. See [current evidence](../../session/20261004_025831/ui_repair_evidence.md). These do **not** close S08-D01, S13-D01/D02/D03, S22-D01–D05 or any previous unchecked row.
- A disposable `I2221`/Android 16 API 36 target was attached for a current native gate. `DiagnosticsInstrumentedTest` ran directly and passed 2/2. `NativeTransfersInstrumentedTest` ran directly and failed 1/1; the shared tracker reached `CANCELLED`, but the terminal notification was absent. The failure and stale-render diagnosis are recorded under S12-D01 below. No SAF/provider, real browser-to-phone, direct/TURN/deployed-relay or accessibility scenario was completed. Device/live-network result: **FAIL/OPEN**, not PASS.
- Current debug/test APKs were rebuilt and installed for the target. The Gradle connected task was also attempted but failed before test execution because the fresh target install did not have notification permission; the direct runner was used after explicitly granting `POST_NOTIFICATIONS` and the API-36 `POST_NOTIFICATION` app-op. After the native source change, the full local app/relay build, rerun JVM tests, lint, regenerated APK/AAB/JAR artifacts, `python3 scripts/verify_artifacts.py` and `git diff --check` passed; target revalidation remains open.
- The target disconnected before the `UploadNotificationManager` stale-render mitigation could be revalidated. On reconnect, confirm package/activity with the exact serial, rerun the direct instrumentation commands, then execute the S08-D01 transport/operation/hash/role/revocation matrix and the S13/S22 procedures below against those exact artifacts. Full WebRTC/controller integration and Android-state acceptance remain open; a device attachment alone cannot close these code gaps.

## 2026-10-19 — disposable Android target execution

- Target: ADB serial `10BF780Z660049J`, model `I2221`, Android 16/API 36, `arm64-v8a`; current user 0. The device was awake and the package/activity were verified after install as `com.pratham.cloudstorage/.MainActivity`.
- Current debug APK and instrumentation APK were rebuilt from the working tree and installed with `adb install -r`. `POST_NOTIFICATIONS` was granted with `pm grant`; API 36 also required `cmd appops set com.pratham.cloudstorage POST_NOTIFICATION allow` because the package manager grant alone reported the app-op as `ignore`.
- `DiagnosticsInstrumentedTest` was run directly with:

  ```bash
  adb -s 10BF780Z660049J shell am instrument -w -r \
    -e class com.pratham.cloudstorage.DiagnosticsInstrumentedTest \
    com.pratham.cloudstorage.test/androidx.test.runner.AndroidJUnitRunner
  ```

  Result: **PASS**, 2 tests, 0 failures/errors/skips.
- The Gradle attempt below installed a fresh target but did not provision notifications before the test. It failed at the test precondition (`Enable notifications for the disposable host install`), so it is not a behavioral result. The direct runner was used after explicit permission/app-op provisioning.

  ```bash
  ./gradlew :app:connectedDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.NativeTransfersInstrumentedTest \
    --console=plain
  ```

- `NativeTransfersInstrumentedTest` was then run directly. Result: **FAIL**, 1 test, 1 failure. The UI assertion reached the cancellation acknowledgement and the shared snapshot was:

  ```text
  status=CANCELLED, bytesTransferred=100, totalBytes=100
  ```

  The expected terminal notification was absent from `NotificationManager.activeNotifications` (`observed=[]`). Logcat showed the terminal notification being enqueued and then immediately cancelled by a stale empty sampled snapshot. This identifies a renderer ordering race rather than a missing tracker terminal state.
- Applied repair: `UploadNotificationManager.kt` now uses `transformLatest` to cancel delayed progress renders when a newer snapshot arrives and emit terminal transitions immediately. The diagnostic assertion in `NativeTransfersInstrumentedTest.kt` preserves the snapshot/notification evidence on future failures. Local app JVM tests, Android-test compilation and `git diff --check` pass after the change; the device disconnected before target revalidation.
- Remaining completion steps: reconnect the target; rebuild/install the current APK/test APK; provision notification permission/app-op; rerun the direct native test and diagnostics test; then execute the remaining S02–S12, SAF/provider and S08 live transport matrices. Do not mark S12-D01 or any owning step DONE from this partial run.

## Start with your manual phone test

1. Follow [Manual APK test — phone to laptop](APK_VERIFICATION_S02_S03.md): install `app-debug.apk` normally, establish the owner on the phone, choose a test folder, start the node, send its link to the laptop and download a test file.
2. Follow [Manual S04 sharing test](APK_VERIFICATION_S04.md): create a file/folder link in the laptop's owner console, open it as a recipient, and test password protection and revoke.
3. Follow [Manual S05 offline test](APK_VERIFICATION_S05.md) with the current matching S05 artifacts/endpoints: saved bytes/reload/replay, identity isolation, source review/conflict and cancellation/recovery.
4. Send the short result forms from those guides. Record **PASS**, **FAIL** or **NOT TESTED** for each action, including actual errors and device/build details. No ADB, USB debugging, terminal or test APK is required for these manual actions.

The hosted relay/browser must be compatible with the APK. Earlier laptop probes observed an older deployment without `agent_challenge`; the supplied phone report is newer evidence and shows the current configured endpoint completing the health request, WebSocket challenge and authenticated connection on retry. This resolves the original startup diagnosis for that run, but does not replace the full target stream matrix or prove every deployed artifact identity.

**Manual results:** the supplied diagnostics report was captured from APK 1.13 on a realme RMX3998/Android 16 over validated metered cellular data. It records a first-attempt timeout followed by successful health, challenge and authenticated connection on retry; this is partial startup evidence, not a completed S02/S07 acceptance run. Use [in-app diagnostics capture](APK_DIAGNOSTICS.md) with APK 1.14 for any retest. The unchecked rows below are full production-verification groups; a manual pass contributes only its observed subcases. The phone's role invite, an owner login and a scoped public file link are separate results. In particular, signing in as OWNER after a failed Viewer invite does not prove VIEWER redemption (its browser integration remains S13).

| Manual observation | Contributes evidence to | Initial result |
| --- | --- | --- |
| Fresh local setup and successful owner login | S03-D01/D02 | NOT TESTED |
| Laptop listing and readable downloads from the installed phone | S02-D02; S04-D01 | NOT TESTED |
| Actual invited role and visible permission limits | S03-D02; S04-D01, with S13 invite-UI dependency | NOT TESTED |
| Logout isolation, same node address/access after stop/start or reboot | S03-D02; S02-D03 | NOT TESTED |
| File/folder scope, password denial/unlock, revoke and actual expiry | S04-D02 | NOT TESTED |
| Optional public new-file upload and permission/size/overwrite denial | S04-D02 | NOT TESTED |
| Optional confirmed owner reset and recovery on a disposable install | S03-D02 | NOT TESTED |
| Actual offline byte/reload/replay/identity/review/cancel/reselection behavior | S05-D01/D02, only observed subcases | NOT TESTED |

## Standing rule (user direction, 2026-10-05)

When verification cannot run because no Android device/emulator is connected, append the test, exact failed command/output, prerequisites, execution steps, expected results and evidence requirements here. Preserve previous attempts. Continue authorized implementation work (S03 was authorized on 2026-10-05; S04 was explicitly authorized on 2026-10-07 after the S03 local checkpoint); **a deferred test is not a pass and its owning step is not DONE**. Actual assertion/code/build failures still require repair. All entries must pass before final production approval.

**Full engineering completion:** [S02/S03 engineering procedure](APK_ENGINEERING_S02_S03.md) retains artifact/signature identity, instrumented tests, clean/legacy setup, role/session/media reset/expiry/restart/race, signed reconnect/rotation, adversarial harness prerequisites and release TLS/log checks. [S04 engineering procedure](APK_ENGINEERING_S04.md) retains every route/role/SAF/private/archive/upload/root/revocation boundary, forced native P2P without fallback and full protected-share acceptance. These are separate from the manual guides, not removed requirements.

Historical S04 artifact hashes/source/local checks: [S04 evidence](../../session/20261004_025831/s04_evidence.md). Current S05 artifacts/source/local checks: [S05 evidence](../../session/20261004_025831/s05_evidence.md). The manual-guide follow-up itself did not rebuild the APK or execute a phone scenario; the subsequent S05 implementation did rebuild matching artifacts and execute local browser tests, never native/manual tests.

**Latest target availability/check attempts (2026-10-10T05:02:55+0530):** Android CLI inspection found working `/opt/homebrew/bin/adb` 35.0.2-12147458 and SDK emulator 37.1.11.0 with Apple Hypervisor Framework acceleration. `adb start-server; adb devices -l` reported only `List of devices attached`; the SDK has no `system-images/`, `$HOME/.android/avd/` is empty, `emulator -list-avds` is empty, and neither `sdkmanager` nor `avdmanager` is installed/on PATH. `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.DiagnosticsInstrumentedTest --console=plain` therefore remains `com.android.builder.testing.api.DeviceException: No connected devices!`; zero instrumentation tests executed. Installed SDK platforms are android-33/34/35/36 and build-tools 34.0.0/35.0.0/35.0.1/36.0.0/36.1.0, but a platform is not an emulator system image. No instrumentation or manual Android scenario executed. Local app/relay/browser checks and builds/signatures do not change this ledger's unchecked rows.
**Recheck after request to run all deferred tests (2026-10-10T05:23:40+0530):** no state was changed. `adb start-server; adb devices -l` still lists no target; SDK emulator `37.1.11.0` is present but `emulator -list-avds` is empty, `system-images/` is missing, and `sdkmanager`/`avdmanager` remain unavailable. All Android instrumentation, SAF, lifecycle, native WebRTC, clipboard/file-picker and manual phone tests remain blocked/not run. The approved no-download/no-AVD constraint is still respected.

Grouped statuses: **DEVICE-BLOCKED** = command attempted and failed for missing target; **DEFERRED_TESTS** = user-authorized target verification intentionally postponed; **NOT RUN** = required scenario not fully executed; **PASS** = entire group executed with evidence; **FAIL** = observed behavioral defect (record and repair). Manual **NOT TESTED** means an individual action was not executed. Preserve partial evidence without checking off the full group.

## Setup and evidence

Use normal phone/browser setup in the manual guides. For engineering execution, use section 1–2 of [S02/S03 engineering setup](APK_ENGINEERING_S02_S03.md) and [S04 engineering setup](APK_ENGINEERING_S04.md). Those documents retain exact commands, local relay/UI setup, artifact identity, cleanup and expected outcomes for every subcase. Keystore rotation, uninstall/clear-data, corrupt-storage and reset cases need disposable installations; never use an identity/files you need to keep.

Record phone model/Android version, browser/version, APK/build, storage provider/location, network, time and expected versus actual behavior. Engineering evidence also records source/signature/bundle/relay identities, actual statuses/byte hashes and executed/non-skipped counts. Use harmless files/accounts and redact passwords, tokens, full invite/share/download URLs and private data. A file-access pass does not establish cryptographic identity, native P2P, all providers or exact-byte integrity unless those checks were actually performed.

## S02 checklist — agent identity / C1-03 and C1-14

Historical local evidence: 6 agent-registration JVM integration tests, 16 S01 relay tests, Android debug compile/unit/build/lint, test-APK compilation and 4 Chrome tests passed. These do not establish the following target behaviors. S02 is **DEFERRED_TESTS**, not DONE.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S02-D01 | Real Keystore persistence and explicit rotation | DEVICE-BLOCKED |
| [ ] | S02-D02 | Android client ↔ relay signed handshake and usable authenticated API | NOT RUN |
| [ ] | S02-D03 | Process/device/relay restart and reconnect with stable identity | NOT RUN |
| [ ] | S02-D04 | Upgrade from legacy share code, identity loss and rotation recovery | NOT RUN |
| [ ] | S02-D05 | Wrong-key/replay/connection-replacement and stream ownership on target | NOT RUN |
| [ ] | S02-D06 | Release transport enforcement and secret-free logs | NOT RUN |

### S02-D01 — Keystore instrumentation

**Recorded attempt (2026-10-05):** `./gradlew :app:connectedDebugAndroidTest --console=plain` failed with `com.android.builder.testing.api.DeviceException: No connected devices!`. `adb devices -l` empty; `emulator -list-avds` empty. Test APK compiled successfully.

**Repeated attempt (2026-10-07, final S04 source set):** same command and exact missing-device failure; source-set `4dc471ce07c7f54f0a3efba93df35c6a4a97432dd9a1cf6c0836b946e1b80c83`, debug APK SHA-256 `68ee595b17c3444d08f24df50bc8501cde7fd187cc189f9cd9577d30d610edd3`. Instrumentation APK compiled/signed, but executed tests: **none**. No earlier failure or deferred scenario is erased.

**What remains:** run the actual Android key-storage test on a disposable target; repeated key loads must preserve identity and explicit rotation must change it. Capture executed/non-skipped results. This intentionally changes the address and is not part of normal manual sharing. Exact commands/results: [engineering section 5](APK_ENGINEERING_S02_S03.md#5-s02-d01--keystore-instrumentation-from-apk).

### S02-D02 — Real signed handshake

**Manual contribution:** installed phone starts, laptop owner login/listing/download work. **Engineering completion:** confirm actual signed challenge authentication, key non-exportability, authorized API/node scope and exact upload/download bytes; a Connected label or JVM signing test is insufficient. [Engineering section 6](APK_ENGINEERING_S02_S03.md#6-s02-d02d03--real-signed-handshake-and-stable-reconnect).

### S02-D03 — Stable restart/reconnect

**Manual contribution:** same Share code and usable files after phone stop/start or an actual reboot. **Engineering completion:** also exercise process/network/relay restart, connection replacement, interrupted-request failures and recovery with timing/actual API evidence. Force-stopped apps require explicit launch. [Engineering section 6](APK_ENGINEERING_S02_S03.md#6-s02-d02d03--real-signed-handshake-and-stable-reconnect).

### S02-D04 — Migration/rotation/recovery

**What remains:** upgrade a disposable legacy installation with matching signing identity; confirm local owner migration, files/bytes preserved, old address no longer routes, and new key-derived address/links agree. Separately test explicit rotation and key-loss recovery; key-load failure must be visible, not silently overwrite identity. Any old-key retirement claim needs separate adversarial evidence; no complete migration/retirement driver is recorded. [Engineering section 7](APK_ENGINEERING_S02_S03.md#7-s02-d04--upgrade-key-loss-and-rotation-recovery).

### S02-D05 — Adversarial/stream parity

**What remains:** use another test agent against the running phone to try wrong-key impersonation, replay and forged responses/stream frames, including connection replacement and cleanup. Owner requests must remain legitimate; forged status/bytes/completion must not reach the client. The complete running-target stream driver is **not yet present**; adapt/preserve the retained `AgentRegistrationTest`/`AgentTestSupport` fixture before executing. [Engineering section 8](APK_ENGINEERING_S02_S03.md#8-s02-d05--wrong-keyreplayinjection-tests-against-the-apk) retains baseline commands, exact scenarios and evidence. Do not hide observed failures under S07.

### S02-D06 — Release network and logs

**What remains:** test a correctly signed release variant against valid/invalid HTTPS and disallowed remote HTTP/custom endpoints; inspect runtime phone/relay/browser logging during auth, transfer, reset/reconnect/rotation and failure cases. No credential/key/payload/file-byte markers may appear. Missing test-signed release or certificate endpoints leaves those cases unexecuted; the current release APK is unsigned. [Engineering section 9](APK_ENGINEERING_S02_S03.md#9-s02-d06--release-transport-and-secret-free-logging).

## S03 checklist — local owner and session lifecycle / C1-04 and C1-05

Local production JVM authority/HTTP lifecycle regressions, 12 browser checks and debug/release build/lint/test-APK compilation passed at the S03 checkpoint (see PROGRESS); later combined counts are in S04 evidence. The following groups remain **NOT RUN**, with no user manual results yet; S03 is DEFERRED_TESTS, not production approval. Full completion requires every subcase in the [engineering procedure](APK_ENGINEERING_S02_S03.md).

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S03-D01 | Fresh install requires local owner setup and rejects remote signup | NOT RUN |
| [ ] | S03-D02 | Login, logout, role session, expiry and reset revocation across restart | NOT RUN |

### S03-D01 — Fresh owner setup and remote signup denial

**Manual contribution:** a genuinely fresh install requires owner setup on the phone; short/blank new passwords fail, valid local setup permits node start and owner login. **Engineering completion:** verify actual listener/registration/start-intent gates before setup, remote signup 403 `LOCAL_OWNER_SETUP_REQUIRED`, anonymous API denial and invalid input behavior. An existing configured install cannot prove first-run gating. [Engineering section 3](APK_ENGINEERING_S02_S03.md#3-s03-d01--fresh-local-owner-gate).

### S03-D02 — Session lifecycle, reset and restart

**Manual contribution:** wrong/correct login, actual invited roles if redemption works, independent logout, stop/start/reboot, optional reset cancellation/replacement and recovery. **Engineering completion:** all malformed/cross-node auth, role-preserving token verify, media-capability revocation, concurrent single-use redemption, actual 24-hour session/invite expiry, boot/process/relay recovery, old-state migration, delayed-start races and auth-storage failure/recovery. The UI's older inactivity wording is not evidence; sessions have a 24-hour absolute lifetime. Ordinary stop preserves unexpired sessions/invites but clears in-memory previews; reset/replacement revokes all. [Engineering section 4](APK_ENGINEERING_S02_S03.md#4-s03-d02--sessions-roles-expiry-reset-and-restart) retains every action and tooling prerequisite. Missing fault-injection tooling is still open.

## S04 checklist — local implementation complete; device verification deferred

S04 local route/share/forwarding implementation and available production regressions/build/browser/asset checks pass; exact evidence is linked above. S04 is **DEFERRED_TESTS**, not DONE. Execute all actual target boundaries using disposable SAF folders and the exact installed APK plus matching browser/relay. Only target absence is deferred; an observed implementation/assertion defect requires repair. Preserve S02/S03 verification independently.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S04-D01 | Complete role/route/path matrix on SAF over HTTP relay and P2P forwarding | NOT RUN |
| [ ] | S04-D02 | Public-share password/expiry/revoke and sibling/traversal boundaries on target | NOT RUN |

### S04-D01 — SAF and transport authorization

**Manual contribution:** installed phone listings/downloads and actually obtained roles/visible permissions. **Engineering completion:** every [matrix](S04_AUTHORIZATION_MATRIX.md) route/method/role over real SAF and separately forced HTTP/P2P, anonymous/invalid/expired/revoked/forged authority, canonical/sibling/traversal/Unicode/URI selectors, nested private/internal/guest scopes, recursive ZIP/TAR, source/destination/batch/upload/control ownership, scoped search/events, and mid-I/O root/grant/session loss with byte/storage effects. Use authoritative opaque profile IDs, never display names; preserve legacy private data. Required target/providers/peer network are still unexecuted. Full steps: [S04 engineering sections 1–4 and 6](APK_ENGINEERING_S04.md), including the actual-hook fixture and no-fallback requirement.

### S04-D02 — Protected public shares

**Manual contribution:** file/folder scope, correct download contents, protected blank/missing/wrong/right passwords, optional throttle/grant/link expiry, explicit revoke and optional new-file upload/overwrite/size denial from the [manual S04 guide](APK_VERIFICATION_S04.md). **Engineering completion:** also root/file/folder READ_ONLY/READ_WRITE scope, crafted sibling/traversal/private/internal inputs, exact hashes/grant selectors, global-owner-token isolation, mid-I/O revoke/reset/root/provider failure and staging cleanup, full rate/capacity/lifetime and management-error/root-routing behavior. No folder-archive backend is promised here; that completion remains S13. Actual provider/client execution remains unexecuted. Full steps: [S04 engineering sections 1–2 and 5–6](APK_ENGINEERING_S04.md).

## Append manual results here

No manual attempt has been reported yet. Copy this block for each actual test session; keep both failures and subsequent retests.

```text
Timestamp / phone model / Android / browser version:
APK filename / build date / developer-confirmed identity:
Storage location/provider / same or different networks:
Action tested / relevant ledger group:
Expected behavior:
Actual behavior / PASS, FAIL or NOT TESTED:
Comparison performed: visual/text/size, or exact hash (state which):
Redacted error/screenshot reference:
Remaining subcases / next action:
```

Do not change a grouped row to PASS until its full engineering acceptance is also evidenced. An actual defect is recorded and assigned to its owning repair step; missing service/tooling is reported explicitly, not hidden by the device-deferral exception. S02–S07 remain DEFERRED_TESTS with target checks open. Stop the phone node/revoke disposable links after a completed manual test; engineering-server/port-forwarding cleanup remains in the engineering guides.

## S05 checklist — durable offline operations / C1-08

Local production/browser/transport checks and final current-source evidence are recorded separately in [S05 evidence](../../session/20261004_025831/s05_evidence.md). A new actual SAF instrumented test compiles; no target test or manual S05 result has executed yet. Follow [S05 phone/laptop and engineering procedures](APK_VERIFICATION_S05.md), retaining earlier groups independently.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S05-D01 | Actual SAF staged/final bytes, exact names, empty/concurrent uploads and abort cleanup on supported providers | DEFERRED_TESTS |
| [ ] | S05-D02 | Installed Android/relay/browser and forwarded P2P queue/resume identity, interruption, conflicts, cancellation, provider/root/session/full-disk failure and recovery | NOT RUN |

### S05-D01 — Provider instrumentation

**Recorded attempts (2026-10-08):** after the 01:18 local build, selected-class instrumentation failed for no device. Repeated after the final S05 build at the 01:40 checkpoint:

```bash
"$HOME/Library/Android/sdk/platform-tools/adb" devices -l
"$HOME/Library/Android/sdk/emulator/emulator" -list-avds
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.OfflineStorageInstrumentedTest \
  --console=plain
```

Device listing printed only `List of devices attached`; AVD list empty. Gradle failed `com.android.builder.testing.api.DeviceException: No connected devices!`, `BUILD FAILED in 12s`. **Zero native tests executed**, no skipped/passing provider result. Source digest `ec6891aa1761935d065ace7650502729814bb7c86dfc2544fa76c8783c5d6c63`; debug host SHA-256 `ecaef10b294b7aa7ee84f9c5ece0d9cc59128c719d39de633351c6779acc37de`, test APK SHA-256 `4ac4dd381bbfe38973cc8bf5b6c88ed94a8e5bc989a493b170733e62058da7d9` (both v2 signatures verified).

Missing prerequisites: connected disposable Android target and explicitly granted disposable SAF tree; no URI argument was supplied for this target-availability attempt. To complete: connect/authorize the target, select/grant that tree in the canonical host, set `SAF_TREE_URI` locally and run the exact class **plus `s05_tree_uri` argument** from [S05 engineering D01](APK_VERIFICATION_S05.md#s05-d01--actual-saf-provider-instrumentation). Require one executed passing, non-skipped test per supported provider and verified test-owned-directory cleanup. Record actual OS/provider/build/commands/results; missing/ungranted tree fails rather than skipping or touching an unrelated directory. Never publish the tree URI. Later results must be appended, preserving both missing-device attempts.

**Focused target result (2026-10-25):** on `10BF780Z660049J` / `I2221` / Android 16/API 36, the exact direct runner with a disposable persisted SAF tree and `s05_tree_uri` passed **1/1**. It verified exact provider bytes, empty and Unicode names, independent same-name staging, commit/abort behavior and test-owned-folder cleanup. The supported-provider matrix, interruption/full-disk/revocation cases and S05-D02 native/relay/browser flow remain open, so the grouped row is `DEFERRED_TESTS`, not DONE. The URI is intentionally not recorded.

### S05-D02 — Native end-to-end boundaries

**NOT RUN**, no target/browser manual results. Execute every [S05 engineering D02](APK_VERIFICATION_S05.md#s05-d02--native-relayp2p-interruption-and-authority-loss) subcase on the exact matching artifact/endpoints/providers. Include real 7 MiB + 17 byte and <=25 MiB upload/download hashes, empty/nested/Unicode names; original node/session/root/source/transformation identity changes; interrupted/lost/ambiguous receipts; two tabs; stale cancellation/discard callbacks; changed source/occupied destination; quota/eviction/reselection/legacy; actual SAF revoked/full/failing provider cleanup. HTTP replay and separately forced actual native P2P forwarding are distinct evidence. Legacy resumable chunks without final proof remain unconfirmed; S06 finalization is not waived or reported complete.

Record exact APK/source/build/OS/browser/provider/network identities, expected versus actual statuses/bytes/cleanup and each executed/unexecuted subcase. Only absent-target execution is eligible for deferral; behavioral/assertion/access/tooling failures are blockers requiring repair or prerequisites.

## S06 checklist — versioned verified uploads / C1-09

The local v1 contract, browser/native callers and provider recovery checks are documented in [S06 upload contract](S06_UPLOAD_CONTRACT.md) and the exact [S06 engineering APK procedure](APK_ENGINEERING_S06.md). The following target checks are required before S06 can close; local JVM/browser/build evidence does not establish SAF/provider or native WebRTC behavior.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S06-D01 | Real SAF v1 init/chunk/status/complete/cancel over empty, root, Unicode, folder, chunk-boundary, collision, full-disk, revoked-root and process-restart cases | DEVICE-BLOCKED |
| [ ] | S06-D02 | Native RemoteNodeClient v1 upload over authenticated WebRTC/DataChannel with exact hashes, response acknowledgements, interruption/recovery and no false completion | NOT RUN |

### S06-D01/D02 — Target availability attempt

**Recorded attempt (2026-10-09):** after the S06 embedded asset/build checkpoint, target availability and the full connected instrumentation command were attempted:

```bash
adb devices -l
emulator -list-avds
./gradlew :app:connectedDebugAndroidTest --console=plain
```

`adb devices -l` printed only `List of devices attached`; `emulator -list-avds` returned `zsh: command not found: emulator`; Gradle completed compilation/package preparation but failed `com.android.builder.testing.api.DeviceException: No connected devices!`, `BUILD FAILED in 31s`. Zero native tests executed. This is a device prerequisite block, not a pass. The current debug/test artifacts were built by the preceding full command; exact hashes and source/artifact parity are in the current session checkpoint and must be refreshed on the next target attempt.

Missing prerequisites: connected disposable Android target, available emulator binary/AVD or physical phone, and a granted disposable SAF tree. To complete, install the matching debug APK/test APK, grant the tree, execute the v1 route/provider matrix and native DataChannel upload procedure from [APK_ENGINEERING_S06.md](APK_ENGINEERING_S06.md), and record OS/provider/browser/network, exact source/APK/relay identities, final byte hashes, statuses, cleanup and every negative/recovery result. Do not skip collision, process-death or uncertain-publication cases.

## S07 checklist — stream integrity and bounded memory / C1-10/C1-11

The local stream contract and target procedure are documented in [S07 stream contract](S07_STREAM_CONTRACT.md) and [S07 engineering APK procedure](APK_ENGINEERING_S07.md). S07 target evidence is separate from S06 upload proof; local relay/browser/JVM checks do not establish Android WebRTC, SAF, OS disconnect or slow-consumer behavior.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S07-D01 | Immediate/delayed/empty/large/concurrent streams, exact hashes, sequence/length/error/disconnect handling and bounded receiver memory | DEFERRED_TESTS |
| [ ] | S07-D02 | Slow consumer, abrupt DataChannel/relay disconnect, cancellation, cleanup and unsupported-size failure on matching APK/relay/browser | DEFERRED_TESTS |

No S07 stream-matrix device attempt has been executed. Required prerequisites are a matching deployed relay, the `1.14` debug APK/test APK, a disposable SAF tree, and a device/browser pair. The phone report confirms only the startup/retry handshake; do not mark a partial stream, timeout fallback or UI completion as PASS. Record exact bytes/hash/status/error/cleanup for every subcase.

## Append future device-blocked tests here

### S13-D01 — Deep links, QR validation and intent recreation

**Status: DEVICE-BLOCKED.** Attempted after S13 local APK 1.17/code17 gate at `2026-10-12T05:01:00+0530`:

```bash
adb devices -l
/Users/prathampandey/Library/Android/sdk/emulator/emulator -list-avds
./gradlew :app:connectedDebugAndroidTest --console=plain
```

ADB printed only `List of devices attached`; the AVD list was empty. Gradle failed with `com.android.builder.testing.api.DeviceException: No connected devices!`; zero instrumentation cases executed. No emulator/system image download, AVD creation or SDK mutation was performed.

**Completion steps:** connect a disposable API 26+ phone/emulator; install the matching 1.17 debug APK and test APK; issue fresh custom-scheme and verified HTTPS `/join?code=<64-hex>&v=1` links, then deliver each while the app is cold, backgrounded, rotated/recreated and already running (`singleTop`). Confirm one validated node target, no duplicate action, cancel/open behavior and browser handoff. Repeat with missing/duplicate/wrong-host/wrong-version/fragment/non-hex input and confirm no privileged navigation. Scan a raw 64-hex node QR and a v1 join URI; deny/grant camera permission, scan malformed/foreign payloads, cancel, rescan and confirm only validated inputs reach the confirmation/open action. Record OS, device, APK/test APK hashes, executed/non-skipped counts and redacted screenshots/logs.

### S13-D02 — Durable public links, archive and provider boundaries

**Status: DEVICE-BLOCKED.** Same empty-target attempt and exact failure are recorded in S13-D01 above; no SAF/provider or installed UI case executed.

**Completion steps:** on the matching 1.17 APK/node/browser/relay, use a disposable SAF tree and owner/manager sessions to create v1 file/folder shares with and without passwords. Verify listing, wrong/blank/correct password, grant expiry, read-only/read-write scope, sibling/traversal/private paths, revoke, owner reset and selected-root/node changes. Stop/restart the host service/process and prove durable share metadata survives only for the same node/root/generation; password grants must be reissued. Download a folder archive and compare ZIP entries and exact file bytes, including nested folders, empty folders, Unicode names, provider errors and full/changed roots. Verify list/revoke failures are visible and never fabricate empty success. Record provider, path scope, exact hashes/statuses, process transitions and cleanup.

### S13-D03 — Live relay/browser v1 deployment contract

**Status: NOT RUN.** Local Chrome 89/89 and embedded asset checks passed, but no live deployment check was run in this local continuation.

**Completion steps:** after the matching source is deployed, record relay/UI/Android artifact identities. In a fresh browser profile, open a v1 role invite and verify POST redemption, role/permissions, reload behavior and single-use/concurrent denial. Open v1 public links with explicit node ID, test protected unlock, restart the host process, archive download, expiry/revoke and wrong-node denial. Confirm deployed assets match the current embedded Vite output and no console token is sent on public flows. Record browser/relay/node versions, request methods/statuses, byte hashes and redacted evidence.

### S07-D03 — Native diagnostics UI, clipboard and document export

**Status: DEFERRED_TESTS.** User-authorized evidence-collection prerequisite, 2026-10-09T23:50:12+0530. The supplied partial report used APK 1.13/code13, debug SHA-256 `54e1b8b9dd6c6b7c956bb0f3e76f147fc9bc118e31715e879c935f66603f0072`; the replacement APK 1.14 identity and local verification are in [APK_DIAGNOSTICS](APK_DIAGNOSTICS.md).

**Local target attempt:** `adb devices -l` empty. `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.DiagnosticsInstrumentedTest --console=plain` failed in 1s with `com.android.builder.testing.api.DeviceException: No connected devices!`. Two instrumentation tests compiled; zero executed. Seven JVM diagnostics tests passed, but do not establish Android clipboard/ContentResolver/Compose behavior. The instrumentation export case uses the configured app `FileProvider` URI, matching the production ContentResolver path. The user-supplied phone report separately confirms that the diagnostics timeline captured the startup/retry sequence; it does not complete this UI/clipboard/export group.

**Completion:** connect a disposable Android target and rerun the exact command. Verify Home → View logs and Settings → Logs & diagnostics work while disconnected; runtime events update; Copy logs puts the complete redacted report on the actual clipboard. Download opens CreateDocument and saves a readable UTF-8 `.txt`; compare the saved snapshot to the captured report. Check picker cancellation, provider denial/full disk/close failure, rotation while picker open/writing, back navigation while writing and subsequent retry; only a closed successful write shows “Logs saved”. Check readable wrapping/touch targets at large font size and landscape; Clear logs empties older capture without changing node configuration. Stop/Start must retain events in-process; process restart resets the buffer as disclosed. Reproduce the user's original failure and return the exported report (no credentials/file content) plus observed status/timing. No successful relay deployment is required to collect this diagnostic evidence.

Copy this block for each new test or grouped scenario. Append attempts, never replace a failed history with a pass.

```text
ID / owning step / issue IDs:
Status: DEVICE-BLOCKED or NOT RUN
Attempt timestamp / code state:
Exact command and failure (or explicit “not executed”):
Missing prerequisites:
Execution steps / commands:
Expected result and failure/recovery cases:
Evidence path and device/build identity to record:
Later attempts / final result / completion timestamp:
```

## S08–S10 — preserved target gates

These steps were explicitly deferred before S11; their earlier local evidence is preserved. The following required target behavior has **not been executed** in this continuation. Current target availability remains empty. No local build or host render closes these groups.

| Check | ID | Completion procedure | Status |
| --- | --- | --- | --- |
| [ ] | S08-D01 | On matching phone/browser/relay, perform owner list/create/rename/delete/upload/download over direct WebRTC, forced TURN, and HTTP fallback; compare file hashes and role-denial statuses. Interrupt before/after mutation send, reconnect, revoke/expire session and switch node; verify accurate route state, safe offline handling and no duplicate writes. Record actual transports, bytes and outcomes. | DEFERRED_TESTS |
| [ ] | S09-D01 | On actual phone/browser success/denial/offline paths, verify both vault entries remain unavailable without accepting a passkey/upload, security switches match enforced behavior, and no fabricated Connected/timeout/encryption claim or credential/raw payload appears. Re-run combined critical regressions on the accepted matching artifact; see [S09 evidence](S09_TRUTHFUL_UI.md). | DEFERRED_TESTS |
| [ ] | S10-D01 | Clean/upgrade installs on minimum and API35/36 targets: check manifest/FGS declarations, notification permission/channel denial and recovery, start/stop, system user-stop/timeout, process kill, reboot, Doze and long idle. Observe actual service/network liveness, root/auth gates, resource cleanup and UI recovery; recheck current official platform/Play requirements (prior fetches timed out). See [S10 evidence](S10_ANDROID_LIFECYCLE.md). | DEFERRED_TESTS |

## S14 — encrypted vault / C2-07

Local implementation and exact commands are recorded in [S14 encrypted vault evidence](S14_ENCRYPTED_VAULT.md). APK target/provider and cryptographic-review acceptance remains deferred; no local build substitutes for these checks.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S14-D01 | On a disposable API 26+ Android target with a real SAF provider, install APK 1.18, create a v1 vault, wrong-passkey/tamper-deny, lock/logout/process-death key clearing, and verify metadata survives only the same selected root. Exercise changed root, revoked grant, provider loss/full disk and interrupted metadata publication without false configured state. | DEVICE-BLOCKED |
| [ ] | S14-D02 | In a matching browser/node/relay session, create/unlock v1 vault, list encrypted names, upload one file under 64 MiB, download/decrypt exact bytes, rename/delete using stored encrypted identity, preview text/media, and verify malformed/non-v1 names fail closed. Confirm folder/archive and unsupported resumable cases are visibly refused. | NOT RUN |
| [ ] | S14-D03 | Cryptographic review of the v1 format, PBKDF2 parameters, AES-GCM header/AAD/nonce/tag handling, metadata persistence/atomicity, memory-only key lifetime, recovery/loss wording and migration boundary. Record reviewer, date, reviewed commit and findings; unresolved findings block S14. | NOT RUN |

**S14-D01 device attempt:** `adb devices -l` and emulator enumeration remain empty in this session. `connectedDebugAndroidTest` was not rerun after the S14 code slice because no target is available; no instrumentation case is claimed.

**Completion:** run the exact matching 1.18 debug/test APKs against a disposable SAF tree and browser/node. Record device/OS/provider/browser/relay identities, APK hashes, executed/non-skipped counts, metadata/status responses, plaintext/encrypted file hashes, provider failure transitions, process transitions, migration outcome and cryptographic review evidence. Existing SecureVault data must remain untouched unless a separately reviewed migration is explicitly executed.

## S15 — profiles and workspaces / C2-08

Local implementation and exact commands are recorded in [S15 profile/workspace evidence](S15_PROFILES_WORKSPACES.md). Stable profile authority is implemented locally, but target/restart/migration acceptance remains open and no build-only result closes S15.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S15-D01 | On a disposable Android install with a selected SAF root, establish the owner, create/manage two profiles with duplicate display names, stop/restart/reboot the node, and verify stable profile IDs, root binding, role/session revocation and owner safeguards across process recreation. | DEVICE-BLOCKED |
| [ ] | S15-D02 | In a matching browser/node/relay session, create a credentialed profile, login by stable profile ID, change display name/role/password with a current revision, verify stale revision conflict, exact private workspace isolation and immediate old-session denial, then delete and verify revocation. | NOT RUN |
| [ ] | S15-D03 | Review v3 auth-state migration, legacy `.profiles.json` non-import boundary, app-private credential metadata, transaction/failure behavior and concurrent profile updates. Record reviewer, date, reviewed revision and findings. | NOT RUN |

**Completion:** use synthetic credentials/files only; record profile IDs, revisions, statuses and workspace hashes without recording passwords, hashes, tokens or raw auth state. Confirm no legacy SAF profile file is imported or served and that every failed/conflicting mutation remains visible.

## S16 — synchronization / C2-09

Local implementation and exact commands are recorded in [S16 synchronization evidence](S16_SYNCHRONIZATION.md). The source-authoritative same-root SAF slice is locally implemented; target/provider/process-death and broader endpoint acceptance remain open.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S16-D01 | On a disposable Android target/provider, configure source and destination folders, sync new/changed/deleted files, verify destination hashes, edit a destination to force conflict, fill/revoke provider and interrupt process between staging/publication/verification. Confirm no false SYNCED or destructive overwrite. | DEVICE-BLOCKED |
| [ ] | S16-D02 | In a matching browser/node session, configure explicit source/destination, run Sync Now, verify HTTP status and destination bytes, inspect conflict/review/error UI, retry a no-op and remove/re-add configuration. | NOT RUN |
| [ ] | S16-D03 | Review snapshot/journal atomicity, SHA-256 identity, deletion/conflict policy, WorkManager result mapping, offline/metered semantics and whether a separate remote endpoint adapter is required. Record reviewer, date, reviewed revision and findings. | NOT RUN |

**Completion:** record source/destination relative paths, statuses, operation counts and independent byte hashes without recording credentials, bearer tokens or raw provider payloads. A conflict or uncertain publication remains reviewable and is never auto-overwritten or auto-deleted.

## S17 — supported surfaces / endpoint and native remote access

Local implementation and exact commands are recorded in [S17 supported-surface evidence](S17_SUPPORTED_SURFACES.md). Native remote protocol and endpoint contracts are locally covered; device/network and independent review acceptance remain open.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S17-D01 | On a disposable Android target, install the matching APK, open Remote, connect to a second node over the configured relay, verify auth success/denial/timeout/reconnect, paginated listing, empty folder, nested navigation, download/upload hashes, notification stop, service timeout and process death. On the same LAN, confirm loopback is not advertised and any separately enabled LAN bind advertises only a reachable address. | DEVICE-BLOCKED |
| [ ] | S17-D02 | In matching Chrome and relay/node versions, verify custom relay path prefixes, HTTPS enforcement, node-ID rejection, direct WebRTC and relay fallback, remote list/status/error UI, asset/protocol version agreement and no stale remote listing after disconnect. | NOT RUN |
| [ ] | S17-D03 | Independent review of `SupportedSurfaces`, retained wrapper boundary, endpoint normalization/trust policy, node/header scoping, DataChannel protocol compatibility, request bounds/hash/timeout behavior, foreground-service lifecycle and generated asset provenance. | NOT RUN |

**S17-D01 device attempt:** no Android target/AVD is available in this session. No device/network result is claimed.

**Completion:** use synthetic node IDs/credentials only; record device/OS/browser/relay/source/APK identities, executed counts, endpoint URLs without credentials, transport, remote status transitions and independent file hashes. Do not record passwords, session tokens or raw remote payloads.

## S11 — native files / C2-02

Local commands, artifact hashes and manual phone steps: [S11 native files evidence](S11_NATIVE_FILES.md). Version **1.15/code15**. Root/owner/grant and provider-boundary JVM tests pass; actual provider, ViewModel preference-listener, URI handoff and installed UI acceptance remain open.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S11-D01 | Real SAF repository/controller/Compose instrumentation, exact file bytes and filesystem effects | DEFERRED_TESTS |
| [ ] | S11-D02 | Supported provider matrix, root/owner/grant races, full disk, external viewing, lifecycle/back/accessibility and browser consistency | DEFERRED_TESTS |

### S11-D01 — real provider/UI instrumentation

**Attempt 2026-10-11, S11 source digest `1d18904133e5cdf83b54904b4abfce787a874813cb5548df15f964ef4eaff521`:**

```bash
adb devices -l
/Users/prathampandey/Library/Android/sdk/emulator/emulator -list-avds
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.NativeFilesInstrumentedTest --console=plain
```

Target/AVD lists empty. Gradle **FAILED in 31s**, `com.android.builder.testing.api.DeviceException: No connected devices!`; zero instrumented cases executed. Matching debug and test APKs compiled and packaged. No automatic skip, grant, AVD download or creation.

**Completion:** connect a disposable target; install the matching debug APK; establish the local owner and choose a disposable SAF tree in the app so read/write permission is persisted. Supply its exact tree URI:

```bash
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.NativeFilesInstrumentedTest \
  -Pandroid.testInstrumentationRunnerArguments.s11_tree_uri='<already-granted-disposable-tree-uri>' \
  --console=plain
```

The test creates a UUID-named test folder, compares real file-open bytes, drives the production Compose create/navigation/selection/rename/delete controls, checks cancel/denial behavior and cleans only its test folder. Run on each supported local/removable/cloud provider that offers those capabilities; unsupported capabilities must be honestly disabled/refused, never silently skipped as a provider pass. Record executed counts, cleanup, provider/OS and artifact identities. URI handoff to another app and actual permission revocation need S11-D02.

**Focused target result (2026-10-25):** the exact direct runner with `s11_tree_uri` passed **1/1** on the same disposable provider. It exercised production repository/controller/Compose browse, create, nested empty state, hardware-style Back action, selection, rename, cancel delete, permanent delete and injected provider denial. The old test labels were corrected to the current production labels in commit `54f2af18`. Provider matrix, grant/root races, full-disk and manual accessibility cases remain open; the grouped row is `DEFERRED_TESTS`, not DONE.

### S11-D02 — manual/fault-injected provider acceptance

1. Use the phone procedure in S11 evidence with sharing stopped and running; compare Android file-manager names/bytes and refreshed browser listing after every new/rename/delete operation. Exercise empty, Unicode, deep and 10,000-entry directories; 10,001 must report the explicit limit rather than partial data.
2. Exercise unavailable/slow cloud provider, partial-loading/error cursor, read-only grant/provider, revoked grant, removed storage and full disk. Failed queries must clear old entries without claiming empty; failed/partial writes must report uncertainty and never auto-repeat. Restore access and refresh successfully.
3. With slow listing or multi-item deletion in progress, choose a different root, replace/reset the local owner, revoke/regrant the tree and perform A→B→A selection. Old entries/dialogs/selection cannot affect the new root. Already-dispatched effects may exist only in the original folder and must be disclosed; no subsequent stale batch writes. Externally replace selected files and introduce children during deletion; ensure conflict/partial feedback rather than false completion.
4. Open supported files in an external app; compare bytes. Verify the intent grants read only to the selected file, not write/persistable/tree-wide access; test no-handler/denied-open feedback. Confirm permission lifetime after the viewer closes and behavior after root/grant changes. Do not infer revocation of bytes already read by another app.
5. Rotate/background/return and kill/relaunch while navigating or mutating. No duplicate mutation is replayed; refresh reflects actual provider state. Hardware Back clears selection, goes up, then exits Files; pending confirmation can be cancelled. Exercise TalkBack, keyboard, landscape, narrow screen and 1.3/2.0 font scales without inaccessible controls.
6. Capture device/OS/provider/browser/network, exact APK/source identities, expected/actual names/hashes, operation counts, confirmation/error text, cleanup and screenshots without private content. Mark each subcase independently; both groups must pass before S11 DONE.

## S12 — native node/transfer state and recovery / C2-03

Local implementation, test/build results and artifact identities: [S12 native state evidence](S12_NATIVE_STATE.md). Current working APK is **1.18/code18**. S12 remains **ACTIVE** because the notification/UI behavioral gate failed and the target/foreground-service/network/process-recovery matrix remains open.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S12-D01 | Installed native Transfers UI, notifications, cancellation, completion/failure and process-recovery agreement | DEFERRED_TESTS |
| [ ] | S12-D02 | Real local/remote transfer matrix, provider/storage/network faults, node lifecycle/timeout/restart and exact hashes | DEFERRED_TESTS |

### S12-D01 — native Transfers and notification instrumentation

**Attempt 2026-10-11, final S12 source digest `b4fdb44d725e9b5a6b1dbd10014b02492e5cc6682aa3073dc2cf5386cdf9a1f8`, APK 1.16/code16:**

```bash
adb devices -l
/Users/prathampandey/Library/Android/sdk/emulator/emulator -list-avds
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.NativeTransfersInstrumentedTest --console=plain
```

`adb devices -l`/emulator list remain empty. Gradle **FAILED in 2s** with `com.android.builder.testing.api.DeviceException: No connected devices!`; zero instrumentation tests executed. Debug/test APKs compiled and packaged. No automatic skip, notification grant, emulator download or SDK mutation.

**Completion:** connect a disposable API 26+ target, install matching debug APK/test APK 1.16, grant notifications, and rerun the command. The test seeds a real shared tracker row at total bytes but before terminal confirmation, verifies the UI says “Awaiting completion confirmation”, requests cancellation through the actual callback, acknowledges cancellation, and checks the system notification changes from ongoing to terminal. Then execute the manual/lifecycle matrix in S12 evidence.

**Focused rerun result (2026-10-25):** after the notification projection repair, `NativeTransfersInstrumentedTest` passed **1/1** on `10BF780Z660049J` / Android 16/API 36 with notification permission/app-op provisioned. The prior failure and logcat race remain preserved above; this focused rerun removes the current assertion failure but does not close process-recovery, foreground/background, provider/network or full transfer-matrix acceptance. S12-D01 is therefore `DEFERRED_TESTS`, not DONE.

**Behavioral target attempt 2026-10-19, current working source/APK 1.18/code18:** the target was available as `I2221`/Android 16/API 36. The debug and instrumentation APKs installed successfully. The Gradle connected task failed its notification precondition after installing the fresh target; the direct runner was then provisioned with `POST_NOTIFICATIONS` plus the API-36 `POST_NOTIFICATION` app-op and executed one non-skipped test. The UI/shared tracker assertions reached `CANCELLED`, but the terminal notification was missing (`activeNotifications=[]`), so the test **FAILED 1/1**. Logcat showed the terminal notification enqueue followed by immediate cancellation from a stale empty sampled render. `UploadNotificationManager` was changed to `transformLatest` delayed rendering; the target disconnected before this mitigation could be rerun. This is a behavioral failure requiring repair/revalidation, not a device deferral or pass.

### S12-D02 — transfer/lifecycle/network/provider matrix

1. With node stopped and running, perform local upload, local HTTP download, remote WebRTC upload/download, relay fallback and direct/forced-TURN paths. Compare source/destination hashes, declared/final lengths, completion state, notification text and the Transfers row. A byte count at the declared total is not success until the terminal proof arrives.
2. Exercise empty/unknown-length files, Unicode names, concurrent jobs, duplicate callbacks, provider full/readback failure, staged publication failure, lost publication response, occupied destination, cloud-provider delay, network loss, DataChannel close, missing ACK, slow consumer and recipient disconnect. Expected outcomes are failed, interrupted or `NEEDS_REVIEW` with no false completion and no blind replay.
3. Request cancellation before transfer, during chunk receive/send, during verification and after publication may have happened. Verify the real producer acknowledges cancellation or the row remains `NEEDS_REVIEW`; already written/published bytes are not rolled back or silently deleted.
4. Background/rotate/re-enter, force-stop/relaunch and kill/restart the process. Unfinished journal rows appear as `INTERRUPTED`; no transfer resumes automatically; explicit user/source recovery is required. Verify notification permission denial/regrant, notification action navigation, foreground-service start/stop/timeout, stale relay callback rejection, node ERROR/STOPPING/STOPPED and wake-lock release.
5. Validate metric meanings: process CPU delta, process PSS, UID network rate, and last relay health HTTP duration. Disconnected/unmeasured states remain visible; no zero/idle claim is treated as a measurement.
6. Record device/OS/provider/browser/network, APK/test APK/source digest, executed/non-skipped counts, notifications, exact byte hashes, statuses, error/uncertainty text, cleanup and screenshots. Both S12 groups must pass before S12 can be DONE.

## S20 — privacy, permissions, SDK behavior and signed artifact readiness

Local implementation, inventory, test/build results and artifact identities: [S20 privacy artifacts](S20_PRIVACY_ARTIFACTS.md). S20 is **DEFERRED_TESTS** because physical/emulator device verification (fresh install, runtime notification permission prompt, 16 KB page-size runtime load, backup exclusion verification, and signed upgrade) requires a connected Android target.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S20-D01 | Fresh install on Android 15/16 target, launcher icon display, and 16 KB page-size runtime library load | DEVICE-BLOCKED |
| [ ] | S20-D02 | Notification permission grant/denial and graceful foreground service notification display | DEFERRED_TESTS |
| [ ] | S20-D03 | Device-to-device transfer and cloud backup exclusion verification (`NodeAuthSettings.xml` and `cloud_storage_app.xml`) | DEFERRED_TESTS |

### S20-D01 — Android 15/16 16 KB install and runtime load

```bash
adb devices -l
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Attempted 2026-10-14: `adb devices -l` reports no connected devices.
**Completion:** connect an Android 15+ target configured with 16 KB page size (`adb shell getconf PAGE_SIZE` outputs `16384`), install the APK, launch the app, verify launcher and round icons render properly, and confirm native WebRTC libraries load without segmentation fault or alignment errors.

### S20-D02 — Notification runtime prompt and battery settings

Verify on API 33+ that the user is prompted for notification permissions only when required, and that denying notifications does not crash the app or prevent the node from serving requests. Verify battery optimization button opens the system settings dialog without automated intrusive prompts.

### S20-D03 — Backup and device transfer exclusion

Run `bmgr backupnow com.pratham.cloudstorage` and verify via `bmgr restore` or adb backup inspection that `NodeAuthSettings.xml` and `cloud_storage_app.xml` are excluded.

## S22 — full Android, SAF, browser, network, lifecycle and accessibility acceptance

Acceptance matrix and measured limits: [S22 acceptance matrix](S22_ACCEPTANCE_MATRIX.md). Version **1.18/code18**. S22 is **DEFERRED_TESTS** because physical multi-device WebRTC P2P networking, physical USB OTG storage dismount, TalkBack screen reader hardware inspection, and cellular NAT traversal require connected physical hardware and live network topologies.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S22-D01 | Real device lifecycle (first-run setup, SAF picker, rotation, Doze, process kill recovery, hardware Back) | DEVICE-BLOCKED |
| [ ] | S22-D02 | Physical USB OTG drive dismount and storage provider failure recovery | DEVICE-BLOCKED |
| [ ] | S22-D03 | Direct local Wi-Fi P2P DataChannel transfer between physical phone and laptop | DEFERRED_TESTS |
| [ ] | S22-D04 | Live cellular restrictive NAT traversal via public relay TURN | DEFERRED_TESTS |
| [ ] | S22-D05 | Physical TalkBack screen reader navigation and 2.0x font scaling inspection | DEFERRED_TESTS |

### S22-D01 — Physical device lifecycle and process recovery

1. Install signed `app-debug.apk` on Android 15/16 target.
2. Complete first-run owner setup and select storage folder via SAF picker.
3. Start node; verify ongoing foreground service notification appears with server status.
4. Rotate device to landscape; confirm no state loss or control clipping.
5. Trigger system Doze mode via `adb shell dumpsys deviceidle force-idle`; verify active transfer continues without interruption.
6. Kill process via `adb shell am kill com.pratham.cloudstorage`; relaunch app and confirm interrupted transfer state is presented without silent corruption.
7. Test hardware Back from every primary native screen and modal.

### S22-D02 — Physical USB OTG drive dismount

1. Connect physical USB OTG drive / portable SSD to phone; grant SAF tree permission.
2. Initiate a file read or write operation; unceremoniously disconnect the physical drive.
3. Verify the app displays clear "Storage volume unavailable" notification without uncaught crashes.
4. Reinsert drive and confirm safe recovery.

### S22-D03 — Direct local Wi-Fi P2P DataChannel transfer

1. Connect Android phone and laptop to same Wi-Fi router.
2. Open Web Console on laptop; connect to phone node.
3. Verify connection indicator displays "Direct P2P".
4. Transfer 25 MiB test file; verify transfer speed matches local network capacity and exact SHA-256 matches.

### S22-D04 — Live cellular restrictive NAT traversal via public relay TURN

1. Put Android phone on cellular data (metered mobile carrier).
2. Connect from remote desktop over separate network via `https://easy-storage-relay.onrender.com`.
3. Verify TURN relay allocation succeeds and WebRTC DataChannel connects.
4. Transfer test file; compare source and destination byte hashes.

### S22-D05 — TalkBack and font scaling inspection

1. Set Android system font size to 200% (2.0x); verify all Compose controls reflow legibly.
2. Enable TalkBack screen reader; navigate through onboarding, dashboard, files list, and settings.
3. Verify all buttons, statuses, and modals have accurate spoken content descriptions and logical focus order.

## S23 — ornamental finish and visual/accessibility polish acceptance

Visual audit and unified design tokens: [S23 visual polish](S23_VISUAL_POLISH.md). S23 is **DEFERRED_TESTS** because physical TalkBack hardware audio traversal, OEM system dark-theme toggles, and OS-level accessibility display magnification (<360dp narrow viewport) require connected physical hardware.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S23-D01 | Physical TalkBack navigation, screen-reader announcements, 2.0x font scaling, and OEM high-contrast / reduced-motion OS toggles | DEFERRED_TESTS |

### S23-D01 — Physical TalkBack and OS accessibility inspection

1. Enable TalkBack on physical Android 15/16 device.
2. Verify spoken content descriptions and accessibility traversal order on `TouchFirstDashboard`, `NativeFilesScreen`, and `NativeTransfersScreen`.
3. Toggle OS "Remove animations" / "Reduced motion" in Android Accessibility settings; confirm Compose animations and web browser console disable decorative transitions while preserving functional progress indicators.
4. Toggle Android system high-contrast text and dark/light themes; confirm text remains fully legible with contrast ratios exceeding WCAG AAA (≥ 7.0:1).
5. Inspect narrow viewport (<360dp width) with display zoom set to maximum; ensure no primary CTA or status indicator is clipped or inaccessible.

## S24 — documentation, branding and actual-product screenshot acceptance

Documentation reconciliation and claim-to-evidence truth sheet: [S24 documentation reconciliation](S24_DOCUMENTATION_RECONCILIATION.md). S24 is **DEFERRED_TESTS** because physical device release screenshot capture across Android 15/16 OEM display environments requires connected physical hardware.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S24-D01 | Physical device release screenshot capture across canonical Compose and Web Console surfaces without exposing secrets/user data | DEFERRED_TESTS |

### S24-D01 — Physical device release screenshot capture

1. Deploy signed release APK on physical Android 15/16 phone.
2. Capture high-resolution screenshots of canonical retained screens using clean, disposable test storage:
   - `TouchFirstDashboard`: Server running state, connection card (Direct P2P vs Relay fallback), and node health telemetry.
   - `NativeFilesScreen`: SAF file tree, breadcrumb navigation, and selection bar.
   - `NativeTransfersScreen`: Active upload/download progress bar and speed stats.
   - `EncryptedVault`: Passphrase entry sheet and unlocked vault explorer.
   - `WebConsole`: Desktop and mobile browser views with active node status.
3. Inspect captured screenshots to ensure zero exposure of private credentials, personal filenames, auth tokens, or mock states.

### 2026-12-07 — DEFERRED_TESTS: specialUse node service and PR-05 recheck (S08/S10/S03)
- **specialUse:**
  - Install the Day 3 debug APK and start the node.
  - Check that `adb shell dumpsys activity services com.pratham.cloudstorage` lists `ServerService` as foreground with the special-use type (`types=0x40000000`).
  - Shorten the dataSync limit with `adb shell device_config put activity_manager data_sync_fgs_timeout_duration 60000`.
  - Leave the app in the background for 2 minutes. The node must keep running, with heartbeats and no `SERVICE_TIMEOUT`.
  - Then run `adb shell device_config delete activity_manager data_sync_fgs_timeout_duration`.
- **PR-05:** on a disposable fresh install, the owner-setup Username and Password fields must start empty, and the console login fields must be empty in a clean browser profile.
- **Status:** DEFERRED_TESTS. The phone disconnected from adb before the run.

### 2026-12-07 (late) — Device run: P1, P2, P8 pass; matrix not started (S08/S09/S10)
- **Setup:** vivo V2544 / Android 16, USB to the Mac (SDK adb). Debug APK from `1398dff9`; aapt2 confirms `ServerService` `foregroundServiceType=0x40000000` with `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`.
- **P1, PASS:** `ServerService` `isForeground=true types=0x40000000` (specialUse).
- **P2, PASS:**
  - Ran `device_config put activity_manager data_sync_fgs_timeout_duration 60000`, then 125 s with the app in the background.
  - 25 heartbeats, no `SERVICE_TIMEOUT` / onTimeout / time-limit exception, no tunnel reset, still foreground.
  - The setting was deleted afterwards.
- **P8, PASS:**
  - Removed the deviceidle exemption: Home showed "ALLOW BACKGROUND ACTIVITY" with "OPEN BATTERY SETTINGS".
  - Restored it: the card was gone. The owner's exemption is restored.
- **S09 on device, PASS:**
  - After the update the tunnel hit transient `UnknownHostException` (DNS right after unlock) and a Render cold start of about 7.6 s.
  - Meanwhile Home showed "CONNECTING… / RUNNING • CONNECTING TO RELAY…", and "ONLINE • REACHABLE FROM YOUR BROWSER" only after `TUNNEL_STATUS Connected`.
- **M2 (partial), PASS:** files uploaded earlier through Render (`check-1mib`, `check-3mib`, `check-7mib-d`) have phone-side SHA-256 equal to the source files (storage folder `Android/media`).
- **Not run (the phone disconnected before batch A):**
  - P3, P4, P5, P6, P7, P9.
  - M1, M3, M4, M5, M6, M7, and M2 at 50 MiB.
  - They stay DEFERRED_TESTS in `session/20261205_161848/phone-return-checklist.md`. Test files `m-1mib`, `m-7mib`, `m-50mib` and `m-50mib-interrupt` are prepared on the Mac.
- **Owner direction (2026-12-09):** the phone is unavailable for an extended period. Continue the code fixes step by step with device tests deferred; bugs found later are fixed then.


### 2026-12-10 — Second-OEM device run (P9): OnePlus Nord 4, Android 16/API 36 (S03/S06/S08/S10/S11)
- **Setup:** debug 1.18/code18, fresh install, then `install -r` with the D1/D2 fixes (owner data kept). Relay path through Render. The console attempted WebRTC and ICE FAILED, but the Mac and phone were on different subnets, so the direct path is **not tested**; every row below is the relay path. Full evidence, hashes and timings: `session/20261205_161848/device-20261210/summary.md`.
- **PASS:**
  - P1 (specialUse), P2 (dataSync override only), P3 (screen-off 7 MiB, 0 resets), P5 (instrumented: owner fields start empty), P6, P7, P8.
  - M2 bytes at 1/7/50 MiB, M3 1/7/50 MiB, M5 (interrupt, typed error, retry gives one file), M7 (5 min screen off).
  - Instrumented suite: 8 pass, 2 skipped (no SAF tree arg); NativeTransfers passes after the grant-only-if-missing test fix.
- **FAIL (defects, each needs repair):**
  - **D1 (S10):** native SIGILL in `PeerConnectionFactory.nativeFreeFactory` when a frozen process thaws with a pending stop (concurrent double `WebRTCPeer.destroy`). Fixed: destroy runs once. A normal stop does not crash; the thaw race was not re-run.
  - **D2 (S08/P9):** OnePlus froze the node ~30 s after leaving the app with battery use "Optimised" (Hans freeze, then "Stopping service due to app idle"). The in-app card told users to "Allow background activity", which leaves "Optimised". Fixed copy: "Unrestricted". Owner set Unrestricted for this phone.
  - **D3 (S06/S08):** 50 MiB upload correct on the phone but the console shows `HTTP 504 · LOCAL_NODE_TIMEOUT` ("saving the finished file"): `/complete` exceeds the 20 s tunnel control deadline. Node records for both 50 MiB uploads ended `COMPLETED`. Fixed in the console `UploadManager` (poll `/status` after 504); `ResumableUploadManager` and Android `RemoteNodeClient` share the 20 s path and are not fixed; the stuck "57% REPORTED, Active" dock entry is unexplained. Live verification needs a Render deploy.
  - **D4 (S11/S17):** web console has no rename/delete/move/share for folders. Open.
  - **D5 (S11):** web console rename always fails on a real node (`400 INVALID_AUTHORIZATION_INPUT`; sent the file path and a SAF URI). Fixed in the console. Live verification needs a Render deploy.
  - **D6 (S09):** console sidebar showed "CONNECTING TO HOST" / "Host name unavailable" and the inspector "Transport not reported" while relay operations worked (M1 transport criterion fails). Open.
  - **P10:** no node restart after a real reboot. BootReceiver never logged and the app process never started. Suspected cause (not shown): OnePlus "Auto launch" restriction; re-test with it enabled. Android 16 refuses the adb BOOT_COMPLETED broadcast.
- **Not run:** P4 (unplugged; needs wireless adb), P11, M4 (needs Viewer/Contributor accounts), M6 (session revoke), M1 rename after the D5 fix.
- **Status:** S08 and S10 stay DEFERRED_TESTS; the defects above are recorded for repair.
- **Follow-up code fixes (2026-12-10, after PR #12), device re-check pending:**
  - **D4:** folders open the file inspector from a labelled "Folder actions" button (rename, delete, share, download as .zip); the SecureVault root has none. The inspector labels folders as folders. Playwright: `ui-repair-console` "folders can be renamed and deleted…".
  - **D3 remainder:** Android `RemoteNodeClient` confirms a timed-out `/complete` (now caught as `TimeoutCancellationException`, previously reported as "Cancelled by user") from `/status` through `UploadPublication` (`UploadPublicationTest` 6). `ResumableUploadManager` is not used by the console (only by its own spec), so it is unchanged.
  - **D6:** an aborted request no longer publishes the transport as offline, which made a working relay read "Connecting"/"Connection failed" after WebRTC failed. Playwright: `ui-repair-phase2` "…(device D6)" reproduced the failure before the fix. "Host name unavailable" stays: the node does not report a name, so the label is accurate.
- **Upload throughput investigation (2026-12-10), device measurement pending:**
  - On the OnePlus each 5 MiB chunk arrived in ~1.6 s, then spent ~15 s between "Starting extraction" and "buffer removed" (local forward to `PUT /chunk` plus `VerifiedUploadStore.receive`). Progress notifications are already throttled (2 per chunk), so they are not the cost.
  - Suspected: the authority check runs before and after every 64 KiB read (~160 per chunk) and each one queries SAF permissions, parses the session state and loads the Android Keystore for the storage ID. Not changed yet because it is auth-adjacent.
  - Added content-free timing: `VerifiedUploadStore` logs `UPLOAD_CHUNK_TIMING bytes= totalMs= authorityChecks= authorityMs= fsyncMs=` per chunk, and the proxy logs the local forward time. The next phone run decides the fix.

### 2026-12-10 (afternoon) — OnePlus re-run on the merged fixes (PR #12, #13) and the throughput fix
- **Setup:** same OnePlus Nord 4; debug APK built from the working tree (`install -r`, owner data and "Unrestricted" kept); live console `index-Bv074KXH.js` (PR #13).
- **Upload throughput (S07), PASS after fix:**
  - Before: a 5 MiB chunk took 10.9 s to save, of which 9.4 s in **2,568 authority checks** (request streams return ~4 KiB per read and the check ran around every read; ~3.7 ms each: SAF permission query, session state, Keystore for the storage ID). fsync 4 ms.
  - Fix: `VerifiedUploadStore` re-checks authority at the start, every 1 MiB and at the end of each copy (chunk receive and publish). The before/after-chunk and pre-publication decisions are unchanged; tests cover revocation mid-copy and right after the last byte.
  - After: 5 MiB chunk 0.63–1.07 s, 6 checks / 26–43 ms. 50 MiB upload reaches the phone in ~56 s (was ~205 s); now bounded by the relay (~5 s per chunk). SHA-256 equal for 7 and 50 MiB.
- **D3, PASS live:** the 50 MiB upload finished with no timeout banner on the PR #13 console.
- **D5, PASS on the phone, new console defect:** the file was renamed on the phone with unchanged bytes, but the dialog showed "Failed to execute 'json' on 'Response': Unexpected end of JSON input": the node answers `/rename` with 200 and an empty body. Fixed in the working tree (`readMutationResponse` for rename, delete and move); the UI-repair mock now answers like the node. Live re-check after deploy.
- **D4, PASS live:** "Folder actions" shown for a normal folder and not for SecureVault; the inspector labels it "Folder on phone" / "Download (.zip)"; delete removed the folder on the phone with no error.
- **D6, FAIL live, fixed in the working tree:** the sidebar stayed on "Connecting to host" while uploads worked. Cause: the APK reinstall dropped the phone agent; the relay reported it offline then online, the console moved to offline then connecting, and because the transport controller was still in relay mode, later successful requests published no change. The console now probes once when the agent returns and adopts the controller's verified mode (Playwright reproduction fails before the fix).
- **Observed, open:** after a WebRTC fallback the browser keeps restarting ICE on the same peer connection every few seconds indefinitely (hundreds of console lines).
- **P10, PASS with "Auto launch" on (owner enabled it):** node running and `node_was_running=true`; `adb reboot` at 14:30:39, boot completed 14:35:06, owner unlocked. OnePlus delivered boot broadcasts one app at a time: our `BootReceiver` process started 14:36:42 ("Boot detected — restarting node service"), `ServerService` foreground `types=0x40000000` at 14:37:03, `TUNNEL_STATUS Connected` / `AGENT_CONNECTED` 1.4 s later. No `ForegroundServiceStartNotAllowedException`, no crash; Home shows "ONLINE • REACHABLE FROM YOUR BROWSER". The morning failure is therefore the OnePlus Auto launch restriction, not the app: users on OnePlus/OPPO need in-app guidance to enable it (follow-up).
- **Auto launch guidance (S10), PASS on the OnePlus:** new Home card "RESTART AFTER REBOOT" for OnePlus/OPPO/realme, vivo/iQOO, Xiaomi/Redmi/POCO and Huawei/Honor, shown only while the node runs and after the battery exemption is set. It shows OEM-specific search steps ("search for “Auto launch”" on OnePlus). "OPEN SETTINGS" opens the Settings home (the OnePlus Auto launch list is not exported and its action is permission-protected, so it cannot be opened directly). "IT'S ON" hides the card; it stays hidden after a force-stop and relaunch (`auto_launch_acknowledged=true`). `AutoLaunchGuidanceTest` (3). Other OEM families are not device-verified.
- **Endless ICE restarts after fallback (S22), fixed in the working tree, live check pending a deploy:** the browser left the failed peer connection open after falling back to the relay, so its state handlers kept calling `restartIce()` every ~20 s indefinitely (hundreds of attempts in one console session, each one renegotiating with the phone). `useWebRTC` now restarts ICE once per peer connection, closes the peer on fallback (the signalling socket stays open because it also carries relay traffic), and retries the direct path at 1, 2 and 4 minutes (`directRetryPolicy`), then stays on the relay until a manual reconnect, a new phone session or a successful direct connection. Playwright `webrtc-fallback.spec.ts` drives a fake peer with a controlled clock and fails on the old hook.

### 2026-12-15 — DEFERRED_TESTS: redesign G3 setup flow (instrumented)
- **What changed:** the "complete setup" dialog (`InitialStorageSetupSheetV2`) is replaced by the six-step `SetupFlowV2`
  (welcome, folder, name and password, keep it awake, turn it on, open it on your laptop). Same callbacks and rules
  (name 1–64 characters, password at least 8, typed twice).
- **Test updated in the same change:** `InitialStorageSetupInstrumentedTest` now walks the real flow ("Let's go" →
  "Next" → "Your name" / "Password" / "Type it again" → "Next" → "I'll do this later" → "Go on without waiting" →
  "I'll do it later") and still checks that the typed username is sent and setup completes. It compiles
  (`compileDebugAndroidTestKotlin`); it needs an emulator or a spare device to run.
- **On a device, also check:** the account step moves on only after the account exists; the notification and
  battery rows turn to "done" after returning from Android settings; "Waiting for your laptop…" changes to "Your
  laptop is in!" when a browser signs in (`LOGIN_SUCCESS`).
- **Status:** DEFERRED_TESTS (no emulator; `connectedAndroidTest` is never run on the owner's phone).

### 2026-12-15 — DEFERRED_TESTS: redesign G3f screens (instrumented)
- **What changed:** Files, Activity, Sharing, People, Another phone, pairing and the QR popup were rebuilt on
  Graphite with plain words. Same callbacks and view models.
- **Tests updated in the same change (compile with `compileDebugAndroidTestKotlin`; need an emulator to run):**
  - `FilesScreenV2InstrumentedTest`: a file tap still opens the file; rename now lives in the row's
    "More for report.pdf" menu and opens the "Rename" dialog.
  - `UsersInstrumentedTest`: "Add someone", "Username" / "Password", role "Manager" then "Viewer", "Save",
    "Edit alice" / "Remove alice" (icon buttons) and "Remove". The real login, downgrade and removal checks
    are unchanged.
- **On a device, also check:** Sharing no longer shows the old password field (it was never sent); the QR popup
  shows the full code and "Copy full code" copies it; Another phone connects through the address set in More.
- **Status:** DEFERRED_TESTS.

### 2026-12-15 — DEFERRED_TESTS: password reset confirmation restored (G3g)
- **Found:** since the Neo-Bauhaus rebuild (`87d35a81`) "Reset owner password" only set
  `ownerResetConfirmationState`, and nothing drew the dialog, so the button did nothing on the phone.
- **Fix (UI only):** MainActivity draws a Graphite confirmation with the original warning (cloud off, everyone
  signed out, every invite cancelled; files, folder and link kept; no reset from a browser) and calls the
  unchanged `confirmOwnerReset()`. The account state is now kept in the activity, so after a reset the setup
  asks for a new name and password.
- **On a device, check:** More → Reset your password → confirm → the cloud stops, browser sessions end, setup
  opens at "Choose a name and password", and the new password signs in from a browser.
- **Status:** DEFERRED_TESTS.


### 2026-12-15 — CI emulator run of the redesigned screens (PR #22)
- **First run (CI `instrumentation`, API 34 emulator, commit `dbfcb5e7`):** 3 failures, all in the tests, none in the app.
  - `InitialStorageSetupInstrumentedTest` and `UsersInstrumentedTest`: "Failed to perform text input". The Graphite
    `GTextField` draws its label as a separate text above the field and gives the field the label as its content
    description, so `onNodeWithText("Password")` found the label, not the field. The tests now target
    `hasSetTextAction() and hasContentDescription(<label>)`.
  - `NativeTransfersInstrumentedTest`: the notification title for a cancelled transfer is now "Stopped" (G3g plain
    words, same as the Activity screen). The test expected "Cancelled"; it now expects "Stopped".
- Second run (`9c26fbb2`): setup and transfers passed; `UsersInstrumentedTest` failed on `performScrollTo` for the
  role choices inside the editor dialog, which has no scroll container. The test now taps them directly.
- `FilesScreenV2InstrumentedTest` passed on both runs. The two SAF provider tests skip without a tree argument, as before.
- A local run was tried on the `s08_matrix` AVD (Android 37 preview image); it never left "offline" after 30 minutes
  of cold boot, so the CI emulator rerun is the evidence. Rerun result: see the PR #22 `instrumentation` check.
- Device-only items in the three entries above (settings round-trips, `LOGIN_SUCCESS` on a real laptop, the
  password reset on a phone) remain DEFERRED_TESTS.

### 2026-12-15 — DEFERRED_TESTS: redesign G5 launcher icon, splash and notification glyphs
- **What changed:** the launcher icon is the weather mark on graphite (owner choice B) as an adaptive icon with a
  themed-icon (monochrome) layer; the legacy density PNGs and a 512 px Play Store icon are rendered from the same SVG.
  On Android 12+ the system splash shows this icon on the theme's window colour. Transfer, "Another phone" and push
  notifications now use weather glyphs (new `ic_stat_weather_busy` for files moving; the warning glyph for failures
  and status pushes); the FCM default icon is the warning glyph.
- **Checked off device:** the mark sits inside the 66 dp safe circle (measured in Chrome: 31.9 dp reach);
  `launcher-icons.mjs --check` keeps the SVG, favicon and both vector layers on the same placement;
  `WeatherStateTest` covers the transfer glyph mapping and fails on any `setSmallIcon(android.R.…)`.
- **On a device, check:** the icon under a circle and a squircle mask and with themed icons on (Android 13+); the
  splash in light and dark mode on Android 12+; the rain glyph while a file moves and the warning glyph after a failed
  transfer; a push in the status bar.
- **Status:** DEFERRED_TESTS.

### 2026-12-15 — DEFERRED_TESTS: redesign G6 TalkBack and 200% text on a phone
- **Done off device (G6):** Robolectric audit `GraphiteA11yAudit` (run with `-PgraphiteShots`): 9 screens x 2 themes
  x 1x/2x text, 260 tappable elements, 0 without a spoken label, 0 under 48 x 48 dp. At 2x only the two online
  links are cut short (single-line, with Copy beside them; TalkBack reads the full text). Activity's finished rows
  were restacked after the audit found their status cut at 2x.
- **On a phone (no phone attached during G6), check:** TalkBack reading order and labels on Home, setup, Files,
  Activity, Sharing, People, More and the dialogs; Android font size at maximum plus display size at maximum on the
  same screens; the weather element's spoken state; nothing clipped or overlapping.
- **Status:** DEFERRED_TESTS.

### 2026-12-15 — DEFERRED_TESTS: Recent, Favorites and Shared links on a phone
- **Done on the vivo V2544 (USB):** the HTTP 406 upload failure reproduced only with the 11 Dec app; after
  `adb install -r` of the current build (data kept) the owner's upload through Enablit online worked (5 MB chunks,
  each verified on the phone).
- **Not done:** the phone disconnected before the build with `/api/favorites` and `/api/recent` could be installed;
  the owner chose to skip the on-phone check for now.
- **On a phone, check:** after installing the new build, sign in from a browser; Recent lists the newest files and a
  file uploaded a moment ago appears within about 30 s; starring from File details shows the item in Favorites in
  another browser too; a file deleted on the phone shows as "Not on your phone any more"; Shared links lists the
  links made with Share and "Stop sharing" ends one; a Viewer sees the "Only the owner" message.
- **Status:** DEFERRED_TESTS.

### 2026-12-15 — Recent, Favorites and Shared links run on the vivo V2544 (owner signed in; live relay)
- Installed with `adb install -r` (data kept); the browser used the phone's link through Enablit online.
- **Favorites: PASS.** Starred a file and a folder from File details; both listed newest first with the right
  details; unstarred from the list; opening the folder landed inside it; the remaining star survived an app update
  and restart.
- **Shared links: PASS (list).** A 1-day look-only link made with Share appeared as "File · Look only · works until …"
  with Copy link and Stop sharing. Stopping it from the embedded browser pane failed because the page used
  `window.confirm`, which that pane answers with Cancel; the console now uses its own dialog (fix in this branch).
- **Recent: FAIL, then fixed.** It answered "still getting your files ready" for 15+ minutes, and so did the existing
  search (`SEARCH_INDEX_UNAVAILABLE`): the index walked 9,282 files with about six provider calls each. Rewritten to one
  query per folder; the first build now completes within the 8 s wait and later calls take about 1 s. 16 of the
  20 newest files were app caches in hidden folders (WhatsApp `.Shared`, `.wamocache`); Recent now skips hidden files
  and folders. Re-run on the phone: 20 real files, 0 hidden, about 1 s.
- **Status:** PASS for Favorites, Recent and the Shared links list on this phone; stopping a link with the new dialog
  is checked by the browser suite and still needs one tap on a phone after this ships.

### 2026-12-15 — The Bin on the vivo V2544 (owner signed in; through Enablit online)
- Build with the Bin installed with `adb install -r` (data kept). A 41-byte test file was pushed into the storage folder.
- **Delete → Bin: PASS.** `DELETE /api/delete` answered `inBin: true`; on disk the file moved to
  `.trash/<32-hex id>/enablit-bin-test.txt`; `GET /api/bin` listed it with its original path, size, "deleted by" and
  30 days.
- **Put back: PASS.** It returned to the main folder; the Bin was empty again.
- **Found: every 404 from the phone arrived as an empty 406 through the relay** (a second put-back, a missing file,
  an unknown favorite). The relay's status pages rewrote proxied 404/405 answers into maps it cannot send. This is
  also what turned the 11 Dec app's missing upload route into "Upload context unavailable (HTTP 406)". Fixed in the
  relay with a regression test (`RelaySessionAuthorizationTest`); live after the merge deploys.
- **Not run on the phone:** erase and empty (the session refused a destructive action on the owner's phone); covered by
  `BinStoreTest`, `NodeBinRoutesTest` and `bin-page.spec.ts`. The phone app's own delete-to-Bin is covered by
  `NativeFileRepositoryTest`; trying it by hand on the phone is still to do.
- The test file `enablit-bin-test.txt` is left in the main folder for the owner to delete (it will go to the Bin).
- **Status:** PASS for delete and put back on the phone; erase, empty and the phone-app delete are DEFERRED_TESTS.

### 2026-12-19 — DT1 (parts 1 and 2), the shared `:node-core` module: DEFERRED_TESTS
No phone was connected. Before merging, on the owner's phone with the current app installed and set up:
1. Note the cloud's link, then `adb install -r` the new build (data kept). The link must be the same.
2. Without signing in again: the app opens as set up, and a browser that was signed in stays signed in.
3. Turn the cloud on; it connects through Enablit online. Sign in from a new browser.
4. Upload and download a file over 5 MB; contents match.
5. Open a share link made before the update, and one made after it (with a password).
6. Delete a test file, then put it back from the Bin. Favorites from before the update are still listed.
7. Diagnostics still shows its event list while connecting.
8. From the console: browse folders, open a photo and a video (skip around in it), search, create and rename a folder, move several items, download a folder as a zip.
9. Storage shows the right free space. With an SD card or pen drive as the folder, the owner's totals show its size too.
10. Turn the cloud off and on again; it comes back and the link still works.

### 2026-12-20 — Device run: DT1 (`:node-core`), boot screen and recent fixes on a third phone (vivo I2221, Android 16)
- **Setup:** Enablit was not installed, so there was no real owner. Test account, test folder, USB, 5G mobile data, live relay (still serving
  the console from before PR #32). Old build: `fe72537d` (APK SHA-256 `34648f13…`). New build: **uncommitted** merge of `5b832a56` and
  `feature/boot-loader` `f3fc93f0` (APK SHA-256 `79c95889…`). The DT1 branch alone does not contain the boot screen.
- **How:** set up on the old build, then `install -r` the new one. Owner requests went over USB to the phone's own server (`adb forward`),
  public links through the relay. **Not covered: an owner signed in from a browser through the relay.**
- **Instrumented tests: PASS** (`am instrument`): 8 on a fresh install, then the 2 SAF provider tests once the test folder was granted.
- **DT1 steps:**

| Step | Result |
|---|---|
| 1 Same link after update | PASS |
| 2 Still set up, old sign-in still valid | PASS for the data; after a normal update **the cloud itself stays off (R4)** |
| 3 Turns on, connects, new sign-in | PASS once turned on by hand (sign-in over USB only) |
| 4 Upload and download over 5 MB | PARTIAL: 7 and 50 MiB up over USB, hashes match; down through the relay 7 and 20 MiB match, **35 and 50 MiB FAIL (R1)** |
| 5 Share links from before and after, with password | PASS through the relay |
| 6 Delete, put back, favorites kept | PASS |
| 7 Event list | PARTIAL: list present while connected; not looked at while connecting |
| 8 Browse, photo, video seek, search, folders, move, zip | PASS at the API; **the console's folder download FAILS (R2)**; photo and video were compared byte for byte, not looked at |
| 9 Free space; drive size | PASS for phone storage; SD card or pen drive NOT RUN |
| 10 Off and on | PASS |

- **Recent fixes:** Activity tab with empty history, repeated visits, same process: PASS. Cloud button text changes about 0.1 s after the
  tap, on in about 1.7 s: PASS. Steady status: two changes for one transfer; files less than 3 s apart read as one: PASS. Boot screen
  plays after about 1 s of plain dark screen: PASS. Phone-app delete to the Bin: PASS.
- **Also PASS:** empty fields on first setup; battery row turns to done; "Your laptop is in!"; viewer and editor limits; share links cannot
  leave their folder; a stopped link answers 410; `am kill` leaves the cloud running (specialUse foreground service); 7 and 20 MiB relay downloads with the screen off (charging); light mode; 200% text
  (only "Documents" splits mid-word).
- **Defects. None is known to come from DT1.** R1, R2, R4, R5 (phone part), R6 and R7 happen on the old build too, on this phone. The
  relay's 1 MiB limit in R5 is in relay code DT1 did not change. R3 and R8 were not compared:
  - **R1 (high):** larger downloads through the relay are cut short and still end as a normal, complete-looking 200. Full: 7 MiB (three times)
    and 20 MiB (25 s, and 54 s with the screen off). Cut: 35 MiB at 22.9 MiB after 22 s; 50 MiB at 23.1 MiB after 29 s and at 21.5 MiB after
    37 s; on the old build, 35 MiB at 11.6 MiB after 223 s on a slow connection. So the cutoff is not a fixed size, and files under 20 MiB may
    be hit as well. The same 50 MiB file is complete over USB. Cause not proven. To check first: the 10 s `STREAM_BACKPRESSURE_TIMEOUT_MILLIS` in
    `RelayServer.kt` together with buffering in front of the relay. The error being hidden from the browser is a defect of its own.
  - **R2 (high):** the console downloads a folder from `/api/download-zip`, which the phone does not have (404). `/api/download-folder` works.
  - **R3 (medium):** the phone's Files tab does not show files added from a browser until something makes it reload.
  - **R4 (high):** after a normal app update the cloud is off, and stays off when the app is opened. Opening the app also sets
    `node_was_running=false`. Old build: same. Opening after a force-stop did bring it back (3 of 3, about 1 s), which hid this at first;
    opening after an `am instrument` run did not.
  - **R5 (medium):** guests cannot add files through a "Look and add" link: the page has no upload control, the phone answers 500 for
    900 KB and 7 MiB files (20 bytes work), and the relay refuses over 1 MiB (413).
  - **R6 (low):** `POST /api/auth/create-invite` always answers 500. `VaultRole.all` holds a null when a role is touched before the list
    (proven in a JVM test). No screen calls it; invites made in the phone app work. Old build: same.
  - **R7 (low):** `/api/download_bulk` with a folder in the selection gives a broken zip (likely a duplicate folder entry). No current screen calls it.
  - **R8 (low):** heartbeats fill the 200-line event list in about 17 minutes. On vivo the battery option is called "Allow background power
    usage", not "Unrestricted".
- **Still DEFERRED_TESTS:** rotation (it ran while the cloud was off, so it does not count); G5 splash icon; owner upload through the relay; SD card, pen drive and pulling a drive out; camera QR scan and a second phone;
  reboot recovery; screen-off upload and unplugged use; TalkBack; Bin erase and empty; password reset; push; same-Wi-Fi direct transfer; 500 MiB files.

### 2026-12-21 — Fixes for R1, R2, R4 and R7: DEFERRED_TESTS on a phone
- **R1, cause proven.** Both the relay's queue and Netty's write timeout gave up after 10 s without room, downloads had a 50 MiB total cap,
  OkHttp on the phone closes the whole relay connection when 16 MiB wait to be sent, and Ktor ends a response normally even when its body fails, so a cut file looked finished. Now the relay offers a window (1 MiB, less when several run at once), the phone
  keeps to it and waits for credit (`RelayDownloads.kt`), the download cap is gone, a reader may pause for 120 s, and a failed download drops the
  connection on both the relay and the phone. A shared file also states its size. At most 32 downloads from one phone run at once. Tested: new
  app code with the old relay behaves as today (it still cuts files). Not tested: the old app with the new relay. **R1 is only gone when
  both the relay and the app are updated.**
- **R2:** the console uses `/api/download-folder` and refuses a zip without its ending.
- **R4:** opening the app turns the cloud back on if it was on before (`NodeAutoStart`). A cloud turned off by hand stays off.
  It does not yet come back by itself after an update, before the app is opened: that needs `BootReceiver`.
- **R7:** a folder in `/api/download_bulk` is no longer written twice.
- **Evidence:** `RelaySlowDownloadTest`, `RelayDownloadsTest`, `FailedDownloadTest`, `NodeAutoStartTest`, two console tests;
  `HostRoutesContractTest` re-recorded with only the two intended changes. On this Mac, the phone's real tunnel and server code through a separate
  relay process: 70 MiB with a 14 s pause gave 70 of 70 MiB on the new relay; the old one gave 28 MiB and ended normally.
- **On a phone, check:** 35, 50 and 100 MiB downloads through the deployed relay, also while browsing; a folder download from the console;
  update the app with the cloud on, open it, and see it come on without a tap; turn it off, close and reopen, and see it stay off.
- **Status:** DEFERRED_TESTS (the phone was unplugged before this run; the relay is not deployed).

### 2026-12-21 — PR #34 on the vivo I2221 with the deployed relay (6ade6f52, live 10:31 UTC)
- **Setup:** relay deployed from main; it serves `index-B7YXGekl.js`. App: `check:gradle` build of `645c9774`, the same code as main
  (APK SHA-256 `61764a53…`), installed over the DT1 build with `install -r` (data kept). Phone on 5G; downloads from this Mac through the relay.
- **R4 (cloud after an update): PASS.** On before the update; off after `install -r` until the app is opened; on again on opening, no tap
  (`node_was_running` stays true). Turned off by hand: stays off after a force-stop and reopen.
- **Old app with the new relay** (never tested before): 35 MiB with a 15 s pause gave 23.8 MiB and ended normally, as expected for the old app.
  Render's front end ends the response normally even when the relay drops the connection.
- **R1, one download: PASS.** 35 MiB, no pause: 35 of 35 MiB, byte for byte, in 107 s. The same file was cut at 22–24 MiB before.
  Slower than before: about 0.33 MB/s, against about 0.8 MB/s for 20 MiB on 12-20.
- **R1, two downloads at once, one pausing 15 s: FAIL.** 35 and 50 MiB both stopped at about 16.6 MiB and ended normally after 135 s. The phone's
  event list shows its relay connection ending with `RELAY_TRANSPORT_RESET class=SocketTimeoutException` and reconnecting. OkHttp's ping
  (every 15 s) got no pong in time. The same case on this Mac (phone code, new relay, no Render, no 5G) passed: 40 and 40 MiB, whole.
  Likely cause, **not proven**: on a slow 5G upload, the phone's pings wait behind up to 2 MiB of download data, and the 15 s ping limit runs
  out. That would also explain the lower speed.
- **Content-Length:** a shared file's size did not reach the browser through Render (no `Content-Length` header), so links opened outside
  the pages still cannot notice a short file. The pages check sizes themselves.
- **Not run (the phone dropped off USB):** 20 MiB with a pause alone; 100 MiB; the console's folder download.
- **Status:** R4 PASS. R1 PARTIAL: fixed for one download, still failing for two at once on 5G.

### 2026-12-21 (evening) — R1 re-run on the vivo I2221 over 5G, deployed relay 6ade6f52
- **Setup:** same vivo I2221 (Android 16, SDK 36). App v1.18 (versionCode 18), installed APK SHA-256 `61764a53…`, the same bytes
  as the local `check:gradle` build of `645c9774` (= main `6ade6f52`; no source file is newer than the APK). Relay serves `index-B7YXGekl.js`.
  Phone on 5G (NR standalone) with Wi-Fi turned off for the runs and back on afterwards. Downloads from this Mac through
  `easy-storage-relay.onrender.com`; share links and the folder request were made with an owner session signed in over `adb forward`.
- **Device state found:** the app's data had been cleared at 17:44 and set up again (new owner account; it now shares the owner's own
  folder, not `EnablitTest`). The old test sign-in was rejected for that reason, not a code fault. With the owner's OK, the test files were copied
  into a new subfolder `EnablitTest-run` (hashes checked against the local copies), and the owner saved the sign-in to a private file.
  Afterwards the subfolder was deleted, the 13 test links revoked, and the test session signed out; the owner's folder is back to its 13 entries.
- **R1, one download: PASS.** 35 MiB, whole, 35 s (about 1 MB/s). **100 MiB: PASS**, whole, 76 s.
- **R1, two at once (35 MiB pausing 15 s + 50 MiB): PASS twice.** Run 1: both whole, 99 s and 128 s. Run 2: both whole, 69 s and 85 s.
- **Three at once (35 MiB pausing 15 s + 50 MiB + 100 MiB): PASS.** First try: 35 and 50 whole (108 s, 149 s); the 100 MiB had no result,
  because the test script's own 230 s limit stopped it (harness limit, not the app). Re-run with no limit: all three whole, 123 s, 158 s and 261 s.
- **Console folder download** (`/api/download-folder`, the endpoint the console's .zip action calls, with an owner token through the relay):
  **PASS.** 16 MiB zip in 14 s; valid zip; all five files match by hash, the `inner/` folder is present, no duplicate folder entry (R7).
  The console page itself was not driven in a browser: that needs the password typed into the live console, which the test rules don't allow.
  Its whole-zip check (`assertWholeZip`) is covered by `ui-repair-console.spec.ts`.
- **Phone event log:** the only relay drop was at 14:42:28 UTC, when Wi-Fi was turned off (`RELAY_TRANSPORT_RESET class=SocketException`,
  reconnected in 2 s). From 14:42:30 to 15:03:08 UTC, which covers every run above, the phone logged only heartbeats: no
  `SocketTimeoutException`, no reconnect.
- **20 MiB with a pause alone** (open from the morning): not run as such. The pause case is covered by the 35 MiB download pausing 15 s
  in every concurrent run above.
- **The morning failure did not reproduce** (two downloads cut at about 16.6 MiB, after OkHttp's ping timed out). End-to-end relay
  throughput tonight was 0.7–1.4 MB/s, against about 0.33 MB/s this morning. The cause was then found locally (next entry).
  **Classification:** a code fault that shows only on a slow upload.
- **Render (infrastructure, not code):** no `Content-Length` reached the browser on any download, shared file or zip.
- **Diagnosability (code, R8):** heartbeats every 5 s fill the 200-entry event list in about 16 minutes, and the list can only be read on screen,
  so collecting this evidence took long scrolling.
- **Status:** R1 still PARTIAL/open. PASS under tonight's 5G conditions: one, two and three at once, 100 MiB, and the folder zip endpoint.
  The morning FAIL was not reproduced on the phone; its cause is in the next entry. Still deferred: the slow-upload case, and clicking the console's .zip action in a browser.

### 2026-12-21 (night) — Cause of the two-at-once cut: local reproduction on a slowed upload
- **Setup (this Mac, no phone):** the phone's real tunnel code (`RelayTunnelClient`, `nodeEngine`, `respondTrackedDownload`) in a temporary
  JVM test, a separately started relay from `main` (`:relay:installDist`), and a TCP proxy between them that releases the phone's upload
  at a fixed rate from a deep buffer (up to 4 MiB, like a cellular link). Downloads go to the relay directly. The temporary test, relay and proxy were removed afterwards.
- **Results:**

  | Run | Upload | Downloads | Queued on the upload | Result |
  |---|---|---|---|---|
  | A | 100 KB/s | 2 × 4 MiB, one pausing 15 s | 1.6–2.0 MiB | **FAIL**: tunnel reset at 30 s, both cut at 1.52 MiB |
  | B | 100 KB/s | 1 × 4 MiB | ≤ 1 MiB | PASS, whole, no reset |
  | C | 100 KB/s | 2 × 4 MiB, no pause | 2.0 MiB | **FAIL**: same as A (the pause makes no difference) |
  | D | 250 KB/s | 2 × 6 MiB | 2.0 MiB | PASS, both whole, no reset |
  | E | 55 KB/s | 1 × 2 MiB | 0.96 MiB | **FAIL**: tunnel reset at 30 s, cut at 1.77 MiB |

  Every failure has the morning's signature: `RELAY_TRANSPORT_RESET class=SocketTimeoutException`, thrown from OkHttp's
  `RealWebSocket.writePingFrame`. Locally the downloads failed visibly; through Render they end normally (earlier entries).
- **Cause (confirmed):** the relay lets each phone keep up to its window of download data unacknowledged: 1 MiB for one download,
  2 MiB (`STREAM_WINDOW_BUDGET_BYTES`) for two or more. On the phone's upload, that data sits in network buffers ahead of the tunnel's
  ping. OkHttp pings every 15 s and closes the tunnel if the pong has not come back by the next ping. So the tunnel, and every transfer on it,
  dies whenever **data in flight ÷ upload speed > about 15 s**: below about 140 KB/s with two or more downloads, below about 70 KB/s with one.
  This morning's 5G averaged about 0.25 MB/s for the two downloads; a dip below 140 KB/s for one ping interval is enough. That last step is inferred, not measured.
- **Classification:** code fault (window sized in bytes, not in time), exposed by slow or uneven uploads. Not a device fault.
- **Fix options (not implemented; tunnel streaming and a relay deploy both need the owner's approval):**
  (a) lower `STREAM_WINDOW_BUDGET_BYTES`: one constant, but it only moves the threshold, and it caps speed on fast, distant links;
  (b) size each window from the measured upload rate on the relay (for example at most about 5 s of data). The phone already follows
  `flowWindowBytes`, so this reaches every new app with no APK update;
  (c) a longer OkHttp ping interval on the phone: needs a new APK, only moves the threshold, and makes dead links slower to notice.
- **Status:** cause known; fixed by option (b) in the next entry.

### 2026-12-21 (night) — Fix (b): the relay sizes each phone's download allowance from its upload speed
- **Change (relay only; not committed, not deployed):** new `UploadPacer`, one per phone connection.
  - It measures what arrived from the phone over the last 2 s and lets the phone have at most about 3 s of that on its way, all
    downloads together: at least 64 KiB, at most the former 2 MiB budget. Downloads start small (64 KiB on a phone not yet measured)
    and grow by credit beyond what the browser took.
  - It counts each download with any allowance as at least one whole 64 KiB piece, because the phone sends a whole piece whenever any
    allowance is left. Without that, 16 downloads queued 10.5 s at 100 KB/s in the simulation.
  - A new download's request waits (up to 30 s, then goes anyway) until a piece of room is set aside for it. While one waits, the
    running downloads get one piece less. Without that, a second download asked for while one ran at 30 or 55 KB/s never got in
    within 60 s in the simulation, because every freed piece went straight back to the first.
  - Credit goes only to downloads the phone has started (earlier credit would be dropped, or counted twice), and downloads take turns.
  - Per download, the existing bound on what is on its way plus what waits for the browser (1 MiB, or the budget ÷ downloads) stays.
  - No app change: apps since PR #34 already follow `flowWindowBytes` and credit. Older apps that do not pace are unaffected.
- **Unit tests:** `UploadPacerTest` (11) simulates a phone's upload, sending a 64 KiB piece whenever it has allowance, with
  per-download windows assigned as `registerStream` does:
  - 2 downloads at 100 KB/s, 1 at 55 KB/s, and 32 asked for at once at 100 and 55 KB/s: a ping never waits 5 s, and the upload stays over 80 % busy;
  - a second download asked for 5 s into a first, at 30, 55 and 100 KB/s, gets in within 3 s;
  - 20 MB/s still delivers over 80 %; four downloads share fairly; a browser that stops reading holds back only its own download;
  - a stalled download stays within its window; a phone that oversends is stopped; no credit before start; room is set aside on admission.
  `RelaySlowDownloadTest`: the fake phone now keeps credit per download; 30 downloads asked for at once start in turn and all
  finish whole, and what the phone may send but has not, all downloads together, never exceeds the 2 MiB budget plus one piece
  each (OkHttp closes the tunnel at 16 MiB). `:relay:build`: 98 tests, 0 failed, 0 skipped.
- **Local runs on the final relay** (phone's real tunnel code, relay from `installDist`, slowed proxy, as above):

  | Run | Upload | Downloads | Queued at most | Result |
  |---|---|---|---|---|
  | A | 100 KB/s | 2 × 4 MiB, one pausing 15 s | 244 KiB (≈ 2.4 s) | old relay FAIL → **PASS**, both whole, 8 MiB in 87 s (link fully used) |
  | M | 55 KB/s | 16 × 128 KiB at once | 86 KiB (≈ 1.6 s) | **PASS**, all 16 whole in 40 s. Not run on the old relay; by arithmetic it would queue all 2 MiB at once, about 38 s |
  | F | 5 MB/s | 2 × 20 MiB | 1.5 MiB (0.3 s) | **PASS**, 40 MiB in 9.4 s (about 90 % of the link; run just before the waiting change) |

  E (55 KB/s, 1 × 2 MiB) and D (250 KB/s, 2 × 6 MiB) passed on an earlier version of the fix: whole, about 3 s queued at most,
  and D as fast as the old relay (53 s against 52 s). No tunnel reset in any run.
- **Cost on a long round trip** (5 MB/s, 150 ms added each way, old relay built from `6ade6f52` in a separate worktree, one run each):
  16 × 1 MiB at once took 7.8 s against 6.8 s; one 20 MiB took 12.3 s against 11.0 s. About 1 s slower, from starting at 64 KiB
  and growing each round trip. The old relay queued up to 3.9 MB on the upload in that run; the new one at most 85 KiB.
- **Remaining limits (by design):**
  - Credit already given cannot be taken back. An upload that falls to under a fifth of its speed within the 2 s it is measured
    over can still delay a ping past 15 s.
  - A new download held more than 30 s for room starts anyway, adding a piece. In the simulation, 32 long downloads asked for at
    once at 55 KB/s took 37 s for the last one to get in.
  - After 2 s idle the measured speed is gone, so each new burst starts again at 64 KiB (the cost above).
- **Status:** R1 fixed in code for slow uploads (tested at 30–100 KB/s, 1 to 32 downloads, in simulation and with the phone's real
  tunnel code). Not deployed. DEFERRED_TESTS after a Render deploy (needs the owner's approval): two or more downloads at once on
  the phone over a weak signal, and a 100 MiB download on 5G to confirm speed.

### 2026-12-21 (late night) — Relay fix (b) live: downloads on the vivo I2221 over 5G

- **Setup:** vivo I2221, Android 16, app v1.18, APK SHA-256 `61764a53…` (unchanged; the fix is relay-only). Live relay deployed by
  Render from merge commit `b868a208` (PR #35), live at 17:51 UTC; `/api/relay/status` ready, phone node connected. Wi-Fi off;
  Jio True5G NR SA, band n78, signal level 4 of 4 (SS-RSRP −84 dBm, SINR 11 dB): a **strong** signal, not a weak one.
  Test files copied on the phone into `AllFormatConverter/EnablitTest-run` (hashes match the Mac's copies); the owner's 13 entries
  untouched. Downloads from the Mac through public share links on the live relay, each checked by SHA-256.
- **Results:**

  | Run | Downloads | Result | 12-21 evening, old relay |
  |---|---|---|---|
  | A | 1 × 100 MiB | whole, 83 s | whole, 76 s |
  | B | 35 MiB pausing 15 s + 50 MiB | **both cut** at 14.0 and 15.7 MiB after 37 s, ended normally (see below) | whole twice: 69/85 s, 99/128 s |
  | B2 | same | both whole: 50 MiB 35 s, 35 MiB 43 s | |
  | B3 | same | both whole: 50 MiB 36 s, 35 MiB 40 s | |
  | C | 35 MiB pausing 15 s + 50 + 100 MiB | all whole: 89, 117, 162 s | all whole: 123, 158, 261 s |
  | D | 8 × 3 MiB at once | all whole, last at 27 s | not run |

- **The cut in B:** the phone's event list shows `WEBSOCKET_SESSION_END frames=546` at 17:55:22 UTC, then
  `RELAY_TRANSPORT_RESET class=SocketException` thrown from `SocketInputStream.socketRead0` inside Conscrypt's TLS read: the
  connection was reset under the phone while it was reading. This is **not** the ping timeout of the earlier entries
  (`SocketTimeoutException` in `writePingFrame`). The phone reconnected in 2 s. The same reset happened once before any test, at
  17:52:40 UTC, on a tunnel that had carried 2 frames in 92 s (no download running). The relay did not restart (`relay_requests_total`
  counted every test request since before A) and its own close paths send a WebSocket close frame, not a reset. No reset from
  about 18:01 UTC to the end, covering B2 and B3.
- **Classification:** network-level reset between phone and relay (Jio's 5G path or Render's front end; which one is not proven),
  not the window fault fixed in PR #35. One reset in about 13 minutes of tests, plus one idle. Through Render the cut downloads
  still end as if finished (known; Render strips `Content-Length`).
- **Speed:** one 100 MiB download is about the same as before (83 s against 76 s, one run each on a live network). Two and three
  at once were faster than on the old relay in every run that completed.
- **Status:** fix (b) verified on the phone on a strong 5G signal. DEFERRED_TESTS: two or more downloads at once on a weak signal
  (needs the phone moved to a poor-coverage spot; downloads can run from the Mac without USB, the event list read afterwards).
  Open: the idle/early tunnel resets above; watch for them in later runs.
- **Weak-signal run: not run** (owner chose to skip it this session); stays in DEFERRED_TESTS.
- **Cleanup:** 18 test links revoked (0 left), `EnablitTest-run` deleted (`AllFormatConverter` back to its 13 entries), API session
  signed out (401 after), USB port forward removed, Wi-Fi back on; node online on the relay.

### 2026-12-22 — Console: resizable sidebar, batch progress, no reload flash, file preview (DEFERRED_TESTS)

Built and tested against the browser fixtures only (relay-auth suite 334/334, 7 new in `console-layout-preview.spec.ts`).
Needs a phone and the live relay:
- [ ] Preview a photo, a PDF and a text file from the phone's drive through the relay; each shows, and a large one says it is too big.
- [ ] Play a video (over 100 MB) from the drive in the details panel: it starts without downloading whole, and seeking works
      (`/api/media/token` + `/api/file-content` with `Range`, through Render).
- [ ] Send 5+ files at once: the dock shows one bar for the batch ("n of N done"), and the file list does not flash.

### 2026-12-22 — Boot screen and screen motion, app and console (DEFERRED_TESTS)

Built and tested locally (app unit tests incl. `EnablitLoaderMotionTest`, `ScreenMotionTest`; relay-auth 338/338 with
`boot-and-motion.spec.ts`). Needs a phone:
- [ ] Cold start: the system splash, then "enablit" draws itself in (about 1 s) and fades; a tap skips it; it does not
      replay on rotation or when a join link opens the running app. With "Remove animations" on: the still word, briefly.
- [ ] Switching bottom tabs, More → Users/Diagnostics, opening the QR scanner, and opening folders in Files fade through
      smoothly (no flicker, no jump), and are instant with "Remove animations".
- [ ] The phone-hosted console (needs a new APK): the boot screen on load, and sections rising in.

### 2026-12-22 (night) — vivo I2221: boot screen, screen motion, SecureVault off, preview streaming via the live relay

- **Setup:** vivo I2221, Android 16. Debug APK from `main` `bc574063` (PRs #36, #37), installed with `install -r` (data kept);
  then rebuilt with the folder-fade fix below (APK SHA-256 `67d57fc3…`, still 1.18 / code 18). Live relay serving
  `index-F4Zr9Avy.js`; phone node connected. Phone on Wi-Fi, strong signal.
- **Boot screen (app): PASS.** Cold start: "enablit" draws in (frames at ~0.3 s show strokes mid-draw, ~1 s the whole
  word), then Home. Reopening the running app does not replay it. A tap during it skips it (Home 0.45 s after the tap).
- **Screen motion (app): PASS after a fix.** Screen recordings (frame sheets) show tab changes fading through: old
  screen out in ~0.1 s, new in over ~0.2 s, no flicker. **Defect found and fixed:** opening a folder in Files faded twice;
  the outgoing list redrew with the new folder's half-loaded state ("This folder is empty" at full strength, then
  out, then in). Fix in `FilesScreenV2`: each side of the fade draws its own snapshot, and a load under 250 ms shows no
  loading frame. Rechecked on the phone: one fade out, one fade in, both opening a folder and going up.
- **SecureVault off (app): PASS.** The existing empty `SecureVault` folder (made by the older app) stays on the drive,
  untouched; Files lists 50 of the drive's 51 entries (51 of 52 with the test folder) — the vault folder is not shown.
- **Preview streaming through the live relay: PASS.** `/api/media/token` for a 100 MiB file (path as listed), then
  `/api/file-content?path&token&nodeId` through Render: `Range: bytes=52428800-52430847` → 206, correct `Content-Range`,
  2 048 bytes equal to the source, 0.83 s; the last 2 KiB the same, 0.84 s; no range → 200, first 1 MB equal. No token →
  401; the token on another path → 401. So a video preview can seek through the relay.
- **Phone-hosted console: PASS** for the bundle (`index-F4Zr9Avy.js` from the APK) and the boot screen drawing in.
- **Not run:**
  - "Remove animations" (a system setting; not changed without the owner);
  - rotation;
  - the console's preview and 5+ file batch in a signed-in browser (needs the owner's password typed into the console).
- **Tester error:** a Back press left Enablit at the Files root, and the next tap landed on Google Messages' conversation
  list; nothing was opened or sent. Taps are now guarded to run only while Enablit is in front.
- **Cleanup:** test folder deleted (back to 51 entries), no share links, session signed out (401 after), port forward
  removed; node connected.

### 2026-12-22 — Activity's "files … Interrupted" entries: origin and cause (from the phone's transfer journal)

- **Source:** `files/native-transfers-v1.json` read with `run-as` (debug APK), 83 records. The 200-line event list was
  already reset by the day's installs.
- **Your uploads (23:39–00:02):** 39 videos (26 .MOV, 13 .MP4); 38 completed; one .MOV CANCELLED after all
  18 081 240 bytes arrived. It is not on the drive (no upload-journal entry either).
- **The 12 "files" entries (23:45–00:19):** downloads over the direct WebRTC link (`HOST_WEBRTC`), 16 397 → 19 556 bytes,
  every one fully sent (sent = total) yet INTERRUPTED. They are not files: they are the web console's folder
  listings (`GET /api/files`), named after the last path segment. Sizes grow by ~350 bytes per file added, matching
  the uploads in between; the first appears exactly when the listing passed 16 348 bytes (about 45 files).
- **Cause (code, two halves):**
  1. Phone, `WebRTCPeer.kt` ~780–838: over the direct link, any GET reply larger than one 16 348-byte chunk is
     streamed (`res-start` + binary frames) and recorded in Activity as a user-visible download named after the path.
  2. Browser, `ui/src/app/hooks/p2pTransport.ts` ~603–610: for ordinary requests it only understands a one-message
     `res` reply; a streamed reply is ignored, never acknowledged. The phone waits 30 s for acknowledgements
     (`StreamingDownloadSession`), times out, and marks the entry INTERRUPTED. The browser's request waits up to
     120 s × 3 attempts before the console falls back to the relay, so large folder listings over the direct link are
     slow, not just mislabelled.
- **The 2 FAILED downloads** (`rel-35.bin`, `big50.bin`, 23:25) were the tester's own run B (network reset), not owner files.
- **Classification:** code defect (WebRTC path, phone and browser), not a device or network fault. Not fixed yet.
- **Fix (branch `fix/p2p-streamed-replies`, not merged):**
  - Browser (`p2pTransport.ts`): a streamed reply for a pending request is assembled in order, each piece
    acknowledged with `download_progress`, then checked against the declared size and the phone's SHA-256 before it
    resolves. A refused reply (over 16 MiB, out of order, wrong size or hash) goes straight to the relay with no
    direct-link retries, and the phone is told to stop.
  - Phone (`WebRTCPeer.kt`, `isUserFileTransfer`): only `/api/download*`, `/api/file-content` and `/api/stream`
    replies are listed in Activity; other API replies are streamed but not shown.
  - Tests: `p2p-streamed-reply.spec.ts` (4), `DirectReplyTrackingTest` (2); relay-auth 342/342; app unit tests pass.
  - APK `1ff0b0e0…` installed on the vivo; it starts, and the node reconnects.
  - DEFERRED_TESTS: after the console is deployed, open a folder of 45+ files over the direct link. It should load at
    once, and Activity should gain no "files" entry. The 12 old entries stay in history until "Clear list".

### 2026-12-22 (late) — Folder upload, delete "stuck", steady transfer status; phone findings (vivo I2221)

- **Shared folder changed:** the phone now shares `DCIM/Camera` (3 320 items), not `AllFormatConverter`; the earlier
  "back to 51 entries" checks describe the old folder. Two items the owner binned at 01:08 and 01:17 sit in
  `AllFormatConverter/.trash` (untouched). Tester data written to the camera roll (`EnablitTest-run`, test files only)
  was moved to the Bin and erased each time; an empty `DCIM/Camera/.trash` (the app's Bin) remains.
- **Steady status (app): PASS.** Recorded during an 8 MB upload: the badge reads "Uploading" throughout. The caption said
  "Waiting for your phone to confirm" for ~8 s while the phone saved; it now stays at "99% done" until confirmed.
  Home's weather no longer counts a between-chunks wait as idle.
- **Role header (node-core): fixed.** Every reply carried `X-Vault-Role` once per item checked: a camera-roll listing
  sent it 3 322 times (≈66 KB of headers). Now once per reply (`setVaultRoleHeader`); confirmed on the phone (6 header
  lines). Side effect, intended: download activity entries were silently lost (the header write after the body threw)
  and are now recorded; the host-routes contract was re-recorded with exactly those differences.
- **Large-folder speed (phone), measured on the 3 320-item camera roll:**

  | Operation | Before | After |
  |---|---|---|
  | Read 100 bytes of one photo | 13–18 s | 0.3 s |
  | Look up a missing name | 46 s | 0.08 s |
  | Upload into a new nested folder (2 MB) | > 2 min | 3.4 s |
  | Move a folder to the Bin | 31–96 s | 2.3 s |
  | Erase from the Bin | 3–26 s | 0.3 s |
  | One page of the folder listing | 20 s | 24.5 s (**not fixed**) |

  Cause: names were found by listing the folder and asking each child its name (`resolveFilePath`, `findFile`).
  Now `resolveFilePath` uses `child()`, and `SafChildren` looks a name up directly for path-style ids (phone storage,
  SD cards, USB drives) with one small query, checked for exact name and parentage, falling back to one listing
  otherwise.
- **Open:** a listing page of the 3 320-item folder still takes ~24 s (one provider query over all items plus a
  permission check per item before paging). Not diagnosed further: the phone left USB.
- **DEFERRED_TESTS:** the console's folder upload (picker and drag) and delete in a signed-in browser after deploy;
  "Remove animations"; the listing speed fix.

### 2026-12-22 (late) — Transfers speed; large folders opening (code fixed, phone not connected)

- **Speed "Not measured yet":** the console never measured speed (`activeSpeed` was never passed). Now measured in the
  browser from bytes moved over the last 4 s (`transferSpeed.ts`), shown on the Transfers page and in the sidebar;
  a starting point is taken when moving begins. The Transfers page's drop area now walks dropped folders too.
- **A 3 000-item folder stuck on "Opening your files":** the console fetched every page (100 items each, 34 for the
  camera roll) before showing anything, and every page made the phone list the whole folder again and re-check
  the session (re-parsing all sign-in state under a lock) once per item: about 20 s a page, over 10 minutes in all.
  - Phone: the caller's access is checked once per listing (`pathAccess`); a folder's listing is kept for 8 s
    (`FolderListingCache`) and dropped before and after any change made through the node.
  - Console: 500 items a page; the first page shows at once with "Loading N of M…" while the rest arrives (a background
    refresh still swaps only when complete); folders up to 200 000 items (was 10 000); grids drawn 240 at a time.
  - Tests: `FolderListingCacheTest` (4), `large-folders-and-speed.spec.ts` (3); relay-auth 349/349; JVM suites pass.
- **DEFERRED_TESTS (phone):** open the 3 320-item camera roll in the console and time the first files on screen and
  the whole listing; watch the Transfers speed during a large upload through the relay. APK `0007c0df…` is built, not
  installed (the phone left USB).

### 2026-12-22 (night) — New look (soft neo-brutalist) (built, phone not connected)

- **DEFERRED_TESTS (phone):** Home, Files, Activity, Sharing, More, setup and a dialog in light and dark; the cloud card and
  the red buttons sink when pressed, and stay still with "Remove animations"; a folder's three-dot menu opens at its card;
  scrolling a folder with 3 000 items stays smooth; TalkBack reads "44% done" on a moving file.

### 2026-12-22 (midday) — vivo I2221: new look, large folder, uploads through the live relay

- **Setup:** debug APK from `main` `57e1483b` (PR #39), SHA-256 `ab084419…`, 1.18 / code 18, installed with `install -r` (data kept). Live
  relay serving `index-Df2Ux19O.js`. Shared folder `DCIM/Camera`, 3 320 items. Phone on Wi-Fi and USB.
- **New look: PASS.** Home, Activity, Sharing and More in dark and light, Files in dark; folder cards, tints and the "Stop sending"
  dialog. The red button and the cloud card sink while held and do not fire when the touch is cancelled. A folder's menu opens at its
  card and Back closes only the menu. Scrolling 3 320 items: median frame 13 ms, 95th percentile 29–40 ms, 4.5–8 % janky (debug build).
- **Large folder listing (500 a page): PASS.** USB: first page 2.3 s, all 3 320 in 3.0 s (was ~24 s a page). Live relay, one kept-open
  connection: first page 2.9–3.2 s, all in 6.4–8.0 s (3 runs).
- **Uploads through the relay: PASS.** 20 MiB in 26.6 s, SHA-256 equal on the phone; badge "Uploading" throughout. Files into new nested
  folders: 1.8–2.5 s each. Stop on the phone cancels. Delete to the Bin 0.9–1.4 s, erase 0.6 s.
- **No crash or ANR**; exits were only the updates and the tester's force-stops. No "files" entries in the transfer journal (the direct
  link was not exercised).
- **Defects found (fixed the same day, see the next entry):**
  1. Home shows grey placeholders ~6 s on a cold start and 4–5 s on every return to the app. `dashboardLoading` waits for
     `StorageAccessUiState.CHECKING`, which lasts until the whole folder is listed, and `MainActivity.onResume` re-lists every time.
  2. Turning the phone sideways returns to Home: `currentTab` in `MainAppContainerV2` is `remember`, not saved.
  3. The phone's Files tab does not show files that arrive while the app is open until Refresh or returning to the app.
- **Tester network:** from this Mac, connections to one or other of Render's two addresses timed out at times (75 s stalls with a new
  connection per request). Not a relay fault: the kept-open runs had none.
- **Cleanup:** test folders binned and erased (back to 3 320 items, Bin empty), theme back to Dark, session signed out, port forward
  removed. The transfer history gained six test entries.
- **DEFERRED_TESTS:** in a signed-in browser: live speed on Transfers, folder picker and drag, delete, preview, a 45+ file folder over
  the direct link. Also "Remove animations", TalkBack on a moving file, Files in light, weak-signal downloads.

### 2026-12-22 (afternoon) — vivo I2221: the three fixes (branch `fix/home-rotation-files-refresh`)

- **Setup:** debug APK `f15c25c5…` over the previous one, same 3 320-item camera-roll folder.
- **Home: PASS.** Cold start: the logo, then Home, about 2 s from launch, no grey placeholders (was ~6 s of them). Returning to the app:
  none in 3 of 3 (was 4–5 s each time). Home no longer waits for the file list, and coming back re-reads it behind the shown one.
- **Files that arrive: PASS.** With Files open and nobody touching the phone: a new folder shows in the 3 320-item list within 5–8 s, four
  uploads into an open folder within 5 s, a browser's delete within 5 s (each includes ~2.5 s of the tester's screen reader).
  Leaving and returning keeps the open folder.
- **Found while testing, fixed:** with the open folder deleted from a browser, the phone said the USB drive may be unplugged. It now
  steps up to the nearest folder that still exists.
- **Final build `96a5cab4…`** adds one more fix: at the top of a list, an arriving file that sorts first was left hidden just above it. On
  the phone it now shows by itself (2.7 s), and a list scrolled down does not move. `FilesArrivalTest` (opt-in) covers both.
- **Turning the phone: DEFERRED_TESTS.** `RotationKeepsScreenTest` (opt-in, `-PgraphiteShots`) fails on the old code and passes now;
  not yet done by hand on a phone. Done by hand later the same day on a V2238, see the next entry.
- **Cleanup:** test items erased (3 320, Bin empty), session signed out, port forward removed. No crashes.

### 2026-12-22 (13:15-14:15) — vivo V2238 (Android 14, 720 x 1612, Helio G80), USB: signed-in console and the rest of the list

- **Setup:** debug APK `97361853…` from merged `main` (`ce5a6584`), first install. Shared folder `Android/media` (the owner's choice, picked on
  the phone). Generated test account; test files only in `EnablitTest-run`. The console was driven in headless Chrome on the phone's own page over
  `adb forward`, every other host blocked. So these results are **not** over the relay or the direct link.
- **PASS:** first-time setup (blank fields, laptop sign-in noticed), sign-in 1.3 s, the Sign out button (sign-in page, also after a reload); 40 MB and 60 MB uploads with equal SHA-256;
  folder picker (6 nested files); a real folder dropped from the computer (6 nested files); Files in light and dark; a new file shows on the
  phone in 2.7 s and a deleted one goes in 2.8 s; **turning the phone by hand:** the activity was rebuilt four times and the open folder stayed.
  Delete a small folder in the console (2 s, dialog closes), Bin list, put back, erase. No crash or ANR.
- **Large folder (3 000 files, this slower phone):** first files after 8.9 s, all counted about 3 s later.
- **PASS with the reply header cleaned in the test page:** photo, video (plays and seeks), text and PDF previews.
- **Defects found** (fixed in code later the same day, see the next entry):
  1. **Previews and downloads fail on the page the phone serves itself**: "response length does not match the file listing". `/api/file-content` sends
     `Content-Length` and `Content-Type` twice (`NodeFileRoutes.kt`, `header(...)` plus `respondBytesWriter(contentLength = ...)`), so the
     browser reads `56777, 56777`. Checked through the relay: the duplicate is dropped there and the file arrives whole. Previews never use
     the direct link (`CONTROL_EXCLUSIONS`). `NodeDownloadRoutes.kt` also sets the length by hand; the single-file download was seen failing with the same message.
  2. **Deleting a 3 000-file folder takes 86 s and the console's dialog stays on "Moving…"**. Other requests meanwhile waited up to 30 s or
     timed out. Put back 23 s, erase 59 s. The phone gives up on a relayed request after 20 s (`RelayControlRequests`; the relay itself waits 45 s), so online this probably ends in an error although the delete finishes (not tested). Delete in the console was seen stuck for 50 s; the times are from direct requests.
  3. **Small files take about 2 s each** (`complete` alone 0.9-1.4 s, phone load average 22-24), one after the other: 3 000 would take well over an hour.
  4. **Put back does not update the open folder in the console**: the item shows only after Refresh (2 of 2).
  5. Minor: speed reads "0 bytes/s" for the first ~8 s of an upload, and Transfers says "Nothing moving right now" for the first moments while
     the corner card says "Sending 1 file".
- **Cleanup:** test files erased (main folder back to 13 items, Bin empty), signed out, port forward removed. An empty `.trash` stays. Test sessions
  from closed browser pages expire within 24 h. The generated test account is still the phone's owner account: the owner resets it under More.
- **DEFERRED_TESTS:** the console over the relay and the direct link in a browser the owner signs in to (speed, 45+ file folder, a large
  delete); "Remove animations"; TalkBack on a moving file; weak-signal downloads.

### 2026-12-22 — Large deletes, small files, put back, previews (branch `fix/large-delete-small-uploads`): DEFERRED_TESTS

Fixed and tested on the computer only; no phone was connected. **None of the times below has been measured on a phone yet.** Repeat on the V2238 against
the times in the entry above (needs a sign-in the owner agrees to):
- **Delete, put back and erase a 3 000-file folder** (86 s, 23 s, 59 s before). Expected: the dialog closes within about 2 s, the folder leaves the list, a
  "Moving … to the Bin" line shows until it ends, other pages answer meanwhile. The check before the move should drop from about a minute to seconds;
  the move itself is Android's own work and will probably still take about 20 s, and the erase about as long as before.
- **The same delete over the relay** in a browser the owner signs in to: no error after 20 s.
- **About 50 small files** (about 2 s each before): time per file, and no "busy" failures over the relay with three at a time.
- **More than 512 files in one upload.** Before this branch the 513th file ever sent to a phone was refused (finished receipts were never removed). Found by reading the code, reproduced by a unit test, never seen on a phone.
- **Photo, video, text and PDF previews, and a download, on the phone's own page** with no change to the test page.
- Put back shows in the open folder; the speed says "Measuring…" before the first part arrives.

### 2026-12-22 (17:35-18:00) — vivo V2238, USB: large deletes measured; every folder empty after Android restarted its file service

- **Setup:** debug APK `3a8b5100…` (merged `main`, `27d86492`) installed over the old one, data kept; the cloud came back by itself. Owner account reset with
  the owner's OK, new generated test account. Same 3 000 files as at midday, in `EnablitTest-run`; console in headless Chrome over `adb forward`, so
  **not** over the relay. Phone load average 20-24, as at midday.
- **PASS, 3 000-file folder** (before → now):
  | | before | now | the request is answered after |
  |---|---|---|---|
  | Move to the Bin | 86 s | 20-22 s | 5.2 s (`202`) |
  | Put back | 23 s | 25 s | 5.2 s (`202`) |
  | Erase | 59 s | 47 s | not measured separately |

  Console: the delete and erase dialogs close after 1.8 s; the folder leaves the list at once, "Moving Big folder to the Bin… You can carry on meanwhile."; another
  folder opened in 0.2 s during the move; "Your phone is working on this…" in the Bin; put back shows in the open folder without Refresh; no error shown.
- **Remaining wait:** while the folder is being moved, single listing requests still waited up to 9 s (delete) and 21 s (put back). During an erase nothing waited over 2.1 s.
- **DEFECT, fixed in code the same day, not yet checked on a phone: an empty answer from Android's file service is shown as an empty folder.** 17:49:18 Android killed `com.android.externalstorage` (low
  memory); it was started again at 17:52:28 and from then on every folder listing came back empty, while single files still opened and all files were on the disk.
  `/api/files` said `200, total 0` for the main folder and 404 for folders inside it; the phone's Files screen lost its rows after Refresh. Restarting
  Enablit did not help. Not known: why the restarted service lists nothing (an earlier restart at 17:38 was fine), and whether another restart of it or a
  reboot clears it. A file search over the whole phone, run by mistake from the test script about then, may have added to the memory pressure.
  Cause in code: `SafHostStorage.list` turned a null cursor into an empty list, and neither it nor the Files screen could tell a wrong empty answer from an empty folder.
  **Fix:** every folder read goes through `SafListing`, which checks an empty answer against something that must be there and otherwise reports
  `503 STORAGE_NOT_ANSWERING`. The same symptom is reproduced in a fake drive (`SilentStorageTest`, `HostRoutesContractTest`), not on the phone: the
  owner declined restarting Android's file service. Why the service lists nothing is still unknown, and Enablit cannot repair it.
- **Stopped by the owner** after this. **Cleanup NOT done:** the phone was unplugged first. Still on it: `Android/media/EnablitTest-run` (4 test files; the 3 000 are
  erased), the generated test account, and one test session (expires within 24 h; its token is deleted here).
- **DEFERRED_TESTS:** 50 small files (time per file); more than 512 files (the phone holds 63 receipts); previews and a download on the phone's own
  page; "Measuring…"; the large delete over the relay.
  Added with the fix: folders still open normally and an empty folder still says it is empty (V2238, and a USB drive); unplugging a drive says the storage
  isn't answering; if Android's file service fails this way again, the console and the Files screen say so and nothing is deleted by a folder sync.

### 2026-12-23 (00:36-01:02) — vivo I2221, USB: small files, 520 files at once, previews, large deletes over the relay

- **Setup:** debug APK `f031940f…` (merged `main`, `135aeae5`) installed over the old one, data kept. This is the I2221, not the V2238 of the entry above. Console in
  headless Chrome over `adb forward`, signed in by session token; "over the relay" means API calls through the public relay. Load average 7-17.
- **PASS**
  - Folders open normally, an empty folder says it is empty, no false "storage isn't answering".
  - 50 small files: 20.9 s, 0.42 s each (about 2 s each before). 520 more in one upload: 233 s, 0.45 s each, no refusals. All 570 on the phone with the same SHA-256.
  - Photo, video (plays, jumps), text and PDF previews, and JPG, MP4 and PDF downloads with the same bytes, on the phone's own page.
  - 3 000-file folder **over the relay**: to the Bin 22.9 s and 12.8 s (two runs), put back 5.1 s, erase 23.6 s. No request failed; other requests waited up to 7.1 s.
  - No crash. Android had ended Enablit for low memory at 00:05, before the run; it was not running when the test began.
- **DEFECT, fixed and re-checked on this phone with the new console:** the speed said "0 bytes/s" between two parts of a large file when parts arrive more than 4 s apart (20 MB at 6 Mbit/s).
  "Measuring…" before the first part is right. After the fix, the same upload: "Measuring…" for 14 s, then 330-700 KB/s to the end (true average 650), never 0.
- **Found:** a whole 3 000-item list in one request works over the cable (2.8 s) but not through the relay (502, 504): it has to come in parts. Each part of 500 took 1-4 s
  because the phone looked the folder up again through its 3 322-item parent. Files came in no order. All three are dealt with on `feat/console-file-pages`.
- **New page view, console only, against this phone** (its app still the old one): first page after 5.1 s, page turns 56 ms, 100 files drawn, whole list after 19-33 s.
- **Cleanup:** test folder erased, Bin empty, signed out, port forward removed. The main folder has 3 322 items instead of 3 320: two new folders, `Docs` and `new`, dated
  00:53-01:00. No test script makes them. A screenshot from the owner shows `new` as a move destination, so they are treated as the owner's and left alone.
- **DEFERRED_TESTS:** with an APK from `feat/console-file-pages`: files in name order across pages, time until the whole 3 000-item list is there.
  Also from that branch, only inside an own test folder:
  - Console, on a freshly loaded page: dragging across files and Shift, the message after a move, and the "Enablit was updated" line in a tab left open during an update.
  - Console: pictures on the cards for photos (one taken upright), videos and PDFs, over the cable and over the relay, and that they don't slow a running upload;
    moving files and folders, also onto a name that is taken; the console in the phone's own browser, upright and sideways.
  - App: the folder path, sorting, list and pictures, the place kept in a long folder, the drag handle; the viewer with photo, video, sound, PDF, text and a damaged file,
    turning the phone with a file open, "open in another app"; the messages after delete, rename, new folder and transfers; all of it on a USB drive and after unplugging it.
  Still open from the V2238: its leftover test folder and temporary account, the empty-folder fix on that phone and with a USB drive.

### 2026-12-23 — Required app updates (branch `feat/required-app-update`): DEFERRED_TESTS

- **Needs Google Play** (Play Console account, internal app sharing, two builds with the same signing key and a higher `versionCode`): Play's update screen from the
  required screen and from the Home card; turning it down; losing the connection halfway and opening the app again; the cloud coming back on after the update.
- **On any phone: PASS on the vivo I2221 (Android 16), 2026-12-23.** Run with a temporary build that differs from the APK (`ff6bdfac`) only in its backend address, answered by a stand-in on the Mac:
  - Backend away: the app opens normally, the cloud comes on. Minimum 19: only the update screen, 2.4 s after coming to the front; port 8080 still answers.
  - Back leaves the app. Still blocked with the backend away, also after a force-stop; the cloud comes on by itself behind the screen (0.7 s).
  - Update opens Google Play (the app isn't on it yet); coming back shows the update screen again. Minimum 0 with the app left open: back in after 16.0 s.
- **The APK itself, same phone: PASS.** Installed over the older build: setup kept, no update screen, local server 200 in 2 s with no tap. Files 21/21 in an own folder over the cable: upload with
  SHA-256, order, pages, same bytes back, byte range, small pictures of a JPG and a PDF (0.13 s, 0.70 s), a damaged picture, moving files and folders, a taken name, a folder into itself, rename,
  Bin and put back. No crash or ANR. Cleanup: folder erased, main count 3 323 before and after, signed out, port entries removed, the real APK back (hash checked).
- **Found, fixed on `fix/relay-connect-wait`, re-checked on this phone:** after the install the phone took 100 s to reach the relay. Its connections to Render hung, and Android gave each up only
  after 31 s (the app's own limit was 45 s, shared with the wait for a waking relay). This Wi-Fi loses new connections (17 of 80 from the Mac; 13 of those 17 worked on the next try).
  Reaching the address now has its own limit of 8 s; answers keep 45 s. APK `9d63a635`: four starts got online in 6, 12, 13 and 24 s; the slowest lost two connections, 8.0 s each in the app's log.
- **DEFERRED_TESTS:** the in-app viewer, folder path, sorting and success messages in the Files tab (its first page is the owner's camera roll), the console by hand, any USB drive.

### 2026-12-23 — Production checklist (branch `feat/production-checklist`): DEFERRED_TESTS

Deleting a phone's record, the policy links, service alerts and the sign-in limit: listed in [PRODUCTION_CHECKLIST.md](PRODUCTION_CHECKLIST.md).

### 2026-12-23 — Desktop DT2, an external drive as host storage: DEFERRED_TESTS

Automated tests pull disk images; these need hardware and a person (macOS and Windows, a pen drive, an SD card and a USB SSD):

- Pull the drive by hand during an upload and during a download, put it into another port, finish the upload, open a share link made before.
- Eject from Enablit, also while a file is being sent and while another program has a file open; the system must not warn when the drive is taken out.
- A second drive put into the same port or under the same letter is not served. An SD card taken out of a reader that stays plugged in.
- A drive that has gone to sleep stays online. The computer sleeps and wakes with the drive in, and with the drive taken out meanwhile.
- A file over 4 GB to a FAT32 drive is refused at once, with the reason, in the console.

### 2026-12-23 — Desktop DT4, the app: DEFERRED_TESTS

These need the packaged app, a real drive and a person:

- macOS: answer "Don't Allow" when it asks about the drive. Enablit says it isn't allowed, not that the drive is unplugged; allowed later in System Settings, it goes online without a restart of the computer.
- Close the lid for some minutes while hosting, open it: online again by itself, with the same link. Also with a file on its way.
- A real Windows PC: host a pen drive, eject it from Enablit, take it out, put it back in.
- The packaged app reaches the relay over https on both systems.

### 2026-12-23 — Desktop DT3, the computer's key and accounts: DEFERRED_TESTS

These need the packaged app and a person (macOS and Windows):

- macOS: install a newer unsigned Enablit over an older one. macOS asks once; "Always Allow" keeps the address, "Deny" keeps Enablit offline with the reason, and the next start asks again. Locked login Keychain at the start.
- Windows: the address stays after an update, a restart and a password change by the user. After a password reset by an administrator the key may be lost: Enablit says so and offers a new address.
- Two people signed in on one computer at the same time, each with their own Enablit.
- A Mac moved to a new one with Migration Assistant: the address moves too. The old one must be off, or forget Enablit.

### 2026-12-23 — Problem reports (branch `feat/report-problems`): DEFERRED_TESTS

Reporting from each screen, without internet, after a crash and after pulling a drive: listed in [PROBLEM_REPORTS.md](PROBLEM_REPORTS.md).

### 2026-12-23 — Desktop DT4, the app (branch `feature/desktop-dt4`): DEFERRED_TESTS

Needs an installed build, a real drive and, for half of it, a Windows PC. The same steps passed on a Mac with folders standing in for drives.

- Setup to a link opened on a phone, with a USB stick, in under 2 minutes; macOS's question about the drive answered with Allow and with Don't Allow.
- Pull the stick while the cloud is on, and during an upload; put it back. Safely remove, then unplug. Windows: "one more step" when it can only be let go.
- Close the window and use the cloud from a phone for an hour (macOS may slow down apps without a window); the menu bar or tray menu: every item, light and dark.
- Start with the computer: log out and in, with and without the drive. Keep awake on: the computer stays up; off: it sleeps and comes back online.
- VoiceOver and Narrator through setup, Home, Files and a question; everything with the keyboard only; "reduce motion".
- Quit, Cmd+Q, log out and shut down while a file is moving. Dropping files and folders on the window.
- The first packaged app reaches the live relay over TLS on its reduced runtime.

### 2026-12-24 — Desktop DT5, computers in the control service (branch `feature/desktop-dt5`): DEFERRED_TESTS

Needs the live backend with migration `0008`, an installed build and, for half of it, a Windows PC. The same steps passed on a Mac against local services.

- A Mac and a Windows PC turn their cloud on: each shows once under Devices, Computers, with the right system and version. The phones are still under Phones.
- Pause remote access: the computer says "Taking a short break" within 6 hours, or after off and on 10 minutes later; its link stops; files open on the computer. End it: online again within half an hour by itself.
- Block the computer, and undo it. Send a note, and take it away.
- "What Enablit shares": delete, and the row is gone; share again, and it is back.
- A phone with the released app still checks in after the migration and the new API.

### 2026-12-24 — Desktop DT6, installers and new versions (branch `feature/desktop-dt6`): DEFERRED_TESTS

Needs the published download, a person who hasn't seen Enablit before and, for half of it, a Windows PC. The same steps passed on a Mac with local services, apart from the system's own questions.

- Download from the website in Safari, Chrome and Edge; check the checksum with the page's line; install only by the page's steps. Note every question of macOS and Windows that the page doesn't mention, or words differently.
- Windows: the `.msi` installs, makes a Start menu entry and a desktop icon with Enablit's picture, updates in place, and uninstalls. Browser and SmartScreen warnings are as on the page.
- Update from one version to the next while Enablit runs, and after quitting it: same name, link, people and files. macOS asks for the key once; "Always Allow" settles it.
- Raise "Newest" on the dashboard: the card shows within 6 hours, or after a restart. Raise the minimum: the update screen shows and the cloud goes on. Take both back: it ends by itself.
- "Get it" opens the download page.
- 1.0.1 on Windows: the loading screen moves smoothly and fades into the first screen; with "Animation effects" off the word stands still. Started with the computer, no loading screen shows when the window is opened later.

### 2026-12-24 (01:05-01:55) — vivo I2221, USB: problem reports, the Files tab and viewer, deleting the phone's record, console, sign-in limit

- **Setup:** `main` at `518c66c8`. The live backend does not have the report route yet (404), so a temporary build talked to the real control API run on the Mac (`wrangler dev`, migrations
  0001-0008) over `adb reverse`. The build differed in three things only: the backend's address, a Files tab that can open nothing but the test folder, and a crash on command. Not committed.
  Afterwards the unchanged APK `9078515c…` was put on the phone (hash checked).
- **PASS, problem reports:** sent and found in the database by reference: a folder that can't be opened, a damaged photo and a damaged PDF in the viewer, a missing drive (simulated), a rename onto
  a taken name, one written by hand, a failed record deletion, a crash. About 2 s each; app, phone, screen and platform right.
  - Service unreachable: "saved"; two waiting reports went out by themselves with the cloud off and the app's process gone, 79 s after the service was back at the latest.
  - Crash: asked at the next start, once; the code names the function that threw; the exception's message (a made-up file name) is not in it.
  - Searched all reports for the owner's sign-in name, password, session token, phone code, folder and file names, `content://`: none.
- **PASS, app:** viewer with sound, wide and upright photo, video (plays), PDF, text; next and previous; small pictures in the list; path, four sort orders, filters, tiles and list, place kept after the viewer,
  scroll handle, "open in another app", "Folder created", delete to the Bin. The privacy, terms and help pages open.
- **PASS, "Delete this phone's record":** gone from the database, still gone after a restart, back after "Turn check-ins on". The phone checks in with migration 0008 and the new API (local, not live).
- **PASS, console** (over the cable, signed in by session token): drag across files, Shift, photo, video and PDF pictures, 30 MB upload and a move with their messages, 130 files in name order over two pages (turn 0.1 s),
  Back, phone width (a 390 px window on the Mac). **Live relay:** 30 MB up in 99 s, down in 25 s, same bytes; the first request took 67 s on a Wi-Fi that is known to lose connections.
- **PASS, sign-in limit:** ten wrong tries answered 401, the eleventh 429; the right sign-in is refused straight after and works a minute later.
- **DEFECT 1: changes in the Files tab are slow in a big drive, and a second one is lost.** Renaming a folder one level below a folder of 3 303 items took 8.6 s with nothing on screen. A delete confirmed during
  that time was dropped without a word (two of two tries). Cause, from the code: `NativeFileRepository.rename` walks down from the top folder four times, reading all its items each time; `NativeFilesController.action`
  returns silently while `working`, and no screen shows `working`.
- **DEFECT 2: heartbeats fill the log that goes with a report.** `RelayTunnelClient` logs `HEARTBEAT_SENT` every 5 s and the log keeps 200 lines: 126 of 177 lines in one report. After about 17 quiet minutes
  nothing else is left, so a later report shows little of what led to the problem.
- **Both FIXED the same day and re-checked on the I2221** (02:15-02:30).
  - Files: a change asks about the open folder directly and reads it once (deleting: once before, once after), never the folders above it. A change asked for while another runs waits its turn, also one on the
    item being renamed; a folder tapped meanwhile opens afterwards. "Renaming…", "Moving to the Bin…" or "Making the folder…" shows after 0.3 s, and an earlier error stays readable next to it. A change that cannot
    start says so, with the report link. Deleting was already quick inside the Bin code (`SafChildren` asks for one name).
  - Log: heartbeats in a row are one line, with how many, until when and the longest wait between two.
  - Evidence: unit tests 814 (app 554, node-core 39, relay 105, desktop 116), none failed, one desktop test skipped; 75 screen tests; `:app:lintDebug`. A 3 000-item folder above the open one is never read
    (`changesInAFolderNeverReadTheBigFolderAboveIt`).
  - PASS on the phone, one level below the same 3 303 items: a rename (twice) and a delete show their result about 0.5 s after the tap (a rename took 8.6 s). With a rename held for 8 s by a temporary build,
    "Renaming…" shows; deleting another folder, and the very folder being renamed, both happened afterwards (it is in the Bin under its new name). The web side may show the old names for up to 8 s (`FolderListingCache`).
  - PASS, log, with the final APK `4277b1f0…` (hash checked): 51 heartbeats on one line, longest wait 5.07 s, 45 lines in all after 5 minutes with the cloud on.
  - PASS: a check-in with the live service, no error. Test folder and its Bin items erased, main count 3 303, signed out, cloud on.
- **Cleanup:** test folder and its Bin items erased, main count 3 303 before and after, test sessions signed out, no report waiting, the phone-model setting and tile view as before, ports closed, local database deleted.
- **PASS, live backend** (03:12, after migrations 0006-0008 and the new control API went live, both PRs merged): one report by hand, marked as a test, sent in 6.4 s, reference `c835f32b`, none left waiting. An empty
  note keeps "Send report" off. The phone was back online by itself after the relay restarted. The owner found it on the live dashboard.
- **PASS, an error's own report on the live backend:** the owner sent one from "That's not an Enablit code" at 22:03 UTC, with the log (184 lines after 71 minutes; before, heartbeats alone would have filled it).
- **DEFECT 3, from that report: the app refused a computer's code. FIXED in code (APK `b9c73c97…`), not yet tried on a phone.** A computer shows its web address (`ComputerNode.link`) so any camera can open it; the app's scanner only
  took the format phones show. "Another phone" could not have reached it either: a computer has no direct connection (DESKTOP_PLAN). Now a code or pasted link with an address on this app's own online service opens that
  cloud in the browser, after a question; the address is rebuilt from the cloud's code, so a code can't lead elsewhere. A refused code logs its kind (`QR_REFUSED`), never its content.
  - **PASS, tried by the owner on 2026-12-24** (the PR #57 app): scanning the laptop's code opened its cloud in the browser.
- **DEFERRED_TESTS:** a crash report against the live backend; real flight mode; TalkBack; errors on People, Sharing, Activity and in setup; turning the phone with a file open; a real USB or SD drive
  (pull it out with a folder open); phone alerts; Google Play updates; several downloads at once on weak mobile data.

## Other devices in the app, branch `feat/other-devices` (2026-12-24): DEFERRED_TESTS

**PASS on the V2238 (Android 14), 2026-12-24, APK `10847acf…` (hash checked on the phone):** installed over the 22 December app, opens without a crash; More, Your other devices shows its page as drawn, in the dark theme.
**PASS, tried by the owner on 2026-12-24, same phone and APK:** the laptop's files open in the app, over the live online service. The owner confirmed this much; the steps below were not confirmed one by one, so they stay open.
**DEFECT, found by GitHub's Android tests after PR #59 was merged; FIXED in code, branch `fix/file-picture-crash`:** a folder address that can't be used ended the app while Files drew its pictures (`PhoneFolder.address`; the code before #59 showed no picture).
Android's own folder picker gives usable addresses, so phones were unlikely to meet it. `FilesPlaceTest` keeps it. The failing device test was reproduced and passes in the simulated Android; it still has to pass on GitHub.
How it works: [OTHER_DEVICES](OTHER_DEVICES.md). Needs a phone and a computer (and once a second phone), both with Enablit, over the live online service.

- [ ] Scan the computer's code: the sign-in page opens in the app, a wrong password is refused, the right one opens its files. The same with a pasted link, and with another phone's code.
- [ ] Look at a photo, a PDF, a text, a song and a video through the online service, and jump forward in the video.
- [ ] Save a file larger than 100 MB: it is in Downloads, whole (compare SHA-256). Stop one halfway: nothing is left. On Android 8 or 9 the place is asked for.
- [ ] Add several files at once and turn the phone while they go. New folder, rename, move, move to the Bin; the computer shows each.
- [ ] Turn the computer's cloud off with a folder open, and on again: the files come back by themselves. Pull its drive out.
- [ ] Close the app fully and open it: the sign-in is still there. After 24 hours: "Sign in to … again", then the same folder.
- [ ] This phone's cloud off, app in the background during a long save: note how long Android lets it run.
- [ ] TalkBack on the device bar, the list and the sign-in page.

## Direct first, branch `feat/direct-first`

### 2026-12-24 (21:47-22:26): vivo V2238 (Android 14), USB

- **Setup:** debug APK `9869ca31…` from the branch merged with `main`, installed over the old one, data kept. The new relay and console ran on the Mac and the
  phone reached them over the cable, so the live service was not touched. Real console in headless Chrome on the Mac, signed in as a temporary Viewer.
  Direct data went over the air. Every file was compared by SHA-256.
- **PASS**
  - H1, same Wi-Fi: 21 bytes, 40 MB and 70 MB arrive whole, 0 bytes through the relay, `[ROUTE]` says direct. The link is up 0.2-1.2 s after sign-in.
  - Five 8 MB files at once: all whole. 40 of 42 MB direct; one file waited 30 s for its turn and got 2 MB through the relay.
  - A folder of five files as a zip: whole, 0 through the relay. Cancel stops the download.
  - **Wi-Fi switched off during a 40 MB file and on again 25 s later:** the relay went on from the next byte, the direct link took over again (15 MB relay, 27 MB direct),
    file whole, no error, longest pause 8.8 s.
  - H2, phone on mobile data, Mac on Wi-Fi: 8 MB direct (over IPv6), whole, 19 s, 0 through the relay.
  - The phone counted direct and relay data. No crash.
- **Found and fixed in the console:** a file opened in the first second went through the relay (it now waits for the link); with several files at once, one that
  only waited its turn was taken for a dead link after 8 s.
- **Open: slow on this Wi-Fi.** 100-700 KB/s direct, where a plain copy got 800-1 500 KB/s (2.4 GHz, 100 ms ping to a phone in the same room). A Wi-Fi lock on the
  phone was tried and gave no clear gain (446 against 570 KB/s, ping unchanged), so it was left out. Measure on a good network before changing anything.
- **Left on the phone:** 23 unfinished entries in Activity (counted by another session). Many test downloads were broken off on purpose; whether a finished one can
  also leave such an entry after a change of route was not checked.
- **Cleanup:** person and files removed, live relay address and settings restored, cloud off as before.

### Still DEFERRED_TESTS

- [ ] TURN (a network that blocks direct connections): needs the live relay with this version, the local one has no TURN.
- [ ] The same over the live relay after its release, with a browser on another network.
- [ ] A 1 GB file in Chrome, Safari and Firefox: whole, memory stays low, the browser's private storage is empty some time later.
- [ ] A folder with the connection cut halfway; a vault file; photo and PDF previews; an older app with the new console.
- [ ] 20 downloads over at least four networks: how many were direct, TURN, relay. Compare with the dashboard after the next check-in.

## New layout of the phone app (2026-12-24): partly tested, the rest DEFERRED_TESTS

How it works: [PHONE_LAYOUT](PHONE_LAYOUT.md). Test files only in an own subfolder.

### 2026-12-24 (22:37-23:00): vivo V2238 (Android 14), USB

- **Setup:** debug APK `1a2af08f…` built from `main` (`cd7af10a`: new layout and Android 16 target), installed over the app that was there, which was the
  test build of `feat/direct-first` (`9869ca31…`; its tests were over). About 8,900 files in 138 folders on the phone's own storage. Own test files only, erased afterwards.
- **PASS**
  - Install over: account, folder, link and settings unchanged (compared by hash); the cloud came back on when the app was opened.
  - Recent: star, rename, move, delete, open a picture. Search over the whole drive: found, moved and deleted from the results. A favorite follows a rename and comes back with Put back.
    A favorite whose file is gone reads "Not on your drive now", with Remove. Put back and Empty the Bin work; the Bin was empty before.
  - Activity names each change made in the app. After a full stop and a cold start the history is still there.
  - Back closes the sort menu, a file's menu, an opened picture, the keyboard and then the search, and each folder, one at a time. From Recent it goes to All, then out of the app.
  - Smoothness (debug build): Home scrolled while the drive was read, 2 of 178 frames late; Files 14 of 116. No crash, no ANR.
- **Measured:** the newest files show up 35-50 s after a cold start, because the index is only in memory; files copied in from outside 25 s after coming back to the app. Cold start 4.6 s (debug).
- **Found, and fixed (PR #69; tried on a phone on 2026-12-25, below)**
  - **Activity said "Didn't finish" about files that did arrive.** When a download changes its route, the browser asks for the rest in a new request; the phone kept the first one as failed.
    Seen in what the direct-first tests left behind: four 8 MB downloads marked interrupted, where the bytes sent, one 2 MB relay piece and a later finished 206 request make exactly the whole file.
    Now they are one entry ([DIRECT_FIRST](DIRECT_FIRST.md)). The other old rows can't be told apart from what the phone kept, so they stay until the list is cleared.
  - **"Didn't finish" had no limit.** 23 such downloads and one upload cancelled on 12-22 filled more than two screens before the history began. Now three and "Show all".
  - **No newest files for 35-50 s after a start.** The last list is kept now, and shown while the drive is read.
  - The name field in Rename and New folder had no focus. Emptying the Bin was not in the history.
- **Found, fixed later:** Stop on the phone ended only the direct request; the browser then asked for the rest (confirmed on 2026-12-25, below).

### 2026-12-25 (22:05-22:35): vivo I2221 (Android 16), USB: the fixes

- **Setup:** debug APK `db66825d…` (the code of `main` after PR #69) installed over 1.18; then `5f324167…` with the keyboard fix below. About 3,300 files on the phone's own storage. Own test files only, erased afterwards.
- **PASS**
  - Install over: everything saved is unchanged; the cloud came back on when the app was opened. First cold start 1.3 s. No crash.
  - Rename opens with the keyboard and the name selected without its ending. Back closes only the keyboard.
  - Move to the Bin and Empty; "You emptied the Bin" is in Activity, next to the rename and the delete.
  - The newest file was seen within 9 s of a full stop, with and without a saved list, 2-3 s of it from measuring. This folder is read too fast to show what the saved list saves.
- **Found and fixed (`fix/new-folder-keyboard`):** New folder chose the field but the keyboard stayed away: the window came to the front after the field had been chosen. `GTextField` asks for the keyboard now.
  3 of 3 times on the phone, and a folder was made that way. Robolectric gives a dialog no window focus, so only a phone shows this.

### 2026-12-25 (22:33-22:40): vivo I2221, downloads that change route

- **Setup:** APK `5f324167…`, the live relay and console, the owner signed in in Claude's browser on the Mac, same Wi-Fi. Own files of 24 MB, each compared by SHA-256 in the page. The direct link was cut by closing its channel in the page.
- **PASS**
  - Direct from start to end (24 s, about 1 MB/s), 0 bytes over the relay: whole, one line in the history.
  - **Cut after 9 MB:** 5.2 MB over the relay, then direct again (20 MB). Activity went on from 57 to 99 % in one entry, which ended as finished, with one line in the history. Never "Didn't finish".
  - Begun over the relay, twice: whole, one line each, nothing left in Activity. The direct link was back after 6 s the second time, but the relay (1.7 MB/s) sent all of it.
  - No crash.
- **Found, fixed in #72, and passed on the same phone on 2026-12-26 (below)**
  - **Activity called every direct download "file-content"**, also in the question before Stop. `WebRTCPeer` took the last part of the address; the file's name is in its query.
  - **Stop on the phone didn't stop a direct download.** The entry went to "Didn't finish", 10 s later a second one read "Downloading", and the browser got the whole file (23 MB direct, 2 MB relay).
    The browser took the stop for a broken link and asked for the rest. Now the phone tells it, and refuses the rest ([DIRECT_FIRST](DIRECT_FIRST.md)).

### 2026-12-26 (14:41-15:00): vivo I2221 (Android 16), USB: Stop and the file name (#72)

- **Setup:** debug APK of `main` `ec197f50` (1.0.5, `7a43d17d…`) installed over the build of 2026-12-25; saved data unchanged, no crash. Live relay with
  the page of the same `main`. Own random files of 24 and 60 MB in an own subfolder, removed afterwards.
- **PASS, Stop during a direct download:** stopped after 5.7 of 62.9 MB. The phone sent `DOWNLOAD_STOPPED`; in the same second the page said "This download was stopped on the
  device it came from. Nothing was saved." In the 25 s after that nobody asked for the rest, and Activity stayed on "Stopped".
- **PASS, Stop over the relay:** stopped after 38 MB, nobody asked again.
- **PASS, name:** the file's own name in the row, on the Stop button and in the question, on both routes.
- **PASS:** a download with a broken local network arrived whole over the relay (SHA-256 equal); the page found the direct link by itself once the Wi-Fi was better.
- **Found, and settled by the owner the same day (below)**
  - **TURN refused the sign-in.** Every TURN address answers the browser with 401, so there is never a relayed candidate. For about ten minutes phone and Mac could not reach each
    other on the same Wi-Fi; TURN should have bridged it, and everything went over Render instead. Most likely `TURN_SHARED_SECRET` on Render isn't the
    `static-auth-secret` of the server, or the server's clock is wrong ([TURN_AZURE_SETUP](TURN_AZURE_SETUP.md)). Only the owner can compare them.
- **Found, and fixed on `fix/activity-stop-in-sight`**
  - **A new transfer was hidden in Activity.** The list kept its place, so "Moving now" with the name and Stop appeared above the visible part until one scrolled up (`TransfersScreenV2`).
  - **Stopped over the relay, the page only said "Download was incomplete. No file was saved."**, after 10 s, not that it was stopped. The live relay answers for a whole file without
    `Content-Length` (for a part of one with it; where it gets lost isn't known). Without the size a download that began over the relay could not go on after a break either, nor
    change to the direct link. Now the page takes the size from the folder's list ([DIRECT_FIRST](DIRECT_FIRST.md)).
- [x] A download starts while Activity is open: its row with Stop is in sight. **PASS** on the I2221 with `1e0b226d…`: two at once, both at the top without scrolling.
- **TURN, 2026-12-26 16:50-17:03,** after the owner set the secret on Render again: all three addresses (UDP and TCP 3478, TLS 5349) give the browser a relayed candidate.
  With the page forced to TURN only, a 24 MB file from the phone came 20.7 MB over TURN and, when the internet of both devices dropped out, 4.4 MB over Render; SHA-256 equal.
- [ ] TURN on a good connection: its speed (about 150 KB/s here, on a line losing up to a quarter of its packets, so no fair figure), and reconnecting after an outage: the next
  try fell into the outage (`FAIL_SIGNAL_TIMEOUT`) and it did not come back within the four minutes watched.
- [ ] TURN with phone and computer on two networks, not forced.
- **Time left, 2026-12-26 17:28-17:46, I2221, over the relay, on a line losing about a quarter of its packets.** The console had none; the phone had it, but it was hidden almost always while a file moved, because the
  file reported after the screen last looked at the clock (`recentSpeed`). An upload also lost its speed after each 5 MB part, and the notification waited for a quiet moment to change.
- [x] Two downloads of 84 MB at once: **PASS**. The time left was there in every look, in Activity and in the notification; it said 3 minutes and took 3:18. SHA-256 equal.
- [x] Uploads of 42-63 MB: **FAIL** at first, **PASS** with `31de40e1…`. Their parts land at once, 10 to 30 seconds apart, and the time left was gone in between; it now goes by the
  last 20 seconds, waits included. Four uploads, SHA-256 equal.
- [x] The notification kept an old number: with more than five finished files in the list every step of a moving file was posted, and Android dropped posts. **PASS** after the fix: the same as Activity.
- [x] The browser's side: **PASS** on the V2025 with the live page (below): the corner box for uploads and downloads, Speed and the row for a download. Its words change too often.
- [x] Speed and the row of an upload on the page. **PASS** on the V2025 (23:43, below).
- [ ] The same in the computer app, once a new version of it is out.
- [x] With the new page live: Stop during a download over the relay says so on the page; one that breaks over the relay goes on. **PASS** on the V2025 (below).

### 2026-12-26 (22:22-22:40): vivo V2025 (Android 13), Wi-Fi: time left, Stop and Activity with the live page

- **Setup:** debug APK of `main` `124e543b` (1.0.5, `c3eb72a2…`), first installation, new account, an empty folder shared. Live relay with the page of the same `main`
  (`index-BhF5Tv6q.js`). Own random files of 60 and 100 MB in an own subfolder, removed afterwards. The owner sent five files of their own first.
- **PASS, upload with time left:** 100 MB over the relay in 1:38. Corner box and notification said the time left all the way. SHA-256 equal on the phone.
- **PASS, download with time left:** 100 MB over the direct link in 46 s, three times whole. Corner box, Activity on the page, Activity on the phone and the notification agreed. SHA-256 equal.
- **PASS, Stop on the phone during a download**, direct and over the relay: the page says "This download was stopped on the device it came from. Nothing was saved."
- **PASS, over the relay only** (direct links switched off in the tab): 60 MB whole; the same with the stream broken off after 12 MB, the page asked for the rest (206) and the SHA-256 was equal.
  A file over 64 MB is refused with the reason.
- **PASS:** the page's own Cancel of a download; the new entries of Activity, newest on top; "Show all" with five in "Didn't finish"; no upload parts left in the app's storage.
- **Found, and fixed on `fix/activity-order`** (tried on the phone the same night: PASS, below)
  - **FAIL: Cancel of an upload on the page never reaches the phone.** `WebConsoleV2` gives every request of an upload the signal that Cancel has just ended, so the request that clears the parts away
    is ended before it is sent (no DELETE in the browser's list). The phone showed the upload under "Moving now" for over a minute, until Stop was pressed there, and kept its parts until then. The page said
    "Upload stopped, but staged-data cleanup was not confirmed. Inspect the destination."
    The same wrapper also replaced the upload manager's own signal, so one refused part did not stop the other. Requests now go out as the upload manager asks for them.
    `upload-correctness.spec.ts` calls the upload manager without the console and so did not see it; `upload-stop.spec.ts` goes through all of it.
    Two things came up with it: the phone keeps a cancelled, finished or interrupted upload under the same id, so the same file could not be sent again in that session (now it begins as a new upload);
    and an error on the Transfers page covered the whole list and could not be closed there (now it is the same box as on the other pages).
  - **FAIL: Stop of an upload on the phone is told wrongly on the page:** "a file with this name already exists in the folder" (409 `UPLOAD_CONFLICT`: a part for a stopped upload is
    answered like a name that is taken). Once an upload has begun, a 409 for a part means a Stop; a name is only looked at in the beginning and at the end.
    The page now says "This upload was stopped on the device it goes to. Nothing was saved.", also with apps up to 1.0.5. Newer apps answer `UPLOAD_STOPPED`, which the phone and computer apps say as a Stop too.
  - **The words of the time left jump:** "2, 3, 2 minutes" and "a minute, less than a minute, a minute" within seconds, most with uploads. In the first second over the relay it said
    "about 11 hours left" and "about 2 hours left". Now the speed behind it is kept until it has changed by about a third, and nothing is said for the first 3 seconds or 5 MB
    (`TimeLeft` in the console, `Trend` in the apps). Replayed, the 100 MB upload of this test changes its words 5 times instead of 17, never upwards.
- **Found, and fixed on `fix/cancelled-download-and-stalled-notice`** (app, server and browser tests; still to be tried on the phone)
  - The notification of an upload that stood still kept its last time left. Now it is taken away after about half a minute.
  - A download cancelled on the page was "Interrupted. Send it again." on the phone. Now the page says that it was cancelled, and the phone shows "Stopped" ([DIRECT_FIRST](DIRECT_FIRST.md)).
  - Read in the code, not seen on a phone: a folder's zip over the direct link was in Activity twice.
- **Known, not changed:** a download from another device that is cancelled in the Android or computer app is still "Interrupted" on the device it came from.

- [x] With the new app and page: cancel a download of a file and of a folder on the page, over the direct link and over the relay: the phone says "Stopped", once each. **PASS** on 2026-12-27 (below).
- [x] Download the same file twice at once and cancel one: the other arrives whole. **PASS** on 2026-12-27 (below).
- [x] The sender goes silent during an upload: after about half a minute its notification no longer says how long it takes. **PASS** on 2026-12-27 (below).
- [ ] The same with the phone's own network off: the tunnel drops then, which is another path. Changes a phone setting, so ask first.

**DEFERRED_TESTS, a cloud that the phone turned off (`feat/stopped-by-phone`), vivo V2025:**
- [ ] P1: after vivo itself stopped the app with the cloud on, Home shows "Your phone turned your cloud off" with the right time. It can't be forced: `am force-stop` writes down another name, and the stop of
  2026-12-27 01:01 lies before the first look, which only sets the mark. So no card right after installing is correct.
- [ ] P2: the app may read the name in the description of its own stop (seen so far only with `dumpsys` from the shell). P1 shows it.
- [ ] P3: "Open Battery" opens the page that has "Background power consumption management" on it, started from the app itself.
- [ ] P4: with "Don't restrict background power usage" chosen, vivo leaves the cloud on overnight. One night is no proof; the stop was seen once.
- [ ] P5: "Force stop" pressed by a person, and an update of the app, show no card.

- [x] With the new app and page: Cancel of an upload on the page takes it off the phone's Activity; the same file can be sent again; Stop on the phone is told as a stop; the minutes only go down. **PASS** (below).

### 2026-12-26 (23:43-00:01): vivo V2025 (Android 13), Wi-Fi: Cancel, Stop and the time left with the fixes of #83

- **Setup:** debug APK of `main` `7b9ffcf1` (still 1.0.5, `c99a883c…`) installed over the one before; account, shared folder and settings kept. After the update the cloud was off until the app was opened.
  Live page `index-CEBjHZEA.js`. Own random files of 60 MB in an own subfolder, removed afterwards.
- **PASS, Cancel of an upload on the page:** DELETE answered 200, the row said "Cancelling" and after 2 s "Cancelled", no error box. The phone had it as "Stopped" the next time it was read (within 7 s). No parts left in the app's storage.
- **PASS, the same file again:** after Cancel (whole, 1:23 over the relay, SHA-256 equal) and after Stop (begun, then cancelled in 1.5 s).
- **PASS, Stop on the phone during an upload:** 409 `UPLOAD_STOPPED`; the page says "This upload was stopped on the device it goes to. Nothing was saved.", ends the other part, and keeps the list in sight. The box closes with Dismiss.
- **PASS, time left:** upload 3, 2, 1, less than a minute on the page, in Activity and in the notification; download over the direct link 2 (or 1), less than a minute. Never upwards, no hours at the start. Speed and the row of the upload show.
- **PASS:** Activity newest on top; no crash.
- **Not tried:** sending again after an upload that was interrupted while it was put in place (browser tests only); the wording when a Cancel is not confirmed (browser tests only).

### 2026-12-27 (02:34-02:48): vivo V2025 (Android 13), USB: cancelled downloads, the stalled notice, first look at 1.0.6

- **Setup:** debug APK of `main` `23d48999` (1.0.6, versionCode 23, `e167d7f4…`) installed over 1.0.5; account, shared folder and settings kept. Live page `index-DRK4o1l-.js`.
  Own random files in an own subfolder, removed afterwards. App tests 615 and node-core 89 on the same code: no failures.
- **PASS, Cancel of a download on the page:** a file (150 MB) and a folder (60 MB) over the direct link, a file (60 MB) and the folder over the relay only (direct links switched off in the tab; 0 bytes came over them),
  and "Cancel all downloads" with two. The phone said "Stopped" for each, 7 entries for 7 downloads, for the first one within about 3 s.
- **PASS, the same file twice, one cancelled:** the other arrived whole, SHA-256 equal; one entry "Stopped".
- **PASS, an upload that stands still:** the page was frozen for 55 s in the middle of 60 MB. The last bytes came at 02:42:31; "Less than a minute left" was gone from the notification at 02:43:02. The upload then went on to the end by itself.
- **PASS, sign-in on the page:** reloaded while the phone's cloud was off, it said that the cloud can't be reached; once the cloud was on, "Check again" was enough, without the password.
- **Seen, not tried to the end:** Home "Connect to a device" and Sharing "Invite" open and read well. No sign-in was made and no code scanned (V1, V2 stay open).
- **FAIL: the phone ended the cloud by itself.** On 2026-12-27 at 01:01:10, 33 minutes after the app was last on screen, `com.vivo.abe` (vivo's own battery control) force-stopped Enablit with the cloud running
  (`dumpsys activity exit-info`: FORCE STOP, "due to stop by com.vivo.abe"), although it is exempt from Android's battery saving. The cloud stays off until someone opens the app. Enablit only tells people with a vivo
  about "Autostart", not about vivo's list for high background power use (`ExcessivePowerManagerActivity` in `com.vivo.abe`), and doesn't say afterwards why the cloud was off. Seen once; whether Autostart was allowed on this phone was not looked at.
    vivo's setting, read on the phone and left as it was: Battery, "Background power consumption management", Enablit is on "Smart control"; the choice to make is "Don't restrict background power usage".
    An ordinary app may not open that page (`com.vivo.abe.permission.action.openhpactivity`), only the Battery page before it. Not tried: whether that choice stops it.
    The answer to it is approved and built on `feat/stopped-by-phone`: [PHONE_LAYOUT](PHONE_LAYOUT.md#when-the-phone-turns-the-cloud-off). Open checks: P1 to P5 below.
- **Found, small, not changed:**
  - A folder's download says "99% done" on the page from the first second: without a `Content-Length` the page takes the folder's own `size` for the whole (read in the code; the size itself was not read) (`WebConsoleV2`, `read`).
  - The phone's notification and Activity say "6.6 MB of unknown size" for a folder.

### Still open

- [ ] Stop on the phone also ends a download for a tab that was open since before #72, and a folder's zip. (A file, with the page of today: passed on 2026-12-26, below.)
- [ ] A download that begins over the relay and is taken over by the direct link in the middle.
- [x] A long "Didn't finish" list shows three entries and "Show all". **PASS** on the V2025 with five.
- [ ] The time to the newest files after a full stop with a large or slow drive, from the second start on (35-50 s before, with 8,900 files).
- [ ] Home with a real pen drive: its name and room are right. Pull it out: "Can't find your drive"; plug it in and tap Look again.
- [ ] Recent, search and Favorites on a pen drive with thousands of files: how long the first reading takes there.
- [ ] Install over the current app: favorites made in a browser are still there. This phone had none.
- [ ] A browser shows what was changed in the app. A browser adds, opens and deletes files: each is in Activity with the right name. Needs the owner's sign-in.
- [ ] Scan a page into an open folder, and once with the drive pulled out: an error with a report link, and no picture left in the gallery.
- [ ] Largest text, TalkBack and turning the phone on Home, Files, its search, and the sheets. Changes phone settings, so ask first.

## Many downloads and no second copy (2026-12-26, DEFERRED_TESTS)

- [ ] Download 60 or more files at once from a computer in Chrome on another computer and on a phone: all arrive, and Transfers lists each one.
- [ ] Choose the same files again: the page offers only the new ones.
- [ ] Phone app: save a file from a computer, save it again: it asks. Delete it from Downloads, save it again: it doesn't.

## Direct connections from a computer (2026-12-26, DEFERRED_TESTS)

- [ ] Mac: a browser on the same Wi-Fi downloads a file over 64 MB. macOS asks once about the local network; try it with a yes and with a no.
- [ ] Mac: the same from a phone on mobile data. The console's `[ROUTE]` line says which way it took.
- [ ] Windows: both of the above. Does the firewall ask, and does a download still arrive after "Cancel"?
- [ ] Phone as the host, after the move of its code: H1 and H2 once more.

## Activity on a computer (2026-12-26, DEFERRED_TESTS)

Needs the installed app, a real drive and a browser on another device.

- A1: download a file under 64 MB with the direct connection off (or blocked): it shows in Activity with percent, speed and time left, and in the history afterwards.
- A2: the computer doesn't go to sleep during A1 with a long download, and quitting asks first.
- A3: drop 40 files on the window: one row, the total only grows, Stop keeps what has arrived.
- A4: quit and open Enablit: the history is still there. "Remove Enablit's data": it is gone.
- A5: ordinary Chrome profile, several files at once: Chrome's own question about several downloads is answered with "Allow", and all of them arrive.
- A6: on the phone, a file opened over the relay and closed halfway: "Didn't finish" is said at most once for it.
- A7: with a VPN on in the computer, download a file over 64 MB from it on another network: note whether it arrives, and over which route.

## Other devices in the computer app (2026-12-26, DEFERRED_TESTS)

Needs the installed app, and another computer or phone with Enablit on it.

- O1: "Open another device" with a computer's link, then with a phone's: files, names, sizes and dates are right.
- O2: the first save on a Mac: macOS asks about Downloads with our own text. "Don't Allow": the app says what to do, and it can be reported.
- O3: the first sign-in on a Mac: Keychain keeps it without a question; after a restart of the app the device opens without a password.
- O4: Windows: Downloads moved to another drive or into OneDrive is found; a half-saved file is hidden; a file named `CON` or with `:` in it is saved.
- O5: drop a folder with a few hundred files on the window while a phone is open: all arrive, Activity shows one row for those that wait.
- O6: the other computer goes to sleep during a save: the app says so, nothing half is left in Downloads, and the device opens by itself once it is awake.
- O7: a file saved to Downloads opens with "Open the copy on this computer".
- O8: a file over 64 MB saved from and sent to the other device: on the same Wi-Fi, on two networks (one on a phone's hotspot), and with Wi-Fi cut for a moment on the way. The file is whole each time, and the log says `DIRECT_LINK made parts=true`. Once with a phone as the other device.

### 2026-12-26 — Files, messages and the password on computers (branch `feat/computer-files-and-more`): DEFERRED_TESTS

How it works: [DESKTOP_FILES](DESKTOP_FILES.md). On a real Mac and a real Windows PC with the installed app and a real external drive.

- F1: on a drive with thousands of photos, Photos as pictures scrolls without stopping, and files still move at full speed meanwhile.
- F2: turned photos from a phone stand upright; a PDF with many pages and one with a password; a text with umlauts written on Windows.
- F3: the drive is pulled out while a photo or PDF is open: the window closes it and says that the drive is away.
- F4: Safely remove works right after looking at photos and PDFs: nothing keeps the drive in use.
- F5: with the window closed, a long transfer and a pulled drive each bring one message of the system; a click on it opens Enablit. The first time macOS asks whether Enablit may show messages.
- F6: Recent, Favorites and small pictures of a computer in the phone app and in a browser.
- F7: several files saved from and moved on another device.
- F8: a new password without the old one: the phone and the browsers ask for it, an invited person keeps theirs.
- F9: Mac, installed app: "Set it" brings the Mac's own question with Enablit's name. Touch ID sets the password; Cancel leaves the old one and says why; three wrong tries, then the Mac's password.
- F10: Windows, installed app: the question of Windows lies in front of Enablit. PIN, face or fingerprint, and the password of a local and of a Microsoft account each set it; a wrong one asks again; Cancel leaves the old one. An account without a password is told to set one.

### 2026-12-27 — Connecting on Home, and previews (branch `feat/connect-and-previews`): DEFERRED_TESTS

How it works: [OTHER_DEVICES](OTHER_DEVICES.md), [DESKTOP_FILES](DESKTOP_FILES.md).

- V1: a phone invites someone, the message goes through WhatsApp or Mail, and is pasted on a computer: only the password is asked for. The same from a computer to a phone.
- V2: phone, Home, "Connect to a device", scan the code of another phone and of a computer.
- V3: HEIC photos of an iPhone, upright, in Chrome, Firefox and Safari, from a phone, a Mac and a PC.
- V4: Windows, installed app: a HEIC photo, a phone's video with sound, a song, a Word file. Sound and picture stay together over some minutes.
- V5: a long 4K video from a slow pen drive plays, jumps and pauses; files still move meanwhile.
- V6: Safely remove works while a video from the drive is playing.

## Reporting problems on a computer (2026-12-27, DEFERRED_TESTS)

- W1: the installed 1.0.8 on a Mac and on Windows: "Report a problem", a few words, Send. The dashboard shows it with the right system.
- W2: the same without internet; it arrives by itself once internet is back.
- W3: on Windows, end the program with a real crash in native code. The next start asks once. (`hs_err_pid….log` is looked for in the folder the app runs in and in the temporary folder.)

## Opening screen, looking around and names (2026-12-27, branch `feat/look-around-and-names`, DEFERRED_TESTS)

How it works: [PHONE_LAYOUT](PHONE_LAYOUT.md#the-opening-screen-2026-12-27-branch-featlook-around-and-names), [OTHER_DEVICES](OTHER_DEVICES.md), [DESKTOP_DT4_APP](DESKTOP_DT4_APP.md).

- L1: phone: open the app with the cloud off, turn it on, turn it off. The weather flies smoothly to its card and back; no flash of the opening screen when the app is opened while the cloud runs.
- L2: phone: "Look around first", every tab, turn on from Home; a code scanned from the camera with the cloud off; turning the phone; TalkBack finds nothing under the opening screen.
- L3: phone: the pen drive is pulled out with the app closed: the opening screen says so, "Look again" finds it once it is back.
- L4: Mac and Windows: past the start screen and back, the settings icon, "Show in Finder" and "Show in File Explorer".
- L5: two devices: a large file is saved from the other one while this one's cloud is turned off. Phone and computer.
- L6: a device is given a name: a browser, a phone and a computer that are signed in there show it, one that renamed it itself keeps its own.

### Results on the V2025, 2026-12-27, 15:11 to 15:33 (test build of `main` `99b9a79ad`, over Wi-Fi)

Data kept, no crash, the cloud online by itself after the update. No setting and no name was changed.

| Check | Result |
|---|---|
| L1, off and on, the way in | PASS, seen frame by frame. The way out was only seen at its end |
| L1, app opened while the cloud was on | Two fresh starts went to Home in about 6 s. Once, after a real stop by vivo, the opening screen said "Your cloud is resting" for some seconds while the cloud was already starting: R1 |
| L2, "Look around first", all tabs, turning on from Home | PASS. Not run: a scanned code, turning the phone, TalkBack |
| P1, the message after a real stop | Not seen yet. vivo stopped the app at 03:35 (older build) and at 15:14:56, three minutes after the update with the phone locked. The second one was not told: R2 |
| P3, "Open Battery" | Opens the phone's settings and leads back. Whether the right entry is on that page was not looked at |
| P5 | `am force-stop` and the update show no card. "Force stop" pressed in the settings: not run |
| Screen off, cloud on, 9 minutes | Not stopped. Proves little |

Found, and fixed the same day on `fix/phone-test-1227`:

- R1: while the cloud starts by itself, the opening screen offers "Turn on my cloud". It should say "Waking up…" from the first moment.
- R2: a stop between the update and the first time Home is shown is lost, because the first look sets the mark to that moment. The time of the update would be the right mark.
- R3: turning on from the opening screen shows the card "Enablit online is waking up" for about 0.2 s, and everything jumps.
- R4: the strip behind the clock stays cream on the coloured opening screen (seen on Android 13).

Checked again on the V2025 with the fixes, the same day, 15:51 to 15:57, starts and off and on recorded:

- R1 PASS: three starts, none said "resting" while the cloud was coming back; opened with the cloud off, it says so at once.
- R2: only by tests. This phone had its mark already, and a stop by vivo can't be forced.
- R3 PASS: nothing comes in between while the cloud turns on. L1's way out was seen too: the weather flies back smoothly.
- R4 PASS. The first version of the fix coloured the strip already during the start-up screen; corrected and seen.
- The cloud needed up to 29 s to be reachable. The phone's log shows a request of 8.5 s and one that timed out, while the online service answered another device in 0.2 s: its connection, not the change.

The owner's two remarks after using that build, changed and seen on the V2025 the same day, 16:07 to 16:08 (recorded):

- "The opening animation is too fast": the word now takes 1.5 s to be written, stays whole for 0.7 s, goes, and then the
  page comes. Counted in drawn frames, so a slow start takes nothing away. PASS, with the cloud off and on.
- "The button stays colourless at first": it was switched off while the cloud was still stopping. Now it is red from its
  first frame, and a tap in that moment counts and turns the cloud on as soon as it can. Colour PASS; the early tap by test.
- Found while trying it: a late tap, meant for the opening screen, opened "Connect to a device" on Home, which was still
  coming in. Home now takes taps only once it can be seen. PASS: three quick taps turned the cloud on and opened nothing.

## Same Wi-Fi, Sharing, password and reports (branch `feature/same-wifi-and-tabs`, 2026-12-28): DEFERRED_TESTS

| Check | Expected |
|---|---|
| X1. Phone and computer on one Wi-Fi, both clouds on, both switches on | Each shows the other within seconds. The codes are the same on both screens |
| X2. Connect from X1, sign in, open and save a large file | Fast, and the relay's count doesn't grow |
| X3. The same with the router's internet unplugged | Still works. The phone doesn't go over mobile data |
| X4. Switch "Others can find this phone" off, or turn the cloud off | It goes from the other's list, and the way there is closed |
| X5. Leave the Wi-Fi in the middle of a file | It goes on over the internet |
| X6. First use on macOS and Windows | The system's question about the network appears; after a no the page explains why nobody is found |
| X7. Share a file from the phone, open its link in a browser elsewhere, stop it | Opens; after Stop it says that the link has ended |
| X8. Forgot my password: fingerprint, PIN, and cancelling | Only a real unlock opens the new password; the cloud comes back by itself; a laptop has to sign in again |
| X9. Report a problem in flight mode, then online | "Waiting for internet", then "Sent" in Your reports; the log is on the dashboard |
| X10. Share a folder as Contributor, open the link in a browser elsewhere, add a photo of 5 to 20 MB, then the same one again | It arrives whole in the folder on the drive; the second time the page says that the name is taken |

## Unplugged drives, the Bin, lost connections, long downloads (branch `fix/state-machines-first-five`, 2026-12-28): DEFERRED_TESTS

| Check | Expected |
|---|---|
| Y1. Pull the pen drive out while the cloud is on, wait 15 seconds | Home, Files and the notification say that the drive isn't plugged in; the console says it too; the cloud stays on |
| Y2. Plug it back in, touch nothing | Within about 15 seconds everything is back, without choosing the folder again. A shared link works again |
| Y3. Pull it out in the middle of an upload, plug it back in | The upload says what is wrong and can go on; the file is whole |
| Y4. Delete a file on the drive, look in the Bin, put it back | It is in the Bin and comes back whole |
| Y5. Console open on a laptop: let it sleep for 10 minutes, wake it; then change its Wi-Fi | The connection line says direct again within a minute, without a reload |
| Y6. Download a file through a link with a password that takes longer than 15 minutes | It finishes. The page asks for the password again meanwhile |

## Same Wi-Fi without internet, previews, covers (branch `fix/wifi-offline-and-previews`, 2026-12-28): DEFERRED_TESTS

Both devices need this build: an older app still lists what is only looked at.

| Check | Expected |
|---|---|
| Z1. Mac on a Wi-Fi without internet, "Others can find this computer" on, turn the cloud on, wait 3 minutes | After about 15 seconds Home says "Only on your Wi-Fi". The phone still finds it and opens its files after 3 minutes |
| Z2. The same with the switch off | Home offers "Use Wi-Fi", which leads to the switch |
| Z3. Phone on a Wi-Fi without internet, cloud on | The notice says that it still works on the same Wi-Fi, or where to allow it. The Mac opens its files |
| Z4. Internet comes back | Both go back to "Your cloud is on" without a touch |
| Z5. Look at a photo, a PDF and a large PDF on the other device, both ways; then save one | On the other device only the saved one is among the transfers; the others are "opened" |
| Z6. Folder with photos, a film, a PDF and a song: on the phone in the Mac's files, on the Mac in its own files and in the phone's | Each shows its cover, in the list and as pictures. A song only if it has one inside |

## Uploads from the browser over the direct link (branch `fix/wifi-offline-and-previews`, 2026-12-30): DEFERRED_TESTS

Needs the relay running with this console. The bytes are on the dashboard ("How data travels") and in the browser's console (`[ROUTE]`). Notes: [`session/20261230_170819/`](../../session/20261230_170819/NOTES.md).

| Check | Expected |
|---|---|
| V1. Send a file of about 100 MB from a computer's browser to the phone, both on one Wi-Fi | It arrives whole; the relay carries almost nothing |
| V2. The same with the phone on mobile data | The same, directly or over TURN |
| V3. In the middle of V2, turn the browser's Wi-Fi off and on again | The upload goes on by itself within two minutes, and the file is whole |
| V4. Cancel in the middle; then stop one on the phone | Both sides say so, nothing is saved, and nothing is left over in the app |
| V5. A folder with 200 photos | All arrive; the phone stays usable |
| V6. V1 with Safari and with Firefox | The same as in Chrome |
