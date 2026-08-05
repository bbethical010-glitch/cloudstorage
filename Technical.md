# Easy Storage Cloud — Technical Reference

## Architecture Overview

Easy Storage Cloud is a three-tier decentralized cloud storage system. The system shifts the heavy lifting of storage to edge devices (Android phones) and provides a frictionless web-based interface for remote access, mediated by a lightweight relay server when direct P2P connections are unavailable.

```mermaid
graph TD
    subgraph Layer 3: Web Console
        W[React SPA]
    end

    subgraph Layer 2: Relay Server
        R[Ktor WebSocket/HTTP Relay]
    end

    subgraph Layer 1: Android Node
        A[Android Device + Embedded Ktor]
        S[Storage Access Framework]
    end

    W <-->|WebRTC DataChannel (Direct P2P File Transfer)| A
    W <-->|WebSocket (Signaling)| R
    R <-->|WebSocket (Signaling)| A
    W <-->|HTTP Binary Envelope (Fallback)| R
    R <-->|HTTP Binary Envelope (Fallback)| A
    A <-->|I/O| S
```

The system prefers establishing a direct WebRTC DataChannel between the Browser (Layer 3) and the Android Node (Layer 1). The Relay Server (Layer 2) is used strictly for SDP/ICE signaling. If a direct WebRTC connection cannot be established due to symmetric NATs or strict firewalls, the system falls back to proxying HTTP traffic through the Relay Server using encrypted binary streaming envelopes.

## Layer 1 — Android Node

The Android application acts as the backend server. It is built natively using Kotlin and runs an embedded Ktor HTTP server.

*   **Ktor Configuration**: The Ktor engine runs on a dynamically assigned port, bound strictly to the `127.0.0.1` (localhost) interface to prevent local network exposure. The CORS policy is configured with a strict whitelist containing exactly `https://easy-storage-relay.onrender.com`, `https://appassets.androidplatform.net`, and `http://127.0.0.1`.
*   **Storage Access Framework (SAF)**: File operations bypass the legacy `java.io.File` API and instead utilize Android's `DocumentFile` API. This allows rootless file access to external SD cards and USB OTG drives. Path resolution logic maps Unix-style paths (e.g., `/Photos/Vacation`) to nested SAF URIs through iterative document tree traversal.
*   **Foreground Service**: To prevent Android's aggressive battery optimization from killing the server, the Node runs inside a Foreground Service with a persistent notification. It holds a partial `WakeLock` to keep the CPU awake during screen-off operations, uses `START_STICKY` for automatic restarts, and utilizes a `BootReceiver` to automatically initialize the service when the device reboots.
*   **Authentication System**: The Node is secured by a master password hashed using PBKDF2 with 210,000 iterations and a 32-byte salt generated via `SecureRandom`. Session tokens are 32-byte secure random strings stored in memory via a `ConcurrentHashMap`, with a strict 24-hour expiry mechanism enforced per request.
*   **Role-Based Access Control (RBAC)**: The system implements four distinct `VaultRole` tiers: `ADMIN`, `EDITOR`, `VIEWER`, and `GUEST`. Access control is centralized in a Ktor interceptor which maps incoming request paths and HTTP methods to specific `VaultPermission` enums (e.g., `BROWSE`, `DOWNLOAD`, `UPLOAD`, `DELETE`).
*   **Upload Pipeline**: For maximum throughput, uploads operate on a `START`/`DATA`/`END`/`ACK` protocol. Large files are chunked into 1MB segments. For folder uploads, the system utilizes TAR archive streaming to preserve directory structures without overwhelming the filesystem with individual file creation calls. WebRTC backpressure is managed by explicitly monitoring the `bufferedAmount` to prevent memory exhaustion on the sending client.

## Layer 2 — Relay Server

The Relay Server is a lightweight Ktor application deployed on Render.com, responsible for connecting browsers to nodes traversing NAT boundaries.

