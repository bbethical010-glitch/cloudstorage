# UI Truthfulness, Security and Connectivity Repair Plan

**Updated:** 2026-10-19
**Status:** Phase 0 browser baselines captured; bounded V2 Phase 1–4 browser repairs locally verified on 2026-10-24. Android/device/network acceptance and the later navigation/production gates remain open; S08/S09 are not DONE.
**Scope:** Active browser console, Android Compose UI, UI-to-transport integration, error/skeleton states and user/developer-facing recovery behavior.
**Authority:** This plan supplements `docs/PRODUCTION_REPAIR_PLAN.md`; it does not replace the ordered S08/S09/S11–S13/S17/S18/S22/S23 acceptance gates.

**Implementation checkpoint:** User authorized Phase 0 and the bounded V2 repair sequence after the original audit. Current code changes, red/green history and limits are recorded in [V2 repair evidence](../../session/20261004_025831/ui_repair_evidence.md) and the session handoff. The current installed-Chrome browser suite is **234/234 PASS**; UI/test typechecks, embedded build and relay test/build pass. This is synthetic API-boundary evidence, not real Android/direct/TURN/relay acceptance. Sections 2–3 preserve original source findings/line anchors; consult the checkpoint for repairs already made. Remaining navigation/surface-contract decisions, Android state wiring and device/network/production acceptance are still open.

---

## 1. Decision Before Implementation

The current UI must not be repaired by adding more screens on top of simulated state. The first repair must remove false success and fake credentials, then connect the UI to authoritative authentication, storage and transport state. Error and skeleton screens come after that state contract exists.

The main risk is not visual incompleteness. It is that a user can be shown a connected phone, files, a completed transfer or a share link when the corresponding server operation did not happen. That creates both a security problem for users and a maintenance problem for developers.

The original no-code review gate was accepted by the user's 2026-10-19 authorization. Further work still follows the ordered scope and acceptance gates below.

---

## 2. Current Active Surface

### 2.1 Browser entry point

The packaged browser currently starts from:

`ui/index.html` → `ui/src/mainV2.tsx` → `ui/src/AppV2.tsx` → `ui/src/app-v2/pages/WebConsoleV2.tsx`

`AppV2` routes to:

- `/share/:token` → `ShareLandingPageV2`
- `/console/:shareCode` → `WebConsoleV2`
- all other paths → `WebConsoleV2`

The older `ui/src/app/App.tsx` and `ui/src/app/components/web/WebConsole.tsx` are not the current HTML entry path, but they still contain alternate contracts, defaults and implementation examples. They must be classified before removal or reuse. They must not silently remain a second production surface.

### 2.2 Android entry point

The canonical Android path is:

`app/src/main/java/com/pratham/cloudstorage/MainActivity.kt` → `MainAppContainerV2`

The current container owns six tabs:

- Home/Host
- Files
- Transfers
- Shared
- Remote
- Settings

`DashboardSkeletonV2` and `StorageDisconnectedScreenV2` exist but are not routed from `MainAppContainerV2`. The Android container does not currently receive one explicit aggregate loading/error/connection state that can choose between live, skeleton, disconnected and error surfaces.

### 2.3 Existing production-plan context

The prior production plan already records related blockers:

- C1-12 / S08 — browser transport is not mounted authoritatively.
- C1-13 / S09 — fake connected/encryption/timeout/vault states.
- C1-07 / S04 and C2-04/C2-05/C2-06 / S13 — share and invite contracts.
- C2-02 / S11 and C2-03 / S12 — native files and transfer state.
- C2-10/C2-18 / S17 — supported surfaces and endpoint contracts.
- C2-17/C2-19 / S22 — real browser/device/connectivity/accessibility acceptance.

This audit adds current-source evidence and a focused UI repair sequence. It does not mark any deferred step as complete.

---

## 3. Findings

Severity meanings:

- **Critical:** can show false authorization, expose credentials/tokens, claim an operation succeeded when it did not, or cause unsafe access decisions.
- **Production:** causes the main workflow to fail, hides the real failure, or leaves developers without a reliable state boundary.
- **Presentation:** affects clarity or consistency after security and functionality are truthful.

### 3.1 Critical findings

#### UI-C1 — The browser can create a synthetic session without server authentication

**Evidence:** `ui/src/app-v2/pages/WebConsoleV2.tsx:297-326`.

When `handleConnect` is called without a password, it writes:

