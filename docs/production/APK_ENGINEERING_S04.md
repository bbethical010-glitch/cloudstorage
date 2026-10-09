# Engineering S04 APK verification — canonical authorization and public sharing

For normal phone-to-laptop sharing, start with the [manual S04 guide](APK_VERIFICATION_S04.md). This engineering runbook preserves the complete SAF/route/transport acceptance procedure. Its ADB, instrumentation, local servers and DevTools steps are not prerequisites for the manual guide.

**Owning issues:** C1-06/C1-07. This is the completion procedure for S04-D01/D02, not executed-device evidence. Use the [device ledger](DEVICE_TEST_LEDGER.md), [route/role matrix](S04_AUTHORIZATION_MATRIX.md), [share contract](S04_SHARE_CONTRACT.md) and [tested artifact record](../../session/20261004_025831/s04_evidence.md). Preserve every S02/S03 deferred row. Manual observations contribute only the subcases actually exercised.

## 1. Identify and install the exact test build

Use a disposable Android install and synthetic files/accounts. The existing Keystore instrumentation rotates the real node address; do not run it against an address that must be retained. A debug signature proves package signing, not installation or production signing.

From the repository root:

```bash
export PATH="$HOME/Library/Android/sdk/platform-tools:$PATH"
adb devices -l
export ANDROID_SERIAL=<one-connected-authorized-target>
adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.sdk
adb -s "$ANDROID_SERIAL" shell getprop ro.product.cpu.abi
git rev-parse HEAD
shasum -a 256 app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s "$ANDROID_SERIAL" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$ANDROID_SERIAL" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s "$ANDROID_SERIAL" shell am instrument -w com.pratham.cloudstorage.test/androidx.test.runner.AndroidJUnitRunner
```

Compare hashes with the evidence record before installation. After any rebuild, record new hashes rather than reuse this checkpoint's identity. Resolve `offline`/`unauthorized` first. If a prior package has a different signing identity, use a fresh disposable install; uninstalling removes that install's app data/Keystore identity. The release APK is unsigned and cannot be installed as-is; test-signed release/TLS/upgrade verification remains in the S02/S03 guide and S20.

Record model/API/ABI, signing/build identity, exact command and executed/non-skipped instrumentation results. App unit tests and assembled test APKs are not instrumentation execution.

## 2. Connect the installed host to isolated local verification

1. Follow owner bootstrap/recovery and grant setup in [APK_ENGINEERING_S02_S03](APK_ENGINEERING_S02_S03.md). Confirm S02 signed registration succeeds before collecting S04 transport evidence. The browser's existing invite hash parsing/GET-versus-POST redemption integration remains S13; if role sessions cannot be obtained through the UI, record that failure and use the contract's actual POST redemption through a private engineering API client. Do not count owner login as invited-role evidence.
2. In a terminal at repository root run `./gradlew :relay:run --console=plain`. Use `adb -s "$ANDROID_SERIAL" reverse tcp:8787 tcp:8787`, configure the app relay as `http://127.0.0.1:8787`, select a disposable SAF tree and start the node.
3. In `ui/`, run `npm run dev -- --config vite.apk-verification.config.ts`. Open the current source console at `http://127.0.0.1:4175/#/console/<node-id>`. This dedicated config proxies only to loopback relay 8787, including signaling; normal Vite config has no API proxy.
4. Also open the relay-served packaged browser at `http://127.0.0.1:8787/#/console/<node-id>`. Record both bundle identities; the artifact checker verifies packaged source equality but does not prove a live browser/host connection.
5. Confirm the actual selected provider and persisted read/write grants. Exercise at least the local Android Documents provider plus a second supported provider. Unavailable providers remain NOT RUN.

## 3. S04-D01 — HTTP role/path/SAF matrix

Create OWNER and invited MANAGER/EDITOR/VIEWER sessions. Use `/api/auth/me.profileId` for each session's namespace; two identical display names must still have different provisional IDs. Provision these directories as OWNER, with distinguishable small file hashes:

- `Common/allowed.txt`, `CommonSibling/not-shared.txt`, `Public/guest.txt`.
- `Private/<profile-a>/own.txt`, `Private/<profile-b>/foreign.txt` and matching Workspace folders.
- `Common/Private/<profile-b>/nested-secret.txt`, `Public/Workspace/<profile-b>/nested-secret.txt`.
- An OWNER-only legacy display-name private folder, `.Profiles`, `.Trash` and a `.partial_` file. Never put real credentials in fixtures.

Execute **every method/route row** in the matrix, recording actual status, visible metadata, destination effects and byte hashes for success/denial. In particular:

