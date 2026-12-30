# S21 — Store, Reviewer, Domain and Account Prerequisites

Updated: 2026-10-14. Step: S21 (ACTIVE). Owner: Production Repair Workflow.
Governing documents:
- [AGENTS.md](../../AGENTS.md)
- [PRODUCTION_REPAIR_PLAN.md](../PRODUCTION_REPAIR_PLAN.md)
- [PROGRESS.md](PROGRESS.md)
- [DEVICE_TEST_LEDGER.md](DEVICE_TEST_LEDGER.md)
- [S20_PRIVACY_ARTIFACTS.md](S20_PRIVACY_ARTIFACTS.md)
- [S20_S25_AI_REPAIR_PLANS.md](S20_S25_AI_REPAIR_PLANS.md)

---

## 1. Distribution Fact Sheet (S21.1)

| Fact / Specification | Measured Value / Production Policy | Verification Source |
| :--- | :--- | :--- |
| **Application Title** | Easy Storage Cloud | `app/src/main/res/values/strings.xml` |
| **Package Name** | `com.pratham.cloudstorage` | `app/build.gradle.kts`, `AndroidManifest.xml` |
| **Version Name / Code** | `1.18` / `18` | `app/build.gradle.kts` |
| **Target Android SDK** | API 36 (Android 16), see [ANDROID_16](ANDROID_16.md) | `app/build.gradle.kts` |
| **Minimum Android SDK** | API 26 (Android 8.0 Oreo) | `app/build.gradle.kts` |
| **Architecture / ABI** | `arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86` | WebRTC native `.so` libraries packaged |
| **16 KB Page Alignment** | Verified $\ge 16384$ bytes (`0x4000`) on all 64-bit ELF binaries | `scripts/verify_artifacts.py` |
| **Supported Browsers** | Chrome 90+, Firefox 90+, Safari 15+, Edge 90+ (WebRTC & Web Crypto required) | `ui/` Playwright test suite |
| **Canonical Platforms** | 1. Android Host (`app/` Compose, SAF, embedded Ktor)<br>2. Web Console (`ui/` React embedded & relay static)<br>3. Public Relay (`relay/` Ktor/Netty WebSocket gateway) | `docs/production/S17_SUPPORTED_SURFACES.md` |
| **SAF Storage Access** | Scoped `ACTION_OPEN_DOCUMENT_TREE` with persistable URI permissions; no broad legacy storage permissions | `AndroidManifest.xml`, `PermissionAndPrivacyPolicyTest` |
| **Node Availability** | Host Android device must be online with `ServerService` running (ongoing notification displayed) | `ServerService.kt`, `AndroidManifest.xml` |
| **Transport Model** | Direct WebRTC P2P DataChannels primary; STUN/TURN assisted WebRTC; authenticated HTTP streaming relay fallback | `WebRTCPeer.kt`, `RelayTunnelClient.kt` |
| **Transfer Chunk Bounds** | 64 KiB chunks over WebRTC DataChannel; 64 MiB authenticated vault envelope; 25 MiB offline queue | `WebRTCPeer.kt`, `tarStream.ts` |
| **Authentication & Sessions** | Salted PBKDF2 / Argon2 owner passwords; 24-hour absolute session token validity; atomic revocation on password/profile change | `NodeSecurity.kt`, `NodeSecurityBoundaryTest` |
| **Node Cryptographic Identity** | Non-exportable hardware-backed EC P-256 key in `AndroidKeyStore` | `NodeIdentity.kt`, `NodeIdentityInstrumentedTest` |
| **Data Retention & Deletion** | Zero central cloud database; all user files stay on host hardware. In-app local reset clears all credentials and sessions | `docs/production/S20_PRIVACY_ARTIFACTS.md` |
| **Third-Party Telemetry** | Zero AdMob ads, zero Firebase trackers, zero crash loggers | `app/build.gradle.kts`, `verify_artifacts.py` |

---

## 2. Privacy, Support, and Data Deletion Resources (S21.2)

The public static web bundle in `github-pages/` provides production-ready HTTPS resources:

### 2.1 Privacy Policy (`/privacy/`)
- Located at: `github-pages/privacy/index.html` (published to `https://<domain>/privacy/`).
- Accurately details:
  1. **Local Architecture**: Storage is hosted on the user's Android device and external drives. No files are uploaded to central servers.
  2. **Permissions Used**: Scoped SAF tree picker (`ACTION_OPEN_DOCUMENT_TREE`), `POST_NOTIFICATIONS` for foreground server status, and network access for P2P signaling.
  3. **Relay Operations**: When connecting remotely via public relay (`easy-storage-relay.onrender.com`), the relay acts strictly as a transient signaling and proxy pipe. Relayed file chunks pass through memory buffers and are never saved to persistent disks.
  4. **Device Security**: Node identities are generated in hardware KeyStore; vault passwords and passkeys are processed in memory only.
  5. **No Third-Party SDK Tracking**: AdMob, Firebase, and analytics libraries are completely absent.

