# Easy Storage Cloud — Comprehensive Codebase Report

> **Generated for AI Context & Codebase Understanding**
> **Target Audience**: Large Language Models and AI Agents
> **Purpose**: Provide a complete, minute-level understanding of the codebase, architecture, UI/UX design, terminology, and workflows without requiring agentic exploration.

---

## 1. Executive Summary & Main Purpose

**Easy Storage Cloud** (internally referred to as PEER/Start Access) transforms an Android device into a decentralized, self-hosted personal cloud and lightweight NAS node. It allows users to access their phone's storage (or attached USB/SD card storage) from any modern web browser via a secure WebRTC Peer-to-Peer (P2P) connection, falling back to a WebSocket-based relay when P2P negotiation fails.

The primary goal is to keep the user's phone as the absolute **source of truth** for data. Files never touch a central storage server. The public "Relay" is solely for reachability, signaling, and proxying encrypted traffic when firewalls block direct paths. 

Recent terminology updates have shifted the app's language to be consumer-friendly:
- ~~Start Node~~ ➔ **Start Access**
- ~~Node Running~~ ➔ **Ready for Access**
- ~~Node Offline~~ ➔ **Access Unavailable**
- ~~Secure Node~~ ➔ **Protect Access**

---

## 2. Architecture & Technology Stack

The application is built on a **Three-Layer Architecture**:

### A. Android Node (Layer 1)
- **Tech Stack**: Kotlin, Coroutines, Jetpack Compose, Ktor (Embedded HTTP server).
- **Core Role**: Acts as the physical file server. Runs a foreground service on port `8080`.
- **Storage Strategy**: Uses the Android Storage Access Framework (SAF) via `DocumentFile`. This enables scoped, rootless file access to user-approved directories (including external SD cards).
- **Network Strategy**: Connects to the Relay server via WebSocket (`RelayTunnelClient.kt`) to register its presence. Waits for WebRTC DataChannel connections (`WebRTCPeer.kt`).

### B. Relay Server (Layer 2)
- **Tech Stack**: Kotlin, Ktor, Netty, deployed on Render.com.
- **Core Role**: A lightweight signaling broker and fallback proxy. 
- **Mechanism**: Maintains a `ConcurrentHashMap` of connected Android agents and web browsers. It routes SDP Offers, Answers, and ICE candidates between the browser and the phone to establish P2P. If P2P fails, it proxies HTTP requests via Base64-encoded `RelayEnvelope` WebSocket messages.

### C. Web Console / UI (Layer 3)
- **Tech Stack**: React 18, Vite, TypeScript, Tailwind CSS v4, Zustand, Framer Motion, Radix UI.
- **Core Role**: A single-page application (SPA) that acts as the user interface.
- **Dual Deployment**: 
  1. Bundled inside the Android APK (`/assets/web/`) and rendered via `WebView` (using `AndroidDashboard.tsx`).
  2. Served statically by the Relay server for remote browser access (`WebConsole.tsx`).

---

## 3. Minute UI/UX Design Details

The UI is designed to feel highly premium, utilizing a dark-mode, glassmorphic aesthetic with micro-animations.

### Color Palette & Typography
- **Background**: Deep space dark `#0B1220`
- **Cards/Panels**: Slightly elevated dark `#111827`
- **Borders/Separators**: Subtle slate `#1F2937`
- **Text Primary**: Off-white `#E5E7EB`
- **Text Secondary**: Muted slate `#9CA3AF` or `#6B7280`
- **Accents**: 
  - **Blue** (`#2563EB`, `#3B82F6`) — Primary actions, active states.
  - **Green** (`#10B981`, `#059669`) — Success, Online, "Ready for Access".
  - **Purple** (`#A855F7`) — Remote Tunnel links, Sharing.
  - **Red** (`#EF4444`) — Destructive actions (Delete).
  - **Amber/Orange** (`#F59E0B`, `orange-500`) — Disclosures, warnings.
- **Typography**: Relies heavily on `font-sans`, using tracking (`tracking-[0.2em]`) for uppercase subheaders (e.g., `STATUS: ACTIVE`).