```text
sessionStorage.setItem('node_session_token', 'session-' + Date.now())
```

It then sets the console to authenticated and loads files. The initial authentication state also treats the presence of `window.Android` as authenticated (`:42-49`).

**User impact:** A user may believe the phone was authenticated when only the UI changed state. They may see demo/fallback data or receive confusing authorization failures later.

**Developer impact:** Tests or manual review can pass through the login shell without proving the server auth contract. Every later UI action inherits a false premise.

**Owning repair:** S08/S09. The code-only path must identify/select a target, not mint a session. Only a server-issued, role-scoped session can enter the authenticated shell.

#### UI-C2 — Failed file loading falls back to fabricated files

**Evidence:** `WebConsoleV2.tsx:258-288`.

Any `StorageAdapter.listFiles` failure can populate the UI with demo entries such as `Documents`, `Vacation_Video_4K.mp4`, `Project_Proposal_2026.pdf` and `Node_Config_Backup.tar.gz`.

**User impact:** A person can see files that do not exist on their phone and may attempt to download, rename or delete them.

**Developer impact:** Connectivity, authentication, API-shape and storage failures are hidden. A green-looking UI can mask a broken endpoint.

**Owning repair:** S09/S11/S22. Failure must render a truthful error or disconnected state. Fixtures belong only in explicit test/demo entry points and must never be injected into production error handling.

#### UI-C3 — Upload, download, folder, rename, move and delete success is simulated or optimistic

**Evidence:** `WebConsoleV2.tsx:348-392`, `:437-496`, `:498-520`.

- Upload progress is generated by a timer; no online upload contract is called in the active path.
- Folder, rename, delete and move errors are caught and ignored, then local state is updated anyway.
- Download is marked `completed` before the browser receives or verifies response bytes.
- Move is implemented through `renameItem` with a destination path embedded in `newName`.

**User impact:** Data can appear uploaded, moved, renamed, deleted or downloaded when the phone did not perform that action.

**Developer impact:** The UI state becomes impossible to reconcile with storage. Retry can duplicate mutations or hide an ambiguous outcome.

**Owning repair:** S06/S07/S08/S09/S11/S12. Each operation must use the authoritative transport/controller, expose in-flight state, commit UI state only after a verified response, and preserve the previous view on failure.

#### UI-C4 — A known share password is prefilled in the production share dialog

**Evidence:** `ui/src/app-v2/components/shared/ShareModalV2.tsx:22-29`.

The share password state starts as `enablit#9841`. If password protection is enabled without editing the field, the same known credential can be reused.

**User impact:** Shared links may be protected by a password that is predictable or already known to anyone who reads the application bundle/source.

**Developer impact:** This is both a secret-handling defect and a misleading fixture embedded in a production component. It can be copied into screenshots, tests or real links.

**Owning repair:** S04/S09/S13. Start the field empty; generate no default credential; validate and submit only a user-entered password through the real server share contract. Add a source scan that rejects known credentials in production UI code.

#### UI-C5 — Share links are fabricated in the browser instead of created by the server

**Evidence:** `WebConsoleV2.tsx:522-530` and `ShareModalV2.tsx:40-45`.

The active V2 handler returns a URL containing a client-generated `Math.random()` token and `nodeId`; it does not call the server share-creation endpoint. The modal exposes roles `VIEWER`, `EDITOR` and `MANAGER`, while the current Android share route accepts `READ_ONLY` and `READ_WRITE` (`NodeShareRoutes.kt:130-145`).

**User impact:** A user can copy a link that has no server-side grant, wrong permissions or no expiry/revocation record.

**Developer impact:** UI and server contracts can drift without detection. A successful modal is not evidence that a share exists.

**Owning repair:** S04/S13. Use the server-created share record and return its authoritative URL, scope, role, expiry and protection state. Remove unsupported role choices or map them through a documented contract.

#### UI-C6 — Public-share failure renders fabricated file contents

**Evidence:** `ui/src/app-v2/pages/ShareLandingPageV2.tsx:94-103`.

Any network exception creates a fallback folder containing `Shared_Photos_2026.zip` and `Presentation_Final.pdf`.

**User impact:** A recipient can be told that shared files exist when the owner or link is unavailable.

**Developer impact:** Network outages and backend contract errors are hidden from end-to-end tests and support reports.

**Owning repair:** S09/S13. Render a specific public-share error and preserve no stale content. Test expired, revoked, missing-node, offline and malformed responses.

