# ADB Device Execution Runbook

**Audience:** the next agent or human tester with an authorized Android device
**Purpose:** execute the deferred Android, browser-to-phone, transfer, share, vault, lifecycle and release checks against the current repair candidate.
**Updated:** 2026-11-03
**Authoritative result ledger:** [`DEVICE_TEST_LEDGER.md`](DEVICE_TEST_LEDGER.md)

This is an execution guide, not a pass record. A build, a connected label, a successful toast, or a JVM/browser test does not prove Android or live-network behavior. Record every attempted case as **PASS**, **FAIL**, **NOT TESTED**, or **BLOCKED**. Never convert a missing prerequisite into a pass.

## 1. Current candidate and scope

The current local candidate was built from the repaired source and passed the local engineering gates:

| Artifact | Path | SHA-256 |
| --- | --- | --- |
| Debug host APK | `app/build/outputs/apk/debug/app-debug.apk` | `017fd6f8243acb8b0528e1f79e0ad2d93440c9f0eb0e4f96cafe56c8ce4a49b3` |
| Debug instrumentation APK | `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `97aea0a60204564f11312ff258626bb778d9b89f88fae35e1e58075626488d9e` |
| Unsigned release APK | `app/build/outputs/apk/release/app-release-unsigned.apk` | `0f3e57ffe340a0099a43d5b674f3d6fd13ba903ff1f1e6683bc17bb643f016cb` |
| Release bundle | `app/build/outputs/bundle/release/app-release.aab` | `7cd7716aec4353acd6a8e82ac2390855951eccc0be4129c903e2325ba3817c72` |
| Relay JAR | `relay/build/libs/relay.jar` | `72c55825bd88b81a212813c34b367fb5ecb3212f22c6a916bdf72f656262f623` |

Before testing, verify that the APK, browser bundle and deployed/local relay are the same source release. If the APK or deployment differs, record **BLOCKED** for live compatibility instead of testing mixed versions.

The repaired paths needing direct confirmation are:

- WebSocket reset during large upload/network interruption: PR-27, PR-28, PR-30, PR-45, PR-62.
- Camera denial/grant and QR/document scanning: PR-52.
- Active V2 public-share list/revoke and old-link denial: PR-36.
- Vault configuration, unlock, wrong password, lock/logout and limits: PR-47, PR-48.

The remaining PR cases are included in the matrix below. Some require a second device, operator-controlled relay/network infrastructure, a previous signed APK, accessibility hardware, or a scope decision for unsupported offline behavior.

## 2. Safety and evidence rules

Use only:

- A disposable Android installation or explicitly authorized test account.
- A disposable SAF folder such as `CloudTest`.
- Synthetic owner/Manager/Contributor/Viewer credentials.
- Harmless files generated for this run.

Do not record or commit passwords, session tokens, invite codes, full share URLs, selected SAF tree URIs, private file contents, raw logcat, HAR files or screenshots containing credentials. Store raw evidence outside Git and put only redacted paths, hashes, statuses and conclusions in the ledger.

Stop and record the failure immediately if:

- another user sees files or a wrong password grants access;
- a file is lost, changed, duplicated, truncated or silently published;
- the app or host process crashes;
- the UI claims success without host-confirmed completion;
- an old/revoked session, share or invite still works.

Destructive actions (uninstall, clear data, owner reset, reboot, storage revocation, provider removal and relay restart) require explicit authorization and must use disposable data.

## 3. Prepare the target and capture identity

From the repository root:

```bash
export ANDROID_SERIAL='<authorized-device-serial>'
export PACKAGE='com.pratham.cloudstorage'
export INSTRUMENTATION="$PACKAGE.test/androidx.test.runner.AndroidJUnitRunner"
export EVIDENCE="$PWD/device-evidence/$(date +%Y%m%d_%H%M%S)_$ANDROID_SERIAL"
mkdir -p "$EVIDENCE"

