# Easy Storage Cloud — Architecture and Launch Readiness

**Audit date:** 4 October 2026

**Baseline:** `18ecc76d` on `main`; working tree was clean when the audit started.

**Current direction:** the user withdrew the one-month target on 4 October 2026. Production repair now follows explicit acceptance gates without a calendar deadline.

**Verdict:** builds successfully, but is currently **NO-GO for public release**. The core implementation is substantial; integration, security, data integrity, and Android lifecycle issues are launch blockers.

**This is the original audit snapshot, not the live status board.** Current issues, order, and acceptance criteria: [production repair plan](docs/PRODUCTION_REPAIR_PLAN.md). Current work and completion evidence: [progress/handoff](docs/production/PROGRESS.md). Original scope suggestions below are historical recommendations, not approved feature removals.

## 1. Product and recommended release scope

Easy Storage Cloud turns user-selected storage on an Android device into a remotely accessible personal file server. The Android device owns the files. A browser is the primary remote client; a public relay supplies discovery, signaling, and HTTP tunneling. The intended high-throughput path uses WebRTC data channels.

The strongest initial audience is individual users repurposing an Android device for personal file access. The implementation also contains team roles, native remote-client code, public shares, encrypted-vault utilities, synchronization scaffolding, and multiple platform shells. Those features have very different completion levels.

### Recommended v1 contract

- One Android host, one user-selected SAF storage root, and an authenticated browser console.
- Owner setup on the host before remote registration; explicit start/stop and truthful connection state.
- File/folder browsing, upload, download, folder creation, rename, delete, and useful error recovery.
- Tested direct transport and reliable relay fallback, with visible transport mode and measured limits.
- Expiring, revocable read-only guest access if it passes the same authorization and transfer gates.
- Clear explanation that the host must remain powered, connected, and in a supported serving state.

Defer the exposed encrypted-vault prototype, automatic backup, profile administration, offline mutation replay, paid tiers, desktop/iOS releases, and enterprise positioning until their end-to-end behavior is implemented and verified. Hiding a feature must include disabling inappropriate public routes, not just removing navigation.

## 2. Architecture: intended design versus current execution

```mermaid
flowchart LR
    N[Android native Compose dashboard] --> S[ServerService foreground service]
    S --> K[Embedded Ktor HTTP API\n127.0.0.1:8080]
    K --> F[SAF / DocumentsContract / DocumentFile\nUser-selected storage]
    S --> T[RelayTunnelClient]
    T <-->|WebSocket control + binary streams| R[Ktor / Netty relay on Render]
    B[React browser console] <-->|HTTPS API and static assets| R
    B -. intended WebRTC data path .-> W[WebRTCPeer]
    T --> W
    W --> K
```

**Important:** the dotted browser WebRTC path is implemented in supporting modules but is not initialized by the current routed console. Today's primary web console uses HTTP/relay calls. Its write actions also depend on events from the unmounted WebRTC hook, which strands them in the offline queue.

### Component map

| Component | Current responsibility | Evidence |
| --- | --- | --- |
| `app/` | Canonical Android host application; package `com.pratham.cloudstorage`, min SDK 26, target/compile SDK 34, version 1.10 / code 10 | Root `settings.gradle.kts`; `app/build.gradle.kts` |
| `MainActivity.kt` | SAF picker, node start/stop, settings, invite sharing, metrics, document/QR scanner launch | `onCreate` calls `TouchFirstDashboard` at lines 174–201 |
| `TouchFirstDashboard.kt` | Native Compose Home, Files, Transfers, Shared, Settings | Five native tabs; no embedded WebView in the current Activity |
| `ServerService.kt` | Foreground lifecycle, embedded HTTP API, authentication, authorization, shares, file I/O, uploads, search, sync, audit | 4,233 lines; primary backend integration point |
| `RelayTunnelClient.kt` | Reconnecting WebSocket tunnel; request/response and streaming proxy to local Ktor | Lines 436–562 show local forwarding |
| `WebRTCPeer.kt`, `PeerManager.kt` | Android responder, peer lifecycle, data/control channels, streaming download protocol | 1,112 lines in `WebRTCPeer.kt` |
| `RemoteNodeClient.kt`, `P2PClientService.kt` | Native Android remote-client engine and foreground transfer service | Present, but not connected to the current Activity/dashboard navigation |
| `ui/` | React 18 / Vite / TypeScript source, hash routing, browser console and older Android bridge screens | `ui/src/app/App.tsx`, `routes.tsx` |
| `WebConsole.tsx` | Current browser auth gate, files, transfers, shares, activity, vault/profile/settings screens | 2,277 lines; multiple local states and direct API calls |
| `useWebRTC.ts`, `p2pTransport.ts`, `RelayTransport.ts` | Browser transport implementations | Hook definition exists; no invocation found in current UI source |
| `UploadManager.ts` | Active upload implementation when write gating permits: TAR archive upload over HTTP/relay | `uploadArchiveViaRelay` |
| `ResumableUploadManager.ts`, `ActionQueue.ts` | Separate chunk/resume and offline-replay systems | Have incompatible/incomplete contracts; see blockers |
| `relay/` | Ktor 2.3.7 / Netty server, static React hosting, agent/browser registry, public API proxy | `RelayServer.kt`, 1,116 lines |
| `android/`, `ios/` | Capacitor shells | Root Gradle includes `:app` and `:relay`, not the nested Capacitor project; nested Android reuses the same application ID |
| `src-tauri/` | Residual generated/build content | No `Cargo.toml` found at its root |