#### UI-C7 — Public-share access material is placed in a download URL and does not match the server grant contract

**Evidence:** `ShareLandingPageV2.tsx:144-149`; `app/src/main/java/com/pratham/cloudstorage/NodeShareRoutes.kt:74-80`.

The browser appends `token=<accessToken>` to a download URL. The server grant reader accepts `X-Share-Access` or the `shareAccess` query parameter, not `token`. Query-string access material can also leak through browser history, logs, copied URLs or referrer handling.

**User impact:** Downloads can fail after a successful unlock, or a sensitive grant may be exposed through a URL.

**Developer impact:** The public-share flow has an ambiguous authentication boundary and a client/server parameter mismatch.

**Owning repair:** S04/S13. Prefer a short-lived header-bound grant or a documented one-time exchange. Do not place bearer grants in download URLs unless the contract explicitly requires it and leak controls are verified.

#### UI-C8 — Download bypasses the authenticated browser transport and claims completion early

**Evidence:** `WebConsoleV2.tsx:498-520`.

The handler creates an anchor for `/api/file-content?path=...`, without using `consoleFetch`, `BrowserTransportController.downloadFile`, an authenticated header, a node-scoped request or a verified transfer completion callback.

**User impact:** Downloads may fail, return an authentication error as a file, or be reported as completed before bytes arrive.

**Developer impact:** Direct, relay and P2P behavior diverge. Streaming, session expiry, integrity and cancellation are bypassed.

**Owning repair:** S07/S08/S12. Route downloads through one authoritative controller, validate response status/content, track bytes and terminal state, and test direct/relay/interrupted/expired-session cases.

### 3.2 Production findings

#### UI-P1 — The active V2 console does not mount the WebRTC connection controller

**Evidence:** `ui/src/mainV2.tsx`, `ui/src/AppV2.tsx` and `WebConsoleV2.tsx` mount the V2 console, while `useWebRTC.ts` is a standalone hook with no active V2 consumer. `WebConsoleV2.tsx:64-65` initializes `connectionStatus` to `direct`.

**Impact:** The browser starts in a connected-looking state before a handshake. The UI and transport controller do not share one authoritative lifecycle.

**Owning repair:** S08/S17. Mount exactly one connection controller or explicitly select the relay-only contract; expose actual state transitions to all screens.

#### UI-P2 — Retry changes local state instead of reconnecting

**Evidence:** `WebConsoleV2.tsx:708-710`; `PhoneDisconnectedV2.tsx:26-31`.

The retry callback calls `setConnectionStatus('direct')`. It does not reconnect the WebSocket, revalidate the session, restart WebRTC or retry the failed request.

**Impact:** Users see “connected” again without a real connection. Subsequent actions fail or fall back to fake state.

**Owning repair:** S08/S22. Retry must call the connection controller's reconnect path and remain in connecting/error state until an authoritative event arrives.

#### UI-P3 — Error state is stored but not rendered as the main file error

**Evidence:** `WebConsoleV2.tsx:78-79`, `:258-288`, `:902-935`.

`errorMsg` is set during `loadFiles`, but the main file view does not render `ErrorStateV2` from it. The failure path instead inserts demo files. `ErrorStateV2` is not mounted by the active V2 console.

**Owning repair:** S09/S22. Every data request needs a state reducer with loading, success, empty, error, offline and disconnected variants. Errors must preserve path/search/selection safely and provide retry.

#### UI-P4 — Existing skeleton and error components contain fake status and telemetry

**Evidence:** `LoadingSkeletonV2.tsx:8-11`, `:34-60`; `SideNavV2.tsx:27-30`; `TopBarV2.tsx:22-25`.

Defaults include `Pixel 7 Pro`, `#P2P-8472`, `42.8 MB/s`, `14.2 MB/s`, 38.4/89.6/128 GB and “100% private.” These are not shape-only placeholders.

**Owning repair:** S09/S23. Skeletons may show neutral blocks, labels such as “Loading” and animated placeholders, but never invented device names, speeds, socket IDs, privacy claims or storage numbers.

#### UI-P5 — Navigation labels do not map to implemented pages

**Evidence:** `SideNavV2.tsx:4` declares `shared-with-me`, `recent`, `favorites` and `bin-trash`; `WebConsoleV2.tsx:712-738` only handles dashboard, transfers and device settings, with all other values falling into the file browser branch.