adb start-server
adb -s "$ANDROID_SERIAL" wait-for-device
adb devices -l
adb -s "$ANDROID_SERIAL" shell getprop ro.product.model | tee "$EVIDENCE/model.txt"
adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.sdk | tee "$EVIDENCE/api.txt"
adb -s "$ANDROID_SERIAL" shell getprop ro.product.cpu.abi | tee "$EVIDENCE/abi.txt"
adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.release | tee "$EVIDENCE/android.txt"
git rev-parse HEAD | tee "$EVIDENCE/source.txt"
shasum -a 256 \
  app/build/outputs/apk/debug/app-debug.apk \
  app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk \
  app/build/outputs/apk/release/app-release-unsigned.apk \
  app/build/outputs/bundle/release/app-release.aab \
  relay/build/libs/relay.jar | tee "$EVIDENCE/artifacts.txt"
```

Required device state:

- `adb devices -l` shows the target as `device`, not `unauthorized` or `offline`.
- USB debugging is authorized and the screen is unlocked.
- The target has enough space for the APK, test APK and generated test files.
- The target's model, Android/API version, ABI, browser version, network and storage provider are recorded.

If no target is available, run no device command beyond `adb devices -l`, append the exact output and keep all rows **DEFERRED_TESTS/DEVICE-BLOCKED**.

## 4. Install, permissions and log capture

Install only the exact disposable candidate:

```bash
adb -s "$ANDROID_SERIAL" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$ANDROID_SERIAL" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s "$ANDROID_SERIAL" shell pm list instrumentation | tee "$EVIDENCE/instrumentation.txt"
adb -s "$ANDROID_SERIAL" shell dumpsys package "$PACKAGE" > "$EVIDENCE/package.txt"
```

For Android 13/API 33 and later, provision notifications for instrumentation tests. On API 36 the app-op may also be required:

```bash
adb -s "$ANDROID_SERIAL" shell pm grant "$PACKAGE" android.permission.POST_NOTIFICATIONS
adb -s "$ANDROID_SERIAL" shell cmd appops set "$PACKAGE" POST_NOTIFICATION allow
```

Keep camera denied for the first camera test:

```bash
adb -s "$ANDROID_SERIAL" shell pm revoke "$PACKAGE" android.permission.CAMERA || true
adb -s "$ANDROID_SERIAL" shell am force-stop "$PACKAGE"
adb -s "$ANDROID_SERIAL" shell monkey -p "$PACKAGE" 1
```

Capture process and crash evidence around every critical test:

```bash
adb -s "$ANDROID_SERIAL" shell pidof "$PACKAGE" | tee "$EVIDENCE/pid_before.txt"
adb -s "$ANDROID_SERIAL" logcat -c
# Perform exactly one scenario on the device.
adb -s "$ANDROID_SERIAL" shell pidof "$PACKAGE" | tee "$EVIDENCE/pid_after.txt"
adb -s "$ANDROID_SERIAL" logcat -d -v threadtime > "$EVIDENCE/scenario.log"
adb -s "$ANDROID_SERIAL" logcat -d -b crash -v threadtime > "$EVIDENCE/scenario.crash.log"
grep -E 'FATAL EXCEPTION|SocketException|Connection reset|SecurityException|com\.pratham\.cloudstorage' \
  "$EVIDENCE/scenario.log" "$EVIDENCE/scenario.crash.log" || true
```

Do not commit these raw logs. Summarize only the redacted exception class, process state, scenario and artifact identity in the ledger.

## 5. Direct instrumentation execution

Run classes independently so a failure is attributable and no test silently skips:

```bash
run_instrumented() {
  adb -s "$ANDROID_SERIAL" shell am instrument -w -r \
    -e class "$1" "$INSTRUMENTATION"
}

