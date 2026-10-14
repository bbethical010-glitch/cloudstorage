# S24 — Documentation, Branding, Metadata and Product Reconciliation

Updated: 2026-10-14. Step: S24 (DEFERRED_TESTS). Owner: Production Repair Workflow.
Governing documents:
- [AGENTS.md](../../AGENTS.md)
- [PRODUCTION_REPAIR_PLAN.md](../PRODUCTION_REPAIR_PLAN.md)
- [PROGRESS.md](PROGRESS.md)
- [DEVICE_TEST_LEDGER.md](DEVICE_TEST_LEDGER.md)
- [S20_S25_AI_REPAIR_PLANS.md](S20_S25_AI_REPAIR_PLANS.md)

---

## 1. Executive Summary & Source-of-Truth Hierarchy

Step S24 establishes one coherent, auditable, and truthful public story for Easy Storage Cloud version **1.18** (versionCode **18**). All documentation, branding, setup runbooks, and marketing copy have been reconciled against current source code and verified test evidence.

When documents conflict, the authoritative hierarchy is strictly enforced:
1. **Verified Current Production Source and Release Artifact**:
   - Android Host: Package `com.pratham.cloudstorage`, `minSdk 26`, `targetSdk 35`, version `1.18`.
   - Web Management Console: React 18 + Vite, bundled into `app/src/main/assets/web/` and `relay/src/main/resources/static/`.
   - Relay Gateway: Kotlin/Ktor on Render with binary streaming fallback (`shouldStream` / `forwardStreamingEnvelope`).
2. **Accepted S20–S23 Evidence & Measured Limits**:
   - Hardware-backed KeyStore identity, PBKDF2 local owner authentication, 24-hour absolute session duration, 64 KiB WebRTC packet framing, 64 MiB encrypted vault container, 25 MiB offline queue, zero ads, zero commercial telemetry.
3. **Approved S23 Visual/Surface System**:
   - Unified `ESCTheme` palette: Cream Canvas (`#FFFFEB`) and Charcoal Ink (`#1A1A1A`) with WCAG AAA contrast ratio exceeding 16:1; strict reduced-motion rules.
4. **Current Master Plan and Progress Records**:
   - `docs/PRODUCTION_REPAIR_PLAN.md` and `docs/production/PROGRESS.md`.
5. **Historical Documents**:
   - Exploratory prototype roadmaps, archived four-week launch plans, and obsolete monetization decks are preserved for audit lineage with explicit historical warning banners.

---

## 2. Master Claim-to-Evidence Reconciliation Table

Every public claim across `README.md`, `docs/PRODUCT_OVERVIEW.md`, and marketing collateral has been audited and classified:

