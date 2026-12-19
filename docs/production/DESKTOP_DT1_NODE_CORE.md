# DT1: the shared node module (`:node-core`)

Plan: [DESKTOP_PLAN.md](DESKTOP_PLAN.md) §3–4. Goal: the phone and the Mac/Windows app run the same node code, with **no behaviour change on the phone**.

## Part 1: module, ports and core files (2026-12-19, branch `feature/desktop-dt1`)

**Moved to `node-core/`** (same package, so imports are unchanged): accounts and sessions (`NodeSecurity`, `ProfileManager`), authorization and roles, share links, node identity signing, the auth, share, Bin, favorites, offline and verified-upload routes, storage path policy, transfer tracking, diagnostics, and the relay tunnel.

**Ports** (what each platform supplies):

| Port | Phone (`AndroidNodePorts.kt`, `NodeIdentity.kt`) | Computer |
|---|---|---|
| `KeyValueStore` | SharedPreferences: same files, same keys | DT3 |
| `NodeKeyVault` | Android Keystore: same alias, curve and digest, so the same node ID and links | DT3 (Keychain, Credential Manager) |
| `NodeLog` | logcat, same tags and levels | DT4 |
| `RelayTunnelHost` | accounts store, signing, cache folder, clock, WebRTC peers, ping | DT4 |
| `OfflineStorage`, `ShareStorage`, `BinStorage` (already existed) | SAF | DT2 |

**Rules, enforced:**

- No `android.*` in the module, by import or by full name (`NodeCoreBoundaryTest`).
- Java 8 APIs and bytecode only (`-Xjdk-release=1.8`), so desktop work can't use something old phones lack.
- The app's library versions. The phone app's resolved release dependencies are identical before and after the split.
- `check:gradle` runs `:node-core:test`; `check:artifacts` counts the module's sources and tests, so a stale APK fails.

**Details worth knowing:**

- `NodeSecurity` stops trusting a store whose save failed, and it recognises the store by object identity. The phone makes a new adapter on each call, so adapters expose the store they wrap (`KeyValueStore.identity`). Tested.
- The relay host name is now read with `java.net.URI` instead of `android.net.Uri`. The tunnel already refuses any address `java.net.URI` can't give a host for, so nothing that used to connect changes.
- The relay image builds only `relay/`; a copy of its Docker Gradle stage builds with the new `settings.gradle.kts`.

**Data survives an update:** `store-written-by-app-1.18.json` was written by the code before the split, with synthetic values. `StoredDataSurvivesUpdateTest` reads it: owner and member sign-in, live sessions, an invitation and a password-protected share link all work.

## Part 2: the routes and the server itself (2026-12-19, same branch)

`ServerService.kt` went from 3,653 lines to about 630: Android lifecycle, notifications, the tunnel and `nodeHost(...)`, which lists what the shared server needs from the phone. Everything that answers a request is now in `node-core/`:

| File | What |
|---|---|
| `NodeServer.kt` | The whole server: CORS, errors, JSON, the authorization gate, every route, the web console, Bin clean-up and indexing |
| `NodeHost.kt` | What a device supplies, and the session and scope checks the routes share |
| `NodeFileRoutes.kt`, `NodeDownloadRoutes.kt` | Browse, open, create, rename, move, delete; downloads and zips |
| `NodeStatusRoutes.kt` | Status, space, search, sync, peers, activity, audit, totals |
| `VaultMetadataRoutes.kt` | Moved; same checks and messages |

**New ports for DT2:** `HostStorage` and `HostNode` (files and folders, listing in one read, free space), `HostSearch` and `HostSync`. The phone's versions are `SafHostStorage` (all through the selected SAF tree), `SearchIndexManager` and `SyncManager`.

**How "no behaviour change" was checked.** `HostRoutesContractTest` runs the real `ServerService` on Robolectric, over a fake Android drive and an in-memory Keystore. It sends 303 requests as the owner, a manager, an editor, a viewer and signed out, and compares statuses, headers, bodies, zip contents and the files left on the drive with `host-routes-contract.txt`. That file was recorded and committed **before** the move. After the move all 303 answers are identical. The test needs port 8080 and is skipped when something else uses it.

**Deliberate differences:**

1. **The owner's totals now show the size of an SD card or pen drive.** `/analytics/summary` used a size lookup that only works for built-in storage, so removable drives showed 0. It now uses the same lookup as `/storage`.
2. **About 700 lines of old upload handlers are gone** (`/upload_chunk`, `/upload_complete`, `/folder_manifest`, `/folder_complete`, `/upload/archive`, `/upload/archive/chunk`). They could not run: a check in front of them always answered 410 "use the new upload". They still answer 410.
3. Log lines from the moved routes have new tags (`NodeFiles`, `NodeStatus`, `NodeHost`, `SafHostStorage`), and failures no longer log the drive's path.

**Left in place, now unused:** `ArchiveStreamExtractor` (already unused before), `AuthorizedTarArchive` and `StorageWorkBinding` (still tested), and the archive wait in `StreamingUploadProxy`. They can go in a separate clean-up.

**Already works without Android:** `NodeServerOnAComputerTest` runs the whole server over an ordinary folder: sign in, browse, ranged download, delete to the Bin and back, paths outside the drive refused, and a pulled drive reported as unavailable.

## Evidence

Part 1, 2026-12-19, this Mac:

- `check:ui` pass; embedded console unchanged.
- `check:browser` 325/325.
- `check:gradle` pass: app 444, node-core 8 (new), relay 83; debug and release APK, AAB, lint.
- `check:artifacts` exit 0. Debug APK SHA-256 `0126572f3204b0ce…`.
- `:desktop:test` 9/9.
- No app or relay test changed its checks. Two storage helpers changed: `MemoryPreferences` also implements `KeyValueStore`, and `UsersInstrumentedTest` opens its store through `keyValueStore(...)`.
- In the security files (`NodeSecurity`, `PublicShareAccess`, `NodeAuthorization`, `VaultRole`) only the storage type, its identity lookup and the visibility of two names changed; key derivation, salts and role checks are untouched.

Part 2, 2026-12-19, this Mac:

- `HostRoutesContractTest`: 303 of 303 answers identical to the recording made before the move (commit `b1091b84`).
- `check:ui` pass; embedded console unchanged. `check:browser` 325/325.
- `check:gradle` pass: app 448, node-core 15, relay 83; debug and release APK, AAB, lint (same warning counts as part 1).
- `check:artifacts` exit 0. Debug APK SHA-256 `0b426c896da0877f…`.
- `:desktop:test` 9/9. The relay's Docker Gradle stage builds. The app's resolved release libraries are still identical to before DT1.

## Not tested

On a phone: DEFERRED_TESTS in [DEVICE_TEST_LEDGER.md](DEVICE_TEST_LEDGER.md). Update over the installed app, then start, sign in, upload, download, open a share link, Bin.