run_instrumented com.pratham.cloudstorage.DiagnosticsInstrumentedTest
run_instrumented com.pratham.cloudstorage.InitialStorageSetupInstrumentedTest
run_instrumented com.pratham.cloudstorage.NodeIdentityInstrumentedTest
run_instrumented com.pratham.cloudstorage.NativeTransfersInstrumentedTest
run_instrumented com.pratham.cloudstorage.UsersInstrumentedTest
```

`NodeIdentityInstrumentedTest` rotates the disposable Keystore identity. Run it before creating links or live sessions, or use a fresh disposable install afterward. `NativeTransfersInstrumentedTest` requires notifications and verifies cancellation plus terminal notification state.

For the real SAF provider tests, first select and grant a disposable read/write folder in the Android host. Keep each URI in a local shell variable only; do not put it in the ledger:

```bash
export SAF_TREE_URI='<local-selected-disposable-tree-uri>'
adb -s "$ANDROID_SERIAL" shell am instrument -w -r \
  -e class com.pratham.cloudstorage.OfflineStorageInstrumentedTest \
  -e s05_tree_uri "$SAF_TREE_URI" "$INSTRUMENTATION"

adb -s "$ANDROID_SERIAL" shell am instrument -w -r \
  -e class com.pratham.cloudstorage.NativeFilesInstrumentedTest \
  -e s11_tree_uri "$SAF_TREE_URI" "$INSTRUMENTATION"
```

These tests create and remove UUID-named directories. If the provider grant is missing, the test must fail; do not substitute an unrelated URI or mark it skipped.

## 6. Critical repair scenarios

### 6.1 PR-52 — camera and QR permission denial/grant

1. Revoke `CAMERA`, force-stop and relaunch the app.
2. Tap **Document Scanner**. Expected: Android permission prompt or a recoverable permission message; no `SecurityException`, no process death and no stale temporary image.
3. Repeat with **QR Scan**. Deny the permission and confirm the same safe behavior.
4. Grant `CAMERA`, repeat both actions, confirm each scanner opens, cancel it, and verify the app returns safely.
5. Capture before/after PIDs and crash-buffer output.

The expected source behavior is permission request → explicit grant → camera launch. A scanner launch attempted before grant is a failure.

### 6.2 PR-27/28/30/62 — large transfer, interruption and process liveness

Generate files outside the repository:

```bash
export TESTFILES="$EVIDENCE/files"
mkdir -p "$TESTFILES"
python3 - <<'PY'
from pathlib import Path
import os
root = Path(os.environ['TESTFILES'])
for name, size in [('large_7mib_17b.bin', 7 * 1024 * 1024 + 17),
                   ('limit_25mib.bin', 25 * 1024 * 1024),
                   ('over_limit.bin', 25 * 1024 * 1024 + 1)]:
    with (root / name).open('wb') as handle:
        handle.write(os.urandom(size))
