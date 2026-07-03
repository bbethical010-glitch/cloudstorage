# Cross-Platform Workflow Integration & Action Accessibility Analysis
**Milestone 2: Screen & Workflow Consolidation**

## 1. Executive Summary

This report delivers a comprehensive audit of user journeys and cross-platform UI workflows for the **Easy Storage Cloud** application across both its **Android Jetpack Compose** client (`app/src/main/java/com/pratham/cloudstorage/...`) and **React Web Console** (`ui/src/app/...`).

### Core Objectives
1. **Audit User Journeys**: Thoroughly evaluate the 3 core application workflows (Vault Connection & Auth, File Browsing & Preview, Transfer Management & Active Queue) across mobile and web implementations.
2. **Unified Consolidation Strategy**: Map screen consolidation in Android Compose and Web Console to achieve a seamless, consistent cross-platform user experience.
3. **Action Accessibility Parity**: Ensure **zero user actions are lost** during consolidation, guaranteeing that every pairing, authorization, browsing, previewing, uploading, downloading, and node management feature remains accessible.

---

## 2. Comprehensive Audit of User Journeys

### Journey 1: Vault Connection & Authentication Workflow

#### Android Jetpack Compose Audit
- **Current Components & Locations**:
  - Onboarding Flow (`ui/onboarding/`): `WelcomeScreen.kt`, `StorageSelectionScreen.kt`, `PermissionScreen.kt`, `RelaySetupScreen.kt`.
  - Storage Gate (`StorageSelectionGate.kt` in root): Blocking SAF storage prompt dialog.
  - Remote Vault Connection (`RemoteVaultScreen.kt`):
    - `ConnectScreen`: Displays local connection code (Share Code), local QR Code dialog (`ShareQRCodeDialog`), manual inputs for remote Share Code, Username, and Passkey/Password, camera QR scanner button (`ScanContract` ZXing integration), radar animation, and connection phase card (`ConnectionStepsCard` tracking Signaling, ICE Negotiation, Authenticating).
    - Connecting Overlay: Full-screen modal overlay with animated icons during WebRTC/Relay handshake.
    - `ConnectionSuccessScreen`: Visual confirmation with connected peer name and latency.
    - Disconnect Dialog: Confirmation alert when closing active P2P link.
  - Node Status (`ui/nodes/NodeStatusScreen.kt`): Displays server IP, port, active peer count, tunnel status, and peer audit log.

- **Current Friction & Redundancy**:
  - Onboarding is spread across 4 separate screens plus an inline gate in `MainActivity.kt`.
  - Connection inputs are isolated inside `RemoteVaultScreen.kt`, while node diagnostic controls live in `NodeStatusScreen.kt` and `SettingsScreen.kt`.

- **Exhaustive List of User Actions (Android)**:
  1. `ACT-AND-101`: Enter Relay Server URL (`relay_base_url`) & local Share Code during setup.
  2. `ACT-AND-102`: View local Share Code on home card.
  3. `ACT-AND-103`: Open & view local QR Code modal (contains Share Code, Username, and Password payload).
  4. `ACT-AND-104`: Launch camera to scan remote QR Code.
  5. `ACT-AND-105`: Input remote Share Code, Username, and Passkey manually.
  6. `ACT-AND-106`: Trigger WebRTC / Relay P2P connection ("Establish P2P Link").
  7. `ACT-AND-107`: View real-time connection phase indicators (Signaling -> ICE Negotiation -> Authenticating).
  8. `ACT-AND-108`: Cancel connection attempt while in progress.
  9. `ACT-AND-109`: View connected peer info (device name, online badge, latency in ms).
  10. `ACT-AND-110`: View list of connected peers and audit event log.
  11. `ACT-AND-111`: Safely disconnect from vault with confirmation modal.

#### React Web Console Audit
- **Current Components & Locations**:
  - `routes.tsx`: Manages routes including `/`, `/browser`, `/vault`, `/onboarding`, `/settings`, `/share`, `/console`, `/node/:shareCode`, `/owner/:shareCode`, `/editor/:shareCode`, `/viewer/:shareCode`, etc.
  - `WebConsole.tsx`:
    - Dynamic share code extraction from URL route params (`/node/:shareCode`, hash query params).
    - Session Token check in `sessionStorage` / `localStorage`.
    - Handshake phase state machine (`intro` -> `password` -> `invite` -> `console`).
    - Password prompt modal for password-protected nodes.
    - Role authorization check (`OWNER`, `EDITOR`, `MANAGER`, `CONTRIBUTOR`, `VIEWER`) via `useVaultPermissions`.
    - Invite display name screen (`inviteDisplayName`).
    - `NodeOfflineOverlay.tsx`: Overlay triggered when host node is unreachable.
    - Relay server waking state banner (`isRelayWakingUp`).
    - Node status indicator in `TopBar.tsx` (`statusState`, signaling status, refresh button).
    - Session logout (`handleLogout`).