**Impact:** A user who selects Shared, Recent, Favorites or Trash may receive the My Files view without explanation.

**Owning repair:** S09/S17/S22. Either implement and test each route, or hide it behind an explicit product decision. Do not silently map unsupported destinations to another screen.

#### UI-P6 — The Android skeleton and storage-disconnected screens are orphaned

**Evidence:** `DashboardSkeletonV2.kt`, `StorageDisconnectedScreenV2.kt`, and `MainAppContainerV2.kt`.

The screens exist, but the container never selects them. Files has a local loading branch, but there is no aggregate host/storage failure state that can switch the dashboard to recovery.

**Owning repair:** S10/S11/S12/S22. Add explicit Android UI state inputs from authoritative service/storage state and mount skeleton/error/disconnected screens through the container.

#### UI-P7 — Android Remote contains a hardcoded public relay endpoint

**Evidence:** `RemoteScreenV2.kt:50`.

The remote form defaults to `https://easy-storage-relay.onrender.com` regardless of the configured endpoint contract.

**Impact:** Users can connect to the wrong environment or fail when the endpoint changes. Developers cannot tell whether a connectivity failure is caused by deployment, configuration or the UI default.

**Owning repair:** S17/S18/S22. Resolve endpoints through one validated configuration source, display the active endpoint only when appropriate, and reject malformed/custom endpoints with a clear error.

#### UI-P8 — Local role state is UI-controlled and can be changed independently of server authority

**Evidence:** `ui/src/app/hooks/usePermissions.ts:25-32` reads `sessionStorage.node_role`; `notifyRoleChanged` writes it. `SideNavV2` and the action bar use this local value to decide which controls appear.

**Impact:** The UI can be made to show or hide controls by editing storage. Backend authorization must still deny unauthorized work, but the UI is not a trustworthy representation of the server session.

**Owning repair:** S04/S09/S15. Treat server `/auth/me` role and permissions as the source of truth, update UI from that response, and make local role state display-only/cache-invalidated state.

#### UI-P9 — Duplicate legacy and V2 UI contracts increase repair risk

**Evidence:** `ui/src/app/App.tsx`, `ui/src/app/components/web/WebConsole.tsx`, `ui/src/AppV2.tsx`, `ui/src/app-v2/pages/WebConsoleV2.tsx`.

The active entry is V2, but the repository retains an alternate console with separate auth, defaults, share and fallback behavior.

**Owning repair:** S17/S19. Inventory which files are build-reachable, add a canonical-surface check, and preserve or decommission alternate surfaces only through an explicit scope decision.

---

## 4. Root-Cause Summary

The findings cluster around five root causes:

1. **Presentation owns truth:** `WebConsoleV2` holds local booleans and fabricated defaults instead of consuming one authoritative session/connection/storage state model.
2. **Transport boundaries are bypassed:** key operations use timers, anchors or direct `StorageAdapter` calls instead of the verified browser transport and transfer contracts.
3. **Errors are suppressed:** several handlers catch failures and continue with optimistic UI mutations; file loading substitutes demo data.
4. **Contracts diverged:** share roles, access-token names, route methods, node identity and active/legacy consoles do not have one tested contract.
5. **State components are decorative rather than wired:** skeleton/error/disconnected components exist but are not selected from production state, and some contain fake telemetry.

The repair must address these causes in order. Adding more error cards before removing fake success paths would make the product look more complete without making it safer.

---

## 5. Ordered Repair Plan

This sequence is intentionally narrower than a visual redesign. Each phase must pass its local regression gate before the next phase begins.

### Phase 0 — Freeze scope and capture failing behavior

**Owners:** S08/S09 coordination; no production step is marked complete by this plan.

**Work:**

1. Freeze the active UI entry path and record the legacy surfaces that remain build-reachable.
2. Add browser regression cases against the actual active V2 components for:
   - no token and no password → remains unauthenticated;
   - invalid token → locked/error state;
   - file-list HTTP failure → error state, not fixture files;
   - folder/rename/delete failure → visible error, unchanged local list;
   - upload failure → no completed transfer;
   - download failure → no completed transfer;
   - share creation failure → no generated share link;
   - public-share network failure → error state, not fixture files;
   - connection retry → actual reconnect call/state transition.