| Original Claim / Phrase | Source Document | Verified Source & Evidence | Reconciled Public Statement | Audit Disposition |
| :--- | :--- | :--- | :--- | :--- |
| **"Truly Unlimited Free Storage"** | `PRODUCT_OVERVIEW.md`, `Marketing-and-Monetisation.md` | Storage capacity is physically bounded by host flash storage or attached USB OTG SSD via SAF (`DocumentFile.kt`, `ServerService.kt`). | **Hardware-Bounded Storage Capacity**: Storage is determined by your device's free flash memory or attached USB-C external storage formatted with a supported filesystem. | **QUALIFIED** |
| **"Total / Absolute Privacy"** | `PRODUCT_OVERVIEW.md`, `README.md` | Direct P2P transfers are end-to-end DTLS/SCTP encrypted between browser and phone (`WebRTCPeer.kt`). When P2P fails, encrypted chunks transit ephemeral relay RAM (`RelayServer.kt`). Zero analytics SDKs. | **Zero-Telemetry, Peer-to-Peer Architecture**: File transfers travel directly peer-to-peer when negotiated. No third-party ad networks, no analytics trackers, and no cloud database synchronization. | **QUALIFIED** |
| **"Data Never Leaves Your Hardware"** | `PRODUCT_OVERVIEW.md`, `README.md` | In direct P2P mode, bytes bypass external servers entirely. In relay fallback mode, bytes transit the public relay memory in streaming chunks. | **Self-Hosted Authority**: Files reside exclusively on your physical device. Direct P2P transfers bypass intermediate servers; relay fallback streams ephemeral chunks without persistent cloud storage. | **QUALIFIED** |
| **"Zero Configuration Setup"** | `Marketing-and-Monetisation.md`, `PRODUCT_OVERVIEW.md` | Requires one-time owner password setup (PBKDF2), SAF directory grant, and notification permission on Android 13+ (`MainActivity.kt`, `NodeAuthSettings.kt`). | **Streamlined Local Setup**: Initial launch requires setting a local owner password, selecting a storage directory via the system picker, and starting the node. | **QUALIFIED** |
| **"Always-On Cloud / Unstoppable Background"** | `PRODUCT_OVERVIEW.md`, `README.md` | Node runs as Android `FOREGROUND_SERVICE_DATA_SYNC` with ongoing status notification (`ServerService.kt`). Subject to OS battery policies and network availability. | **Continuous Foreground Service**: The server runs as a compliant Android foreground service with a persistent notification, subject to device battery management and network connectivity. | **QUALIFIED** |
| **"5 MB Smart Chunking"** | `PRODUCT_OVERVIEW.md`, `README.md` | WebRTC DataChannels slice packets into 64 KiB frames (`p2pTransport.ts`, `WebRTCPeer.kt`). Uploads stream via chunked verification with SHA-256 hashes (`VerifiedUploadStore.kt`). | **Reliable 64 KiB Transport Framing**: Transfers utilize strict 64 KiB framing for stable DataChannel throughput and memory-bounded streaming without Out-Of-Memory errors. | **QUALIFIED** |
| **"Supabase Authentication & Multi-Tenancy"** | `README.md`, `feature-implementation-plans.md` | Supabase was rejected. System uses on-device PBKDF2 credentials, AndroidKeyStore hardware keys, and local RBAC (`NodeAuthSettings.kt`, `ProfileAuthority.kt`). | **Local Cryptographic Ownership**: Authentication is fully self-hosted on the Android node with hardware-backed keypairs; no external cloud identity dependency. | **RETRACTED_UNSUPPORTED** (Removed from production docs) |
| **"Freemium Pricing / Pro Tier / Ads"** | `Marketing-and-Monetisation.md`, `strings.xml` | AdMob was completely purged in S20. Zero in-app purchases, zero billing SDKs, zero subscriptions (`app/build.gradle.kts`, `strings.xml`). | **100% Free & Open-Source**: Free software under the MIT License with zero advertising, zero in-app subscriptions, and zero paid feature tiers. | **RETRACTED_UNSUPPORTED** (Historical banner added) |
| **"Automatic Photo Backup"** | `README.md`, `feature-implementation-plans.md` | Not implemented in v1.18. Storage access is scoped strictly to user-selected SAF root (`DocumentFile`). | **Future Roadmap Exploration**: Background camera-roll backup is a future proposal outside the current scoped SAF storage model. | **RETRACTED_UNSUPPORTED** (Moved to roadmap) |
| **"File Version History"** | `README.md`, `DESIGN.md` | Not implemented in v1.18. SAF document operations are point-in-time mutations with soft-delete `.Trash` staging. | **Future Roadmap Exploration**: Multi-revision version history is a prospective enhancement; not present in v1.18 release. | **RETRACTED_UNSUPPORTED** (Moved to roadmap) |

---

## 3. Authoritative Technical Truth Sheet (v1.18)

### 3.1 Canonical Module Architecture

