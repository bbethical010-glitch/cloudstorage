# S17 — supported surfaces, native remote access and endpoint contracts

S17 owns C2-10 and C2-18. This implementation checkpoint defines the supported release boundary, repairs the reachable native remote-client path, and aligns endpoint/node/asset contracts. It does not claim device, NAT, or live-service acceptance.

## Supported-surface contract

`app/`, `ui/` and `relay/` are the canonical release surfaces:

| Surface | Entry point | Contract |
| --- | --- | --- |
| Android host | root Gradle `:app` | Kotlin/Compose host, SAF, embedded Ktor node and native remote client |
| Browser console | `ui/` | React/Vite console served by the embedded host or relay |
| Relay gateway | root Gradle `:relay` | Ktor/Netty signaling and authenticated HTTP fallback |

`android/` (Capacitor) and `src-tauri/` (desktop/Tauri material) are retained for compatibility/history and are not alternate canonical root release artifacts. They are not deleted or silently promoted by S17.

Contract version: `1`.

## Production changes

- Added `SupportedSurfaces` as a source-level registry of canonical and retained wrapper boundaries.
- Added `RemoteClientContract` validation for 64-hex node IDs, HTTPS relay origins, local-development HTTP only, credential/query/fragment rejection and nonempty credentials.
- Added a canonical Compose **Remote** tab. It starts `P2PClientService` through explicit service actions, displays connection/auth/error state, refreshes remote listings and disconnects safely.
- Wired the previously unreachable `P2PClientService` to the native remote client. The service is bound by `MainActivity`, uses `START_NOT_STICKY`, foreground notification actions and clears remote credentials/state on disconnect or timeout.
- Repaired `RemoteNodeClient` to negotiate the node’s separate `control` and `files` DataChannels, authenticate only after both are open, wait for remote online status, bound connection/authentication timeouts, queue ICE candidates until a remote description exists, and surface failure state.
- Added `RemoteRequests` for register-before-send, bounded outstanding requests, request timeout/cancellation, response status checks, stream length/offset/hash checks and disconnect cleanup.
- Added `RemoteListing` for the real `/api/files` envelope (`items`, `total`, `offset`, `hasMore`) and bounded pagination up to 10,000 entries. Bare arrays, stale offsets, sibling paths, duplicate paths and understated continuation are rejected.
- Made loopback-only listener advertisement truthful: `ServerService` binds to `127.0.0.1`, and LAN URL helpers return no LAN URL for that bind mode.
- Repaired custom relay URL construction in native and browser code; websocket conversion preserves relay path prefixes and QR URLs no longer force an incorrect origin.
- Relay `/signal/{shareCode}` and `/api/node/{shareCode}/status` now reject non-64-hex node identities.
- Regenerated and packaged matching Vite assets into both canonical consumers.

## Local verification checkpoint

```text
./gradlew :app:testDebugUnitTest --tests '*ServerUtilsContractTest' --tests '*RemoteClientContractTest' --tests '*RemoteRequestsTest' --tests '*RemoteListingTest' :app:compileDebugAndroidTestKotlin :relay:test --tests '*RelaySessionAuthorizationTest' --console=plain
  PASS; focused app tests, Android-test compilation and relay authorization tests

cd ui && npm run typecheck:offline
  PASS

cd ui && npm run test:relay-auth -- --grep 'S17 endpoint contract' --workers=1
  PASS; 2/2

cd ui && npm run build:embedded
  PASS; Vite build and app/relay packaging
```

The full app/relay/browser/build/lint/artifact command and fresh APK hashes are recorded below after the final local gate.

## Final local gate

```text
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:bundleRelease :app:compileDebugAndroidTestKotlin :app:lintDebug :app:lintRelease :relay:test :relay:build --console=plain
  PASS; app tests/builds/lint/Android-test compilation, relay tests/build

cd ui && PLAYWRIGHT_CHANNEL=chrome npm run typecheck:offline && PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1
  PASS; offline typecheck and Chrome 98/98

python3 session/20261004_025831/verify_s04_artifacts.py
  PASS; app 270/42 suites, relay 30/4, lint with zero errors, five embedded assets, 37 documents/152 links and ordered status invariants

git diff --check
  PASS
```