### Storage and identity

- File bytes live under the user's persisted SAF tree permission. No hosted object store is implemented in the active flow.
- Host configuration and password/session hashes live in Android `SharedPreferences`.
- `NodeSecurity` uses salted PBKDF2-HMAC-SHA256 with 120,000 iterations and hashed random session tokens.
- Role sessions also exist in a separate static map persisted as `role_sessions`; this second session system is not consistently revoked.
- Invite records and public-share tokens are memory-only. Process death can invalidate links before their advertised expiry.
- `ProfileManager` can write `.profiles.json` into the shared root, but no production construction/call site was found. It does not establish a working multi-profile system.
- Relay connections, pending requests, and streams are process-local. `nodes_registry.json` stores metadata on local disk; the Render blueprint declares no persistent disk.
- Browser session state is spread across several `sessionStorage` keys, contexts, and stores. IndexedDB stores queue/upload metadata without node/account partitioning.
- No working Supabase integration or centralized billing/entitlement backend was found in the reviewed active paths.

### Actual transfer paths

1. Browser calls HTTP API with a node ID and session token.
2. Relay selects the corresponding WebSocket agent.
3. Android tunnel forwards to the loopback Ktor API.
4. Ktor authorizes and reads/writes the selected SAF storage.
5. Some relay routes stream binary frames; other routes still use fully buffered Base64 envelopes.

The current TAR uploader uses request streaming where supported and buffers an entire archive into a Blob on fallback. Browser downloads accumulate every chunk before creating a Blob. Memory is therefore not bounded end-to-end for large files.

The README's description of all fallback traffic being Base64-buffered is outdated: streaming now exists, but the relay stream registration race is demonstrably broken. The README's 64 KB packet description is also incomplete: the Android WebRTC default is 16,348 bytes with negotiation up to 65,536 bytes.

## 3. Verified baseline

| Check executed | Result | Meaning |
| --- | --- | --- |
| UI `npm run build -- --outDir <temporary audit directory>` | PASS | 2,108 modules; JS bundle 705.06 kB / 211.63 kB gzip; source map 2.63 MB; chunk-size warning |
| `./gradlew :app:testDebugUnitTest :app:lintRelease :app:bundleRelease :relay:build --console=plain` | PASS | Successful after initial tool timeout during Gradle bootstrap and a longer retry |
| Android JVM tests | 50 tests, 0 failures | Several suites test copied logic or constants rather than current production components |
| Android release lint | 0 errors, 91 warnings | Includes old target API, battery-exemption usage, and missing application icon |
| Relay tests | `NO-SOURCE` | Relay build success includes no automated relay tests |
| `jarsigner -verify app/build/outputs/bundle/release/app-release.aab` | **Unsigned** | Bundle was produced but is not upload-ready |
| `npm audit --omit=dev --audit-level=high` in `ui/` | 1 high-severity package finding | `react-router` 7.13.0; audit proposed 7.18.4. SSR/RSC advisories require applicability review for this client-side hash SPA |
| ELF inspection of arm64-v8a and x86_64 WebRTC libraries | LOAD alignment `0x4000` | Good 16 KB ELF alignment; final APK packaging and 16 KB runtime behavior remain unverified |
| `adb devices -l` | No attached devices | No Android device/emulator end-to-end or lifecycle test performed |

No configured frontend test/typecheck/lint scripts or `tsconfig` were found. Vite transpilation success does not establish TypeScript correctness. No repository CI workflows were found.

### Focused reproductions against actual code

A disposable local relay was built with `:relay:installDist`, started on a temporary port, and tested using synthetic WebSocket agents. The mock `/api/auth/status` response matches the actual Android handler. No production node or external TURN provider was used.