3. Add source-policy checks for known production placeholders and credential-like defaults, with explicit test fixtures allowlisted only under test directories.
4. Add a contract fixture for the real auth, share, file-list and transfer response shapes. Tests must exercise production callers, not copied handler logic.
5. Record current browser and Android test limitations in `DEVICE_TEST_LEDGER.md` instead of treating missing devices or networks as passes.

**Exit gate:** The baseline reproductions fail on the current source for the intended reasons and are stored as durable tests. No runtime fix is included in this phase.

### Phase 1 — Remove fake authorization, credentials and data

**Owners:** S04, S08, S09 and S13.

**Work:**

1. Remove the synthetic `session-<timestamp>` token path. A Connect Code selects a host; it cannot authenticate a browser session by itself unless the documented server contract explicitly says so.
2. Remove `window.Android` as an authentication shortcut. The bridge can provide a host context, not a server-issued role session.
3. Remove default `842910`, `ESC-2026`, `Pixel 7 Pro`, fake storage totals, fake speed, fake socket IDs and fake privacy claims from production UI defaults. Use nullable/unknown values and skeleton placeholders.
4. Remove `enablit#9841` and every other credential-like default. Password fields begin empty and are never prefilled with a shared secret.
5. Delete production fallback demo files from file-loading catches. On failure, retain the last known safe list only when its freshness and scope are explicit; otherwise show an error/disconnected state.
6. Replace the client-generated share URL with a server-created share result. The client must display the server's token, URL, scope, role, expiry and protection status.
7. Align UI role choices with the server contract. If the product needs Viewer/Contributor/Manager semantics, add that mapping in the server contract and test it; do not send unsupported role values.
8. Move public-share access to a documented short-lived grant mechanism. Remove bearer access material from download query strings unless a reviewed contract requires it.
9. Remove optimistic mutation updates. A mutation may update the local view only after the authoritative success response; ambiguous outcomes must be shown as “needs review,” not as success.

**Exit gate:** Static scans find no production credential/default fixtures; browser tests prove unauthenticated users cannot enter the authenticated state; all failed operations leave truthful state and visible recovery.

### Phase 2 — Establish one authoritative browser connection controller

**Owners:** S08, S17 and S18.

**Work:**

1. Choose one active connection-controller integration for V2. Mount `useWebRTC` once at the active console boundary or explicitly document a relay-only mode until the WebRTC path is ready.
2. Define one state machine:
   - `idle`
   - `authenticating`
   - `connecting`
   - `direct`
   - `relay`
   - `offline`
   - `expired`
   - `failed`
3. Derive connection state only from authoritative WebSocket/WebRTC/HTTP events. The initial state must be unknown/idle, never direct.
4. Make `PhoneDisconnectedV2` call the controller's reconnect operation. It must not set a success state directly.
5. Route all browser operations through the same controller:
   - authenticated reads;
   - mutations with ambiguity handling;
   - streaming downloads;
   - uploads and completion verification;
   - session-expiry handling;
   - direct-to-relay fallback.
6. Resolve node ID and relay endpoint from one validated source. Remove hardcoded production relay URLs from screen state.
7. Define timeout, cancellation, disconnect and retry semantics. A failed mutation must not automatically replay over another transport unless the contract proves idempotency.
8. Publish transport mode only after the corresponding operation is usable. A successful same-origin HTTP fetch is not proof that direct P2P is active.

**Exit gate:** A browser integration test demonstrates one authenticated read and one permitted mutation over the supported path; direct, relay, disconnected and expired-session UI states match actual controller events.

### Phase 3 — Replace simulated transfer behavior with real transfer state

**Owners:** S06, S07, S08 and S12.

**Work:**

1. Use the existing versioned upload/download contracts instead of timer simulation.
2. Create transfer records only when a real request is accepted, and transition them through starting, active, verifying, completed, failed, cancelled and paused states.
3. Report bytes from the actual stream. Do not infer success from a local timer or selected-file size.
4. Verify response status, expected length and hash where the contract provides one.
5. Preserve source/destination/host/session scope in transfer state.
6. Make cancel/disconnect/process-death cleanup explicit and observable.
7. Use the same transfer state in the web dock, Transfers page, Android Transfers screen and notifications where applicable.
8. Separate local fixture/demo transfer data from production state at the module boundary; never use demo data as a network failure path.

**Exit gate:** Browser tests cover a successful transfer, server rejection, connection loss, cancellation and ambiguous completion. Native tests cover the UI's loading/active/failure/complete state reducer; device execution remains a separate ledger item if unavailable.