*   **WebSocket Signaling**: Browsers and Nodes maintain persistent WebSocket connections to the relay. When a browser wishes to connect to a node, the relay routes WebRTC SDP Offers, Answers, and ICE Candidates between the two peers utilizing a `ConcurrentHashMap` of registered node sessions.
*   **Binary Streaming Relay**: When WebRTC fails, the Relay proxies standard HTTP requests. To avoid `OutOfMemory` exceptions and `500` errors related to frame size limits, it utilizes `forwardStreamingEnvelope`—a binary chunking system that pipes data directly through the connection without buffering the entire payload into memory as Base64 JSON.
*   **TURN Credentials**: The Relay integrates with Metered.ca. A dedicated endpoint securely fetches ephemerally generated STUN/TURN credentials utilizing API keys stored in environment variables. 
*   **Error Handling**: The application utilizes Ktor's `StatusPages` to intercept unhandled exceptions and format them as standard JSON error responses, preventing application crashes on malformed binary envelopes.

## Layer 3 — Web Console

The Web Console is a modern React SPA utilizing Vite, Tailwind CSS (v4 Liquid Glass tokens), and Radix UI primitives.

*   **Architecture**: Global state is managed using Zustand, specifically split into modular stores like `NodeStore` (connection state) and `TransferStore` (upload/download queues). 
*   **WebRTC Integration**: The WebRTC lifecycle is encapsulated in a robust React hook. It fetches ICE servers (populated with Metered.ca TURN credentials) and manages the connection state machine. To prevent race conditions during component unmounts, it utilizes the `cancelledRef` abort guard pattern. If WebRTC fails or times out, a fallback trigger seamlessly switches the transport layer to Relay HTTP.
*   **Upload Implementation**: The `UploadManager` orchestrates chunked upload loops. To support folder uploads across browsers, it relies on client-side TAR streaming. A critical fix ensures cross-browser `ReadableStream` compatibility by handling Safari's strict fetch body requirements.
*   **Centralised Fetch Wrapper**: All API calls utilize a custom fetch wrapper that automatically attaches the `Authorization: Bearer` session token. It globally intercepts `401 Unauthorized` responses to clear local storage and redirect the user back to the password gate.
*   **Auth Flow**: Authentication begins at a password gate (or an invite landing page). Upon successful PBKDF2 verification on the Node, the resulting session token is securely stored in `sessionStorage` to prevent cross-site scripting (XSS) persistence across tabs.

## API Reference

The following table documents the confirmed endpoints exposed by the Android Node's embedded Ktor server.

| Method | Path | Auth Req | Permission Req | Request Parameters | Response Format |
| :--- | :--- | :--- | :--- | :--- | :--- |
| POST | `/api/auth/verify` | No | None | `password` | `{ token: string }` |
| POST | `/api/auth/redeem-invite` | No | None | `code` | `{ token: string }` |
| POST | `/api/auth/login` | No | None | `password` | `{ token: string }` |
| POST | `/api/auth/signup` | No | None | `password` | `{ success: true }` |
| GET | `/api/auth/status` | Yes | None | None | `{ valid: boolean }` |
| GET | `/api/status` | Yes | `BROWSE` | None | `{ isRunning: boolean, ... }` |
| GET | `/api/health` | No | None | None | `{ status: "ok" }` |
| GET | `/api/peers` | Yes | `BROWSE` | None | `[{ browserId: string }]` |
| GET | `/api/activity` | Yes | `BROWSE` | None | `[{ action: string }]` |
| GET | `/api/storage` | Yes | `BROWSE` | None | `{ usedBytes: number, totalBytes: number }` |
| GET | `/api/files` | Yes | `BROWSE` | `?path=string` | `[{ name: string, isDir: boolean, size: number }]` |
| GET | `/api/trash` | Yes | `BROWSE` | None | `[{ name: string }]` |
| GET | `/api/media/token` | Yes | `DOWNLOAD`| None | `{ token: string }` |
| GET | `/api/file-content` | Yes*| `DOWNLOAD`| `?path=string&token=string` | Raw Byte Stream (*Auth bypassed if valid token provided) |
| GET | `/api/download` | Yes | `DOWNLOAD`| `?path=string` | Raw Byte Stream |
| GET | `/api/download-folder`| Yes | `DOWNLOAD`| `?path=string` | application/zip or tar |
| GET | `/api/download_folder`| Yes | `DOWNLOAD`| `?path=string` | application/zip or tar |
| GET | `/api/download_bulk` | Yes | `DOWNLOAD`| `?paths=string` | application/zip or tar |
| POST | `/api/folder` | Yes | `CREATE_FOLDER`| `?path=string` | `{ success: true }` |
| POST | `/api/mkdir` | Yes | `CREATE_FOLDER`| `?path=string` | `{ success: true }` |
| POST | `/api/rename` | Yes | `RENAME` | `?oldPath=string&newName=string` | `{ success: true }` |
| POST | `/api/delete` | Yes | `DELETE` | `?path=string` | `{ success: true }` |
| DELETE| `/api/delete` | Yes | `DELETE` | `?path=string` | `{ success: true }` |
| POST | `/api/folder_delete` | Yes | `DELETE` | `?path=string` | `{ success: true }` |
| POST | `/api/folder_manifest`| Yes | `UPLOAD` | Body: JSON array of files | `{ accepted: boolean }` |
| POST | `/api/folder_complete`| Yes | `UPLOAD` | `?path=string` | `{ success: true }` |
| POST | `/api/upload/archive` | Yes | `UPLOAD` | `?path=string` | `{ streamId: string }` |
| POST | `/api/upload/archive/chunk`| Yes | `UPLOAD` | `?streamId=string` + Body: Bytes| `{ bytesWritten: number }` |
| POST | `/api/upload_chunk` | Yes | `UPLOAD` | `?path=string&offset=number` | `{ success: true }` |
| POST | `/api/upload_complete`| Yes | `UPLOAD` | `?path=string` | `{ success: true }` |
| POST | `/api/bulk_action` | Yes | Dynamic | `{ action: "delete"|"rename", paths: [] }` | `{ success: true }` |