1. Valid authorized listing/read/download/preview/search/writes succeed. Anonymous/random/revoked tokens deny; VIEWER cannot write, EDITOR cannot delete, MANAGER cannot use owner controls/audit/sync. `X-Peer-Id`/actor/display-name spoofing does not alter authority. Unknown methods/routes and bare `/api` cannot return an authenticated SPA success.
2. Repeat relative/leading-slash/backslash/dot/Unicode/spaces and traversal/URI/document-ID forms. Check both source and destination, final child names, duplicate/conflicting selectors and strict JSON (including the bulk-download query). No own-profile prefix match may expose a sibling profile. Nested Private/Workspace containers obey the same isolation.
3. List/download both ZIP aliases and bulk ZIPs from a mixed tree; inspect archive entries and hashes. Unauthorized/private/internal descendants must be absent. Rename/move/delete a mixed tree must deny **before** the first mutation. TAR manifests/members with traversal, foreign/private/internal paths, absolute names or symlinks must create no unauthorized destination.
4. Assert legacy resumable/chunk/manifest/archive routes return `410 UPLOAD_CONTRACT_V1_REQUIRED` before any provider mutation or staging. Exercise the current `/api/uploads/v1` matrix in the [S06 engineering procedure](APK_ENGINEERING_S06.md), including owner/session/root binding, destination changes and canonical Unicode/path inputs. Any failure must be recorded under its actual owning step rather than hidden.
5. Enable guest access and request nested paths. Only the **supplied Public subtree** may be resolved; a same-named folder outside Public must never be returned. Private/internal/nested Workspace descendants and conflicting guest path selectors must deny/filter.
6. Search totals/pagination must include only authorized paths, even for opaque document IDs. An unavailable index must return `503 SEARCH_INDEX_UNAVAILABLE`, not empty success.
7. During delayed reads, ZIPs, chunk writes and mutations, log out/reset the issuing principal, revoke grants or select a new root. Further reads/writes must stop; no old-root continuation or claimed complete file after a truncated/error stream. Confirm root changes stop the actual service and native running state. Retry using fresh current authority must recover. Record bytes emitted before/after the controlled boundary, not just the final UI label.
8. OWNER/MANAGER activity HTTP/push must not expose another principal's filenames. Historical unknown-scope events are OWNER-only; unauthenticated peers receive no pushes.

## 4. Force the existing native P2P path without HTTP fallback

The current production console's connection-controller integration remains S08. For S04 target verification, the checked-in `ui/tests/relay-auth/fixture.html` mounts the **actual production hook**, without the Playwright mocks. On the local Vite verification server, open `http://127.0.0.1:4175/tests/relay-auth/fixture.html` in a separate disposable browser context.

Use DevTools locally (do not paste credentials/output into Git): set that context's `node_session_token` using its synthetic login, then run:

```js
window.mountTurn('<current-node-id>');
const { useWebRTCStore } = await import('/src/app/stores/useWebRTCStore.ts');
// Wait for real control/files channels to open. Fail/NOT RUN if they do not.
const transport = useWebRTCStore.getState().transport;
if (!transport?.ready) throw new Error('Native P2P is not ready; no HTTP fallback counts');
const headers = { Authorization: `Bearer ${sessionStorage.getItem('node_session_token')}` };
const response = await transport.fetch('/api/files?path=Common', { headers });
// Record status/selected synthetic filenames, never authentication headers.
```

Repeat the same matrix inputs with `transport.fetch(path, {method, headers, bodyB64})`. `bodyB64` is Base64 of UTF-8 request bytes; set the correct JSON/form content type. Use `transport.uploadStream(path, query, syntheticFile.stream(), {headers, size: syntheticFile.size, fileName: syntheticFile.name})` for binary-forwarded uploads, and `transport.downloadFile('/api/file-content?path=Common%2Fallowed.txt', 'allowed.txt', () => {}, true)` for the authenticated control download. Keep test files small; larger-file memory/integrity acceptance remains S07/S08.

Use a second live peer to attempt the first peer's transfer UUID/progress/cancel/resume path and the same upload UUID. Verify ownership denial, preserved issuing credentials, unique cached buffers and no private event delivery. A fallback/failed channel, unavailable network or observed protocol defect is not a P2P pass. Record selected ICE transport and actual HTTP-versus-data-channel traffic; no NAT/TURN claim from local mock/JVM results.

## 5. S04-D02 — protected public sharing on actual SAF

1. Create file/folder/root READ_ONLY and READ_WRITE links, protected/unprotected. Enabled blank/whitespace/short passwords must fail. Confirm the returned full token, explicit node ID, permissions/protection and expiry; management must copy that exact server link and revoke the full token.
2. Open each link in a fresh browser with no console session. Missing/wrong password must deny files/download/upload; correct password obtains an opaque short-lived grant. Five failures throttle for the configured minute; rate recovery must work. Never record passwords, capability URLs or grant values in evidence.
3. Try sibling-prefix, traversal, foreign/nested private/internal paths and a file-share descendant. A console OWNER token must not widen public scope. Only exact authorized file bytes and scoped folder metadata may be returned.
4. Download allowed synthetic files and compare hashes; repeat with both header and download-anchor query grants. Conflicting grant selectors deny. Protected read-write uploads must use the grant and publish exact bytes; read-only/file links cannot upload. Existing-file overwrite, out-of-scope filename, and >25 MiB upload must fail without publishing a partial success. Revoke/reset/root-loss during reads/writes must stop access and clean staged files; controlled provider failure must abort.
5. Test grant expiry (15 minutes maximum), link expiry, explicit revoke and owner reset/replacement. Creator logout alone retains the existing link until its original expiry; listener/process reconstruction loses memory-only shares/grants. A lost/revoked link must visibly fail, not silently become unprotected. Persistence remains S13.
6. Test management list/clipboard/revoke error feedback and actual app root routing. The anonymous share route must remain in share access, never claim a console session or redirect into owner login.

## 6. Evidence and closure

For every matrix cell retain redacted request class/method/path, actual status, expected/actual storage effect and hash, device/provider/browser/build/transport and timestamp. Screenshots/log classifications must not contain raw auth payloads, passwords, full share/grant URLs or user data. Use synthetic filenames only.

- PASS only after actual execution and matching effects/hashes. NOT RUN stays open; missing target alone is the authorized deferral reason. Any actual failure reopens the relevant code work.
- Append outcomes to S04-D01/D02 and preserve prior failed attempts. S04 becomes DONE only when all acceptance and universal gates pass; it cannot be closed from this guide or APK compilation.
- Stop the node, local relay and Vite server; run `adb -s "$ANDROID_SERIAL" reverse --remove tcp:8787`; clear disposable browser credentials and stop any emulator started for the run.