Exact-commit local artifacts (source revision `6a1ddfbef6f2eac587671ebc17a45782249dd3ee`):

```text
version: 1.18 / code18
debug APK: app/build/outputs/apk/debug/app-debug.apk
debug APK SHA-256: d36ba007b56a451aeaf733579783e0806053d98fa796420f811bcfc852c7233c
debug APK size: 74336877 bytes
test APK SHA-256: 0a2aeafdce11170cd773aecc4623563587960f5da313c0fa8493359c2f9c5963
release unsigned APK SHA-256: 03e81e05ee3a50818e104d1b7d75916f371b4ea843734dda9096f40ffcf914f1
relay JAR SHA-256: df4217ef34c1620ca62a41f569ea6b168e16fca4825f5bba655c3cb6d742991b
source-set SHA-256: 47019651542e8a73da0c47e2c868b243b36cb2f4f8e977cc8043b1a44fb21061
```

## 2026-12-10 — V2 entry-point revalidation

- **Dead advertised entry point, fixed.**
  - Home showed a "CONNECT CODE": the first 6 characters of the 64-hex node ID, as `ABC-DEF`, with "Enter in laptop browser". The V2 console's connect screen took only 6 **numeric** digits, and `handleConnect` rejected every code ("A six-digit code cannot authenticate this session…"). The advertised entry worked nowhere.
  - **Now:** Home shows and copies the real console link `NodeUrlBuilder.buildWebConsoleUrl()` (`<relay>/node/<NODEID>`). The browser entry is a single "Console link or node ID" field.
  - `parseConsoleTarget()` accepts the app link, a `#/console/<id>` link or the bare ID, normalized to uppercase like the app's `normalizeNodeId`.
  - Submitting opens `#/console/<ID>` **on the current site**: only the ID is used, so a pasted link cannot redirect elsewhere. The node's normal sign-in follows, and a link never authenticates.
  - Tests: `console-entry.spec.ts` (2). The two existing entry-safety tests now use the new field and keep their no-session / no-`/api/files` assertions.
- **Same defect, more places (found by the banned-phrase guard):**
  - The Shared screen's "ACTIVE CONNECT CODE" card fell back to a **hard-coded fake code `684-920`**. It now shows the same console link as Home.
  - The Remote tab and QR-pairing manual entry promised a "6-digit Connect Code" ("e.g. 684-920"), but `RemoteClientContract` requires the 64-hex node ID. QR pairing also capped input at 12 characters, and its Connect button **discarded** the value (it only switched tabs).
  - Now `nodeIdFromUserInput()` accepts a node ID, a console link or a join link. QR pairing enables Connect only for a valid input and hands the ID to the Remote tab pre-filled. Labels, hints and walkthrough copy now say "node ID or console link".
  - Tests: `NodeIdInputTest` (2). `TruthfulHostStatusTest` bans "CONNECT CODE", "COPY CODE", "684-920" and "Enter in laptop browser" in all `ui_v2` sources.
- **Endpoint exposure:**
  - The embedded node binds `127.0.0.1:8080` only (`LOCAL_BIND_HOST`). No LAN address is advertised anywhere, and remote access is the relay (or WebRTC negotiated through it).
  - CORS allows the relay origin, the Android WebView asset origin and loopback only.
- **Retained, non-canonical folders (not built, not deleted):**
  - `android/` (Capacitor), `src-tauri/` (desktop), `ios/`, root `src/`, `UIs/`, `design-system/`, `designss/`.
  - `github-pages/` holds the static privacy, support and deletion pages (S21), not an app surface.
- **Native remote client:** the Remote tab (`RemoteNodeClient`) is retained and wired (`connectRemoteClient`). Its live lifecycle stays in S17-D02.

## Remaining acceptance

- S17-D01 device/LAN/custom-endpoint/native lifecycle acceptance is device/network blocked and remains deferred.
- S17-D02 live browser-to-native remote connect/list/download/upload and relay-path acceptance is not run.
- S17-D03 independent review of canonical-surface scope, wrapper compatibility, endpoint trust policy, protocol/asset provenance and Android foreground-service behavior is not run.

S17 remains `ACTIVE`/implementation-in-progress and is not production approval.
