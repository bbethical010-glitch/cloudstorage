# Deferred Android Verification Ledger

Updated: 2026-10-07T07:02:04+0530. Owner: production repair workflow. See [PROGRESS](PROGRESS.md) and [master plan](../PRODUCTION_REPAIR_PLAN.md).

## Standing rule (user direction, 2026-10-05)

When verification cannot run because no Android device/emulator is connected, append the test, exact failed command/output, prerequisites, execution steps, expected results and evidence requirements here. Preserve previous attempts. Continue authorized implementation work (S03 was authorized on 2026-10-05; S04 was explicitly authorized on 2026-10-07 after the S03 local checkpoint); **a deferred test is not a pass and its owning step is not DONE**. Actual assertion/code/build failures still require repair. All entries must pass before final production approval.

**APK-first complete execution procedure:** [APK_VERIFICATION_S02_S03](APK_VERIFICATION_S02_S03.md), including artifact/signature identity, APK/test-APK installation, actual instrumented tests, clean/legacy setup, role/session/media reset/expiry/restart/race, signed agent reconnect/rotation, adversarial harness prerequisites, release TLS/log checks and exact PASS/FAIL/NOT RUN decisions. The current APK instructions do not claim any target result.

**S04 exact target procedure:** [APK_VERIFICATION_S04](APK_VERIFICATION_S04.md) covers every declared role/route, canonical/nested private/internal/guest boundary, source/destination/ZIP/TAR/upload ownership, root/grant/revocation during I/O, actual native P2P fixture without fallback, and protected-share password/rate/grant/scope/upload/revoke/lifetime behavior. Fresh artifact hashes/source identity: [S04 evidence](../../session/20261004_025831/s04_evidence.md).

**Latest target availability/check attempts (2026-10-07 final S04 state):** SDK `adb devices -l` empty; `emulator -list-avds` empty. `./gradlew :app:connectedDebugAndroidTest --console=plain` was attempted twice during final verification, including after the last guest-selector/root guard and fresh build; both failed with `com.android.builder.testing.api.DeviceException: No connected devices!` (final attempt: `BUILD FAILED in 836ms`). No instrumentation or manual Android scenario executed. Local 144 app/23 relay/31 browser checks and builds/signatures passed; they do not change this ledger's unchecked rows.

Statuses: **DEVICE-BLOCKED** = command attempted and failed for missing target; **NOT RUN** = required scenario not executed; **PASS** = executed with evidence; **FAIL** = observed behavioral defect (record and repair).

## Target setup — shared by all entries

Use a disposable test install: the existing S02 instrumentation rotates the real app's Keystore alias. Do not run it against an install whose current node address must be retained.

1. Physical target: enable Developer options → USB debugging, connect USB, unlock, accept the debugging prompt. Or Android Studio → Device Manager → Create device → select API 26+ compatible with this app, download the image and start it. Record model/API/ABI.
2. Set the SDK tools path (macOS default shown) and select **one** target:

   ```bash
   export PATH="$HOME/Library/Android/sdk/platform-tools:$PATH"
   adb devices -l
   export ANDROID_SERIAL=<serial-shown-as-device>
   adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.sdk
   adb -s "$ANDROID_SERIAL" shell getprop ro.product.cpu.abi
   ```

   `unauthorized`/`offline` is not ready. Resolve it before tests. Use the repo root for Gradle commands; use `ui/` for npm commands.
3. Record `git rev-parse HEAD`, `git diff --stat`, tested source hashes, device OS, command and timestamp. Use synthetic usernames/passwords/files. Store only redacted outcomes in this ledger; raw tokens, keys and user files must not enter Git.
4. For local relay tests: terminal A, repo root: `./gradlew :relay:run --console=plain`. Terminal B: `adb -s "$ANDROID_SERIAL" reverse tcp:8787 tcp:8787`. In app settings set relay to `http://127.0.0.1:8787`. This uses the existing loopback exception; it does not demonstrate production TLS. Health check on host: `curl --fail http://127.0.0.1:8787/health`.
5. After tests: stop the app node and local relay, `adb -s "$ANDROID_SERIAL" reverse --remove tcp:8787`, and stop any test emulator you started.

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