### 2.2 Support & Security Disclosure (`/support/`)
- Located at: `github-pages/support/index.html` (published to `https://<domain>/support/`).
- Details:
  - Technical support contact channel.
  - Coordinated vulnerability disclosure and security incident reporting guidelines.
  - Setup and troubleshooting guide for Android App Links, OTG drive connection, and WebRTC NAT traversal.

### 2.3 Data & Account Deletion Policy (`/deletion/`)
- Located at: `github-pages/deletion/index.html` (published to `https://<domain>/deletion/`).
- Details non-applicability determination and user data erasure steps:
  1. **Non-Applicability of Remote Account Deletion**: Easy Storage Cloud does not require or maintain remote user accounts or cloud profile databases.
  2. **Local Data Erasure**: Users can delete files directly using the built-in Files console or their device file manager.
  3. **Credentials & Identity Reset**: Performing "Reset owner locally" in the in-app Settings completely purges all authentication credentials, salts, sessions, invitation tokens, profile records, and KeyStore hardware keys.
  4. **App Uninstall**: Standard Android application uninstallation completely removes all application-private storage.

### 2.4 Terms of Service (`/terms/`)
- Located at: `github-pages/terms/index.html` (published to `https://<domain>/terms/`).
- Covers peer-to-peer acceptable use, user responsibility for stored content, and disclaimer of central warranty for self-hosted data.

---

## 3. Android App Links & Domain Association (S21.3)

### 3.1 Host & Manifest Configuration
- Declared in `AndroidManifest.xml`:
  ```xml
  <intent-filter android:autoVerify="true">
      <action android:name="android.intent.action.VIEW" />
      <category android:name="android.intent.category.DEFAULT" />
      <category android:name="android.intent.category.BROWSABLE" />
      <data
          android:scheme="https"
          android:host="${appLinkHost}"
          android:pathPrefix="/join" />
  </intent-filter>
  ```
- Configured in `app/build.gradle.kts`:
  ```kotlin
  manifestPlaceholders["appLinkHost"] = readConfig("APP_LINK_HOST").ifBlank { "invite.easystoragecloud.app" }
  buildConfigField("String", "APP_LINK_HOST", "\"${readConfig("APP_LINK_HOST")}\"")
  ```

### 3.2 Digital Asset Links (`.well-known/assetlinks.json`)
The asset links file must be served at `https://<appLinkHost>/.well-known/assetlinks.json` with `Content-Type: application/json` without HTTP redirects:
```json
[
  {
    "relation": ["delegate_permission/common.handle_all_urls"],
    "target": {
      "namespace": "android_app",
      "package_name": "com.pratham.cloudstorage",
      "sha256_cert_fingerprints": [
        "RELEASE_SIGNING_CERTIFICATE_SHA256_FINGERPRINT"
      ]
    }
  }
]
```
> [!IMPORTANT]
> The debug certificate fingerprint (`53:54:DC:D9:8E:CA:9D:AC:43:13:09:2B:98:F3:06:F3:9E:E5:A7:8A:89:21:45:35:2B:4C:09:48:18:95:3F:CF`) is strictly for local emulator testing. Production App Links require the release certificate SHA-256 fingerprint from the Play Console upload key or release keystore.

### 3.3 Join Link Contract & Routing Matrix
All inbound invite links are strictly parsed and validated by `JoinLinkContract`:
- **Accepted Formats**:
  - App Link: `https://<configured-host>/join?code=<64-hex-node-id>&v=1`
  - Fallback Scheme: `easystoragecloud://join?code=<64-hex-node-id>&v=1`
  - QR Code: Raw 64-hex node ID or validated App Link URI
- **Rejection Criteria**:
  - Wrong host or unconfigured domain
  - Missing or invalid contract version (`v!=1`)
  - Malformed node ID (non-hex, wrong length $\neq 64$)
  - Injected userinfo, ports, fragments, extra query parameters, or javascript/HTML schemes

---

## 4. Google Play Store Declarations & Listing Materials (S21.4)

### 4.1 Metadata
- **App Name**: `Easy Storage Cloud`
- **Short Description**: `Turn your Android phone and USB drive into private personal cloud storage.` (77 chars)
- **Full Description**:
  ```text
  Easy Storage Cloud turns your Android device and connected storage (USB OTG, SSD, or microSD) into a secure, self-hosted personal cloud.

  Access, download, and manage your files directly from any web browser or secondary Android device—without uploading your data to third-party cloud servers.

  Key Features:
  • Local-First Privacy: Your files remain on your physical hardware. No third-party cloud storage or central tracking.
  • Direct P2P File Access: High-speed peer-to-peer file transfers powered by WebRTC DataChannels.
  • Browser Console: Access your storage from laptops, tablets, or phones using a modern, responsive web dashboard.
  • Scoped Storage Access: Integrated with Android's Storage Access Framework (SAF) for secure folder selection without broad device access.
  • Secure Access Controls: Role-based invitations (Owner, Contributor, Viewer), password-protected shares, and in-memory encrypted vaults.
  • Background Node Service: Runs as an explicit Android foreground service with an ongoing notification for reliable serving.

  Requirements:
  • Android 8.0 (API 26) or higher.
  • Connected external USB OTG drive or accessible internal storage folder.
  • An active network connection for peer-to-peer signaling.
  ```