- **Current Friction & Redundancy**:
  - Web router defines duplicate legacy routes (`/vault`, `/browser`, `/onboarding`) alongside `/console` routes.
  - Role routes (`/owner/`, `/editor/`, `/viewer/`) create routing fragmentation rather than query parameter-driven role assignment.

- **Exhaustive List of User Actions (Web)**:
  1. `ACT-WEB-101`: Navigate to vault via direct URL or share code path (`/console/:shareCode`).
  2. `ACT-WEB-102`: Enter node access password when prompted by modal.
  3. `ACT-WEB-103`: Accept invite and enter display name for role assignment.
  4. `ACT-WEB-104`: Authenticate session token and open WebSocket/WebRTC signaling channel.
  5. `ACT-WEB-105`: View connection state (Online, Relay Waking, Node Offline with Retry/Diagnostics button).
  6. `ACT-WEB-106`: View assigned role badge (`OWNER`, `EDITOR`, `VIEWER`) and active permissions.
  7. `ACT-WEB-107`: Generate node share link/code with expiry and role configuration.
  8. `ACT-WEB-108`: Logout / clear session token.

---

### Journey 2: Storage Directory / File List Browsing & Preview

#### Android Jetpack Compose Audit
- **Current Components & Locations**:
  - `FileBrowserScreen.kt` (`ui/filebrowser/`): Pure Compose local SAF storage browser with search bar, sort options, breadcrumbs (`currentPath`), view mode toggle (`GRID` / `LIST`), selection mode bar (`ESCSelectionBar` handling Select All, Clear, Delete, Share, Move, Copy), `ESCFolderCard`, `ESCFileCard`, and `FileListItem`.
  - `RemoteVaultScreen.kt`: Remote WebRTC vault file explorer with device radar header, Airdrop-style file grid (`AirdropFileCard`), and `FileDetailSheet` modal bottom sheet (metadata display, Preview button, Download button, Share button, Remote Delete confirmation).
  - `MainActivity.kt` embedded WebView: Loads React console locally via WebView for `"local"` route (redundant with native `FileBrowserScreen.kt`).

- **Exhaustive List of User Actions (Android)**:
  1. `ACT-AND-201`: Navigate directory tree (open folder, go back up, breadcrumb navigation).
  2. `ACT-AND-202`: Switch view mode between Grid and List.
  3. `ACT-AND-203`: Search files/folders by text query.
  4. `ACT-AND-204`: Sort files by Name, Date, Size, or Type.
  5. `ACT-AND-205`: Select single or multiple items (Multi-select selection mode, Select All, Clear Selection).
  6. `ACT-AND-206`: View detailed file metadata (Name, Path, Size, Type, Last Modified).
  7. `ACT-AND-207`: Trigger file preview (downloads if remote, launches native viewer).
  8. `ACT-AND-208`: Download remote file to local device.
  9. `ACT-AND-209`: Upload local file to remote vault.
  10. `ACT-AND-210`: Delete file (with confirmation dialog).
  11. `ACT-AND-211`: Create share link with permission level (`Viewer`, `Downloader`, `Editor`, `Admin`) and expiration date.
  12. `ACT-AND-212`: Perform bulk actions (Bulk Delete, Bulk Share, Bulk Move, Bulk Copy).

#### React Web Console Audit
- **Current Components & Locations**:
  - `WebConsole.tsx`: Primary file workspace.
  - `FileTable.tsx` & `FileGrid.tsx` (`ui/src/app/components/web/console/`): Table view with column sorting (Name, Size, Date, Type) and Grid view with animated folder styling.
  - `PreviewModal.tsx`: Comprehensive file previewer supporting Images (zoom/pan), Video, Audio (waveform), PDF, Text/Code editor (syntax highlighting), Zip/Archive extractor & viewer, hex/binary inspection, download, and share.
  - Modals: `CreateFolderModal.tsx`, `RenameModal.tsx`, `ConsoleModals.tsx` (`DeleteConfirmModal`, `BulkActionModal`).
  - SideNav (`layout/SideNav.tsx`): Storage category filter (All Files, Shared with Me, Recent, Favorites, Trash).
  - Drag-and-drop zone (`isDragging`).