1. Complete target setup above. Run the recorded command, or isolate the class:

   ```bash
   ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.NodeIdentityInstrumentedTest --console=plain
   ```

2. Expected: `keystore_identity_persists_and_explicit_rotation_changes_node_address` passes; repeated loads return the same ID/public key and rotation yields a different 64-character ID.
3. Record executed/non-skipped test counts and results from `app/build/reports/androidTests/connected/` and `app/build/outputs/androidTest-results/connected/`. This test does **not** verify process restart or socket handshake; D02/D03 are separate.

### S02-D02 — Real signed handshake

1. Build/install: `./gradlew :app:installDebug --console=plain`. Open app, establish owner credentials on-device (S03), grant a disposable SAF folder, configure local relay and start node.
2. Record node ID (public identifier only) and observe Connected only after successful challenge/confirmation. Open browser console at `http://127.0.0.1:8787/#/console/<node-id>`, sign in using the synthetic owner.
3. In browser network inspector verify `/api/auth/me` and `/api/nodes` succeed with only this node; upload/download a small synthetic file and compare hashes. Record statuses/hash equality without saving auth headers.
4. Expected: no raw private key crosses the socket; signing succeeds with actual Android Keystore; relay remains reachable; owner sees only own node. If auth fails, diagnose challenge parsing, signing transcript and relay verifier with **redacted** diagnostics; do not treat JVM signing as Android proof.

### S02-D03 — Stable restart/reconnect

1. With D02 passing, record ID A, stop/start node via UI and verify ID A plus successful API access.
2. `adb -s "$ANDROID_SERIAL" shell am force-stop com.pratham.cloudstorage`; launch the app via launcher, start node, verify same ID A and authenticated API. Force-stop requires manual launch; do not expect automatic boot restart of a force-stopped app.
3. Stop/restart local relay, wait for reconnect and repeat API request. Then reboot the disposable device, unlock, re-establish `adb reverse` and verify same ID after start (boot handling must honor owner/storage gates).
4. Expected: identity survives, same-key reconnect succeeds, stale socket removal cannot evict the newer one, interrupted requests fail visibly and subsequent requests recover. Record timing and actual status; no arbitrary “Connected” label alone counts.

### S02-D04 — Migration/rotation/recovery

1. On a disposable device install a known pre-S02 APK and set up its storage/account. Record legacy code and a synthetic file hash. Install the new debug APK with `adb -s "$ANDROID_SERIAL" install -r app/build/outputs/apk/debug/app-debug.apk` (matching signing identity required).
2. Open app; verify code changes to 64-character key-derived ID, account login/file hash remains valid, old code cannot register anonymously, and new invite/console link works.
3. Stop node, run D01 rotation test, reopen/restart app and confirm displayed ID, stored ID and registered ID agree. Test identity loss with a fresh disposable install separately; fresh setup must be local-only.
4. Expected: failures loading keys must be visible and must not silently overwrite an established identity. Rotation must clearly state old-link semantics. The existing test proves key change only; any old-key retirement claim needs its own adversarial test. Do not mark recovery passed merely because a new random key can connect. No complete migration/retirement harness is currently recorded; build one if manual execution exposes gaps.

### S02-D05 — Adversarial/stream parity

1. First run retained local protocol checks: `./gradlew :relay:test --tests '*AgentRegistrationTest' --tests '*RelaySessionAuthorizationTest' --console=plain`.
2. With the Android owner connected, open a second test WebSocket using the same public node ID but a different key. Submit an old challenge response on a fresh socket. Verify rejection and that the owner still answers `/api/auth/me`.
3. Start an API/download request to the Android connection; send a forged response and binary/terminal stream frames from a second authenticated test identity using its known request UUID. Verify no forged bytes/status/completion are accepted. Reconnect owner during an outstanding request; the replacement must not complete old work.
4. The existing `AgentRegistrationTest`/`AgentTestSupport` supply the signing fixture and HTTP injection baseline. Extend them for a running relay and stream/target cases before executing; **that complete target driver is not yet present**. Use only synthetic payloads. Record rejected/successful frame counts, exact byte hashes and reconnect outcomes, including observed failures rather than hiding them under the known S07 stream work.