### Android Dashboard (`AndroidDashboard.tsx`)
This is the local interface rendered on the phone.
- **Top Card (Access Controller)**: Features a massive, animated Toggle Switch (styled via `node-switch.css`). When toggled, it triggers `androidBridge.toggleNode()`. It displays the active folder name and total/used storage in GB.
- **Disclosures (Mandatory)**: 
  - *Backup Disclosure*: A prominent orange warning box (`bg-orange-500/10`, `border-orange-500/20`) requiring a checkbox ("I understand") before the user can start access. Text explicitly states: *"PEER does not create backup copies of your files. Your files remain on your device."*
- **Connected Storage Card**: Displays a circular SVG progress ring (animated with `framer-motion`, stroke `#2563EB`) showing storage utilization.
- **Remote Tunnel Card**: A toggle to enable/disable public reachability. Shows a pulsing green dot (`animate-pulse bg-[#10B981]`) and the public URL when active.
- **Connected Users Card**: Lists remote peers connecting to the device. Uses colored avatars (Blue, Purple, Green, Amber based on index). Includes an interactive Role dropdown (`viewer`, `contributor`, `manager`, `admin`) styled with Lucide icons (Shield variants).
- **Activity Feed Card**: A real-time scrolling list of file actions (uploaded, deleted, moved) synced via P2P push events.

### Remote Web Console (`WebConsole.tsx`)
This is the interface seen by remote browsers.
- **Layout**: A responsive CSS Grid layout (`console.css`). Desktop features a 3-column split (`Sidebar | File Panel | Preview/Details Panel`) using `react-resizable-panels`.
- **Navigation (Sidebar)**: Contains navigation links (Home, Transfers, Settings) and storage health metrics.
- **File Browser**: 
  - Supports List and Grid views.
  - **Icons**: Employs `lucide-react`. Folders are Blue (`text-[#2563EB]`), Images are Purple (`text-[#A855F7]`), Videos are Amber (`text-[#F59E0B]`), Archives are Indigo (`text-[#6366F1]`).
  - **Drag and Drop**: Entire file lists can handle dragged files/folders. 
- **Transfer Indicator Bar**: A collapsible bottom bar that expands (to `36px` height) during active uploads/downloads, showing a real-time progress strip.
- **Empty States**: Customized `EmptyFolderState` and `EmptySearchState` components with ghost icons and muted text.

---

## 4. Core Workflows & Data Pipelines

### A. WebRTC P2P Transfer (The Happy Path)
1. **Signaling**: Browser connects to the Relay via WebSocket (`/signal/{shareCode}`). Android Node is connected via `/agent/connect`.
2. **Negotiation**: Browser generates an SDP Offer; Relay forwards it to Android; Android replies with an SDP Answer. ICE candidates are exchanged.
3. **Data Channel**: A DTLS-encrypted `RTCDataChannel` is established directly between the browser and the phone.
4. **Custom Transport Hook (`p2pTransport.ts`)**: Monkey-patches standard API requests. Instead of `fetch()`, the frontend calls `transport.fetch()`. Small JSON requests are sent over the data channel.
5. **Chunked Uploads**: 
   - Files are sliced into `5MB` application chunks.
   - P2P transport further breaks these down into `64KB` packets to prevent WebRTC buffer overflows.
   - Protocol header: `[16-byte UUID][1-byte type][4-byte seq][payload]`.

### B. Relay Fallback (The Unhappy Path)
If corporate firewalls or strict NATs block WebRTC:
1. The frontend detects the failure and sets state to `fallback`.
2. `apiFetch` in `WebConsole.tsx` routes HTTP requests to the Relay.
3. The Relay encapsulates the HTTP request into a `RelayEnvelope` (JSON).
4. The envelope is sent via WebSocket to the Android node.
5. The Android node executes the file operation (SAF), Base64-encodes the result, and sends it back in a `RelayEnvelope`.

### C. File Operations (SAF & Ktor)
- **Listing (`GET /api/files`)**: Android node queries `DocumentFile.listFiles()`, maps metadata, and returns JSON.
- **Downloading (`GET /api/download`)**: Supports `HTTP 206 Partial Content` and `Range` requests, crucial for video streaming/scrubbing without loading the whole file into RAM.
- **Uploading (`POST /api/upload_chunk`)**: Android node uses `FileChannel.position()` to seek to the correct byte offset and writes the `5MB` chunk directly to external storage.
- **Folder Uploads**: Uses `/api/folder_manifest` to pre-create directory trees before transferring file chunks to prevent race conditions.

---

## 5. State Management & Hooks