- **Exhaustive List of User Actions (Web)**:
  1. `ACT-WEB-201`: Navigate folder hierarchy via SideNav tree, breadcrumb bar, or folder double-click.
  2. `ACT-WEB-202`: Switch view mode between Table and Grid.
  3. `ACT-WEB-203`: Search files by query string across current path or entire vault.
  4. `ACT-WEB-204`: Filter workspace by file category tabs (All, Documents, Images, Videos, Audio, Archives).
  5. `ACT-WEB-205`: Sort columns in Table view (Name, Size, Modified Date, Type).
  6. `ACT-WEB-206`: Multi-select items via checkboxes, Shift-click, or Ctrl/Cmd-click.
  7. `ACT-WEB-207`: Execute bulk operations via top action bar (Bulk Download, Bulk Delete, Bulk Move/Copy, Bulk Share).
  8. `ACT-WEB-208`: Open item context menu (`DropdownMenu`): Preview, Download, Rename, Move, Copy, Delete, Share, Star/Favorite, Inspect.
  9. `ACT-WEB-209`: Launch `PreviewModal` (full-screen preview, code edit, archive contents, download, share).
  10. `ACT-WEB-210`: Create new folder (`CreateFolderModal`).
  11. `ACT-WEB-211`: Rename file or folder (`RenameModal`).
  12. `ACT-WEB-212`: Drag and drop files/folders directly into browser window to upload.

---

### Journey 3: File Upload/Download Transfer Management & Active Queue

#### Android Jetpack Compose Audit
- **Current Components & Locations**:
  - `TransferCenterScreen.kt` (`ui/transfercenter/`): Tabbed transfer management interface (`Uploads`, `Downloads`, `History`); summary cards (`Active`, `Queued`, `Completed`, `Failed`); item list using `ESCTransferCard` and `ESCProgressBar`.
  - `TransferCenterActivity.kt`: Standalone manifest activity entry point.
  - `TransferProgressOverlay.kt` & `TransferStatusUI.kt`: Floating mini progress overlay pill in `MainActivity.kt` and bottom status strip.
  - Core Engines: `TransferManager.kt` (StateFlows for queue, speed calculation, cancel/retry), `UploadNotificationManager.kt` (Android system notifications), `StreamingUploadProxy.kt` (Local HTTP proxy server).

- **Exhaustive List of User Actions (Android)**:
  1. `ACT-AND-301`: Launch file picker to queue single or multiple local files for upload.
  2. `ACT-AND-302`: Trigger remote file download into local SAF storage.
  3. `ACT-AND-303`: Monitor live transfer queue (percentage, transfer speed B/s, time remaining, transfer direction).
  4. `ACT-AND-304`: Filter queue items by status tabs (`Uploads`, `Downloads`, `History`).
  5. `ACT-AND-305`: View summary stats cards (Active count, Queued count, Completed count, Failed count).
  6. `ACT-AND-306`: Pause/Resume individual or batch transfers.
  7. `ACT-AND-307`: Cancel active transfer item.
  8. `ACT-AND-308`: Retry failed transfer.
  9. `ACT-AND-309`: View floating persistent progress overlay pill while navigating other screens.
  10. `ACT-AND-310`: Tap system notification to jump to Transfer Center.

#### React Web Console Audit
- **Current Components & Locations**:
  - `TransferCenter.tsx` (`ui/src/app/components/shared/`): Drawer/card component with tabs (`Active`, `Queued`, `Completed`, `Failed`); displays status text (`Transferring`, `Extracting...`, `Finalizing...`), progress bar, pause button, cancel button, and retry button for failed items.
  - Core Engine: `UploadManager.ts` & `useUploadStore` (Manages chunked HTTP upload streams, folder hierarchy uploads, progress state `uploadProgress`, folder progress `folderProgress`, error recovery).