### S02-D06 — Release network and logs

1. Run `./gradlew :app:lintRelease :app:assembleRelease --console=plain`; inspect merged release manifest and network security XML. Runtime release testing requires a test-signed release artifact (unsigned APK is not installable); record the signing/build setup without storing keys.
2. On target verify loopback HTTP still supports the embedded server, a valid HTTPS relay authenticates, remote HTTP relay is rejected, and untrusted/expired/mismatched TLS certificates fail. Check malformed URL/userinfo/query inputs too. A valid HTTPS test endpoint and deliberately invalid certificate endpoints are prerequisites for these cases; record missing endpoints separately.
3. Clear logcat on the disposable target, perform synthetic login/handshake/file request/reconnect/error paths, inspect process-filtered logcat and local relay stdout plus browser console. Use distinctive synthetic credential/content markers and check that none occur. Do not commit raw log captures.
4. Expected: no tokens/passwords/private keys/auth payloads/file bytes in logs or error diagnostics; HTTPS enforced outside the documented loopback exceptions. Record build/device, scenario, redacted search results and any failure.

## S03 checklist — local owner and session lifecycle / C1-04 and C1-05

Local production JVM authority/HTTP lifecycle regressions, 12 browser checks and debug/release build/lint/test-APK compilation pass at the 2026-10-07 checkpoint (see PROGRESS). The following Android/manual behaviors remain required and are **NOT RUN** because no target is available; S03 is DEFERRED_TESTS, not production approval. Execute every subcase in the [APK verification guide](APK_VERIFICATION_S02_S03.md), not only the shorter summaries below.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S03-D01 | Fresh install requires local owner setup and rejects remote signup | NOT RUN |
| [ ] | S03-D02 | Login, logout, role session, expiry and reset revocation across restart | NOT RUN |

### S03-D01 — Fresh owner setup and remote signup denial

1. Complete target setup above. Build/install with `./gradlew :app:installDebug --console=plain`, clear app data on the disposable target, launch the app and confirm the blocking local-owner dialog appears before node start.
2. Attempt to start the node before setup. Expected: service refuses to serve/register and the UI remains in setup-required state.
3. From a browser or `curl`, submit a synthetic request to `POST /api/auth/signup` against the running local node, if the endpoint is reachable. Expected: `403` with `LOCAL_OWNER_SETUP_REQUIRED`; no account or session is created.
4. Establish a synthetic owner locally with a password of at least 12 characters. Expected: the setup dialog closes, `canServe` becomes true, node start is permitted, and a browser login can create an owner session.
5. Record device/API/ABI, APK revision, redacted HTTP status/body, service state and logcat classification. Do not record passwords, tokens, keys or raw auth payloads.

### S03-D02 — Session lifecycle, reset and restart

1. With S03-D01 passing, sign in from two synthetic clients/roles and verify each session is accepted only with its own token. Confirm `/api/auth/me` returns the expected role/display name.
2. Log out one session. Expected: that token is immediately rejected while the other valid session remains usable.
3. Wait for or force the documented session-expiry boundary in a disposable build. Expected: expired tokens are rejected and do not refresh implicitly.
4. Stop/start the node and force-stop/relaunch the app. Expected: owner credentials remain available, old session behavior matches the documented restart policy, and start/boot gates still require a confirmed local owner.
5. Use the local reset action. Expected: the node stops, every role session and invite is revoked, credentials are removed, remote signup remains denied, and the local setup dialog is required again. Establish a replacement owner locally and verify service recovery.
6. Confirm reset cancellation is non-destructive; confirm reset stops the actual service even if the displayed running flag is stale. Forgotten/corrupt legacy credentials must have an accessible local reset recovery action.
7. Obtain preview capabilities before logout/reset/password replacement and confirm subsequent preview requests are denied afterward. Reauthentication must not change invited role or extend expiry. Test delayed start versus reset/stop, concurrent single-use redemption and actual storage failure/recovery with controlled disposable-target tooling.
8. Ordinary orderly stop/start and process restart must retain unexpired new sessions/invites, while service stop clears in-memory previews. Legacy upgrade must require local confirmation and reject all legacy role tokens.
9. Record redacted response statuses, session/restart/reset outcomes, device/build identity and logcat evidence. Do not claim this check from JVM tests alone. Detailed commands, prerequisites and expected subcases are in the APK guide; unavailable fault-injection/adversarial tooling leaves those cases NOT RUN.