```mermaid
flowchart TD
    subgraph Host [Android Node Host — :app]
        A_UI[Compose Shell & TouchFirstDashboard]
        A_Auth[NodeAuthSettings — PBKDF2 120k + KeyStore EC P-256]
        A_Ktor[Embedded Ktor Server — Port 8080]
        A_SAF[Scoped Storage Access — DocumentFile SAF]
        A_RTC[WebRTCPeer — 64 KiB Framing]
        A_FGS[Foreground Service — dataSync]
    end

    subgraph Gateway [Public Relay Gateway — :relay]
        R_Ktor[Ktor / Netty Server — Port 8787]
        R_Sig[WebSocket Signaling Broker]
        R_Stream[Binary Chunk Streaming Fallback Proxy]
        R_STUN[Metered STUN / TURN Allocations]
    end

    subgraph Client [Web Console Management — ui/]
        W_UI[React 18 + Vite SPA — Hash Router]
        W_RTC[useWebRTC Hook + DataChannels]
        W_Vault[Client-Side Encrypted Vault — AES-256-GCM]
        W_Queue[Offline Action Queue — 25 MiB IndexedDB]
        W_Theme[ESC Design System — Cream Canvas #FFFFEB]
    end

    W_RTC <== Direct DTLS/SCTP DataChannel ===> A_RTC
    W_UI <-->|HTTPS / WSS| R_Ktor
    A_Ktor <-->|Persistent WebSocket Tunnel| R_Ktor
    A_RTC <--> A_SAF
```

### 3.2 Measured System Ceilings & Bounds

| Parameter / Operational Boundary | Measured Value | Implementation Enforcement | Technical Rationale |
| :--- | :--- | :--- | :--- |
| **WebRTC Packet Framing** | `64 KiB` (65,536 bytes) | `p2pTransport.ts`, `WebRTCPeer.kt` | Prevents buffer bloat and mobile WebRTC Out-Of-Memory crashes |
| **Encrypted Vault Container** | `64 MiB` maximum | `s09-truthful-ui.spec.ts`, `VaultMetadataContract.kt` | Constant-memory client-side Web Crypto AES-256-GCM decryption |
| **Offline Action Queue** | `25 MiB` maximum payload | `offline-queue.spec.ts`, `NodeOfflineRoutes.kt` | Bounded IndexedDB storage with conflict resolution upon reconnect |
| **Relay Inline JSON Message** | `5 MiB` maximum | `RelayServer.kt`, `forwardStreamingEnvelope` | Larger payloads stream via binary chunks (`shouldStream`) to prevent maxFrameSize 500 errors |
| **Session Token Expiry** | `24 hours` absolute | `NodeAuthSettings.kt`, `NodeSecurityBoundaryTest.kt` | Eliminates stale session exposure on shared/public client devices |
| **Role Invitation Validity** | `1 to 168 hours` | `NodeShareRoutes.kt`, `JoinLinkContract.kt` | Prevents persistent unmanaged guest access links |
| **Diagnostic Event Buffer** | `100 entries` circular | `DebugEventLogger.kt`, `DiagnosticReportActivity.kt` | In-memory only; non-leaking operational buffer with redacted local export |

---

## 4. Metadata, Versioning and Licensing Audit

- **Application ID**: `com.pratham.cloudstorage`
- **Version Name**: `1.18`
- **Version Code**: `18`
- **Android Target**: `minSdk 26` (Android 8.0 Oreo), `targetSdk 35` (Android 15), compiled with Java 17 and Kotlin 1.9.22.
- **Repository URL**: `https://github.com/bbethical010-glitch/cloudstorage`
- **Issues URL**: `https://github.com/bbethical010-glitch/cloudstorage/issues`
- **License**: MIT License (author: Pratham Pandey).
- **Embedded Web Console**: Vite production bundle compiled into `app/src/main/assets/web/` and `relay/src/main/resources/static/` (byte-identical verification enforced by CI).

---

## 5. Clean-Machine Setup & Walkthrough Runbook

An independent operator following these instructions from a clean environment can successfully compile, deploy, and operate the platform:

### 5.1 Environment Prerequisites
- **Operating System**: macOS, Linux, or Windows with Bash/WSL.
- **Java Development Kit**: JDK 17 (verified with Temurin-17 / OpenJDK 17).
- **Node.js & npm**: Node.js `22.x` and npm `10.x`.
- **Android SDK**: Build Tools `35.0.0`, Platform SDK `android-35`.
- **Android Device**: Physical phone or emulator running Android 8.0+ (API 26+) with USB debugging.

### 5.2 Build Steps
```bash
# 1. Clone repository
git clone https://github.com/bbethical010-glitch/cloudstorage.git
cd cloudstorage

# 2. Build web management console and package embedded assets
npm ci
npm --prefix ui ci
npm --prefix ui run build:embedded

# 3. Compile and verify test suites
./gradlew :app:testDebugUnitTest :relay:test --console=plain

# 4. Assemble target artifacts
./gradlew :app:assembleDebug :relay:build --console=plain
```

