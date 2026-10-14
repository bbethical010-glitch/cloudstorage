> **Production Documentation:** Start with [AGENTS.md](AGENTS.md), the [three-tier repair plan](docs/PRODUCTION_REPAIR_PLAN.md), and [current progress / handoff](docs/production/PROGRESS.md). The former one-month launch target is withdrawn. The documentation below reflects verified production source and measured limits for version **1.18**.

|  |
|:--:|
| <h1 id="project-header">Easy Storage Cloud</h1> |
| <em>Your phone. Your cloud. Your data.</em> |
| ![Version](https://img.shields.io/badge/version-v1.18-2563EB?style=for-the-badge) ![Platform](https://img.shields.io/badge/platform-Android-10B981?style=for-the-badge) ![Relay](https://img.shields.io/badge/relay-Render-0EA5E9?style=for-the-badge) ![Web](https://img.shields.io/badge/web-React%20%2B%20Vite-7C3AED?style=for-the-badge) ![Language](https://img.shields.io/badge/language-Kotlin-F97316?style=for-the-badge) ![License](https://img.shields.io/badge/license-MIT-111827?style=for-the-badge) ![Target API](https://img.shields.io/badge/targetSdk-35-success?style=for-the-badge) |
| Easy Storage Cloud transforms an Android device into a private, self-hosted personal storage node and lightweight NAS reachable from any modern browser or peer Android device. The system combines an embedded Kotlin/Ktor server on Android, a high-contrast React + Vite web management console, and a lightweight Kotlin/Ktor relay deployed on Render for signaling, NAT traversal, and memory-bounded fallback streaming when direct connectivity is unavailable. Its primary transport path is browser-to-device file transfer over encrypted WebRTC DataChannels, keeping the phone as the sole authoritative storage host while the relay handles public discovery. |

## Table of Contents
1. [Features & Measured Limits](#features--measured-limits)
2. [Architecture Overview](#architecture-overview)
3. [Tech Stack](#tech-stack)
4. [Project Structure](#project-structure)
5. [Prerequisites](#prerequisites)
6. [Getting Started](#getting-started)
7. [Configuration](#configuration)
8. [Security & Authentication Model](#security--authentication-model)
9. [File Transfer Pipeline & Limits](#file-transfer-pipeline--limits)
10. [Known Limitations](#known-limitations)
11. [License](#license)
12. [Contact and Support](#contact-and-support)

## Features & Measured Limits
### Core Storage & Privacy
| Implemented Capability | Production State & Measured Boundaries |
|:--|:--|
| ✅ Scoped Storage Access | Android Storage Access Framework (`DocumentFile`, `ACTION_OPEN_DOCUMENT_TREE`) without legacy broad storage permissions |
| ✅ Hardware Storage Authority | Physical capacity bounded by device flash memory or attached USB-C / OTG external SSD |
| ✅ Zero-Telemetry Architecture | No third-party ad networks, no analytics trackers, no cloud databases (100% self-hosted) |
| ✅ Client-Side Encrypted Vault | AES-256-GCM encryption with PBKDF2 passkey derivation; **64 MiB container ceiling** |
| ✅ Offline Action Queue | Browser IndexedDB queue for offline folder operations; **25 MiB payload bound** with conflict detection |

### Transfer & Networking
| Implemented Capability | Production State & Measured Boundaries |
|:--|:--|
| ✅ WebRTC P2P DataChannels | Direct browser-to-device data streaming with DTLS/SCTP transport security |
| ✅ Packet Framing & Memory Bounds | Strict **64 KiB WebRTC packet framing** to avoid mobile buffer bloat and Out-Of-Memory exceptions |
| ✅ Streaming Relay Fallback | Memory-bounded binary chunk streaming through relay proxy when direct P2P is blocked by symmetric NAT |
| ✅ Range Requests | Media seeking and resume via standard `HTTP 206 Partial Content` streaming |
| ✅ STUN / TURN Integration | Metered TURN credentials integration for restrictive cellular and enterprise firewalls |

### Web Console & Native Android Host
| Implemented Capability | Production State & Measured Boundaries |
|:--|:--|
| ✅ Unified Design System | High-contrast warm aesthetic (Cream Canvas `#FFFFEB` & Charcoal Ink `#1A1A1A`) with **WCAG AAA** contrast (>16:1) |
| ✅ Reduced-Motion Support | Strict `@media (prefers-reduced-motion: reduce)` disables decorative motion while preserving functional progress indicators |
| ✅ Native Foreground Service | Android `FOREGROUND_SERVICE_DATA_SYNC` with ongoing status notification keeping server active |
| ✅ Cryptographic Node Identity | AndroidKeyStore EC P-256 hardware-backed keypair with SHA-256 challenge-response relay handshake |
| ✅ Role-Based Access Control | Granular **Owner**, **Manager**, **Contributor**, and **Viewer** roles with **24-hour absolute session expiry** |
| ✅ Diagnostic Event Logging | In-memory circular buffer (max 100 entries) with redacted local export via `FileProvider` |

## Architecture Overview
```mermaid
flowchart LR
    B["Browser Web Console<br/>React + Vite"] <-->|"HTTPS / WebSocket"| R["Render Relay Server<br/>Kotlin + Ktor"]
    A["Android Node<br/>Foreground Service + Embedded Ktor"] <-->|"WebSocket signaling / relay proxy"| R
    B <-.->|"WebRTC P2P DataChannel<br/>direct file data"| A
```

Easy Storage Cloud is built as a three-layer system. The Android phone is the storage authority, the relay makes that phone reachable over the public internet, and the web console provides a browser-native control plane. In normal operation the browser and phone negotiate a direct WebRTC channel, so file bytes can bypass the relay entirely. When that is not possible, the relay proxies `/api/*` requests over a persistent WebSocket tunnel to the phone.

### Layer 1 — Android Node (Kotlin + Ktor)
The Android application runs an embedded Ktor server inside `ServerService.kt` as a foreground service on port `8080`. It owns file listing, chunk upload handling, download streaming with range support, storage statistics, folder manifest pre-creation, folder finalization, and transfer status reporting. All filesystem access goes through Android's Storage Access Framework and `DocumentFile`, which means the node can operate against user-approved storage roots on stock Android devices without root access. When the node starts, it also opens a WebSocket tunnel to the relay and registers the current `shareCode` so remote browsers can find it.

### Layer 2 — Relay Server (Kotlin + Ktor on Render)
The relay serves as a signaling broker, public discovery gateway, and HTTP fallback streaming proxy. Its primary role is WebRTC negotiation: brokering SDP offers, answers, and ICE candidates between the browser and the Android node. When P2P connectivity succeeds, the relay carries zero file bytes. When direct P2P is blocked by restrictive NAT or cellular firewalls, the relay proxies requests via binary chunking (`shouldStream` / `forwardStreamingEnvelope`), preventing memory buffering and Out-Of-Memory exceptions. The relay maintains an active session registry, manages STUN/TURN allocations, and runs a keep-alive ping loop to prevent idle timeouts.

### Layer 3 — Web Console (React + Vite)
The web console is a React SPA used in two places: it is bundled into the Android app for the in-app WebView experience, and it is also published as static assets from the relay so any browser can open the remote console. Routing is hash-based through `createHashRouter`, which avoids server-side rewrite complexity on the relay. The `useWebRTC` hook manages signaling, offer/answer exchange, ICE candidate handling, DataChannel lifecycle, and fallback transitions. File operations are presented to the UI through a unified client-side access layer composed of `useWebRTC`, `P2PTransport`, and shared request helpers inside `WebConsole.tsx`, so the console can talk either directly to the Android node or through the relay with the same user flow.

## Tech Stack
| Layer | Technology | Purpose |
|:--|:--|:--|
| Android app | Kotlin | Native application logic and embedded server host |
| Android app | Ktor | Embedded HTTP server for file APIs on the phone |
| Android app | Android SAF / `DocumentFile` | Rootless scoped storage access |
| Android app | Jetpack Compose | Native Android UI shell and overlays |
| Android app | Coroutines | Async background work and server tasks |
| Android app | StateFlow | Live transfer and tunnel state propagation |
| Android app | OkHttp WebSocket | Persistent relay tunnel client |
| Relay server | Kotlin | Server implementation language |
| Relay server | Ktor + Netty | HTTP routing, WebSockets, static hosting |
| Relay server | WebSocket | Signaling and fallback proxy transport |
| Relay server | `ConcurrentHashMap` | Connected node and browser session registry |
| Relay server | Render | Public cloud hosting for the relay |
| Web console | React 18 | SPA component model |
| Web console | Vite | Frontend build and dev tooling |
| Web console | TypeScript | Typed browser-side application code |
| Web console | React Router | Hash-based routing for remote and in-app console flows |
| Web console | Framer Motion / `motion` | Animations and UI transitions |
| Web console | Lucide Icons | File, status, and navigation iconography |
| Web console | Sonner | Toast notifications |
| Web console | WebRTC API | P2P data channel connectivity |
| Build tooling | Gradle | Android and relay builds |
| Build tooling | npm + Vite | Web console dependency management and bundling |

## Project Structure
```text
easy-storage-cloud/
├── README.md                                     # Primary project documentation
├── build.gradle.kts                              # Root Gradle build for the native Android + relay modules
├── settings.gradle.kts                           # Root Gradle settings
├── package.json                                  # Root scripts, including UI-to-Android asset sync
├── package-lock.json                             # Root npm lockfile
├── render.yaml                                   # Render deployment blueprint for the relay
├── docs/                                         # Architecture, deployment, and app-link notes
│   ├── DESIGN.md                                 # Detailed system design document
│   ├── relay-architecture.md                     # Relay rationale and deployment shape
│   ├── relay-runbook.md                          # Local relay runbook
│   ├── public-deployment-render.md               # Render deployment guide
│   └── app-links-setup.md                        # Android deep-link configuration notes
├── app/                                          # Primary Android node application module
│   ├── build.gradle.kts                          # Android app build, Ktor, WebRTC, and BuildConfig setup
│   └── src/
│       ├── debug/
│       │   ├── AndroidManifest.xml               # Debug manifest overlays
│       │   └── java/com/pratham/cloudstorage/
│       │       ├── DebugCommandReceiver.kt       # Debug-only broadcast hooks
│       │       └── DebugStartActivity.kt         # Debug start activity
│       └── main/
│           ├── AndroidManifest.xml               # App manifest and service declarations
│           ├── assets/web/                       # Built React console bundled into the APK
│           │   ├── index.html                    # App-served web console entrypoint
│           │   ├── favicon.svg                   # Console favicon
│           │   └── assets/                       # Generated JS/CSS bundles copied from `ui/dist`
│           ├── java/com/pratham/cloudstorage/
│           │   ├── MainActivity.kt               # Compose shell, WebView bridge, node lifecycle
│           │   ├── ServerService.kt              # Embedded Ktor server and Android node API
│           │   ├── RelayTunnelClient.kt          # Relay WebSocket tunnel client
│           │   ├── WebRTCPeer.kt                 # Android-side WebRTC responder and DataChannel handler
│           │   ├── TransferManager.kt            # Aggregate transfer state for native overlays
│           │   ├── TransferRegistry.kt           # Chunk-upload registry for HTTP uploads
│           │   ├── ServerUtils.kt                # URL, share-code, and networking helpers
│           │   └── ui/theme/
│           │       ├── Color.kt                  # Compose color palette
│           │       ├── Theme.kt                  # Compose theme wiring
│           │       └── Type.kt                   # Compose typography setup
│           └── res/                              # Android resources, icons, and themes
├── relay/                                        # Public relay and signaling service
│   ├── build.gradle.kts                          # Relay Gradle build
│   ├── Dockerfile                                # Container image used by Render
│   ├── settings.gradle.kts                       # Standalone relay Gradle settings
│   └── src/main/
│       ├── kotlin/com/pratham/cloudstorage/relay/
│       │   └── RelayServer.kt                    # Relay routing, signaling registry, proxy logic
│       └── resources/
│           ├── static/                           # Static assets served by the relay
│           │   ├── index.html                    # Published web console shell
│           │   ├── favicon.svg                   # Relay-served favicon
│           │   └── assets/                       # Bundled JS/CSS
│           └── web/                              # Alternate packaged frontend assets
├── ui/                                           # React + Vite web console source
│   ├── package.json                              # Frontend scripts and dependencies
│   ├── package-lock.json                         # Frontend lockfile
│   ├── vite.config.ts                            # Vite configuration
│   ├── index.html                                # Frontend HTML template
│   ├── public/
│   │   └── favicon.svg                           # Public favicon
│   └── src/
│       ├── app/
│       │   ├── App.tsx                           # Root app bootstrap and state bridge
│       │   ├── bridge.ts                         # `window.Android` interface bindings
│       │   ├── routes.ts                         # Hash router configuration
│       │   ├── hooks/
│       │   │   ├── useWebRTC.ts                  # Browser-side WebRTC lifecycle hook
│       │   │   └── p2pTransport.ts               # DataChannel request/response transport
│       │   └── components/
│       │       ├── Root.tsx                      # Router outlet
│       │       ├── LoadingScreen.tsx             # Boot/loading screen
│       │       ├── TransferIndicatorBar.tsx      # Remote transfer progress banner
│       │       ├── TransfersPage.tsx             # Full transfer list view
│       │       ├── android/
│       │       │   ├── AndroidDashboard.tsx      # In-app dashboard
│       │       │   ├── AndroidBrowser.tsx        # In-app file browser
│       │       │   ├── AndroidOnboarding.tsx     # Android onboarding flow
│       │       │   ├── AndroidSettings.tsx       # Mobile settings screen
│       │       │   ├── FileDetails.tsx           # Android file detail sheet
│       │       │   ├── ShareLinkScreen.tsx       # Invite/share screen
│       │       │   ├── ShareQRDialog.tsx         # QR sharing dialog
│       │       │   └── WelcomeScreen.tsx         # First-run welcome screen
│       │       ├── web/
│       │       │   ├── WebConsole.tsx            # Desktop/tablet remote web console
│       │       │   ├── PreviewModal.tsx          # File preview modal
│       │       │   ├── PreviewManager.ts         # Preview capability helpers
│       │       │   ├── animated-folder.css       # Folder animation styles
│       │       │   └── node-skeleton.css         # Skeleton loading styles
│       │       ├── figma/
│       │       │   └── ImageWithFallback.tsx     # Utility image component
│       │       └── ui/                           # Shared shadcn/Radix UI primitives
│       ├── styles/                               # Global CSS theme and console styles
│       └── imports/pasted_text/                  # Design references imported during UI iteration
├── android/                                      # Capacitor-generated Android wrapper and resources
│   ├── app/                                      # Capacitor Android app shell
│   ├── build.gradle                              # Capacitor Android build
│   ├── settings.gradle                           # Capacitor Android settings
│   └── variables.gradle                          # Capacitor Android variables
├── ios/                                          # Capacitor iOS wrapper and plugin scaffolding
├── github-pages/                                 # Static pages for join/share flows
└── stitch-designs/                               # Design exploration HTML and exported mockups
```

## Prerequisites
Before setting up the project, make sure the following are in place:

- Android device running Android `8.0+` (`API 26+`) with enough free storage for the data you intend to expose.
- USB debugging enabled if you plan to build and install directly from Android Studio.
- Android Studio Hedgehog or newer, or IntelliJ IDEA for the relay module.
- JDK `17+` available for modern Gradle and relay builds.
- Node.js `18+` and npm `9+`.
- Kotlin `1.9+` toolchain support.
- A Render account if you want a public relay deployment.
- Basic familiarity with Kotlin, React, Gradle, and command-line builds.

## Getting Started
### 6.1 Clone the Repository
```bash
git clone https://github.com/bbethical010-glitch/cloudstorage.git
cd cloudstorage
```

### 6.2 Set Up the Relay Server
1. Open the repository root in Android Studio or IntelliJ IDEA.
2. Verify the relay starts locally:

```bash
./gradlew :relay:run
```

3. Confirm the local health endpoint responds:

```bash
curl http://127.0.0.1:8787/health
```

4. For public deployment, use the included Dockerfile with Render:
   - Connect the repository in Render as a Web Service.
   - Use the environment-driven Docker build or `./gradlew :relay:installDist`.
   - Set environment variables if using custom TURN servers (`METERED_APP_NAME`, `METERED_API_KEY`).

### 6.3 Set Up the Android App
1. Create or update `local.properties` with your relay endpoint and App Link host:

```properties
RELAY_BASE_URL=https://easy-storage-relay.onrender.com
APP_LINK_HOST=bbethical010-glitch.github.io
```

2. Install dependencies and build embedded web console assets:

```bash
npm --prefix ui ci
npm --prefix ui run build:embedded
```

3. Build and install the Android application:

```bash
./gradlew :app:assembleDebug
./gradlew :app:installDebug
```

4. First-Run Onboarding on Device:
   - Launch Easy Storage Cloud on your Android phone.
   - Set a strong local owner password (hashed locally using PBKDF2 with 120,000 iterations).
   - Grant the notification permission if prompted (required on Android 13+ for the foreground service status banner).
   - Tap "Select Storage Directory" and choose your desired folder or attached USB drive via the system Storage Access Framework (SAF) picker.
   - Tap "Start Node" to initiate the embedded Ktor server and establish the secure relay tunnel.

### 6.4 Access the Web Console
1. Open your relay URL (e.g. `https://easy-storage-relay.onrender.com`) in any modern browser.
2. Enter the 6-character node Share Code displayed on your Android dashboard.
3. Authenticate with your owner credentials or redeem an invitation code created by the owner.
4. Direct WebRTC P2P DataChannels will negotiate automatically; if direct connectivity is restricted by firewalls, memory-bounded relay streaming fallback activates transparently.

## Configuration
| Setting | Where It Is Set | Default | What It Controls | If It Is Wrong |
|:--|:--|:--|:--|:--|
| `RELAY_BASE_URL` | `local.properties`, Android `BuildConfig`, Android settings screen, `SharedPreferences` key `relay_base_url` | `https://easy-storage-relay.onrender.com` | Public base URL used to reach the relay, build invite links, and open the agent WebSocket | Remote access, signaling, and relay fallback fail |
| Agent WebSocket path | Derived in `RelayTunnelClient.toWebSocketUrl()` | `/agent/connect?shareCode=<SHARE_CODE>` | Android node registration and fallback tunnel connection | The phone cannot register with the relay |
| Browser signaling path | Derived in `useWebRTC.ts` | `/signal/{shareCode}` | Browser-side WebRTC signaling socket | P2P negotiation never starts |
| Android node HTTP port | Kotlin constant `DEFAULT_PORT` in `ServerUtils.kt` | `8080` | Local Ktor server bind port | WebView, local API access, and relay forwarding break |
| HTTP upload chunk size | React constants in `WebConsole.tsx` and `AndroidBrowser.tsx`; Kotlin mirror in `ServerService.kt` | `5 * 1024 * 1024` bytes | Application-level upload slicing for large files | Upload offsets, progress math, and chunk finalization become inconsistent |
| P2P packet chunk size | `CHUNK_SIZE` in `p2pTransport.ts` and `WebRTCPeer.kt` | `64 * 1024` bytes | DataChannel packet size used during P2P transfers | Large transfers may become unstable or memory-heavy |
| WebRTC stage timeouts | `useWebRTC.ts` | `3s` offer, `5s` ICE, `6s` DataChannel open | Browser fallback policy from P2P to relay | Slow peers may fall back too early, or failures may hang too long |
| Relay WebSocket timeout | `RelayServer.kt` Ktor WebSocket config | `60s` | Server-side WebSocket timeout window | Idle sessions may disconnect unexpectedly |
| Ping interval | Explicit agent ping loop in `RelayServer.kt` plus Ktor ping periods | `25s` explicit agent ping, `20s` relay WS ping period, `15s` Android OkHttp ping | Keeps Render and long-lived sockets active | Connections can be dropped during inactivity windows |
| SAF storage root URI | Android `SharedPreferences` key `selected_uri` | No default until user chooses a folder | Filesystem root exposed by the node | File APIs return not found or storage unavailable |
| Node ID / share code generation | `generateShareCode()` in `ServerUtils.kt`, persisted as `share_code` | Random uppercase 10-character code | Public node identifier used by browsers and the relay | Browser sessions cannot target the correct node |
| Render service port | Environment variable `PORT` | `8787` locally, Render-assigned in production | Relay bind port | Relay health checks and service boot fail |

## API Reference
The node API below reflects the current beta code in `ServerService.kt`. Where the implementation differs from an idealized public contract, that difference is called out explicitly so this README stays accurate.

### GET /api/files
Lists directory contents beneath the selected SAF root. The current beta response includes `id`, `name`, `path`, `isDirectory`, `size`, and `lastModified`; MIME type is inferred client-side today rather than returned inline.

| Parameter | Type | Required | Default | Notes |
|:--|:--|:--:|:--|:--|
| `path` | string | No | root | Relative directory path beneath the chosen storage root |
| `limit` | integer | No | `1000` | Maximum number of entries to return |
| `offset` | integer | No | `0` | Pagination offset |

```json
[
  {
    "id": "content://com.android.externalstorage.documents/tree/primary%3ADocuments/document/primary%3ADocuments%2FMovies",
    "name": "Movies",
    "path": "Movies",
    "isDirectory": true,
    "size": 0,
    "lastModified": 1712312345678
  },
  {
    "id": "content://com.android.externalstorage.documents/tree/primary%3ADocuments/document/primary%3ADocuments%2Fnotes.txt",
    "name": "notes.txt",
    "path": "notes.txt",
    "isDirectory": false,
    "size": 4096,
    "lastModified": 1712312350000
  }
]
```

### GET /api/storage
Returns storage statistics for the currently selected SAF volume. The server first tries `StorageStatsManager` and falls back to `StorageManager` / `StatFs` when necessary.

| Parameter | Type | Required | Default | Notes |
|:--|:--|:--:|:--|:--|
| None | — | — | — | Authenticated route |

```json
{
  "total": 512110190592,
  "free": 287145820160,
  "used": 224964370432,
  "totalBytes": 512110190592,
  "freeBytes": 287145820160,
  "usedBytes": 224964370432,
  "healthPercent": 43,
  "totalFormatted": "476.9 GB",
  "freeFormatted": "267.4 GB",
  "usedFormatted": "209.5 GB",
  "mountPoint": "Documents",
  "isReady": true
}
```

### GET /api/status
Returns a minimal node health response from the embedded Ktor server. In the current beta, node identity and richer runtime metadata come from the Android app state rather than this endpoint itself.

| Parameter | Type | Required | Default | Notes |
|:--|:--|:--:|:--|:--|
| None | — | — | — | Lightweight readiness check |

```json
{
  "status": "online"
}
```

### GET /api/transfer_status
Returns the active transfer list used by the browser-side transfer indicator and transfer page. Depending on the path used, the response may be backed by `TransferManager` or `TransferRegistry`, but the shape is intentionally consistent.

| Parameter | Type | Required | Default | Notes |
|:--|:--|:--:|:--|:--|
| None | — | — | — | Relay callers should also provide `X-Node-Id` or `?nodeId=` |

```json
[
  {
    "transferId": "notes_txt_10485760",
    "fileName": "notes.txt",
    "totalBytes": 10485760,
    "bytesWritten": 5242880,
    "progressPercent": 50,
    "speedBytesPerSecond": 3145728,
    "isComplete": false,
    "isFailed": false,
    "isActive": true,
    "startedAt": 1712312400000,
    "errorMessage": null
  }
]
```

### POST /api/upload_chunk
Uploads one application-level chunk of a file. The browser sends raw bytes in the request body and uses query parameters to describe chunk position and optional folder-relative placement.

| Parameter | Type | Required | Default | Notes |
|:--|:--|:--:|:--|:--|
| `path` | string | No | root | Destination directory |
| `filename` | string | Yes | — | Final file name for single-file uploads |
| `chunkIndex` | integer | Yes | `0` | Zero-based chunk index |
| `totalChunks` | integer | Yes | `1` | Total chunk count |
| `totalSize` | integer | Yes | `0` | Original file size in bytes |
| `relativePath` | string | No | none | Folder-relative file path for directory uploads |

```json
{
  "success": true
}
```

Current beta note: the response is intentionally compact and does not yet echo `bytesWritten` or `chunkIndex`; those values are derived on the client and inside `TransferRegistry`.

### POST /api/upload_complete
Finalizes a chunked upload. In the current beta this is an idempotent verification endpoint and always returns a compact success envelope when the request is accepted.

| Parameter | Type | Required | Default | Notes |
|:--|:--|:--:|:--|:--|
| `path` | string | No | root | Destination directory |
| `filename` | string | Yes | — | Uploaded file name |

```json
{
  "success": true
}
```

### POST /api/folder_manifest
Pre-creates the directory tree for a folder upload before file chunks arrive. This prevents interleaving directory creation with later chunk writes.

| Parameter | Type | Required | Default | Notes |
|:--|:--|:--:|:--|:--|
| `path` | string | No | root | Base destination directory |
| Request body | JSON array | Yes | — | Objects with at least `relativePath` and `size`; extra fields are ignored safely |

```json
{
  "success": true,
  "data": {
    "directoriesCreated": 4
  }
}
```

### POST /api/folder_complete
Scans the uploaded folder after all chunks finish, counts files, totals bytes, and returns the relative paths that now exist on the node.

| Parameter | Type | Required | Default | Notes |
|:--|:--|:--:|:--|:--|
| `path` | string | No | root | Parent destination directory |
| `folder` | string | Yes | — | Root folder name for the uploaded tree |

```json
{
  "success": true,
  "data": {
    "totalFileCount": 12,
    "totalBytes": 73400320,
    "paths": [
      "vacation/day1/photo-1.jpg",
      "vacation/day1/photo-2.jpg",
      "vacation/day2/video.mp4"
    ]
  }
}
```

### POST /api/mkdir
Logical directory-creation operation. The current beta implementation uses `POST /api/folder` with form parameters rather than a dedicated `/api/mkdir` JSON endpoint.

| Parameter | Type | Required | Default | Notes |
|:--|:--|:--:|:--|:--|
| `path` | string | No | root | Parent directory |
| `name` | string | Yes | — | New directory name |

```json
"Created"
```

### DELETE /api/delete
Logical delete operation. The current beta implementation uses `POST /api/delete` and performs a soft delete by moving files into `.Trash` when possible.

| Parameter | Type | Required | Default | Notes |
|:--|:--|:--:|:--|:--|
| `path` | string | No | root | Parent directory |
| `name` | string | Yes | — | File or folder name to delete |

```json
null
```

Current beta note: a successful delete typically returns `HTTP 200` with an empty body rather than a JSON `{ "success": true }` payload.

### Additional Beta Endpoints Present in the Codebase
| Method | Path | Purpose |
|:--|:--|:--|
| `GET` | `/api/download` | Stream a single file, including `Range` support |
| `GET` | `/api/download_folder` | Zip and stream a folder |
| `GET` | `/api/download_bulk` | Zip and stream multiple selected items |
| `GET` | `/api/trash` | List `.Trash` contents |
| `POST` | `/api/folder` | Create a directory |
| `POST` | `/api/rename` | Rename a file or directory |
| `POST` | `/api/bulk_action` | Bulk delete or move operations |
| `GET` | `/api/auth/status` | Check whether a local account exists |
| `POST` | `/api/auth/signup` | Create a device-local account and token |
| `POST` | `/api/auth/login` | Authenticate and mint an active token |
| `POST` | `/api/auth/logout` | Clear the active token |

## File Transfer Pipeline
Easy Storage Cloud uses two transfer paths that share the same user-facing flow but differ in transport. The browser always starts from the web console, computes whether a direct P2P channel is available, and then sends the same logical operation through either WebRTC or HTTP/relay fallback. The Android node remains the writer and reader of record in both modes.

For uploads, the browser begins with the file picker or drag-and-drop flow in `WebConsole.tsx`. Folder uploads first build a manifest from `webkitRelativePath` values and send that manifest to `/api/folder_manifest` so the server can pre-create directories before any file bytes arrive. Each file is then sliced with `File.slice()` into `5 MB` chunks, and the client posts those chunks sequentially to `/api/upload_chunk` with query parameters describing `filename`, `chunkIndex`, `totalChunks`, `totalSize`, `path`, and optional `relativePath`. In direct P2P mode, `P2PTransport` further packetizes the chunk into `64 KB` DataChannel messages; in relay or direct HTTP mode, the chunk is sent as raw `application/octet-stream`.

On Android, `ServerService.kt` opens the target SAF document via a file descriptor, uses a synchronized lock per URI, seeks to the correct byte offset with `FileChannel.position()`, and writes the chunk directly to the destination file. The current beta registry updates at the application chunk boundary rather than after every `8 KB` write: `TransferRegistry.onChunkWritten()` receives the cumulative bytes after each committed `5 MB` chunk, which is enough for smooth UI progress without hammering the main thread. Once the last chunk lands, the browser calls `/api/upload_complete`, and folder uploads optionally finish with `/api/folder_complete` to enumerate the uploaded tree for reporting.

Downloads reverse that flow. The browser requests a file through `/api/download`, and the Android node opens a SAF input stream from the underlying document. If the request contains a `Range` header, the node calculates the byte window, sets `Content-Range`, `Accept-Ranges`, and `Content-Length`, then streams the partial content back with `HTTP 206 Partial Content`. The download loop uses an `8192` byte buffer on Android so range responses can be served incrementally without reading the whole file into RAM.

The resulting memory profile is favorable on the phone and in the P2P path: uploads are bounded by the `5 MB` chunk size, P2P packets are bounded by `64 KB`, and range downloads stream from SAF in `8 KB` buffers. The current beta relay fallback is the one important exception: because fallback proxy envelopes are Base64-buffered today, the relay path is not yet truly constant-memory for arbitrarily large file bodies. That limitation is already called out in the roadmap and known-issues sections because it is one of the highest-value hardening items for post-beta work.

## Real-Time Transfer Indicator
There are two related transfer-state systems in the repo. `TransferRegistry` is a pure Kotlin singleton dedicated to chunked HTTP uploads handled by `ServerService.kt`. It has no Android framework dependencies, which makes it safe to update from server threads and easy to expose through `/api/transfer_status`. Separately, `TransferManager` aggregates live WebRTC upload and download progress and publishes a `MutableStateFlow` consumed directly by `MainActivity.kt` through `collectAsState()`.

That split gives the project a clean propagation path. Ktor handlers and WebRTC workers emit progress from background threads, the registries normalize the transfer state, and the UI consumes the state through the most appropriate surface: Compose collects native `StateFlow`, while the browser-side `TransferIndicatorBar` polls `/api/transfer_status` and renders the same logical data remotely. This is why the in-app Android overlay and the remote web console can both reflect live transfer progress without duplicating write-path logic.

Visually, the `TransferIndicatorBar` is designed as a compact status rail rather than a modal blocker. When idle it collapses to `0px` height. When active it expands to `36px`, slides into view with an animated height transition, shows filename, speed, and percentage, and paints a thin progress strip across the bottom edge. On completion it flashes green, then collapses once the finished transfer has been cleaned up by the registry. In the current beta, `TransferRegistry` removes completed uploads after `3` seconds and failed uploads after `5` seconds, while the web banner itself shows only a brief completion flash before hiding again.

## Known Issues and Limitations
| Issue | Status | Detail |
|:--|:--|:--|
| Filenames with spaces are sanitized to underscores | Known, being addressed | `sanitizeFilename()` currently replaces spaces with `_` to keep SAF writes predictable across devices |
| Render free tier cold starts can delay first connection | Known | Initial relay availability can lag by roughly `10-30` seconds after idle sleep; client retry logic is the current workaround |
| WebRTC P2P can fail behind strict NAT or corporate firewalls | Known | Relay fallback handles these cases, but direct throughput is reduced |
| Video preview depends on complete preview/range UX work | In progress | Range support exists on the node, but polished preview UX is still under active implementation |
| Three-column console layout is desktop-first | Known | The richest console experience assumes roughly `900px+` of horizontal space; responsive simplification is improving but not final |
| Relay fallback still buffers bodies in memory | Known | The current Base64 envelope design works, but it is not the final streamed proxy architecture |

## Security & Authentication Model
- **Local Owner Authority**: Initial setup establishes on-device owner credentials hashed via PBKDF2 with 120,000 iterations and salt, stored in app-private storage.
- **Hardware Node Identity**: Each node generates an EC P-256 keypair inside the hardware-backed `AndroidKeyStore`. The public key SHA-256 hash forms the node identity used for relay authentication.
- **Role-Based Access Control (RBAC)**: Supports granular role invitations (`Owner`, `Manager`, `Contributor`, `Viewer`) with configurable expiration (1 to 168 hours) or single-use redemption.
- **Ephemeral Sessions**: Active authenticated sessions receive an ephemeral token valid for an absolute **24 hours**, automatically revoked upon owner password change, profile deletion, or manual reset.
- **Client-Side Vault**: Files inside `.VaultCryptoSettings` are encrypted client-side via **AES-256-GCM** with PBKDF2 passkey derivation; keys are held in volatile client memory only and never sent over the wire.
- **Transport Security**: WebRTC DataChannels use mandatory DTLS/SCTP encryption. Fallback relay tunnels enforce HTTPS/WSS encryption.
- **Filesystem Confinement**: All SAF access is strictly validated against directory traversal attacks (`..`, `./`, or invalid encoded sequences) before file descriptors are opened.

## Performance & Operating Envelope
| Metric | Measured Operating Bound | Technical Notes |
|:--|:--|:--|
| **WebRTC Packet Framing** | 64 KiB chunks | Keeps DataChannel buffer stable; prevents mobile Out-Of-Memory exceptions |
| **Encrypted Vault Container** | 64 MiB maximum | Memory-bounded client-side Web Crypto AES-256-GCM decryption |
| **Offline Action Queue** | 25 MiB maximum | IndexedDB mutation payload ceiling with conflict detection |
| **Relay Inline Ceiling** | 5 MiB JSON payload | Larger transfers stream via binary chunks (`forwardStreamingEnvelope`) |
| **Directory Listing Latency** | < 200 ms for 1,000 items | Paged via SAF query parameters |
| **Relay Connection Stability** | 25s ping loop | Keeps Render WebSockets active during inactivity intervals |

## License
MIT License

Copyright (c) 2026 Pratham Pandey

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## Acknowledgements
- Ktor for lightweight embedded Android node hosting and public relay routing.
- Android Storage Access Framework for enabling scoped, rootless filesystem access on stock devices.
- WebRTC for enabling high-throughput direct browser-to-device transport.
- React and Vite for the responsive web management console.

## Contact and Support
- GitHub repository: [https://github.com/bbethical010-glitch/cloudstorage](https://github.com/bbethical010-glitch/cloudstorage)
- Issues & Bug Reports: [https://github.com/bbethical010-glitch/cloudstorage/issues](https://github.com/bbethical010-glitch/cloudstorage/issues)
- Coordinated Vulnerability Disclosure: see [support page](github-pages/support/index.html) or open a private security advisory on GitHub.
- Project author: Pratham Pandey.