- Anonymous `/api/debug/registry` exposed synthetic private node IDs: **HTTP 200**.
- `/api/nodes` accepted `X-Session-Token: not-a-valid-session` and returned another private node's metadata: **HTTP 200**.
- `/api/turn-credentials` accepted the same invalid token far enough to return the missing-provider-configuration response, rather than authentication failure.
- Registering another agent with the same node ID and no secret disconnected the original agent.
- A 16-byte streaming download with a 150 ms producer delay returned all 16 bytes. Three immediate/burst trials returned **0 bytes, timeout, 0 bytes**.
- Bundled the actual `ActionQueue.ts` and exercised `enqueue` → `getAllActions` with an IndexedDB storage double: a 23-byte source file returned with advertised size 23 and actual content size **0**. This tests serialization, not browser storage behavior.
- Confirmed that `window.location.search` cannot extract `invite` from the hash-based URL generated by `NodeUrlBuilder`.

Temporary reproduction scripts: `/var/folders/mb/8qdywjmd4nq7cf2klvvl28cr0000gn/T/omnirush/esc-relay-audit.mjs` and `esc-queue-audit.mjs` in the same directory. The local relay was stopped after testing.

## 4. Launch blockers

**Evidence labels:** reproduced = exercised against actual code as described above; source-traced = concrete code path, requiring device/browser integration coverage; release gate = external/platform requirement or artifact check.

### P0-01 — Target API and continuous-host lifecycle

**Release gate / source-traced.** `app/build.gradle.kts:22–29` targets API 34. At audit time, Google's policy requires **API 36** for new mobile-app submissions from 31 August 2026. Recheck current requirements during the platform repair step.

Both services declare `dataSync` (`AndroidManifest.xml:64–76`). The host acquires a 24-hour wake lock and assumes ongoing service execution (`ServerService.kt:529–555`); `BootReceiver.kt:40–52` starts it at boot. Android 15+ introduces a six-hour-per-24-hour background budget for data-sync foreground services and restrictions on starting this service type from boot. No `onTimeout` handler was found. Raising the SDK alone does not preserve an always-on NAS promise.

**Required:** supported build-tool migration; first-class timeout/process-death behavior; an accurately justified service model for the real use case; screen-off, boot, Doze, network-change, and API 35/36 testing. Resolve through the ordered production plan's platform/lifecycle acceptance gate.

### P0-02 — Relay node takeover and invalid authentication

**Reproduced.** `RelayServer.kt:137–146` accepts an agent using only its share code; `604–606` replaces an existing agent. `/nodes` and `/api/debug/registry` expose node IDs (`129–132`, `302–307`).

TURN and node-list validation forward to `/api/auth/status` and treat HTTP 200 as token validation (`333–345`, `397–420`), while `ServerService.kt:1321–1324` returns `hasAccount` without validating a token. `/api/nodes` then returns all node records (`431–444`), including private ones.

**Impact:** registry/metadata exposure and node impersonation. A substituted agent could receive future proxied credentials or requests; credential theft was not tested.

**Required:** private node registration credentials/proof, authenticated replacement/reconnect, ownership-scoped discovery, real session validation, bounded request/connection limits, and removal/protection of public diagnostics.

### P0-03 — Owner setup exposes an unclaimed node

**Source-traced.** Current `MainActivity.toggleNode()` checks folder access but not account setup (`528–558`). There is no native owner-credential creation step in this Activity. `ServerService` starts the public tunnel, and unauthenticated `/api/auth/signup` creates the owner when no account exists (`1327–1353`).

**Impact:** a fresh installation can register an unclaimed node; the first remote signup can become owner. Resetting the password also reopens account creation.

**Required:** local owner establishment before registration, authenticated reset/recovery, and first-run tests using fresh app data.

### P0-04 — Current web console never initializes connection state

**Source-traced.** No consumer invokes `useWebRTC` in the reviewed UI source. `FileBrowserInterface` starts `connectionStatus` at `idle` (`WebConsole.tsx:393`) and updates it only on `agent-status`/`p2p-connection-change` events (`476–499`). Those events originate in the unmounted hook. Upload/delete/rename/mkdir handlers queue when the status is not connected (`645`, `711`, `753`, `804`).

Meanwhile the interface prints fixed “Connected” badges (`2069`, `2082–2083`) and the Network settings show WebRTC “Connected” (`1884`).

**Required:** one mounted connection controller, authoritative node readiness, a shared transport-aware request layer, and a browser integration test proving an online operation actually reaches storage.

### P0-05 — Relay streaming loses data

