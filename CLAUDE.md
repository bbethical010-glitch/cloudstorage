# CLAUDE.md

Guidance for Claude Code in this repository.

## What this is
**Core strategy: put people's external drives online.** Enablit's main purpose is making pen drives,
portable SSDs, hard drives and SD cards reachable from anywhere in the world through the Enablit apps.
Share links are a feature, not the point. Plan, design and word everything for a plugged-in drive as the
host storage, including hot-plug, eject, changing mount points, stable drive identity and filesystem limits.

**Core strategy: every error can be reported.** If any error occurs on any screen of the app, the person can report it right there, and
the report reaches our backend with the recent log. Never show an error without it, and never swallow a failure without logging it. How:
[docs/production/PROBLEM_REPORTS.md](docs/production/PROBLEM_REPORTS.md); `ErrorsCanBeReportedTest` checks it.

A self-hosted personal-cloud app. An Android phone runs a storage node: a foreground
service with an embedded Ktor server over SAF storage. Browsers reach it through a public
relay (Render) over an outbound WebSocket tunnel. A React web console is served by both
the relay and the APK. Release target: a signed Play AAB plus a signed test APK.

## Read first (production process)
1. [AGENTS.md](AGENTS.md): the handoff protocol and the user's standing direction.
2. [docs/PRODUCTION_REPAIR_PLAN.md](docs/PRODUCTION_REPAIR_PLAN.md): step table and acceptance criteria.
3. [docs/production/PROGRESS.md](docs/production/PROGRESS.md): the active step, evidence, and session pointer.
4. The matching `docs/production/S*_*.md` contract before changing that area.

Rules:
- Only one ACTIVE/BLOCKED step at a time. A step is DONE only with recorded evidence for
  every acceptance criterion.
- Device-only tests go in [docs/production/DEVICE_TEST_LEDGER.md](docs/production/DEVICE_TEST_LEDGER.md)
  as DEFERRED_TESTS, never DONE.
- Session notes go in `session/<YYYYMMDD_HHMMSS>/` (local time).
- The working tree often holds intentional uncommitted handoff work. Preserve it.
- Source code and verified evidence decide behavior. README, design docs and
  `.github/copilot-instructions.md` may be stale.

## Architecture map
Root Gradle includes `:app`, `:relay`, `:node-core` and the `:desktop` spike. `:node-core` is pure JVM code shared by the
phone and the coming Mac/Windows app: no `android.*` there (`NodeCoreBoundaryTest`), Java 8 APIs only, and the same
library versions as `:app`. Both use the package `com.pratham.cloudstorage`.