### Phase 4 — Implement truthful web error, skeleton and recovery screens

**Owners:** S09/S22, with presentation review deferred to S23.

**Work:**

1. Create a shared request-state model for each screen: loading, success, empty, error, offline, expired and disconnected.
2. Mount `LoadingSkeletonV2` only while data is genuinely pending. Replace numeric/status defaults with neutral blocks and “Loading…” labels.
3. Mount `ErrorStateV2` for file, storage, transfer, share and settings failures with an operation-specific message and retry callback.
4. Split generic error states into actionable variants:
   - authentication expired;
   - phone unavailable;
   - storage disconnected;
   - permission denied;
   - request timed out;
   - operation may have completed and needs review;
   - unsupported operation.
5. Keep the current path, search query and safe selection when retrying.
6. Do not show an empty list until the request succeeded with an empty result.
7. Add accessible live-region announcements for state changes without announcing every transfer byte update.
8. Add responsive layouts for narrow browser windows and keyboard/focus behavior for dialogs.

**Exit gate:** Every active V2 data request has a testable loading/success/empty/error path; no fake telemetry or fake content appears in a skeleton/error state.

### Phase 5 — Implement truthful Android state surfaces

**Owners:** S10/S11/S12/S22.

**Work:**

1. Define explicit UI state inputs for host lifecycle, storage grant, files loading, remote connection, transfer state and settings operations.
2. Route `DashboardSkeletonV2` from real initial/loading state.
3. Route `StorageDisconnectedScreenV2` when the persisted SAF grant is missing/revoked or the provider is unavailable; do not render an empty file browser.
4. Add operation-specific Android error surfaces for:
   - start/stop failure;
   - owner setup failure;
   - file listing failure;
   - upload/download failure;
   - QR scan permission/parse failure;
   - remote connection/authentication failure;
   - relay endpoint failure;
   - password reset failure.
5. Ensure every state has a recoverable action and does not dismiss user input unnecessarily.
6. Keep skeletons shape-only. Do not show an invented Connect Code, speed, storage total or connection mode.
7. Use the same plain-language status vocabulary as the browser.
8. Add Compose semantics, TalkBack labels, hardware-back behavior and font-scaling coverage.

**Exit gate:** Android unit/Compose tests cover state transitions and rendering decisions; device/provider/lifecycle checks are recorded in the device ledger when hardware is unavailable.

### Phase 6 — Resolve navigation and surface contracts

**Owners:** S09/S17/S22.

**Work:**

1. Decide whether Shared with Me, Recent, Favorites, Trash, Private Vault, Activity and People/Access are production-supported in the current release.
2. For retained surfaces, add real routes and state/data contracts.
3. For unsupported surfaces, do not silently route to My Files. Use a truthful unavailable screen only if the feature remains publicly discoverable, or remove the entry through an explicit scope decision.
4. Ensure Android and browser labels describe the same capabilities.
5. Add a route coverage test that clicks every visible navigation item and asserts the destination identity.

**Exit gate:** Every visible navigation item has one verified destination and no route displays a different feature under the selected label.

### Phase 7 — Review, regression and production evidence

**Owners:** S08/S09/S22/S23/S25.

**Work:**

1. Run browser negative and recovery suites against the actual active components.
2. Run strict UI typecheck and embedded build so the same repaired UI is packaged for Android and relay.
3. Run app/relay tests, lint and artifact verification.
4. Run the security audit/static secret scan and review all findings; do not suppress a finding because it is in an old UI file until reachability is documented.
5. Run manual/browser checks for:
   - fresh browser with invalid code;
   - valid owner login;
   - viewer permissions;
   - direct connection;
   - relay fallback;
   - host stop/restart;
   - storage dismount/reconnect;
   - upload/download interruption;
   - expired session;
   - expired/revoked/password-protected share;
   - narrow viewport and keyboard navigation.
6. Run Android device checks for onboarding, SAF, host lifecycle, transfers, QR, remote connection, TalkBack and font scaling when hardware is available. Otherwise record exact blocked procedures in `DEVICE_TEST_LEDGER.md`.
7. Update the owning production step evidence and handoff. Do not mark S08/S09/S22 or S25 complete from local UI screenshots alone.

---

## 6. Planned File Ownership

These are likely affected paths after the plan is approved. They are not being modified in this audit.

### Browser/auth/transport