**Reproduced.** Download request is sent before its stream channel exists (`RelayServer.kt:691–711` versus `976–977`). Binary frames arriving before registration are discarded (`172–185`, `595–601`). Fast transfers returned empty bodies or hung in the local reproduction.

Additional risks: unlimited stream queues (`585–586`), no bounded timeout in the response loop (`985–1002`), and stream-error treated like successful end (`998–999`). Normal Base64 requests are not size-capped at the API boundary.

**Required:** register before sending, bounded backpressure, explicit error/completion semantics, disconnect cancellation, byte-count/hash verification, and small/empty/large/concurrent-stream tests.

### P0-06 — Offline/resumable uploads can misrepresent or lose data

**Reproduced / source-traced.** `ActionQueue.ts:64–103` stores only metadata and recreates empty files with forged `size`. The queue has no node/user identity. Replaying against another currently selected node is therefore also unsafe.

Two overlapping resumable endpoint implementations exist (`ServerService.kt:895–1012` and `3069–3201`). Both use escaped interpolation in temporary names, producing literal shared names rather than unique upload names (`915`, `3101`). Neither performs a final verified rename into the requested filename. The client declares completion after sending chunks (`ResumableUploadManager.ts:178–182`). Root uploads are rejected by the first handler's nonblank target-path validation. Upload state is memory-only on Android.

**Required:** disable offline mutation replay for the initial release; consolidate resumable handlers and their authorization; commit atomically only after validated length/chunks/hash; preserve the previous file on failure. Prove retry, cancellation, process death, and concurrent same-name uploads.

### P0-07 — Authorization and revocation do not form a consistent boundary

**Source-traced.** Role checks exist and are useful, but path isolation is incomplete:

- `isPathAllowedForUser` checks only leading `/private/` or `/workspace/` (`746–759`); relative paths evade that prefix check.
- Download/content/archive endpoints do not apply that path policy (`1932`, `2383`, `2442`, `2487`, `2538`). Viewer DOWNLOAD permission alone is insufficient to enforce private folders.
- Public-share download uses a string prefix instead of a path-segment boundary (`1261–1265`): a grant for `/photos` also matches `/photos-private/file`.
- Some share-management handlers rely on `getCallerRole()`, whose unauthenticated fallback consults caller-supplied `X-Peer-Id` (`730–740`). Role provenance must always be authenticated.
- `/auth/logout` clears `NodeSecurity` state but not persisted/in-memory role sessions (`1578–1581`); `getSessionStatus` accepts role sessions first (`671–674`). Native reset clears preferences but leaves the static role-session map alive (`MainActivity.kt:671–674`).

**Required:** canonical path and authenticated principal enforced centrally for every operation and transport; real token/invite revocation; cross-role/cross-folder denial tests. Do not market private workspaces until these pass.

### P0-08 — Invite and public-share contracts are broken

**Source-traced, hash parsing reproduced.**

- Native invite URLs put `?invite=` after the hash (`ServerUtils.kt:106–109`); `WebConsole.tsx:2180–2182` reads the pre-hash query string.
- `AuthGate` expects a token from GET `/api/auth/invite/{code}` (`251–258`); the server returns metadata there and mints the token through POST `/api/auth/redeem-invite` (`1464–1536`).
- The outer `App.tsx` auth gate requires standard login before the console mounts and does not handle role-invite redemption.
- Existing-token verification uses GET `/api/auth/verify` (`App.tsx:201`); the server implements POST. This can force valid users back to login on reload.
- Public shares generate a random token without a node ID (`ServerService.kt:1169–1189`); `ShareLandingPage.tsx:16–18` tries to infer the node ID from that token.
- Share UI accepts a protection password (`ShareModal.tsx:22–26`), but the server never stores or verifies it in the share handlers.

**Required:** one documented URL/auth protocol, node-aware share routing, actual password protection or removal of that control, and tests in a fresh browser session. Declared Android deep links also need handling: current `MainActivity` has no join-intent parser or `onNewIntent` implementation.

### P0-09 — Exposed product screens make unsupported claims

**Source-traced.** Native Files has folder/scanner buttons but no file listing (`TouchFirstDashboard.kt`, FilesScreen); Transfers shows metrics/audit events rather than actual transfer jobs (`390–456`). QR scanning only displays a toast (`MainActivity.kt:117–120`).

The routed browser Vault accepts any nonempty passkey, changes a boolean, and shows an empty mock screen (`WebConsole.tsx:1767–1814`). Profiles are hardcoded role cards (`1817–1828`). Settings claim all transfers use AES-256-GCM and a 30-minute inactivity timeout (`1868–1870`), whereas the active HTTP relay can see plaintext payloads after TLS termination and server sessions use a 24-hour lifetime. `SyncManager.kt:136–146` logs changed paths and marks SYNCED without transferring data.

