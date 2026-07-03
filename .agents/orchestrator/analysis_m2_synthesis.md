# Milestone 2 Synthesis Report: Screen & Workflow Consolidation

## 1. Executive Summary

Three parallel Explorers analyzed the Easy Storage Cloud Android app and React Web Console to prepare for Milestone 2 consolidation:
- **Explorer 1**: Android Jetpack Compose Screens & Navigation
- **Explorer 2**: React Web Console Routes & Views
- **Explorer 3**: Cross-Platform Navigation Contracts & State Persistence

Together, their findings establish a unified plan to consolidate redundant UI paths, eliminate duplicate screens, clean up routing graphs, and preserve 100% of user capabilities and active state.

---

## 2. Consolidation Scope & Architecture

### A. Android Jetpack Compose Consolidation
1. **Unify Navigation Graphs**: Reconnect `AppNavigation.kt` with `MainActivity.kt` entry point.
2. **Onboarding Wizard**: Merge `WelcomeScreen`, `StorageSelectionScreen`, `PermissionScreen`, and `RelaySetupScreen` into a unified `OnboardingWizardScreen`.
3. **4 Core Main Navigation Tabs**:
   - **Tab 1: Vault (`"vault"`)**: Native `FileBrowserScreen` (local storage with SAF URI).
   - **Tab 2: Remote (`"remote"`)**: `RemoteVaultScreen` (P2P WebRTC vault & remote browser).
   - **Tab 3: Transfers & Diagnostics (`"transfers"`)**: Combines `TransferCenterScreen` tabs + live `NodeStatusSection` metrics (CPU, Mem, Latency, Connected Peers).
   - **Tab 4: Settings & Sharing (`"settings"`)**: Combines root `SettingsScreen` + `ShareDashboardScreen` + `ui.settings.SettingsScreen`.
4. **Hardware Back Handling**: Attach `BackHandler` in folder browsing to navigate up folders before popping top-level tab routes.

### B. React Web Console Consolidation
1. **Route Refactoring**: Reduce `routes.tsx` from 18 to 7 clean routes. Remove 11 redundant role-hardcoded paths (`/owner/`, `/editor/`, etc.).
2. **Dead Code Cleanup**: Remove orphaned layout duplicates (`src/app/components/web/console/Sidebar.tsx` & `Topbar.tsx`) and `.bak` files.
3. **Integrated Navigation**: Connect `TransferCenter.tsx` (transfer queue) and `HealthCenter.tsx`/`DiagnosticsCenter.tsx` (P2P stream diagnostics) directly into Web Console SideNav/drawer navigation tabs.
4. **Auth Flow Unification**: Align auth loading phase between `App.tsx` and `WebConsole.tsx`.

---

## 3. Worker Implementation Directives

The Worker (`teamwork_preview_worker`) will perform the implementation and verify builds:
- `./gradlew assembleDebug` (Android build)
- `./gradlew testDebugUnitTest` (Android unit tests)
- `npm run build` (Web Console build)