### 4.2 Data Safety Questionnaire
- **Data Collected**: None. No personal data, location, health, financial, photos, or audio are collected off-device by the developer.
- **Data Shared**: None. No data is transferred to third-party brokers or advertisers.
- **Security Practices**:
  - Data encrypted in transit using industry-standard TLS 1.3 / DTLS 1.2 WebRTC.
  - Hardware-bound cryptographic identity via Android KeyStore.
  - Independent user control over data deletion via local owner reset.

### 4.3 Policy Declarations
- **Ads**: No, my app does not contain ads.
- **Target Audience & Content**: 18+ (General public, not directed to children).
- **Content Rating**: Everyone.
- **Financial Features**: None.
- **Government App**: No.
- **Foreground Service Justification**:
  - **Node host (`ServerService`):** type `SPECIAL_USE` (since 2026-12-07; `DATA_SYNC` is capped at 6 h per 24 h on Android 15+).
    - Use case for the declaration: a self-hosted personal file server.
    - While the owner keeps the node switched on, it runs a local HTTP server over the owner-chosen storage folder and an outbound relay tunnel, so the owner and the people they invite can reach those files from a browser.
    - It starts only after the owner turns the node on, shows an ongoing notification with a Stop action, and stops when the owner turns it off.
    - The manifest's `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` carries the same text.
    - Prepare a short video: turn on the node, open the console from a browser, stop the node from the notification.
  - `DATA_SYNC` is no longer declared: the unused `P2PClientService` was removed on 2026-12-29 (version code 24).

---

## 5. Deterministic Reviewer Access Runbook (S21.5)

To allow Google Play policy reviewers to verify all app functionality without specialized hardware:

1. **Installation & First Launch**:
   - Install the signed release APK / AAB-derived build.
   - Launch `Easy Storage Cloud`. The initial setup screen is presented.
2. **Local Owner Onboarding**:
   - Enter a secure password (e.g. `TestReviewerPass123!`) to initialize the local node owner.
   - Tap "Initialize Node".
3. **Storage Folder Selection**:
   - Tap "Select Storage Folder". The system Storage Access Framework picker opens.
   - Select any accessible folder (e.g., `Documents` or `Download`) and tap "Use this folder" -> "Allow".
4. **Node Activation**:
   - Toggle "Start Storage Node".
   - The ongoing foreground service notification appears: "Easy Storage Cloud — Node Running".
   - The screen displays the active node ID and connection URL.
5. **Local Web Console Verification**:
   - Open Chrome on the same device or a laptop on the same network.
   - Navigate to the displayed local HTTP link (`http://127.0.0.1:8080` or local IP).
   - Enter the Owner password to access the Web Console.
   - Upload a test file and verify it appears in the file listing.
6. **Invitation & Role Verification**:
   - In Settings / Invites, generate a "Viewer" role invite link.
   - Open the link in a secondary browser window; confirm read-only access without edit/delete privileges.
7. **Clean Teardown**:
   - In the Android app, tap "Stop Node".
   - Tap "Settings" -> "Reset owner locally" to completely wipe all test credentials.

---

## 6. Account & Testing Eligibility Verification (S21.6)

| Obligation / Requirement | Authoritative Google Play Rule | Current Repository State | Resolution / Blocker Status |
| :--- | :--- | :--- | :--- |
| **Developer Account Type** | Personal vs. Organization | Play Console account is managed externally by repository owner | EXTERNAL (Owner Action Required) |
| **Personal Account Testing** | 20 testers opted in for $\ge 14$ consecutive days on Closed Testing track | Required before Production track access is granted for accounts created after Nov 13, 2023 | EXTERNAL_BLOCKED (Requires active closed testing track) |
| **Organization Identity** | D-U-N-S number, corporate identity verification, legal address | Applicable if publishing under an organization account | EXTERNAL (Owner Action Required) |
| **Live Domain & DNS** | Valid HTTPS domain for `APP_LINK_HOST` serving `/.well-known/assetlinks.json` | `github-pages/` bundle is prepared; live DNS deployment is external | EXTERNAL_BLOCKED (Requires domain deployment) |
| **Release Signing Key** | Production keystore or Google Play App Signing upload key | Release signing config is protected; local build uses unsigned dev artifacts | EXTERNAL (Release keys held by owner/CI) |

---

## 7. Durable Repository Verification Checks (S21.7)

Repository checks validate:
1. `assetlinks.json` conforms to the Google Digital Asset Links schema (`namespace: android_app`, `package_name: com.pratham.cloudstorage`, `relation: delegate_permission/common.handle_all_urls`).
2. `JoinLinkContractTest` executes full regression coverage on URL schemes, hosts, query parameters, hex normalization, and attack vector rejections.
3. Public static pages in `github-pages/` contain valid HTML structure and zero leaked credentials or private tokens.
4. `scripts/verify_artifacts.py` validates all local markdown links and step status invariants.