**Required:** finish or remove every release-visible unsupported action and replace security/privacy/status copy with implemented, tested behavior. The standalone crypto utilities are not proof that the routed product provides encrypted storage.

### P0-10 — Release artifact and store setup

**Artifact verified / external gates.** The AAB is unsigned; release signing configuration is absent. Lint reports a missing application icon. The manifest requests broad image/video/audio reads alongside SAF, and requests battery-optimization exemptions. AdMob and Firebase Messaging are packaged even though their user-facing integrations were not found in the current Activity.

No release privacy policy, deletion flow, store-listing assets, or verified app-link association file was found in the reviewed release paths. `UIs/privacy.html` is a cookie-banner design sample, not a policy.

**Required:** signing and Play App Signing setup; app icon/listing; permission/SDK inventory; published privacy and support resources; Data safety and foreground-service declarations; account-deletion assessment and implementation for the final account model; review access instructions. Complete an AAB-derived APK packaging/install test on a 16 KB device/emulator.

## 5. Operational and engineering risks

- `render.yaml` selects the free tier and contains Metered placeholders. Both signaling handshakes distribute hardcoded public TURN credentials. Production capacity, credentials, availability, and bandwidth economics need an explicit owner and budget.
- WebRTC is currently disconnected from the UI, so the assumption that most file traffic bypasses paid infrastructure is not valid for this revision.
- Relay node/session/stream state is instance-local. Running multiple replicas requires deliberate routing/shared-state design. Do not assume horizontal scaling works.
- Full WebSocket messages are logged (`RelayServer.kt:190`), including potentially sensitive Base64 responses. `StorageAdapter.ts:47–53` logs raw session tokens in its path. Redact credentials and file content across retained code before shipping it.
- Native Ktor binds loopback (`ServerService.kt:595`) while `ServerUtils` advertises LAN-IP URLs. Those LAN URLs cannot reach this listener as implemented.
- React assets have multiple deployment copies. Root `build:ui` updates Android assets; the relay Docker build regenerates UI independently. Coordinate protocol versions and build provenance.
- `.dockerignore` excludes only `.gradle`, `build`, and `out`; tighten the build context and use reproducible dependency installation. The Docker build itself was not executed in this audit.
- The large Activity/service/console files mix lifecycle, API, policy, and presentation. Extract critical auth/storage/transport boundaries incrementally while fixing them, with regression evidence at each boundary.
- Existing docs conflict about packet sizes, authentication, UI technology, maturity, release dates, and privacy. Treat current executable paths as authoritative until docs are reconciled.

## 6. What is still unverified

- Real Android SAF providers, USB/SD storage, permissions, process death, long-running service behavior, and fresh-install onboarding.
- Actual browser rendering, WebRTC/TURN negotiation, large media seeking, and mobile/Safari behavior.
- Production Render configuration, deployment health, DNS/domain ownership, Play Console access/account status, signing-key custody, reviewer access, and tester availability.
- End-to-end integrity for file overwrite, folder operations, partial failure, full disk, and network loss.
- Native dependency vulnerability review and final signed-bundle/16 KB installation. Only npm production dependency audit and 64-bit ELF segment alignment were checked.

These unknowns are release gates; they should not be represented as passed by the successful build.

## 7. Policy references

Successfully fetched during this audit:

- [Target API requirements](https://support.google.com/googleplay/android-developer/answer/11926878): API 36 for new mobile submissions from 31 August 2026.
- [New personal-account testing requirements](https://support.google.com/googleplay/android-developer/answer/14151465): for accounts created after 13 November 2023, at least 12 testers continuously opted in for 14 days before applying for production access; application review usually takes seven days or less, sometimes longer.
- [Foreground-service declaration requirements](https://support.google.com/googleplay/android-developer/answer/13392821): functionality, interruption impact, use-case justification, and demonstration video.
- [Account deletion](https://support.google.com/googleplay/android-developer/answer/13327111): in-app and web request paths for applicable app accounts; purely offline accounts are excluded. Remote node credentials need an explicit assessment against the final UX.

Technical references for migration verification: [FGS time limits](https://developer.android.com/develop/background-work/services/fgs/timeout), [Android 15 behavior changes](https://developer.android.com/about/versions/15/behavior-changes-15), [16 KB page sizes](https://developer.android.com/guide/practices/page-sizes). These Android Developers pages timed out in the audit environment; verify their current details during migration. The actual ELF checks and Play policy checks above were completed independently.