### 5.3 On-Device Node Execution
1. Install `app/build/outputs/apk/debug/app-debug.apk` via `adb install -r`.
2. Launch **Easy Storage Cloud** from the launcher.
3. On first launch, create an owner password (hashed locally using PBKDF2 with 120,000 iterations).
4. Tap "Select Storage Directory" and choose a local directory or attached external USB OTG drive via the system SAF picker.
5. Grant notification permission if prompted (required on Android 13+ to display the ongoing foreground service status banner).
6. Tap "Start Node" to initiate the embedded Ktor server on port `8080` and establish the relay tunnel.

### 5.4 Web Management Access
1. Open the relay endpoint in any browser (e.g. `https://easy-storage-relay.onrender.com` or local `http://<PHONE_IP>:8080`).
2. Enter the 6-character Share Code displayed on the Android dashboard.
3. Authenticate with owner credentials or redeem an invite code.
4. Direct WebRTC P2P DataChannels negotiate automatically. File operations (listing, upload, download, delete, folder creation, vault) are immediately available.

---

## 6. Document Inventory & Status Matrix

| Document Path | Role & Purpose | Current Status | S24 Action Taken |
| :--- | :--- | :--- | :--- |
| `README.md` | Primary project documentation and repository front-page | **Current & Authoritative** | Reconciled version badge (v1.18), clone URLs, build commands, truthful features, and measured limits. |
| `docs/PRODUCT_OVERVIEW.md` | High-level consumer product explanation | **Current & Authoritative** | Reconciled marketing claims ("unlimited storage", "absolute privacy", "5 MB chunking") into truthful, hardware-bounded capabilities. |
| `docs/PLAY_STORE_LAUNCH_PLAN.md`| Former 4-week launch proposal | **Archived History** | Retained archived banner; does not drive active implementation. |
| `Marketing-and-Monetisation.md`| Exploratory prototype monetization deck | **Archived History** | Added historical banner clarifying that v1.18 has zero ads and zero subscriptions. |
| `docs/feature-implementation-plans.md`| Future feature proposals (sync, media preview) | **Future Roadmap** | Added roadmap disclaimer noting that speculative plans do not describe v1.18. |
| `docs/relay-architecture.md` | Technical topology and relay proxy rationale | **Current & Authoritative** | Validated against streaming relay implementation. |
| `docs/relay-runbook.md` | Relay operations, monitoring, and runbook | **Current & Authoritative** | Validated against Ktor Netty deployment. |
| `docs/app-links-setup.md` | App Links and Digital Asset Links configuration | **Current & Authoritative** | Validated against `github-pages/.well-known/assetlinks.json`. |
| `docs/production/S21_DISTRIBUTION_PREREQUISITES.md` | Play Store listing, Data Safety, fact sheet | **Current & Authoritative** | Synchronized with S20/S22 evidence. |
| `docs/production/S22_ACCEPTANCE_MATRIX.md` | 21-case full functional acceptance matrix | **Current & Authoritative** | Synchronized with measured limits. |
| `docs/production/S23_VISUAL_POLISH.md` | Surface inventory, unified token hierarchy, motion | **Current & Authoritative** | Validated with WCAG AAA test evidence. |
| `docs/production/S24_DOCUMENTATION_RECONCILIATION.md` | Master claim reconciliation and walkthrough | **Current & Authoritative** | Created in this step. |

---

## 7. Deferred Device Verification

Per project policy and user exception (2026-10-05), physical device release screenshot capture is recorded in [`DEVICE_TEST_LEDGER.md`](DEVICE_TEST_LEDGER.md) under row **S24-D01**:
- Physical Android 15/16 device capture of canonical retained Compose screens (`TouchFirstDashboard`, `NativeFilesScreen`, `NativeTransfersScreen`, `Diagnostics`).
- Web Console management screenshots on desktop and mobile viewports.
- Verification that screenshots contain zero real user data, private tokens, passwords, or mock states.