The React UI relies heavily on Zustand stores and custom React hooks to decouple logic from presentation:

- **Stores (`/ui/src/app/stores/`)**:
  - `useUIStore`: Manages active tabs, view modes (list/grid), mobile menu state, and dark/light themes.
  - `useFileStore`: Manages the current directory path, file list, selection state, and sort configurations.
  - `useWebRTCStore`: Tracks the connection state (`connecting`, `connected`, `fallback`, `offline`) and holds references to the `P2PTransport` instance.
  - `useAuthStore`: Manages JWT tokens, RBAC roles (`VIEWER`, `CONTRIBUTOR`, `MANAGER`, `ADMIN`), and login state.

- **Hooks (`/ui/src/app/hooks/`)**:
  - `useWebRTC.ts`: The absolute core of network connectivity. Handles the entire RTCPeerConnection lifecycle, SDP/ICE negotiation, and manages the fallback timeout.
  - `useFileBrowser.ts`: Orchestrates fetching the file list and storage stats. Uses the `apiFetch` abstraction to seamlessly pull data regardless of whether the transport is P2P or Relay.
  - `useFileActions.ts`: Handles imperative actions: Delete, Rename, Create Folder, Bulk Move, and Downloads. Contains the logic for triggering confirmation modals.

- **Android Bridge (`bridge.ts`)**: 
  - An interface defining the `window.Android` object injected by the Android `WebView`.
  - Exposes native capabilities to React: `toggleNode()`, `selectFolder()`, `copyToClipboard()`, `showNotification()`, `changePeerRole()`.
  - Android-side state updates are pushed to React via `window.updateWebState(...)`, which triggers a CustomEvent (`onWebStateUpdate`) caught by `App.tsx`. **Note: The UI does not poll for native state; it reacts to these pushes to prevent race conditions and flapping.**

---

## 6. Known Edge Cases, Race Conditions & Fixes

When interacting with this codebase, AI models should be aware of previously solved structural bugs:

1. **The API Race Condition (400 Errors)**: 
   - *Previous Bug*: `useFilesQuery` and `useStorageStatsQuery` would fire immediately upon UI render, before WebRTC or Auth was fully initialized, resulting in HTTP 400 Bad Request errors.
   - *Fix Implemented*: The UI implements strict `enabled` guards in React Query / fetch logic (`canUseNodeApi`). Requests are blocked until `p2pState` is either `connected` (with `isDataChannelReady`) or `fallback`, OR if it's a local WebView session (`isLocalSession`).

2. **Toggle Flapping ("Start Access" loop)**:
   - *Previous Bug*: The UI was polling `/api/status` while the Android native layer was simultaneously pushing state via `window.updateWebState()`. The conflicting timelines caused the toggle switch to rapidly flip back and forth.
   - *Fix Implemented*: Polling for native node status in the local WebView was disabled. The native Android layer (`MainActivity.kt` and `TransferManager.kt`) is treated as the singular source of truth, pushing updates down to the UI.

3. **Memory Safety on Relay**:
   - *Limitation*: Currently, if WebRTC fails, the fallback proxy serializes file bytes into Base64 JSON envelopes. This buffers files in RAM on the Render relay. While P2P transfers are constant-memory, relay fallback transfers of massive files can cause OOM errors on the free tier. This is a known architectural limitation pending a move to a true byte-streaming proxy.

---

## 7. Summary for AI Agents

When modifying this codebase, you MUST:
1. **Respect the API Abstraction**: Never use `window.fetch` directly for file operations. ALWAYS use `apiFetch` (provided by hooks) or `transport.fetch()`, which seamlessly routes traffic over WebRTC DataChannels or the HTTP Relay based on the network state.
2. **Maintain UI Premium Feel**: Any new components must use the exact Tailwind color palette defined above, incorporate `framer-motion` for entrance/exit animations, and utilize Lucide icons. Do not introduce generic, unstyled HTML elements.
3. **Use the new Terminology**: Never refer to "Node", "Start Node", or "Node Offline" in user-facing strings. Use "Access", "Start Access", and "Access Unavailable".
4. **Android/Web Bridge**: If adding a feature that requires native phone capabilities (e.g., haptics, intents), define it in `bridge.ts`, implement the `@JavascriptInterface` in `MainActivity.kt`, and call it safely from React.

*End of Document*
