# S20 — Privacy, Permissions, SDK Behavior and Signed Artifact Readiness

Updated: 2026-10-14. Step: S20 (ACTIVE). Owner: Production Repair Workflow.
Governing documents:
- [AGENTS.md](../../AGENTS.md)
- [PRODUCTION_REPAIR_PLAN.md](../PRODUCTION_REPAIR_PLAN.md)
- [PROGRESS.md](PROGRESS.md)
- [DEVICE_TEST_LEDGER.md](DEVICE_TEST_LEDGER.md)
- [S20_S25_AI_REPAIR_PLANS.md](S20_S25_AI_REPAIR_PLANS.md)

---

## 1. Data, Identity, and Capability Inventory

| Data / Capability | Trigger / Source | Storage Location | Transmission Destination | Retention Period | Deletion / Reset Control | Backup Policy | Required Permission / SDK | Test Evidence |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **SAF User Files & Tree Grants** | User selects folder via `OPEN_DOCUMENT_TREE` | Attached external SSD/OTG storage or internal shared storage via SAF | Direct WebRTC P2P to authenticated clients, or relayed via HTTP fallback | Persistent until user deletes files or ejects storage | Files managed by user via Files tab or external file manager; tree grant revoked on root change | Excluded from cloud backup and device-to-device transfer | None (uses ContentResolver URI permission grant) | `NativeFileRepositoryTest`, `AuthorizedStorageIoTest` |
| **Owner Credentials & PBKDF2 Hash** | Initial on-device setup via `MainActivity` | App-private SharedPreferences (`NodeAuthSettings.xml`, mode `MODE_PRIVATE`) | Never transmitted off device | Until local owner reset | Reset via "Reset owner locally" in UI setup / Settings | Excluded (`NodeAuthSettings.xml`) | None | `NodeSecurityLifecycleTest`, `NodeAuthRoutesTest` |
| **Role Sessions & Profile IDs** | User login or invite redemption | `NodeAuthSettings.xml` | Ephemeral `X-Session-Token` / Bearer token in authenticated requests | Absolute 24 hours from issuance | Revoked on logout, owner reset, password replacement, or profile update/deletion | Excluded (`NodeAuthSettings.xml`) | None | `NodeSecurityBoundaryTest`, `ProfileAuthorityTest` |
| **Role Invitations** | Owner creates invite in app / web console | `NodeAuthSettings.xml` | Share URL `/join?code=...` | Configured expiry (1–168 hrs) or single-use | Revoked by Owner via `DELETE /api/auth/invites/{code}` or owner reset | Excluded (`NodeAuthSettings.xml`) | None | `NodeShareRoutesTest`, `JoinLinkContractTest` |
| **Node Identity Keypair** | First launch via `NodeIdentity` | Android KeyStore (`AndroidKeyStore`), non-exportable EC P-256 key | Public key SHA-256 hash used as `nodeId` in relay challenge handshake | Hardware-persisted until explicit rotation or app uninstall | Explicit rotation via `NodeIdentity.rotate()` | Hardware-bound (cannot be extracted or transferred) | None | `NodeIdentityInstrumentedTest`, `RelayTunnelClient` |
| **Encrypted Vault Envelopes** | User creates vault in SecureVault folder | SAF `.VaultCryptoSettings` + encrypted ciphertext files | Client download decrypts in browser memory; raw ciphertext over wire | Until deleted by user | Delete files or purge SecureVault directory | Excluded from device backup | None | `VaultMetadataContractTest` |
| **Vault Passkey / Key** | User enters passkey on vault unlock | In-memory only (Web Crypto API / Kotlin memory) | Never stored on disk, never transmitted across network | Cleared on lock, logout, tab close, or service stop | Immediate on lock/logout | Not stored | None | `s09-truthful-ui.spec.ts`, `S14_ENCRYPTED_VAULT.md` |
| **Transfer Journal & In-flight State** | Uploads / Downloads initiated | App-private cache / internal staging (`VerifiedUploadStore`, `TransferManager`) | Staged locally before atomic SAF commit | Interrupted rows marked until user-directed discard; completed rows purged | Cancel transfer, discard staged upload | Excluded (`root`, `file`, `database`) | `POST_NOTIFICATIONS` for user notification | `VerifiedUploadStoreTest`, `TransferTrackerTest` |
| **Offline Action Queue** | Browser offline mutation | Browser IndexedDB | Flushed to Android node upon reconnection | Until replayed, cancelled, or discarded | User cancel in web console | Browser storage boundary | None | `offline-queue.spec.ts`, `NodeOfflineRoutesTest` |
| **Relay Registry Metadata** | Node registration WebSocket | Relay memory & bounded disk (`NodeRegistryStore.json`) | None (STUN-only status to public; TURN credentials to authenticated peers) | Purged on node disconnect or TTL expiry (max 1000 nodes, bounded) | Automatic on disconnect/TTL | Excluded | None | `NodeRegistryStoreTest`, `RelaySessionAuthorizationTest` |
| **Diagnostic Event Logs** | Internal operational events (`DebugEventLogger`) | Circular in-memory buffer (max 100 entries) | None; exported only upon explicit user export via `FileProvider` | Process lifetime or until "Clear logs" | "Clear logs" button in UI | In-memory only | None | `DiagnosticReportTest` |
| **QR Code Scanner** | User scans connection QR code | Ephemeral camera frame | None; parsed locally via ZXing | Process lifetime of scanning activity | No persistent frames saved | Not applicable | Optional Camera permission (handled by ZXing Activity) | `scanQRCode()`, `ScanOptions` |