## S04 checklist — local implementation complete; device verification deferred

S04 local route/share/forwarding implementation and available production regressions/build/browser/asset checks pass; exact evidence is linked above. S04 is **DEFERRED_TESTS**, not DONE. Execute all actual target boundaries using disposable SAF folders and the exact installed APK plus matching browser/relay. Only target absence is deferred; an observed implementation/assertion defect requires repair. Preserve S02/S03 verification independently.

| Check | ID | Required verification | Status |
| --- | --- | --- | --- |
| [ ] | S04-D01 | Complete role/route/path matrix on SAF over HTTP relay and P2P forwarding | NOT RUN |
| [ ] | S04-D02 | Public-share password/expiry/revoke and sibling/traversal boundaries on target | NOT RUN |

### S04-D01 — SAF and transport authorization

Prerequisites: disposable APK target, locally confirmed owner, current relay/browser and a P2P-capable second browser/network. Production role/route matrix, local regression coverage and real-hook/transport fixture procedure are now supplied. Current attempt: no target/AVD; scenario **not executed**. Full steps: S04 APK guide sections 1–4 and 6.

1. Create synthetic `Common`, `Private/<authoritative-profileId>`, `Workspace/<authoritative-profileId>` and another principal's directories, with distinct file hashes/names. Use `/api/auth/me` profileId; never infer identity from display name. Preserve any legacy workspace data; OWNER alone can perform a deliberate future mapping.
2. Exercise every row in [S04_AUTHORIZATION_MATRIX](S04_AUTHORIZATION_MATRIX.md) with OWNER, MANAGER, EDITOR, VIEWER and anonymous/invalid/expired/revoked sessions. Attempt forged `X-Peer-Id`/display names, duplicate/conflicting auth headers and cross-node credentials.
3. Repeat relative, leading-slash, backslash, dot/traversal, sibling-prefix, URI/document ID and Unicode/spaces paths across listing/content/preview/media/ZIP/read/write/move/delete/share and both upload families. Test each source, destination and recursive archive member, not just a root permission check.
4. Force HTTP relay and P2P-forwarded requests separately. Expected: same session/role/scope denial and success; no private metadata/bytes or unauthorized mutation; root/provider/grant changes fail visibly without writes to stale roots.
5. Record actual endpoint/method/input class/status/hashes/storage effects plus model/API/provider/browser/transport/build identity. Unknown/unimplemented route policy or missing target driver remains NOT RUN; never infer it from pure policy tests.

### S04-D02 — Protected public shares

Prerequisites: installed target host and local relay/current browser. Backend password verifier/rate limiter, actual SAF handler integration, public browser routing/unlock/download/upload/management and local negative/recovery checks are implemented and pass. Actual provider/client execution remains **not executed**. Full steps: S04 APK guide sections 1–2 and 5–6.

1. Create read-only and read-write shares for synthetic file/folder/root scopes with/without passwords. Verify toggling protection with an empty password cannot create an allegedly secured link.
2. In a fresh browser session test missing/wrong/right password, bounded repeated failures, no password in URL/logs, and expired/revoked link denial across retained list/download/upload/preview/archive routes.
3. Request a sibling-prefix path and traversal variants; inject cross-user private descendants and archive entries. Expected: no out-of-scope metadata/bytes/writes, regardless of transport or global browser owner token.
4. Verify actual allowed byte hashes and rejected mutation effects, then restart/reset host and check the explicitly documented lifetime policy. S13 owns later durable share/link routing implementation; do not call it done from S04 containment.
5. Append exact redacted outcomes. Observed defects or missing non-device implementation/tooling keep or reopen S04 ACTIVE/BLOCKED; current target absence permits DEFERRED_TESTS under user authorization, never DONE.

## Append future device-blocked tests here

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