| Path | What |
|---|---|
| `app/` | Android host node, Kotlin/Compose, package `com.pratham.cloudstorage` |
| `app/.../ServerService.kt` | Foreground service; starts the shared server; node lifecycle; `nodeHost(...)` connects node-core to the phone |
| `node-core/.../NodeServer.kt`, `NodeHost.kt` | The whole Ktor server and what it needs from a device |
| `node-core/.../Node*Routes.kt` | HTTP routes for auth, shares, offline, verified upload, favorites, Bin. `NodeFileRoutes`, `NodeDownloadRoutes`, `NodeStatusRoutes` and `VaultMetadataRoutes` hold the rest. `HostRoutesContractTest` pins their answers on the phone |
| `node-core/.../NodeSecurity.kt`, `PublicShareAccess.kt` | Accounts, sessions, invitations, share links, over `KeyValueStore` |
| `app/.../AndroidNodePorts.kt`, `NodeIdentity.kt` | The phone's side of node-core: SharedPreferences, logcat, tunnel host, Android Keystore |
| `node-core/.../NodeAuthorization.kt`, `VaultRole` | Authorization and role gates for every route |
| `app/.../Saf*Storage.kt`, `node-core/.../HostStorage.kt`, `AuthorizedStorageOperations.kt` | All file I/O: SAF/DocumentFile on the phone, behind the `HostStorage` port |
| `node-core/.../SameWifi.kt`, `WifiDoor.kt`, `WifiIdentity.kt`, `Neighbours.kt` | Devices on the same Wi-Fi, without the relay ([SAME_WIFI](docs/production/SAME_WIFI.md)). `PhoneRadio` and `ComputerRadio` find them |
| `node-core/.../RelayTunnelClient.kt` | Outbound WebSocket tunnel to the relay |
| `desktop/.../drives/` | The computer's side of storage: the chosen external drive, by volume identity ([DT2](docs/production/DESKTOP_DT2_DRIVE_STORAGE.md)). All file access goes through `HostedDrive.place()` and `DriveStorage.locate()` |
| `desktop/.../drives/Media.kt` | HEIC, videos and songs through FFmpeg (and `sips` on a Mac) as separate processes ([DESKTOP_FILES](docs/production/DESKTOP_FILES.md)). Eject ends them first |
| `desktop/.../secrets/` | The computer's key (Keychain, DPAPI), accounts and settings, opened once through `ComputerData` ([DT3](docs/production/DESKTOP_DT3_IDENTITY.md)). A key that can't be read is an error, never replaced |
| `desktop/.../host/` | `ComputerNode`: the running cloud on a computer, with its own local port ([DT4](docs/production/DESKTOP_DT4_APP.md)). Never assume port 8080 there |
| `desktop/.../host/CheckIns.kt` | The computer's check-ins with the control service, and its pause and block ([DT5](docs/production/DESKTOP_DT5_NETWORK.md)). Nothing may wait for them |
| `desktop/.../host/Updates.kt`, `backend/src/downloads/` | New versions and the installers' download service ([DT6](docs/production/DESKTOP_DT6_DOWNLOADS.md)). The version is only in `desktop/gradle.properties`; the download address is fixed in the app |
| `desktop/.../app/Shown.kt`, `Viewer.kt`, `Tells.kt`, `drives/Pictures.kt` | Looking at files in the window, small pictures, messages of the system ([DESKTOP_FILES](docs/production/DESKTOP_FILES.md)) |
| `desktop/.../app/` | The app itself: `AppModel` (what clicks do), `View` (what screens show), `CloudView` (what is said about the state). From source it only practises: `:desktop:practiceRelay`, then `:desktop:run` |
| `node-core/.../OtherCloud.kt`, `OtherDeviceStore.kt`, `DeviceTransfers.kt`; `app/.../OtherDevices*.kt`, `FilesPlace.kt`; `desktop/.../app/OtherDevices.kt`, `DevicePage.kt` | Another device's files in the phone and computer apps, over the relay; from a computer the files themselves go direct ([OTHER_DEVICES](docs/production/OTHER_DEVICES.md)) |
| `node-core/.../Invitation.kt` | The one message that brings someone to another device's files, written and read by both apps. The password is never in it |
| `node-core/.../DirectPeers.kt`, `DirectWay.kt`, `DirectEngine.kt` | Direct connections: `DirectPeers` answers browsers and other devices, for both kinds of host; `DirectWay` begins one, so far only from a computer. Each app brings its WebRTC library: `app/.../PhoneDirectEngine.kt`, `desktop/.../host/ComputerDirectEngine.kt` ([DIRECT_FIRST](docs/production/DIRECT_FIRST.md)) |
| `app/.../P2PClientService.kt` | An older client of the phone; the app no longer opens it |
| `app/.../SyncManager.kt` | WorkManager sync |
| `app/.../ui_v2/`, `Native*Screen.kt` | Native Compose UI |
| `app/.../PhoneLibrary.kt`, `ui_v2/files/` | Recent, search, Favorites and Bin on the phone's own screens. One job per tab: [PHONE_LAYOUT](docs/production/PHONE_LAYOUT.md) |
| `node-core/.../AuditLogger.kt` | The history of who did what, kept in a private file. It names files, so it never goes into a report |
| `node-core/.../SetupAgreement.kt` | Who the cloud is for, and a parent's agreement ([UNDER_18](docs/production/UNDER_18.md)). It verifies nobody. The answer never goes into a check-in, log or report; nothing that names the device is sent before it |
| `relay/.../RelayServer.kt` | Registration, signaling, TURN creds, proxying, static console |
| `relay/.../RelayOperations.kt` | Env-driven limits and config |
| `ui/src/mainV2.tsx` → `AppV2.tsx` → `src/app-v2/` | Active web console (hash routing) |
| `ui/src/app/lib/` | Shared: `p2p/`, `upload/`, `offline/`, `crypto.ts` |
| `android/`, `ios/`, `src-tauri/`, `src/`, design folders | Legacy or separate shells. Not built |