---

## 2. Permissions Justification & Audit

### Removed Permissions (Unjustified / High-Risk Policy Violation)

1. **`android.permission.READ_EXTERNAL_STORAGE`**:
   - **Reason for Removal**: The app accesses external and OTG storage exclusively via Android's Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE` and `takePersistableUriPermission`). SAF grants direct URI read/write capabilities without requiring broad legacy external storage access.
   - **Impact**: Eliminates dangerous runtime permission prompts and complies with Google Play policy for API 30+.
2. **`android.permission.READ_MEDIA_IMAGES`**, **`READ_MEDIA_VIDEO`**, **`READ_MEDIA_AUDIO`**:
   - **Reason for Removal**: The application is not a device-wide gallery or audio player. File serving is scoped to the user-selected SAF directory. Broad media store access permissions are prohibited by Google Play for non-gallery apps.
   - **Impact**: Drastically reduces permissions surface and avoids Play Store policy rejections.
3. **`android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`**:
   - **Reason for Removal**: Google Play restricts `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` strictly to apps where background operation is impossible otherwise (e.g. VoIP). Since S10, the app utilizes a compliant foreground service (`dataSync`) with visible ongoing notification, removing the 24-hour wake lock. Automated prompts at server start violate policy. Users who desire unconstrained background running can manually configure system settings via the standard `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` intent without needing the special manifest permission.

### Retained Permissions (Strictly Justified & Required)

1. **`android.permission.INTERNET`**:
   - **Justification**: Essential for running the embedded Ktor HTTP server (`ServerService`), connecting to the public relay tunnel (`RelayTunnelClient`), and conducting WebRTC P2P DataChannel signaling.
2. **`android.permission.ACCESS_NETWORK_STATE`**:
   - **Justification**: Needed to monitor network connectivity transitions (Wi-Fi, cellular, offline) to gracefully handle tunnel reconnection and inform UI connection indicators.
