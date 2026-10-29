# S13 — Invitations, public links, deep links and scanners

Checkpoint: `2026-10-12T05:28:27+0530`, session `20261004_025831`, omnirush main agent. Issue IDs **C2-04/C2-05/C2-06**. Status **DEFERRED_TESTS**: the local implementation gate passes; Android target, SAF/provider, camera/scanner and live deployment acceptance remain open in the device ledger.

## Root causes

### 2026-10-29 authentication follow-up

- Invite creation allowed up to 8760 hours (including the native 30-day preset) while both persisted-state validators allowed only 168. A supported invite consequently disabled serving/login on the next state read. Both validators now use the writer's `MAX_INVITE_HOURS`. Existing otherwise-valid long invites recover on upgrade without changing the password or weakening generation/role validation.
- A consumed OWNER/MANAGER invitation is not a reusable account credential. The active console removes its invite selector on logout. Fresh tabs with used/expired/revoked links get a specific explanation and an explicit **Sign in with host credentials** action (also present in the legacy entry). Ordinary credential login gets the account's role; there is no silent elevation/fallback from an invite. Ask the host for another invitation to retain the invited role.
- Login/logout preserve stored credentials. Temporary 5xx/network/429 validation failures keep only the unauthenticated candidate token; the active console can retry `GET /api/auth/me` without spending another single-use invitation. Authoritative rejection discards the candidate. Mutation requests are not automatically retried.
- Durable regressions: `NodeSecurityBoundaryTest`, `NodeAuthRoutesTest`, `ui/tests/relay-auth/auth-recovery.spec.ts`. Device and live-network acceptance remain open in the ledger.

### Original S13 findings

- The outer browser `App` auth gate treated an invite URL as an ordinary console URL and could show a node-password gate before the invite component ran. `WebConsole` used a GET invite preview as though it issued a session, while the authoritative server exchange is POST redemption.
- Public-share records were held only in a `PublicShareAccess` process. A service/process restart removed links and grants, and persisted state had no binding to the node identity or selected SAF root.
- Public share links did not carry a versioned URL contract, and management/creation validation accepted arbitrary node selectors or malformed response URLs.
- `MainActivity` declared custom/app-link intents but discarded VIEW data; QR success only displayed a toast. Folder public-share archive download had been truthfully removed from the browser while the server retained no public archive endpoint.

## Implemented production behavior

### Versioned links and auth

- Invite links use the v1 hash contract `/#/console/{64-hex-node-id}?invite={32-char-code}&v=1`.
- Public links use `/#/share/{43-char-token}?nodeId={64-hex-node-id}&v=1`; the server emits this form for create/list responses.
- Invite redemption is one public POST exchange with `credentials: omit` and no stored console bearer/session header, but it requires the owner username/password configured on the Android host before the invited role session is issued. The outer app gate hands invite routes to the authoritative WebConsole flow. Invalid version/code input fails before a request; server redemption remains single-use/limited, expiry-checked, generation-bound and persisted by `NodeSecurity`.
- Browser public requests remain separate from console auth, validate exactly one node/version selector, and reject malformed, missing, mismatched-node, expired, revoked, rate-limited and out-of-scope responses without retaining stale grants or listings.

### Durable public capabilities

- `PublicShareAccess.SharedPreferencesPersistence` stores only share metadata and PBKDF2 verifier bytes. Bearer grants remain memory-only and must be reissued after process restart.
- The persistence record is bound to both the owner generation and an authority fingerprint containing the self-certifying node ID, owner generation and selected root URI. A different node/root or owner generation cannot restore the old links.
- Expiry/revoke removes durable records; a failed/corrupt persistence write poisons the in-process authority and fails closed with `SHARE_STATE_UNAVAILABLE` rather than serving a capability from uncertain state.
- Public folder archives are streamed through the same share authorization, bounded to 10,000 files and 5 GiB, use safe ZIP entry names, recheck authorization during reads and are tracked as local HTTP delivery rather than claimed remote persistence.

### Android entry points

- `JoinLinkContract` accepts only v1 custom/app links for the configured host and exact 64-hex node IDs. QR input accepts the same validated v1 URI or a raw node ID; arbitrary schemes, hosts, fragments, duplicate selectors and malformed codes are rejected.
- Fresh and `singleTop` reused VIEW intents are consumed by `MainActivity`, shown in a confirmation dialog, and only then open the node browser. The node ID is displayed as an address, never treated as a password. Invalid input is reported without navigation.
- A fresh/reused scanner result follows the same validation and confirmation path instead of a success toast.

## Changed paths