## Security Model

*   **Transport Security**: The relay proxies connections over WSS/HTTPS. Fallback binary streams are encrypted by standard TLS. WebRTC data channels are encrypted end-to-end via DTLS. 
*   **Authentication**: Weak passwords are mitigated by standardizing on PBKDF2 hashing with 210,000 iterations and large salts.
*   **RBAC Enforcement**: The API strictly verifies permissions via the Ktor interceptor. All route access falls under a default-deny pattern unless explicitly whitelisted in the routing table.
*   **Network Isolation**: The Ktor server restricts itself to localhost `127.0.0.1`.
*   **CORS**: Dynamic Origin reflection has been removed; only the exact relay endpoint and local assets are authorized.
*   **Path Traversal**: All inputs to SAF resolution are sanitized to prevent `../` directory escapes.
*   **Invite System**: Short-lived, randomly generated invite codes allow temporary guest authentication without revealing the master PBKDF2 hash.

*Note: All vulnerabilities identified in the recent security audit regarding CORS wildcards, 0.0.0.0 bindings, and static RBAC bulk action bypassing have been successfully remediated in the codebase.*

## Development Setup

1.  **Clone the Repository**: Ensure you have Git installed.
2.  **Environment Variables**: Create a `.env` file in the relay directory with your Metered.ca API keys (`METERED_API_KEY`).
3.  **Relay Server Setup**:
    *   Navigate to `/relay`.
    *   Ensure JDK 17+ is installed.
    *   Run `./gradlew run` to boot the local relay server. (For production, this is deployed to Render.com).
4.  **Web UI Compilation**:
    *   Ensure Node.js v18+ is installed.
    *   Navigate to `/ui`.
    *   Run `npm install`.
    *   Run `npm run build:ui` to compile the Vite React application and automatically inject the bundle into the Android `assets/web` folder.
5.  **Android App Setup**:
    *   Open `/app` in Android Studio.
    *   Sync Gradle files.
    *   Deploy the `app-debug.apk` to a physical Android device (emulators often struggle with true NAT simulation).

## Known Limitations

1.  **Relay Memory Model**: While the binary envelope system relies on streams, massive concurrent uploads routed entirely through the fallback relay could still cause bottlenecks on Render.com's memory-constrained free tiers.
2.  **No E2E Encryption on Fallback**: If WebRTC fails, HTTP fallback proxy data is unencrypted in memory on the Relay Server. While transport (TLS) is secure, the relay theoretically has access to the payload.
3.  **SAF Performance**: The Storage Access Framework provides robust permissions, but `DocumentFile` traversal is inherently slower than native POSIX I/O, leading to latency when querying directories containing thousands of files.
4.  **TURN Server Dependency**: True P2P NAT traversal requires a STUN/TURN server. The current integration relies on Metered.ca, introducing an external commercial dependency.