3. **`android.permission.FOREGROUND_SERVICE`**, **`FOREGROUND_SERVICE_SPECIAL_USE`** and **`FOREGROUND_SERVICE_DATA_SYNC`**:
   - **Justification:**
     - `ServerService`, the owner-started always-on node host, runs as a `specialUse` foreground service. This changed on 2026-12-07: `dataSync` is stopped after 6 h per 24 h on Android 15+, which an always-on node cannot meet.
     - `P2PClientService`, which handles bounded client file transfers, stays on `dataSync`.
   - **Manifest:** the `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` property carries the Play-reviewed explanation.
   - **Battery optimization (2026-12-07 device evidence):** some OEMs (vivo, Android 16) freeze non-exempt apps even with a foreground service, which disables their wake locks.
     - The Home card opens `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` (the list screen) so the owner can opt in.
     - The app does not request `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
4. **`android.permission.POST_NOTIFICATIONS`**:
   - **Justification**: Required on Android 13+ (API 33+) to display the mandatory ongoing foreground service notification displaying node status, active transfers, and the cancel action.
5. **`android.permission.RECEIVE_BOOT_COMPLETED`**:
   - **Justification**: Enables `BootReceiver` to evaluate `AndroidLifecyclePolicy` and restart the storage node across device reboots only if explicitly enabled by the owner and authorized by valid credentials.
6. **`android.permission.WAKE_LOCK`**:
   - **Justification**: Standard dependency requirement for AndroidX WorkManager background task execution during active file sync jobs.

---

## 3. SDK Audit & Elimination of Unused Dependencies

### Dead SDKs Removed

1. **Google Mobile Ads (AdMob / `play-services-ads:23.0.0`)**:
   - **Audit Result**: Zero advertising code exists in the repository. No ad banners, interstitials, or reward videos are instantiated.
   - **Action**: Completely removed `com.google.android.gms:play-services-ads` dependency and the dead metadata tag `com.google.android.gms.ads.APPLICATION_ID` (`ca-app-pub-2093403233028868~6019383556`).
   - **Benefits**: Prevents advertising ID collection, removes third-party ad tracking, shrinks APK size, and ensures full compliance with Play Store family/privacy declarations.

2. **Firebase Messaging & Firebase BOM (`firebase-messaging`, `firebase-bom:32.4.0`)**:
   - **Audit Result**: Zero Firebase code exists in the repository. No push notification listeners, token registration, or FCM services are implemented.
   - **Action**: Removed `firebase-bom`, `firebase-messaging`, and the `com.google.gms.google-services` plugin from both root and app Gradle configurations.
   - **Benefits**: Eliminates Google Play Services background initialization and telemetry dependencies.

### Retained SDKs

1. **Stream WebRTC Android (`io.getstream:stream-webrtc-android:1.3.10`)**:
   - **Purpose**: Core native WebRTC stack enabling direct peer-to-peer DataChannels between Android nodes and web/Android clients.
   - **16 KB Compatibility**: Verified LOAD segment alignment `0x4000` (16 KB page-size ready).
2. **ZXing Android Embedded (`com.journeyapps:zxing-android-embedded:4.3.0`)**:
   - **Purpose**: QR code scanner for pairing local devices and node invitations.

---

## 4. Backup & Data Extraction Policy

To ensure that credentials, node identities, and device-bound SAF grants are never inadvertently restored to a foreign device (where Keystore keys would be absent and SAF content URIs would be invalid):

### Android 12+ (API 31+) Rules (`data_extraction_rules.xml`)
Both `<cloud-backup>` and `<device-transfer>` explicitly exclude:
- `NodeAuthSettings.xml` (credentials, PBKDF2 salt, active sessions, invites, profile data)
- `cloud_storage_app.xml` (persisted SAF tree URI, node ID, relay base URL)
- All root, file, and database storage domains

### Legacy Android (< API 31) Rules (`backup_rules.xml`)
- `android:allowBackup="false"` is declared on `<application>`.
- `android:fullBackupContent="@xml/backup_rules"` is provided to explicitly exclude `NodeAuthSettings.xml` and `cloud_storage_app.xml` on older OS levels.

---

## 5. Protected Release Signing Configuration

Release builds must never use debug keys, and signing credentials must never be committed to source control:
- Configuration reads from `local.properties` or environment variables:
  - `RELEASE_KEYSTORE_PATH` (or `RELEASE_STORE_FILE`)
  - `RELEASE_KEYSTORE_PASSWORD` (or `RELEASE_STORE_PASSWORD`)
  - `RELEASE_KEY_ALIAS`
  - `RELEASE_KEY_PASSWORD`
- If release signing properties are present and the keystore file exists, Gradle configures the `release` signingConfig.
- If `REQUIRE_RELEASE_SIGNING=true` is set (e.g. in CI release pipelines) and signing inputs are missing, Gradle fails closed with a descriptive `GradleException`.
- Debug signing is never silently applied to release builds.

---

## 6. Android Launcher Icons

The application now declares both standard and round adaptive icons in `AndroidManifest.xml`:
- `android:icon="@mipmap/ic_launcher"`
- `android:roundIcon="@mipmap/ic_launcher_round"`
- Adaptive icon definitions in `app/src/main/res/mipmap-anydpi-v26/`:
  - `ic_launcher.xml`
  - `ic_launcher_round.xml`
- Uses `@color/ic_launcher_background` (`#0F7896`) and `@drawable/ic_launcher_foreground` (custom vector graphic featuring the brand cloud and OTG storage node motif).
- Density mipmaps (`mdpi`, `hdpi`, `xhdpi`, `xxhdpi`, `xxxhdpi`) provide fallback launcher graphics for legacy pre-Oreo Android devices.

---

## 7. 16 KB Page-Size ELF Alignment Verification

Android 15+ introduces support for 16 KB page sizes. All native shared libraries (`.so`) packaged in the APK must have their PT_LOAD segments aligned to at least `0x4000` (16,384 bytes).
- All packaged native libraries in `lib/arm64-v8a/` and `lib/x86_64/` (from WebRTC) are inspected by `scripts/verify_artifacts.py`.
- Alignment is verified to be `>= 16384` bytes (`0x4000`), ensuring complete compatibility on 16 KB devices and emulators.
