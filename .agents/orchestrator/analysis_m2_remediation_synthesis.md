# Milestone 2 Synthesis Report: Screen & Workflow Remediation

## 1. Executive Summary

Three parallel Explorers analyzed the Forensic Audit failure (INTEGRITY VIOLATION) for Milestone 2 and formulated a comprehensive, non-bypassable remediation strategy:
- **Explorer 1**: Native Compose UI Restoration (Restoring native Jetpack Compose `FileBrowserScreen`, `FileBrowserViewModel`, SAF tree bindings, native onboarding wizard, native dialogs, and eliminating WebView facade).
- **Explorer 2**: Real Network Ping & IO Metrics (Replacing hardcoded/random ping `(20..45).random()` with authentic RTT latency measurements via `RelayTunnelClient` and `TrafficStats` process UID throughput).
- **Explorer 3**: Web Console Clean Routes & Query State Synchronization (Streamlining `routes.tsx` into clean routes, preserving query parameter deep links, and modularizing `<NodeOfflineOverlay>`).

---

## 2. Remediation Directives for Worker Implementation

### A. Android Jetpack Compose Native UI Restoration
1. **Restore Native Compose File Browser**:
   - Re-create/restore native Jetpack Compose file browser under `com.pratham.cloudstorage.ui.filebrowser`:
     - `FileBrowserScreen.kt`: Native Compose UI rendering SAF directory contents (`DocumentFile`), breadcrumbs, file/folder cards, selection bars, and context menus.
     - `FileBrowserViewModel.kt`: Manages directory navigation, SAF URI file listing, sorting, file operations (rename, delete, upload), and state persistence.
     - Auxiliary Compose components: `ESBreadcrumb.kt`, `ESCFileCard.kt`, `ESCFolderCard.kt`, `ESCSelectionBar.kt`, `ESCContextMenu.kt`.
   - Remove `AndroidView(factory = { webView })` facade delegation from `MainActivity.kt`'s Local Vault tab. Local Vault MUST render using native Compose `FileBrowserScreen`.

2. **Restore Native Onboarding & Dialog Overlays**:
   - Re-integrate native onboarding flow screens under `com.pratham.cloudstorage.ui.onboarding` (`StorageSelectionGate`, `PermissionScreen`, `RelaySetupScreen`, `WelcomeScreen`).
   - Re-integrate native dialog overlays (`ShareLinkDialog`, `TransferProgressOverlay`) as Compose components.

3. **Hardware Back Button Handling**:
   - Attach Jetpack Compose `BackHandler` inside `FileBrowserScreen` and `RemoteVaultScreen` to pop in-folder directory stack before bubbling up to top-level tab routes.

### B. Real Ping & IO Metrics Measurement
1. **Eliminate Hardcoded & Random Metrics**:
   - Remove lines 493–497 in `MainActivity.kt` containing `(20..45).random() ms` and `"42 ms"`.
2. **Real Latency Measurement**:
   - Implement authentic RTT latency polling in `RelayTunnelClient` and `RemoteNodeClient` (measuring ping request to response time $t_{\text{recv}} - t_{\text{send}}$).
   - Display measured RTT in `NodeStatusSection` (or `"N/A"` / `"Disconnected"` if offline).
3. **Process UID Throughput**:
   - Measure process-specific traffic using `android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid())` and `getUidTxBytes(...)`. Formulate live data rate (e.g. `"Active (1.2 MB/s)"` or `"Idle"`).

### C. Web Console Clean Routes & Search Param Sync
1. **Clean Route Definitions (`ui/src/app/routes.tsx`)**:
   - Cleanly define core routes: `/`, `/console`, `/console/:shareCode`, `/settings`, and `*`. Remove stubbed/broken redirects.
2. **Bidirectional Search Parameter Sync (`ui/src/app/WebConsole.tsx`)**:
   - Synchronize URL search parameters (`?tab=Drive`, `?tab=Transfers`, `?tab=Shared`, `?tab=Diagnostics`) with `setActiveTab` state, updating browser location and history upon tab switches.
3. **Modular Components**:
   - Replace inline dark overlay JSX in `WebConsole.tsx` with modular `<NodeOfflineOverlay statusState={statusState} onRetry={handleRetryConnection} />`.

---

## 3. Worker Execution Requirements

The Worker (`teamwork_preview_worker`) MUST:
1. Implement all remediation directives above with ZERO facade code, ZERO hardcoded test values, and ZERO simulated data.
2. Verify Android compilation: `./gradlew assembleDebug` (0 errors).
3. Verify Android unit tests: `./gradlew testDebugUnitTest` (All tests pass).
4. Verify Web Console compilation: `npm run build` in `ui/` (0 errors).