- `app/src/main/java/com/pratham/cloudstorage/JoinLinkContract.kt`
- `app/src/main/java/com/pratham/cloudstorage/MainActivity.kt`
- `app/src/main/java/com/pratham/cloudstorage/NodeAuthorization.kt`
- `app/src/main/java/com/pratham/cloudstorage/NodeShareRoutes.kt`
- `app/src/main/java/com/pratham/cloudstorage/PublicShareAccess.kt`
- `app/src/main/java/com/pratham/cloudstorage/ServerService.kt`
- `app/src/main/java/com/pratham/cloudstorage/ServerUtils.kt`
- `app/build.gradle.kts` — version 1.17/code17
- `ui/src/app/App.tsx`, `ui/src/app/lib/apiUtils.ts`
- `ui/src/app/components/web/WebConsole.tsx`, `ShareLanding.tsx`, `ShareManager.tsx`, `ShareModal.tsx`
- `ui/src/app/pages/ShareLandingPage.tsx`
- `github-pages/join/index.html`
- S13 Android/JVM/browser regressions and session/evidence records

## Local verification

Environment: macOS arm64, OpenJDK 17, Gradle 8.7, AGP 8.6.1, Kotlin 1.9.22, compile/target SDK 35, installed Chrome channel for Playwright. The default Playwright headless shell was absent, so the browser suite used installed Chrome explicitly.

```text
PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1
  89/89 PASS
npm run typecheck:offline
  PASS
npm run build:embedded
  PASS; current Vite assets packaged into app and relay
./gradlew :app:testDebugUnitTest :relay:test :relay:build --console=plain
  PASS; 241 app tests/35 suites and 30 relay tests/4 suites
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:bundleRelease :app:lintDebug :app:lintRelease :app:updateDebugScreenshotTest :app:validateDebugScreenshotTest --console=plain
  PASS; 3 host screenshot cases; lint 100/99 warnings + 2 information, zero errors/fatals
python3 session/20261004_025831/verify_s04_artifacts.py
  PASS; 5 byte-identical embedded assets, 32 workflow/evidence documents, 143 links
apksigner verify --verbose app/build/outputs/apk/debug/app-debug.apk
  PASS; APK v2 signature
git diff --check
  PASS
```

Fresh APK: `app/build/outputs/apk/debug/app-debug.apk`, version **1.17/code17**, SHA-256 `9f007c8253c8cb1d2e0413be0b7b0a4c4ecb36a1de138e655e1dd9ac9869fc88`.

The reviewed source/tests/generated web assets were published in commit `22c81e13acfa59eab74d0c8975b11623afc46b2a` (`feat: harden invitations and public links`); final APK/evidence/status records were published in `ed76e91572d56c73c340b0728138ef7c2eb516a4` and finalized in `ca19dc2c5f3967f96827f27b8d0bf2fbc7d6517b`. APKs/build outputs and private session tooling were not published. Local `HEAD` matched `origin/main` after the push. This publication does not close S13; target/provider/live deployment evidence remains deferred below.

## Deferred target/deployment verification

The following was attempted after the local gate:

```text
adb devices -l
  List of devices attached (empty)
/Users/prathampandey/Library/Android/sdk/emulator/emulator -list-avds
  empty
./gradlew :app:connectedDebugAndroidTest --console=plain
  BUILD FAILED: com.android.builder.testing.api.DeviceException: No connected devices!
  zero instrumentation cases executed
```

S13-D01 remains **DEVICE-BLOCKED**: install the matching 1.17 debug/test APKs on a disposable API 26+ target; verify fresh and reused custom/app-link VIEW intents, malformed/duplicate/wrong-host/expired invite inputs, background/rotation/process recreation, and exact node/version forwarding. Verify v1 QR raw-node and URL payloads, malformed/foreign payload rejection, confirmation/cancel/open behavior and camera permission denial/retry.

S13-D02 remains **DEVICE-BLOCKED**: with a supported SAF provider and the matching node/browser/relay, create protected and unprotected file/folder links, restart the host process, list/revoke/expire them, unlock after restart, stream a folder archive, test root/provider change and wrong-node routing, and compare exact archive/file bytes. Verify camera/document provider flows and storage/full-disk/error recovery.

S13-D03 remains **NOT RUN** for live deployment: publish the matching source, confirm the relay serves the current v1 UI/assets, and run fresh browser invite redemption, reload, concurrent limited redemption, public-share restart/revoke/expiry and archive flows against the deployed node. Record relay/browser/build identities and all statuses; local Chrome does not substitute for this live check.

No production approval is claimed. S13 can move from DEFERRED_TESTS only after these target/deployment procedures pass with recorded evidence and earlier deferred gates remain satisfied.