- `ui/src/app-v2/pages/WebConsoleV2.tsx`
- `ui/src/app-v2/pages/ShareLandingPageV2.tsx`
- `ui/src/app-v2/components/auth/ConnectScreenV2.tsx`
- `ui/src/app-v2/components/shared/ShareModalV2.tsx`
- `ui/src/app-v2/components/layout/SideNavV2.tsx`
- `ui/src/app-v2/components/layout/TopBarV2.tsx`
- `ui/src/app/lib/apiUtils.ts`
- `ui/src/app/lib/StorageAdapter.ts`
- `ui/src/app/hooks/usePermissions.ts`
- `ui/src/app/hooks/useWebRTC.ts`
- `ui/src/app/lib/p2p/TransportController.ts`
- `ui/src/app/lib/p2p/RelayTransport.ts`
- `ui/src/app/hooks/p2pTransport.ts`

### Browser state surfaces

- `ui/src/app-v2/components/states/LoadingSkeletonV2.tsx`
- `ui/src/app-v2/components/states/ErrorStateV2.tsx`
- `ui/src/app-v2/components/states/PhoneDisconnectedV2.tsx`
- `ui/src/app-v2/components/states/EmptyStateV2.tsx`
- `ui/src/app-v2/components/transfers/TransfersActivityPageV2.tsx`
- `ui/src/app-v2/components/transfers/FloatingTransferDockV2.tsx`
- `ui/src/app-v2/components/file-browser/FileListV2.tsx`
- `ui/src/app-v2/components/file-browser/FileDetailsInspectorV2.tsx`

### Android state surfaces

- `app/src/main/java/com/pratham/cloudstorage/MainActivity.kt`
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/MainAppContainerV2.kt`
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/HomeScreenV2.kt`
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/FilesScreenV2.kt`
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/TransfersScreenV2.kt`
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/RemoteScreenV2.kt`
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/SettingsScreenV2.kt`
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/DashboardSkeletonV2.kt`
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/StorageDisconnectedScreenV2.kt`
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/QrScannerPairingScreenV2.kt`
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/components/QrCodeModalV2.kt`

### Server/share contract references

- `app/src/main/java/com/pratham/cloudstorage/NodeShareRoutes.kt`
- `app/src/main/java/com/pratham/cloudstorage/NodeAuthorization.kt`
- `app/src/main/java/com/pratham/cloudstorage/PublicShareAccess.kt`
- `app/src/main/java/com/pratham/cloudstorage/ServerService.kt`
- `relay/src/main/kotlin/com/pratham/cloudstorage/relay/RelayServer.kt`

---

## 7. Regression and Acceptance Matrix

These are full-surface acceptance criteria, not the bounded local work card. Keep global guarantees unchecked while legacy/current-state/device/transport gaps remain; scoped V2 passes are recorded in the linked repair evidence and PROGRESS.

### 7.1 Security and truthfulness

- [ ] No production UI path creates a session token locally.
- [ ] No production UI path treats `window.Android` as server authentication.
- [ ] No known password, passphrase, token, Connect Code, phone name, socket ID or storage measurement is used as a live default.
- [ ] No file-list failure inserts demo files.
- [ ] No share-link failure returns a client-generated URL.
- [ ] No share password field has a prefilled credential.
- [ ] No mutation updates the list before authoritative success.
- [ ] No transfer is marked completed before response/stream verification.
- [ ] Public-share grants are not exposed in download query strings without an explicit reviewed contract.
- [ ] Browser UI role state is derived from authoritative session permissions and cannot be treated as backend authorization.
- [ ] Production logs and diagnostics contain no passwords, bearer tokens, share grants or file contents.

### 7.2 Connectivity

- [ ] Initial browser state is idle/unknown, not direct or online.
- [ ] The active console has exactly one authoritative connection controller.
- [ ] Direct, relay, connecting, offline, expired and failed states are driven by actual events.
- [ ] Retry performs a real reconnect and has a bounded failure result.
- [ ] A host going offline invalidates or pauses remote operations visibly.
- [ ] Session expiry clears sensitive client state and returns to authentication.
- [ ] Direct reads can fall back safely to relay.
- [ ] Mutations do not retry across transports after an ambiguous result unless idempotency is proven.
- [ ] Endpoint configuration is validated and comes from one source.
- [ ] Transport mode labels do not claim P2P when only HTTP/relay is active.

### 7.3 Web error and skeleton screens

