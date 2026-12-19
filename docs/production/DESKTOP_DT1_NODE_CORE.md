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

## Part 2: still to do

1. The routes inline in `ServerService.kt` (files, search, storage, folders, rename, delete, downloads, archives, chunked upload, sync, peers, activity, audit, media token), plus `VaultMetadataRoutes`, `ArchiveStreamExtractor` and the server set-up itself. They call SAF directly, so they need one host-storage port, which DT2 then implements with `java.nio`.
2. The server set-up (CORS, the HTTP tunnel gate, static console, error pages) moves with them.

## Evidence

Part 1, 2026-12-19, this Mac:

- `check:ui` pass; embedded console unchanged.
- `check:browser` 325/325.
- `check:gradle` pass: app 444, node-core 8 (new), relay 83; debug and release APK, AAB, lint.
- `check:artifacts` exit 0. Debug APK SHA-256 `0126572f3204b0ce…`.
- `:desktop:test` 9/9.
- No app or relay test changed its checks. Two storage helpers changed: `MemoryPreferences` also implements `KeyValueStore`, and `UsersInstrumentedTest` opens its store through `keyValueStore(...)`.
- In the security files (`NodeSecurity`, `PublicShareAccess`, `NodeAuthorization`, `VaultRole`) only the storage type, its identity lookup and the visibility of two names changed; key derivation, salts and role checks are untouched.

## Not tested

On a phone: DEFERRED_TESTS in [DEVICE_TEST_LEDGER.md](DEVICE_TEST_LEDGER.md). Update over the installed app, then start, sign in, upload, download, open a share link, Bin.