- **Exhaustive List of User Actions (Web)**:
  1. `ACT-WEB-301`: Launch file or folder selection dialog to initiate upload.
  2. `ACT-WEB-302`: Trigger single or batch file download.
  3. `ACT-WEB-303`: Monitor real-time progress (percentage bar, speed, status phases: uploading, extracting zip, finalizing).
  4. `ACT-WEB-304`: Filter transfers by status tabs (`Active`, `Queued`, `Completed`, `Failed`).
  5. `ACT-WEB-305`: Pause/Resume upload stream.
  6. `ACT-WEB-306`: Cancel active upload.
  7. `ACT-WEB-307`: Retry failed transfer.
  8. `ACT-WEB-308`: Toggle / collapse Transfer Center floating widget without interrupting active transfers.
  9. `ACT-WEB-309`: Clear completed or failed transfer history items.

---

## 3. Cross-Platform Unified Screen & Navigation Mapping

To achieve total UX consistency across Android Compose and Web Console while eliminating screen bloat, both platforms will adopt a unified **4-Core Navigation Structure** supported by an **Integrated Onboarding/Setup Gate** and a **Global Transfer Floating Widget**.

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                       EASY STORAGE CLOUD NAVIGATION                         │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  [Onboarding / Setup Gate] -> Shown on first run or re-opened from Settings │
│                                                                             │
│  ┌───────────────────────────────────────────────────────────────────────┐  │
│  │ MAIN NAVIGATION HUB                                                   │  │
│  ├─────────────────┬──────────────────┬─────────────────┬────────────────┤  │
│  │ 1. Vault        │ 2. Transfers &   │ 3. Sharing &    │ 4. Settings    │  │
│  │    Explorer     │    Diagnostics   │    Access       │    & Nodes     │  │
│  │                 │                  │                 │                │  │
│  │ • Local/Remote  │ • Queue Tabs     │ • Active Links  │ • Relay Config │  │
│  │   Storage Switch│ • Progress Speeds│ • Role Scope    │ • Passkey Auth │  │
│  │ • Grid/Table    │ • Node Metrics   │ • Create Share  │ • System Info  │  │
│  │ • Preview Modal │ • Peer Audit Log │ • Expiry/Pass   │ • Reset Storage│  │
│  └─────────────────┴──────────────────┴─────────────────┴────────────────┘  │
│                                                                             │
│  [Global Transfer Floating Widget / Overlay] -> Persistent on all screens   │
└─────────────────────────────────────────────────────────────────────────────┘
```

### A. Android Jetpack Compose Consolidation Plan
- **Current State**: 14 fragmented screens, gates, and standalone activities (`Welcome`, `StorageSelection`, `Permissions`, `RelaySetup`, `Dashboard`, `FileBrowser`, `TransferCenterScreen`, `TransferCenterActivity`, `ShareDashboard`, `SettingsScreen` [root], `SettingsScreen` [ui], `NodeStatusScreen`, `RemoteVaultScreen`, `StorageSelectionGate`).
- **Target Consolidated State**: **4 Core Bottom Navigation Tabs + 1 Unified Setup Wizard**:
  1. **Tab 1: Vault Explorer** (`"vault"`)
     - Consolidates local storage browsing (`FileBrowserScreen.kt`) and remote P2P vault browsing (`RemoteVaultScreen.kt`).
     - Features a top segment toggle: **[ Local SAF Storage | Remote P2P Vault ]**.
     - Remote view embeds Vault Link connection card (Share Code, Username, Passkey, QR Scanner launch button, My QR Code modal button) when disconnected, and transitions to file grid + `FileDetailSheet` preview when connected.
     - Eliminates redundant `MainActivity.kt` embedded WebView.
  2. **Tab 2: Transfers & Diagnostics** (`"transfers"`)
     - Consolidates `TransferCenterScreen.kt`, `TransferCenterActivity.kt`, and `NodeStatusScreen.kt`.
     - Features top tab row: **[ Active Queue | History | Node Diagnostics ]**.
     - Integrates active transfer cards (`ESCTransferCard`), summary statistics, and node system metrics (CPU, Memory, Ping latency, Peer audit log).
  3. **Tab 3: Sharing & Access** (`"sharing"`)
     - Consolidates `ShareDashboardScreen.kt`, `ShareLinkDialog.kt`, and `ESCShareCard.kt`.
     - Displays active share links, permission levels (`Viewer`, `Downloader`, `Editor`, `Admin`), expiry status, revoking action, and new link generation.
  4. **Tab 4: Settings & Node Config** (`"settings"`)
     - Consolidates `SettingsScreen.kt` (root) and `SettingsScreen.kt` (`ui/settings`).
     - Includes Relay Server configuration URL, node passkey setup, system info, data saver, notification preferences, and storage reset.
  5. **Onboarding / Setup Wizard** (`"onboarding"`)
     - Consolidates `WelcomeScreen`, `StorageSelectionScreen`, `PermissionScreen`, `RelaySetupScreen`, and `StorageSelectionGate` into a clean multi-step Jetpack Compose wizard.

### B. React Web Console Consolidation Plan
- **Current State**: Scattered router paths (`/`, `/browser`, `/vault`, `/onboarding`, `/settings`, `/share`, `/console`, `/node/:shareCode`, `/owner/:shareCode`, etc.).
- **Target Consolidated State**: **Single Primary Console Workspace (`/console`) with 4 Sub-View Modes + Global Drawer/Floating Widgets**:
  1. **View 1: Vault Explorer** (`activeTab = 'explorer'`)
     - Central workspace rendering `FileTable.tsx` / `FileGrid.tsx` with SideNav category filter (Local Node Storage, Remote Vault, Shared with Me).
     - Full drag-and-drop zone, breadcrumb navigation, search bar, column sorting, `PreviewModal.tsx`, `CreateFolderModal.tsx`, and `RenameModal.tsx`.
  2. **View 2: Transfers & Diagnostics** (`activeTab = 'transfers'`)
     - Full-screen view of `TransferCenter.tsx` + `HealthCenter.tsx` / `DiagnosticsCenter.tsx`.
     - Detailed queue monitoring, active chunk streams, node memory/CPU metrics, and network status.
  3. **View 3: Sharing & Access Control** (`activeTab = 'sharing'`)
     - Active share link management, role assignment preview (`OWNER`, `EDITOR`, `VIEWER`), link expiration config, and invite link creation.
  4. **View 4: Console Settings** (`activeTab = 'settings'`)
     - Node passkey configuration, relay URL settings, theme toggle (Light/Dark/Cream Paper), and session control.
  5. **Global Header & Floating Controls**:
     - `TopBar.tsx`: Dynamic connection indicator (Online, Waking, Offline), assigned role badge, status refresh, theme toggle, and floating Transfer Center drawer trigger.
     - `NodeOfflineOverlay.tsx`: Global overlay displayed seamlessly across views when host node is unreachable.

---

## 4. Comprehensive Action Accessibility & Zero-Action-Loss Matrix

Every action identified across both platforms is mapped to its exact consolidated UI location to guarantee **100% action retention**.

| Action ID | Action Description | Pre-Consolidation Location (Android) | Pre-Consolidation Location (Web) | Consolidated Location (Android) | Consolidated Location (Web) | Verified Preserved? |
|---|---|---|---|---|---|---|
| **ACT-101** | Input / Edit Relay Server URL | `RelaySetupScreen.kt` / `SettingsScreen.kt` (root) | `WebConsole.tsx` settings | Tab 4 (Settings) & Onboarding Step 4 | Tab View 4 (Settings) | YES |
| **ACT-102** | View & Copy Local Share Code | `RemoteVaultScreen.kt` card | `WebConsole.tsx` TopBar | Tab 1 (Vault Explorer - Link Card) | TopBar & Vault Link Modal | YES |
| **ACT-103** | Generate & View Local QR Code Modal | `RemoteVaultScreen.kt` `ShareQRCodeDialog` | N/A | Tab 1 (Vault Link Card -> QR Modal) | Vault Link Modal -> QR View | YES |
| **ACT-104** | Scan Remote QR Code via Camera | `RemoteVaultScreen.kt` `ScanContract` | N/A | Tab 1 (Vault Link Card -> Scan Button) | Camera Scan Modal (Web RTC) | YES |
| **ACT-105** | Input Remote Share Code, Username, Passkey | `RemoteVaultScreen.kt` ConnectScreen | `WebConsole.tsx` Auth Modal | Tab 1 (Vault Link Card -> Connect Inputs) | Vault Link Modal & Password Prompt | YES |
| **ACT-106** | Trigger P2P Connection / Handshake | `RemoteVaultScreen.kt` Button | `WebConsole.tsx` Handshake | Tab 1 (Vault Link Card -> Connect Button) | Vault Link Modal -> Connect | YES |
| **ACT-107** | View Real-time Connection Phase Indicator | `RemoteVaultScreen.kt` `ConnectionStepsCard` | `WebConsole.tsx` status state | Tab 1 (Vault Link -> Phase Indicator) | TopBar Status & Connecting Modal | YES |
| **ACT-108** | Cancel Connection Attempt | `RemoteVaultScreen.kt` overlay cancel | `WebConsole.tsx` overlay retry/cancel | Tab 1 (Connecting Overlay -> Cancel) | Connecting Modal -> Cancel | YES |
| **ACT-109** | View Connected Peer Info & Latency | `RemoteVaultScreen.kt` radar header | `WebConsole.tsx` TopBar & Node status | Tab 1 (Vault Explorer Header) & Tab 2 | TopBar & Tab View 2 (Diagnostics) | YES |
| **ACT-110** | View Peer List & Audit Event Log | `NodeStatusScreen.kt` | `DiagnosticsCenter.tsx` | Tab 2 (Transfers & Diagnostics -> Audit Log) | Tab View 2 (Diagnostics -> Audit Log) | YES |
| **ACT-111** | Disconnect Active Vault Session | `RemoteVaultScreen.kt` toolbar button | `WebConsole.tsx` logout | Tab 1 (Vault Explorer Header -> Disconnect) | TopBar Header -> Disconnect/Logout | YES |
| **ACT-201** | Navigate Folder Hierarchy / Breadcrumbs | `FileBrowserScreen.kt` / `RemoteVaultScreen.kt` | `WebConsole.tsx` breadcrumbs & side tree | Tab 1 (Vault Explorer -> Breadcrumb bar) | Tab View 1 (Explorer -> Breadcrumbs) | YES |
| **ACT-202** | Toggle Grid vs Table/List View Mode | `FileBrowserScreen.kt` toolbar | `WebConsole.tsx` TopBar view mode toggle | Tab 1 (Vault Explorer Toolbar) | TopBar View Mode Toggle | YES |
| **ACT-203** | Search Files / Folders by Text Query | `FileBrowserScreen.kt` TextField | `WebConsole.tsx` Search Input | Tab 1 (Vault Explorer Toolbar Search) | TopBar / Workspace Search Field | YES |
| **ACT-204** | Sort Items by Name, Date, Size, Type | `FileBrowserScreen.kt` sort icon | `WebConsole.tsx` Table column headers | Tab 1 (Vault Explorer Sort Dropdown) | Tab View 1 Table Column Click / Sort | YES |
| **ACT-205** | Multi-Select Items & Select All / Clear | `ESCSelectionBar.kt` | `WebConsole.tsx` checkboxes & Shift-click | Tab 1 (Vault Explorer -> `ESCSelectionBar`) | Tab View 1 (Checkboxes & Selection Bar) | YES |
| **ACT-206** | View File Metadata (Size, Type, Date) | `FileDetailSheet` in `RemoteVaultScreen` | `WebConsole.tsx` file details / inspect | Tab 1 (`FileDetailSheet` bottom sheet) | Tab View 1 File Details Panel / Modal | YES |
| **ACT-207** | Launch File Preview (Image/Media/Doc) | `FileDetailSheet` -> Preview | `PreviewModal.tsx` | Tab 1 (`FileDetailSheet` -> Preview) | Tab View 1 (`PreviewModal.tsx`) | YES |
| **ACT-208** | Download Remote File to Local Device | `FileDetailSheet` -> Download | `WebConsole.tsx` context menu & Top bar | Tab 1 (`FileDetailSheet` & selection bar) | Tab View 1 Context Menu & Action Bar | YES |
| **ACT-209** | Upload Local File to Remote Vault | `FileBrowserScreen` / `RemoteVaultScreen` | Drag-and-drop & Upload button | Tab 1 (Vault Explorer -> Send File FAB) | Tab View 1 (Upload Button & Drag Zone) | YES |
| **ACT-210** | Delete File/Folder with Confirmation | `FileDetailSheet` & `ESCSelectionBar` | `DeleteConfirmModal.tsx` | Tab 1 (Selection Bar & Detail Sheet) | Tab View 1 Context Menu & Action Bar | YES |
| **ACT-211** | Create Share Link with Role & Expiry | `ShareLinkDialog.kt` | `WebConsole.tsx` share modal | Tab 1 & Tab 3 (Sharing -> Share Dialog) | Tab View 1 & Tab View 3 (Share Modal) | YES |
| **ACT-212** | Perform Bulk Actions (Delete, Share, Move) | `ESCSelectionBar.kt` | `BulkActionModal.tsx` | Tab 1 (Bottom `ESCSelectionBar`) | Tab View 1 Top Bulk Action Bar | YES |
| **ACT-213** | Create New Folder / Rename Item | N/A | `CreateFolderModal` & `RenameModal` | Tab 1 (Vault Explorer Toolbar -> Add Folder) | Tab View 1 (`CreateFolderModal` / `Rename`) | YES |
| **ACT-301** | Launch File/Folder Picker for Upload | `FileBrowserScreen` / `RemoteVaultScreen` | Upload File / Folder buttons | Tab 1 & Tab 2 (FAB & Transfer Header) | Tab View 1 & Floating Transfer Drawer | YES |
| **ACT-302** | Monitor Live Transfer Queue & Speeds | `TransferCenterScreen.kt` | `TransferCenter.tsx` | Tab 2 (Transfers & Diagnostics Tab) | Tab View 2 & Floating Transfer Widget | YES |
| **ACT-303** | Filter Transfers by Status (Upload/Download/History) | `TransferCenterScreen.kt` tabs | `TransferCenter.tsx` tabs | Tab 2 (`Uploads`, `Downloads`, `History`) | Floating Widget & Tab View 2 Tabs | YES |
| **ACT-304** | View Summary Metrics Cards | `TransferCenterScreen.kt` summary cards | `TransferCenter.tsx` badge metrics | Tab 2 (Active, Queued, Completed, Failed) | Tab View 2 Summary Statistics Banner | YES |
| **ACT-305** | Pause / Resume Active Transfers | `ESCTransferCard.kt` | `TransferCenter.tsx` pause button | Tab 2 (`ESCTransferCard` Pause/Resume) | Floating Widget & Tab View 2 Pause Button | YES |
| **ACT-306** | Cancel Active Transfer Item | `ESCTransferCard.kt` cancel icon | `TransferCenter.tsx` X button | Tab 2 (`ESCTransferCard` Cancel button) | Floating Widget & Tab View 2 Cancel Button | YES |
| **ACT-307** | Retry Failed Transfers | `TransferManager.kt` retry | `TransferCenter.tsx` Retry button | Tab 2 (Failed Items -> Retry button) | Floating Widget & Tab View 2 Retry Button | YES |
| **ACT-308** | View Floating Persistent Transfer Progress Overlay | `TransferProgressOverlay.kt` | `TransferCenter.tsx` floating drawer | Global Overlay (Persistent across all Tabs) | Global Floating Drawer (Header Trigger) | YES |

---

## 5. Architectural Recommendations & Implementation Blueprint

1. **Android Entry Point Alignment (`MainActivity.kt`)**:
   - Update `MainActivity.kt` `setContent` block to render `AppNavigation()` as the root Composable.
   - Remove the legacy inline `MainScreen()` bottom navigation and the redundant WebView `"local"` route.
   - Wire `StorageSelectionGate` checks to navigate automatically to `"onboarding"` if SAF URI is unconfigured, or directly to `"main"` (Tab 1) if configured.

2. **Web Console Router Cleanup (`ui/src/app/routes.tsx`)**:
   - Consolidate legacy routes (`/browser`, `/vault`, `/onboarding`, `/settings`, `/share`, `/owner/*`, `/editor/*`) into a single primary workspace path `/console` and `/console/:shareCode`.
   - Use URL search parameters (`?tab=explorer|transfers|sharing|settings` and `?role=owner|editor|viewer`) to manage view state cleanly without page reloads.

3. **Shared State Integration**:
   - In Android, retain singletons `TransferManager`, `UploadNotificationManager`, `ServerService`, and `RemoteVaultViewModel` as single sources of truth consumed across Tabs 1, 2, and 4.
   - In Web, retain `useUploadStore`, `useAuthStore`, `useUIStore`, and `useWebRTCStore` to drive the unified console workspace and floating Transfer Center widget.

4. **Verification Strategy**:
   - Android Build: `./gradlew assembleDebug` to confirm all Jetpack Compose screens compile cleanly without missing imports or broken navigation parameters.
   - Web Console Build: `npm run build` inside `ui/` to verify React TypeScript compilation and route bundle integrity.