- [ ] Loading skeletons render only during real pending work.
- [ ] Skeletons contain no invented device, connection, speed, storage or privacy values.
- [ ] File-list errors render `ErrorStateV2` or an equivalent actionable error surface.
- [ ] Public-share errors never render fallback files.
- [ ] Disconnected-phone state has a real reconnect callback.
- [ ] Empty state appears only after a successful empty response.
- [ ] Permission denied, expired session, expired share, storage unavailable and timeout states have distinct copy/actions.
- [ ] Keyboard focus and screen-reader announcements work for all recovery actions.

### 7.4 Android error and skeleton screens

- [ ] `DashboardSkeletonV2` is reachable from an actual loading state.
- [ ] `StorageDisconnectedScreenV2` is reachable from SAF/provider state.
- [ ] Files, transfers, Remote and Settings expose failure and retry states without losing safe input.
- [ ] Android back behavior closes dialogs and returns from nested folders correctly.
- [ ] TalkBack labels describe status and actions without relying on color.
- [ ] Font scaling and reduced-motion behavior remain usable.
- [ ] QR scanner permission, invalid payload and camera failure states are visible.

### 7.5 Surface and developer maintainability

- [ ] Every visible navigation item resolves to the intended screen.
- [ ] Active V2 and retained legacy surfaces have an explicit reachability/status decision.
- [ ] Browser and Android use the same names for host, connection, role, transfer and share states.
- [ ] Production callers are covered by tests; tests do not reproduce the same fake implementation logic.
- [ ] Generated embedded assets are rebuilt only after source behavior is verified and parity is checked.
- [ ] Every repair phase records root cause, changed files, commands, environment and remaining device/network gaps.

---

## 8. Verification Commands After Implementation

These commands are planned checks, not claims that they have passed for the future repairs:

```bash
# Repository and whitespace review
git status --short --branch

# Browser source checks
cd ui
npm ci
npm run typecheck
npm run build
npm run test:relay-auth -- --workers=1

# Embedded asset and repository verification
cd ..
npm run build:ui
python3 scripts/verify_artifacts.py

# Android and relay checks
./gradlew :app:testDebugUnitTest :app:lintRelease :app:bundleRelease :relay:test :relay:build --console=plain

# Device/network checks when hardware and external services are available
adb devices -l
./gradlew :app:connectedDebugAndroidTest --console=plain
```

The exact project command names must be rechecked against the current root scripts before execution. A failed or unavailable Docker/device/Render/TURN check remains a deferred ledger item, not a pass.

---

## 9. What Will Not Be Done Without a Decision

- No unsupported feature will be silently deleted merely because its current UI is fake.
- No fake data will be retained as a production fallback. If a demo mode is desired, it must have a separate explicit entry point, clear labeling and no production credentials or network assumptions.
- No visual polish pass will be used to conceal missing backend behavior.
- No hardcoded production endpoint will be treated as a substitute for deployment configuration.
- No UI-only permission check will be treated as authorization.
- No “connected,” “encrypted,” “private,” “complete,” “synced” or “shared” label will remain unless the underlying behavior is measured and tested.
- No production readiness claim will be made while the relevant S08/S09/S22/S25 acceptance and device/network ledger rows remain deferred.

---

## 10. Current Audit Result

The current UI is not ready for implementation of additional polish screens. It first needs a truthfulness and state-boundary repair.

The highest-priority implementation order is:

1. Remove synthetic authentication, default credentials and fabricated data.
2. Stop swallowing operation failures and stop reporting optimistic success.
3. Establish one real browser connection/transport controller.
4. Route real transfers and shares through authoritative contracts.
5. Wire web error/skeleton/disconnected states.
6. Wire Android loading/error/disconnected states.
7. Resolve navigation and legacy-surface drift.
8. Run browser/device/network regression and accessibility acceptance.

Until Phase 1 is complete, creating more screens would make the product appear more complete while preserving the most dangerous defects identified in this audit.

---

## 11. Historical Audit-Only Checkpoint

Before implementation was authorized, the audit changed only this planning document:

`docs/production/UI_TRUTHFULNESS_CONNECTIVITY_REPAIR_PLAN.md`

At that original checkpoint no Android source, browser source, relay source, tests, dependencies, generated assets, credentials or deployment configuration had changed. This is historical: the subsequent authorized V2 repair changed browser code/tests and regenerated embedded resources as recorded above.