PY
shasum -a 256 "$TESTFILES"/* | tee "$EVIDENCE/test-file-hashes.txt"
```

1. Start the node on the disposable root and open the authenticated console through the matching browser/relay.
2. Upload and download `large_7mib_17b.bin`; compare exact size and SHA-256.
3. Repeat during a controlled network interruption or relay disconnect. Stop the interruption only after the failure is visible.
4. Confirm the Android process and `ServerService` remain alive; reconnect and make a fresh request.
5. Confirm a dropped upload is not reported complete, no duplicate final file is published, staged data is cleaned or explicitly marked for review, and a successful retry has matching bytes.
6. Test the 25 MiB boundary and the over-limit file. Expected: explicit size rejection without a completed destination file.
7. Start two independent transfers only after the single-transfer case is recorded; confirm no cross-transfer status or cleanup.

Do not call a transfer pass because the browser says “complete.” Require host confirmation, final file existence, exact size and exact hash.

### 6.3 PR-36 — active share listing and revocation

1. Log in as OWNER or MANAGER in the active V2 console.
2. Create a disposable file/folder share and record only a redacted path/token identifier.
3. Open **Device Settings → Active Public Shares** and refresh. Expected: the host-confirmed share appears with scope, permission and expiry.
4. Click **Revoke link**, accept the confirmation, and wait for the confirmed response.
5. Refresh the recipient link and attempt a fresh listing/download. Expected: revoked/expired denial; previously downloaded local files are unaffected.
6. Try a second revoke or stale token. Expected: explicit already-revoked/expired error, never a fabricated success.
7. Repeat the list/revoke check as MANAGER using a share it may manage and one it must not manage.

### 6.4 PR-47/48 — vault configuration, unlock, lock and recovery

Use an empty disposable root. Do not use legacy `SecureVault` data unless a reviewed migration procedure is explicitly supplied.

1. Open the active V2 console as OWNER and go to **Device Settings → Encrypted Vault**.
2. Confirm `UNCONFIGURED` is shown when the host has no metadata. Configure a synthetic passphrase of at least 8 characters and confirmation.
3. Confirm the host stores metadata but never receives the passphrase; do not inspect or record key material.
4. Navigate to `SecureVault`, create/use a supported encrypted test file, and confirm it is readable only after unlock.
5. Reload the browser and unlock with the correct passphrase. Confirm the key is memory-only and access works.
6. Lock/logout, then confirm browsing fails until unlock; inspect the browser only for the safe locked error, never key bytes.
7. Enter a wrong passphrase and tamper/corrupt metadata only on a disposable root. Expected: denial, no active key and an explicit error.
8. If the host reports `LEGACY_DATA_PRESENT` or `CORRUPT`, confirm configuration/unlock is disabled and no data is changed.
9. Test the documented size/filename limits with harmless data. Record every unexecuted cryptographic/provider case separately.

## 7. PR-01–PR-72 execution matrix

Run the detailed procedures linked in the final column and copy actual results into the ledger. This matrix prevents a successful subset from being reported as full completion.

| IDs | Execute | Required evidence / blocker |
| --- | --- | --- |
| PR-01 | Verify APK, browser and relay source/artifact identities before install. | Hashes, version, source revision; BLOCKED if mixed or missing. |
| PR-02 | Fresh disposable install and launch. | No crash; owner setup shown; no false running state. |
| PR-03 | Upgrade from the previous approved matching-signed APK. | Files, owner and node identity preserved. Previous APK/signature required. |
| PR-04 | Uninstall/reinstall disposable app only. | Old credentials/grants are not falsely retained. Authorization required. |
| PR-05–07 | Owner username/password setup, SAF folder selection and notification denial/grant. | Blank/invalid input denied; selected root used; FGS notification truthful. |
| PR-08–12 | Start/stop, background, reboot, rotation/font scale/Doze and storage revocation. | Truthful lifecycle, no crash, no false empty folder, recovery evidence. USB/reboot may be BLOCKED. |
| PR-13–18 | Wrong/correct login, logout, separate sessions, reload, temporary outage and reset. | Status/role/session isolation; reset is disposable and authorized. |
| PR-19–22 | Viewer/Contributor/Manager invitations, used/expired links and lifetime/restart. | Actual role permissions and expiry; 24-hour case may remain NOT TESTED. |
| PR-23–26 | Browse, CRUD, Unicode, empty and small-file exact transfer checks. | Exact names, bytes, hashes and collision behavior. |
| PR-27–31 | Large transfer, limits, collision, cancel/interruption and concurrent transfers. | Process/PID/logcat, host confirmation, staging cleanup, exact hashes. |
| PR-32–37 | Public file/folder scope, password, unlock expiry, revoke and read/write upload. | Recipient isolation, denial before unlock, old-link denial, exact bytes. |
| PR-38–41, PR-63 | Offline queue, review/conflict, reorder/cancel, identity isolation and 25 MiB bound. | Execute only if the supported offline surface exists; otherwise record current unsupported behavior and leave open for product scope. |
| PR-42–46 | Same-Wi-Fi direct, relay/TURN, restricted UDP, interruption and relay restart. | Actual selected transport, recovery timing and request/hash evidence. Operator/network prerequisites required. |
| PR-47–50 | Vault lifecycle/limits/recovery, profiles/workspaces and sync/conflict. | Memory-key/lock evidence, exact limits, role isolation and sync outcomes. |
| PR-51–53 | Browser invite, QR/Android join and URL privacy. | Correct node/role, camera denial/grant, no secret-bearing URLs. |
| PR-54–57 | Cross-node isolation, malformed input/abuse, logs and backup/permissions. | Second node or operator setup where required; redacted log search. |
| PR-58–61 | TalkBack, keyboard/200% zoom, small screen/font scale and reduced motion. | Human accessibility observations and screenshots without private data. |
| PR-62–64 | Large-file performance, offline capacity and relay backpressure. | Timings, memory/CPU where available, hashes, multi-node load evidence. |
| PR-65–68 | Relay health/readiness, restart/rollback, TURN and deployment restart policy. | Operator endpoint/version/log evidence; otherwise BLOCKED. |
| PR-69–72 | Signed release install, app links/site, upgrade/rollback and support/recovery. | Test-signed/production artifact and external deployment evidence. Unsigned debug APK is not a release pass. |

Detailed action lists remain in:

- [`PRODUCTION_TEST_RUNBOOK.md`](PRODUCTION_TEST_RUNBOOK.md) for the complete manual PR-01–PR-72 steps.
- [`APK_ENGINEERING_S02_S03.md`](APK_ENGINEERING_S02_S03.md) for identity, owner/session, relay and adversarial checks.
- [`APK_ENGINEERING_S04.md`](APK_ENGINEERING_S04.md) for route, SAF, share, P2P and authorization matrices.
- [`APK_VERIFICATION_S04.md`](APK_VERIFICATION_S04.md) for manual public-share/revoke checks.
- [`APK_VERIFICATION_S05.md`](APK_VERIFICATION_S05.md) for offline/provider checks.
- [`DEVICE_TEST_LEDGER.md`](DEVICE_TEST_LEDGER.md) for prior attempts and authoritative status. Preserve historical failures.

## 8. Browser/relay setup options

Use one of these, and record which one was used:

### Matching deployed environment

Use only when the operator supplies the deployed browser bundle, relay revision, endpoint and matching artifact identities. Do not assume the public URL is current.

### Local loopback relay and browser

Terminal A:

```bash
./gradlew :relay:run --console=plain
```

Terminal B:

```bash
adb -s "$ANDROID_SERIAL" reverse tcp:8787 tcp:8787
curl --fail http://127.0.0.1:8787/health
cd ui
npm run dev -- --config vite.apk-verification.config.ts
```

Use `http://127.0.0.1:4175/#/console/<node-id>` only for the documented local-development exception. Confirm browser requests reach the loopback relay, not a Vite 404. After restarting the target, recreate the reverse port.

## 9. Ledger update and cleanup

For each executed scenario, append:

```text
Timestamp / tester / phone model / Android API / ABI / browser:
Source revision and APK/test-APK hashes:
Relay/browser revision and endpoint type:
Storage provider/root class and network:
Scenario / PR or S-step:
Expected:
Actual:
Result: PASS / FAIL / NOT TESTED / BLOCKED:
Executed count / failures / skips:
Exact hashes/statuses or redacted error class:
Evidence path (outside Git):
Remaining subcases and next action:
```

Cleanup:

```bash
adb -s "$ANDROID_SERIAL" shell am force-stop "$PACKAGE"
adb -s "$ANDROID_SERIAL" reverse --remove tcp:8787 || true
```

Revoke remaining test shares, remove only test-created files/folders, stop the local relay/UI, and restore any temporary device settings. Do not clear or uninstall a non-disposable installation. Commit only the redacted ledger summary if the project owner authorizes it; never commit raw evidence or the SAF URI.

## 10. Completion rule

The next agent may report a scenario **PASS** only when its full procedure ran with zero skipped assertions/subcases and the required evidence is recorded. Any observed crash or data-integrity defect reopens the owning repair step. Device absence, missing network/operator access, missing previous signed APK, missing accessibility setup or unsupported offline behavior remains **DEFERRED_TESTS/BLOCKED**, not production approval.