Request path: browser → relay → tunnel → `NodeServer` (run by `ServerService`) → `NodeAuthorization` →
`Node*Routes` → `Saf*Storage`.

## Commands
CI uses JDK 17. Use the Node version from `.github/workflows`.

```bash
npm run check:install     # npm ci at root and in ui/
npm run check:ui          # typecheck, typecheck:s19, build:embedded
npm run check:browser     # Playwright relay-auth suite, 1 worker
npm run check:gradle      # app unit tests, androidTest compile, APK + AAB, lint, relay test/build
npm run check:artifacts   # embedded asset parity, APK freshness, 16 KB alignment
PLAYWRIGHT_CHANNEL=chrome npm test   # full gate (check:ci)
```

Single tests:
```bash
./gradlew :app:testDebugUnitTest --tests "com.pratham.cloudstorage.NodeAuthRoutesTest"
./gradlew :relay:test --tests "com.pratham.cloudstorage.relay.RelayStreamingTest"
PLAYWRIGHT_CHANNEL=chrome npm --prefix ui run test:relay-auth -- upload-correctness.spec.ts
./gradlew :app:connectedAndroidTest   # needs a device; see docs/production/ADB_DEVICE_EXECUTION_RUNBOOK.md
```

UI notes:
- Dev server: `npm run dev` in `ui/`. `npm run build` does **not** typecheck. Run `npm run typecheck` and `npm run typecheck:s19`.
- After any UI change, run `npm run build:embedded`. It updates both
  `app/src/main/assets/web/` and `relay/src/main/resources/static/`, and refuses to run if
  either folder holds unfamiliar files. Commit both hashed `index-*.js` copies. Do not use the older root `build:ui` script.
- If `check:artifacts` rejects a stale test APK, run
  `./gradlew --no-daemon --console=plain --rerun-tasks :app:assembleDebugAndroidTest`.
- Browser tests in `ui/tests/relay-auth/` run against fixture pages on the Vite dev server
  (port 4175), not a live node.

## Danger zones: ask before touching
- **Signing and release config.** This covers `signingConfigs` in `app/build.gradle.kts`,
  `REQUIRE_RELEASE_SIGNING`, keystores and `local.properties`. Never create, commit, or
  print a keystore or its passwords.
- **Live infrastructure.** This covers `render.yaml`, both Dockerfiles, Render deploys and
  TURN secrets. Do not deploy, push, or change env limits without approval.
- **Manifest permissions, FGS types, and `BootReceiver`.** These are Play-policy sensitive.
  dataSync FGS cannot start from boot on Android 15+.
- **Crypto and auth.** This covers `ui/src/app/lib/crypto.ts`, `PublicShareAccess`,
  `NodeAuthorization`, and `VaultRole`. Never weaken KDF parameters or salts, add default
  credentials, or widen role checks.
- **Tunnel/proxy streaming.** Never buffer whole file bodies into Base64 JSON envelopes.
  Large bodies must use the streaming path.
- **SAF storage layer.** Do not bypass it with raw `File` paths.
- **`app/google-services.json`.** It is tracked but unused. Ask before using or removing it.
- **Legacy shells and design folders.** Investigate first. Do not delete.
- **`relay/relay-data/`.** This is runtime data. Never commit it.
- **Git.** Do not commit, push, or tag unless the task authorizes it.

## Known limitations (reverify after repairs)
- The relay's Base64 fallback is capped by `RELAY_MAX_BUFFERED_REQUEST_BYTES`.
  `render.yaml` sets it to 1 MiB.
- On the Render free plan with `RELAY_DATA_DIR=/tmp`, relay state is lost on restart.
  Cold starts take 10–30 s.
- TURN is optional (`RELAY_REQUIRE_TURN=false`). The console downloads over WebRTC first, with the relay as
  fallback ([DIRECT_FIRST](docs/production/DIRECT_FIRST.md)). Tried on one phone; TURN is not tested yet.
- Filenames with spaces are sanitized to underscores.
- No crash reporting is integrated yet.
