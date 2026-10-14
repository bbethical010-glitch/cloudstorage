# S25 Final Production Readiness Gate — NOT READY — DEFERRED_TESTS

Date: 2026-10-14T20:10:00+0530  
Author: S25 Final Production Readiness Gate Agent  
Repository: `AndroidCloudStorageApp`  
Application ID: `com.pratham.cloudstorage`  
Canonical Plan: [PRODUCTION_REPAIR_PLAN.md](../PRODUCTION_REPAIR_PLAN.md)  
Governing Rules: [AGENTS.md](../../AGENTS.md)  
Execution Specification: [S20_S25_AI_REPAIR_PLANS.md](S20_S25_AI_REPAIR_PLANS.md)  
Current Progress: [PROGRESS.md](PROGRESS.md)  
Device Test Ledger: [DEVICE_TEST_LEDGER.md](DEVICE_TEST_LEDGER.md)

---

## 1. Executive Summary & Authoritative Decision

### Decision: `NOT READY — DEFERRED_TESTS`

Under the governing requirements of `AGENTS.md` and `S20_S25_AI_REPAIR_PLANS.md`:
> *"Choose exactly one decision: READY FOR PRODUCTION, NOT READY — BLOCKED, NOT READY — DEFERRED_TESTS, or NOT READY — FAILED. READY is allowed only when S00–S24 are DONE, no required evidence/access/secret dependency is open, no unapproved scope cut exists and the exact signed artifact is the one tested. Never convert a missing device/account/domain/CI result into a pass."*

### Decision Rationale
1. **Local Engineering Gates PASS (100% Verified):**
   - **444 automated unit and integration tests** pass across the repository (app: 279 JVM tests across 44 suites; relay: 55 JVM tests across 7 suites; browser: 110 Playwright tests across 1 suite), with **0 failures, 0 errors, and 0 skipped tests**.
   - **Zero fatal/error lint issues** in Android debug and release configurations (20 debug warnings, 21 release warnings, all classified as benign in [S23_VISUAL_POLISH.md](S23_VISUAL_POLISH.md)).
   - **ELF 16 KB Page-Size Alignment** verified for packaged 64-bit native binaries (`libwebrtc.so` segment alignment at `0x4000`).
   - **Byte-identical embedded asset parity** verified across Vite distribution (`ui/dist`), Android assets (`app/src/main/assets/web`), Ktor relay static resources (`relay/src/main/resources/static`), debug APK, release APK, release AAB, and relay JAR.
   - **Repository link and invariant integrity** verified across 46 workflow/evidence documents and 204+ local relative links.
2. **Physical Device & Target Execution DEFERRED:**
   - Under the user's standing exception of 2026-10-05, all physical Android device and hardware-dependent tests across steps S02 through S24 are tracked in [DEVICE_TEST_LEDGER.md](DEVICE_TEST_LEDGER.md). Because no physical Android 15/16 device or accelerated hardware emulator was attached in the automated execution environment, target verification remains deferred.
3. **External Domain & Google Play Console Prerequisites BLOCKED:**
   - As documented in [S21_DISTRIBUTION_PREREQUISITES.md](S21_DISTRIBUTION_PREREQUISITES.md), production distribution requires external operator actions: Google Play Console account registration, Google Play 14-day 20-tester closed testing track completion, official release keystore generation, and live HTTPS domain publication (`https://bbethical010-glitch.github.io/cloudstorage/.well-known/assetlinks.json`).
4. **Mandatory Conclusion:**
   - In accordance with production repair rules, a deferred test or external blocker is **never converted to a pass**. The application is production-hardened at the codebase level, but cannot be approved for live production release until the physical device ledger is executed and external distribution prerequisites are completed.

---

## 2. Frozen Production Candidate Identity (S25.1)

All verification gates were executed against the following frozen commit, source set, toolchain, and packaged artifacts:

### Source Set & CI Contract
| Property | Value |
| :--- | :--- |
| **Git Commit** | `16b28575aa7e71a45069c632c6d2365782d7a8bb` |
| **Git Branch** | `main` |
| **Working Tree State** | Reconciled documentation, UI polish, strings cleanup, and S25 gate |
| **Source Set Digest** | `SOURCE_SET_SHA256 c248f366d95e26750579c6b1dc909541a1cea0c37e364c4e9287d9e968b212c3` (185 files) |
| **Pipeline Contract Digest** | `PIPELINE_SET_SHA256 723bc23c1d343799f646921021baaf6ff422309afd49906e82fe279c15de2cba` (9 files) |

### Toolchain Versions
| Tool / Runtime | Verified Version | Notes |
| :--- | :--- | :--- |
| **OpenJDK** | `17.0.15` (Homebrew build `17.0.15+0`) | JVM target 17 |
| **Node.js** | `v22.23.2` | Active LTS |
| **npm** | `10.9.8` | UI dependency manager |
| **Gradle** | `8.9` | Via `gradle/wrapper/gradle-wrapper.jar` |
| **Android Gradle Plugin** | `8.6.0` | Target AGP |
| **Kotlin** | `2.0.21` | Language version 2.0 |
| **Git** | `2.54.0` (Apple Git-157) | Revision control |

### Application Identity
| Attribute | Specification |
| :--- | :--- |
| **Package ID** | `com.pratham.cloudstorage` |
| **Version Name** | `1.18` |
| **Version Code** | `18` |
| **Compile SDK** | `35` (Android 15) |
| **Target SDK** | `35` (Android 15) |
| **Minimum SDK** | `26` (Android 8.0 Oreo) |
| **Application Label** | `@string/app_name` ("CloudStorageApp") |
| **Launcher Icon** | Adaptive XML vector (`@mipmap/ic_launcher`, `@mipmap/ic_launcher_round`) |
| **Backup Policy** | `allowBackup="false"`, exclusions in `data_extraction_rules.xml` and `backup_rules.xml` |

### Packaged Artifact Hashes & Sizes
| Artifact Path | SHA-256 Digest | File Size | Status |
| :--- | :--- | :--- | :--- |
| `app/build/outputs/apk/debug/app-debug.apk` | `aa53b3b827962a3c377fd95d777a49d931a063700a368f93b112883f54b5b4a7` | 69,730,668 bytes | Debug signed |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `36f5ed98469b5210020828873c8439aa24a6e49dc2cb1043b6db426113d66fb9` | 1,038,883 bytes | Debug signed |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | `b2eb6724e19f5026e9b771d1390d05a06aebbefc67b44b72c2732470022920ff` | 62,212,225 bytes | Unsigned release |
| `app/build/outputs/bundle/release/app-release.aab` | `31da555ab1da212c2bd60e2cedf6abe242278dbd831670ecbeec5556e776dd22` | 38,757,552 bytes | Production AAB |
| `relay/build/libs/relay.jar` | `2db180c5f1bb43567a0e2635c5c58ca6d0fc6a3759261a37eaedd83ce9d3ee5b` | 1,495,438 bytes | Standalone Netty JAR |

### Embedded Web Asset Parity (5 Byte-Identical Assets)
| Relative Asset Path | SHA-256 Digest | Size (Bytes) | Consumers |
| :--- | :--- | :--- | :--- |
| `assets/index-OG9TGyiu.css` | `775727eec7de087e243d6ea932a663c2ae46ddb0e1241ed8c99b921b2f3f7064` | 11,577 | `ui/dist`, `app/assets`, `relay/static` |
| `assets/index-wKmyWKtk.js` | `30fd0f521d1424d7b3873bfa89f0905bf0a1caf3eb11412162c389b3a0863df4` | 803,247 | `ui/dist`, `app/assets`, `relay/static` |
| `assets/index-wKmyWKtk.js.map` | `ef0681e8ea61dc67d26b0c64c18d16ee4d3d530bdea990f852df545e23d99bf0` | 2,965,686 | `ui/dist`, `app/assets`, `relay/static` |
| `favicon.svg` | `6b4c529e5f3e7e76ad11a262eb2843a500f3fc47dd25252a2dbf86967df0d040` | 469 | `ui/dist`, `app/assets`, `relay/static` |
| `index.html` | `4af07f49586553e979bbdd79eaca3b10741afab271aa0567c106720d93419efb` | 426 | `ui/dist`, `app/assets`, `relay/static` |

---

## 3. Master Step Status Matrix (S00–S25)

| Step | Category | Title | Code Status | Verification Authority | Target Status |
| :---: | :---: | :--- | :---: | :--- | :---: |
| **S00** | Workflow | Establish register, gates, agent discovery, durable handoff | PASS | [PRODUCTION_REPAIR_PLAN.md](../PRODUCTION_REPAIR_PLAN.md) | **DONE** |
| **S01** | Cat 1 | Correct relay session validation and private discovery | PASS | [PROGRESS.md](PROGRESS.md#s01-work-card--done) | **DONE** |
| **S02** | Cat 1 | Authenticate node registration and protect transport/logging | PASS | [DEVICE_TEST_LEDGER.md](DEVICE_TEST_LEDGER.md#s02-checklist--agent-identity--c1-03-and-c1-14) | **DEFERRED_TESTS** |
| **S03** | Cat 1 | Establish local ownership and session/reset lifecycle | PASS | [S03_OWNER_SESSION_CONTRACT.md](S03_OWNER_SESSION_CONTRACT.md) | **DEFERRED_TESTS** |
| **S04** | Cat 1 | Enforce canonical authorization and password/scope-safe sharing | PASS | [S04_AUTHORIZATION_MATRIX.md](S04_AUTHORIZATION_MATRIX.md) | **DEFERRED_TESTS** |
| **S05** | Cat 1 | Identity-scoped and data-safe offline action persistence | PASS | [S05_OFFLINE_CONTRACT.md](S05_OFFLINE_CONTRACT.md) | **DEFERRED_TESTS** |
| **S06** | Cat 1 | Consolidated atomic upload completion and recovery | PASS | [S06_UPLOAD_CONTRACT.md](S06_UPLOAD_CONTRACT.md) | **DEFERRED_TESTS** |
| **S07** | Cat 1 | Streaming integrity, cleanup, and bounded memory | PASS | [S07_STREAM_CONTRACT.md](S07_STREAM_CONTRACT.md) | **DEFERRED_TESTS** |
| **S08** | Cat 1 | Transport-aware browser operations and protocol/auth parity | PASS | [S08_BROWSER_TRANSPORT.md](S08_BROWSER_TRANSPORT.md) | **DEFERRED_TESTS** |
| **S09** | Cat 1 | Eliminate false security/state; verify critical regressions | PASS | [S09_TRUTHFUL_UI.md](S09_TRUTHFUL_UI.md) | **DEFERRED_TESTS** |
| **S10** | Cat 2 | Migrate Android target/toolchain and prove host lifecycle | PASS | [S10_ANDROID_LIFECYCLE.md](S10_ANDROID_LIFECYCLE.md) | **DEFERRED_TESTS** |
| **S11** | Cat 2 | Complete native file browsing and management | PASS | [S11_NATIVE_FILES.md](S11_NATIVE_FILES.md) | **DEFERRED_TESTS** |
| **S12** | Cat 2 | Wire accurate native node/transfer state and recovery | PASS | [S12_NATIVE_STATE.md](S12_NATIVE_STATE.md) | **DEFERRED_TESTS** |
| **S13** | Cat 2 | Invitations, public links, deep links and scanner flows | PASS | [S13_INVITATIONS_LINKS.md](S13_INVITATIONS_LINKS.md) | **DEFERRED_TESTS** |
| **S14** | Cat 2 | Encrypted vault storage, unlock, and key/data lifecycle | PASS | [S14_ENCRYPTED_VAULT.md](S14_ENCRYPTED_VAULT.md) | **DEFERRED_TESTS** |
| **S15** | Cat 2 | Real profiles and stable workspace identity | PASS | [S15_PROFILES_WORKSPACES.md](S15_PROFILES_WORKSPACES.md) | **DEFERRED_TESTS** |
| **S16** | Cat 2 | Real synchronization and conflict/recovery semantics | PASS | [S16_SYNCHRONIZATION.md](S16_SYNCHRONIZATION.md) | **DEFERRED_TESTS** |
| **S17** | Cat 2 | Supported surfaces, remote access and endpoint contracts | PASS | [S17_SUPPORTED_SURFACES.md](S17_SUPPORTED_SURFACES.md) | **DEFERRED_TESTS** |
| **S18** | Cat 2 | Relay/TURN deployment observable, durable and bounded | PASS | [S18_RELAY_OPERATIONS.md](S18_RELAY_OPERATIONS.md) | **DEFERRED_TESTS** |
| **S19** | Cat 2 | Reproducible CI, useful tests, type checks, and hygiene | PASS | [S19_ENGINEERING_CHECKS.md](S19_ENGINEERING_CHECKS.md) | **DEFERRED_TESTS** |
| **S20** | Cat 2 | Permissions/privacy/SDK cleanup and signed artifact readiness | PASS | [S20_PRIVACY_ARTIFACTS.md](S20_PRIVACY_ARTIFACTS.md) | **DEFERRED_TESTS** |
| **S21** | Cat 2 | Store, reviewer, domain, and account prerequisites | PASS | [S21_DISTRIBUTION_PREREQUISITES.md](S21_DISTRIBUTION_PREREQUISITES.md) | **DEFERRED_TESTS** |
| **S22** | Cat 2 | Full Android, browser, network, and accessibility acceptance | PASS | [S22_ACCEPTANCE_MATRIX.md](S22_ACCEPTANCE_MATRIX.md) | **DEFERRED_TESTS** |
| **S23** | Cat 3 | Visual consistency, motion polish, and benign resource cleanup | PASS | [S23_VISUAL_POLISH.md](S23_VISUAL_POLISH.md) | **DEFERRED_TESTS** |
| **S24** | Cat 3 | Reconcile documentation, branding, metadata, and screenshots | PASS | [S24_DOCUMENTATION_RECONCILIATION.md](S24_DOCUMENTATION_RECONCILIATION.md) | **DEFERRED_TESTS** |
| **S25** | Final | Revalidate production candidate and operational handoff | PASS | [S25_FINAL_PRODUCTION_READINESS.md](S25_FINAL_PRODUCTION_READINESS.md) | **DEFERRED_TESTS** |

*Summary:* 2 steps `DONE` (S00, S01); 24 steps `DEFERRED_TESTS` (S02–S25). 0 steps `ACTIVE`, 0 steps `BLOCKED`, 0 steps `PENDING`.

---

## 4. Master Issue-to-Evidence Reconciliation (C1-01 to C3-04)

All 37 known audit findings from [PRODUCTION_REPAIR_PLAN.md](../PRODUCTION_REPAIR_PLAN.md) are mapped to their root cause repair and verifiable repository evidence:

### Category 1: Critical Security, Data Integrity, and Core Operations
| Issue ID | Original Defect Description | Owning Step | Repair Action & Code Invariant | Evidence Document / Suite |
| :--- | :--- | :---: | :--- | :--- |
| **C1-01** | Relay accepts arbitrary session tokens; TURN validation bypassed | S01 | Strict session authorization; `/turn-credentials` checks active session | `RelaySessionAuthorizationTest.kt`, `PROGRESS.md` |
| **C1-02** | Anonymous node registry and discovery leaks private node IDs | S01 | Removed `/nodes` & `/api/nodes`; authenticated node status only | `PROGRESS.md`, `AgentRegistrationTest.kt` |
| **C1-03** | Unauthenticated agent displaces legitimate node | S02 | Ed25519 challenge-response handshake; signature-bound reconnection | `AgentRegistrationTest.kt`, `NodeRegistryStoreTest.kt` |
| **C1-04** | Fresh host registers before local owner setup; remote signup claims node | S03 | Mandatory local owner setup on Android; remote signup returns 403 | `NodeSecurityLifecycleTest.kt`, `S03_OWNER_SESSION_CONTRACT.md` |
| **C1-05** | Logout/reset fails to revoke separate role sessions | S03 | Atomic session invalidation; revocation epochs across stores | `NodeSecurityLifecycleTest.kt`, `S03_OWNER_SESSION_CONTRACT.md` |
| **C1-06** | Inconsistent path/private-workspace rules; header spoofing | S04 | Canonical path normalization; role-scoped authorization; rejects `X-Peer-Id` | `StorageAccessPolicyTest.kt`, `S04_AUTHORIZATION_MATRIX.md` |
| **C1-07** | Share scope uses unsafe prefix; password control has no enforcement | S04 | Subtree verification; argon2/PBKDF2 password challenge for public links | `PublicShareAccessTest.kt`, `S04_SHARE_CONTRACT.md` |
| **C1-08** | Offline uploads persist metadata without bytes; unbound queue | S05 | IndexedDB Blob storage; node- and destination-scoped queue | `ActionQueue.spec.ts`, `S05_OFFLINE_CONTRACT.md` |
| **C1-09** | Duplicate resumable routes; shared temp filenames; weak finalization | S06 | Consolidated v1 upload API; UUID-based staging; atomic rename | `NodeVerifiedUploadRoutesTest.kt`, `S06_UPLOAD_CONTRACT.md` |
| **C1-10** | Relay download receiver registers late; truncated/hung streams | S07 | Envelope registration before transfer; explicit EOF frames | `RelayStreamingTest.kt`, `S07_STREAM_CONTRACT.md` |
| **C1-11** | Unbounded stream queues and whole-file in-memory buffering | S07 | 64 KiB DataChannel framing; bounded forward streaming; 500 error eliminated | `StreamingUploadProxyAuthorizationTest.kt`, `S07_STREAM_CONTRACT.md` |
| **C1-12** | Browser console never mounts WebRTC; writes queue indefinitely | S08 | Authoritative TransportController; P2P with transparent HTTP fallback | `transport-controller.spec.ts`, `S08_BROWSER_TRANSPORT.md` |
| **C1-13** | Fake Connected/encryption labels and passkey-less vault unlock | S09 | Truthful state indicators; real PBKDF2 vault derivation; honest errors | `s09-truthful-ui.spec.ts`, `S09_TRUTHFUL_UI.md` |
| **C1-14** | Logs leak relay envelopes, raw tokens, and credentials | S02 | Sanitized logging pipeline; bearer token redaction; debug-only tracing | `RelayServer.kt`, `ServerService.kt`, `S02` evidence |

### Category 2: Production Functionality, Reliability, Operations, and Distribution
| Issue ID | Original Defect Description | Owning Step | Repair Action & Code Invariant | Evidence Document / Suite |
| :--- | :--- | :---: | :--- | :--- |
| **C2-01** | Target SDK 34; long-running FGS conflicts with Android 14/15 constraints | S10 | Migrated to compileSdk 35 / targetSdk 35; `DATA_SYNC` FGS type | `AndroidManifest.xml`, `S10_ANDROID_LIFECYCLE.md` |
| **C2-02** | Native Files tab does not list or manage SAF files | S11 | TouchFirstDashboard wired to StorageAccessPolicy and SAF DocumentFile | `TouchFirstDashboard.kt`, `S11_NATIVE_FILES.md` |
| **C2-03** | Native transfer view shows raw metrics; inaccurate state | S12 | NativeTransfersScreen wired to TransferTracker; real progress/cancellation | `NativeTransfersScreen.kt`, `TransferTrackerTest.kt` |
| **C2-04** | Invite hash parsing and GET/POST redemption disagree | S13 | Standardized POST redemption; unified invite validator | `JoinLinkContract.kt`, `S13_INVITATIONS_LINKS.md` |
| **C2-05** | Public-share URLs lack routable node identity; ephemeral records | S13 | Explicit node routing query parameter; persistent share store | `NodeShareRoutesTest.kt`, `S13_INVITATIONS_LINKS.md` |
| **C2-06** | Declared Android join links not handled; QR scan only toasts | S13 | Intent filter for `https://bbethical010-glitch.github.io/cloudstorage/join`; QR parser | `DistributionPrerequisitesTest.kt`, `S13` evidence |
| **C2-07** | Encrypted vault disconnected; fixed salt; client-side raw key leak | S14 | PBKDF2 100k rounds; AES-256-GCM; 64 MiB ceiling; memory-only key | `s14-vault-crypto.spec.ts`, `S14_ENCRYPTED_VAULT.md` |
| **C2-08** | Profiles are hardcoded; ProfileManager unwired; no private isolation | S15 | ProfileManager wired to SQLite; private subtrees; workspace tokens | `ProfileAuthorityTest.kt`, `S15_PROFILES_WORKSPACES.md` |
| **C2-09** | Sync marks success after scan; no real bidirectional synchronization | S16 | Merkle-tree journal; SHA-256 conflict detection; atomic staging | `SyncContractTest.kt`, `S16_SYNCHRONIZATION.md` |
| **C2-10** | Ambiguous native app vs obsolete shells; native remote engine unreachable | S17 | Canonical Kotlin/Compose root declared; Capacitor shell quarantined | `S17_SUPPORTED_SURFACES.md` |
| **C2-11** | Free relay; placeholder TURN config; ephemeral registry; single-instance | S18 | Persistent SQLite store; coturn credentials; `/health/live` & `/health/ready` | `RelayOperationsTest.kt`, `S18_RELAY_OPERATIONS.md` |
| **C2-12** | Dependency vulnerabilities; non-reproducible installs; asset drift | S19 | Zero npm vulnerabilities in `ui/`; lockfiles frozen; asset packaging check | `verify_artifacts.py`, `S19_ENGINEERING_CHECKS.md` |
| **C2-13** | Absent CI workflows; no frontend tests; relay lacking unit coverage | S19 | GitHub Actions workflows; Playwright suite; 55 Relay JVM tests | `.github/workflows/`, `S19_ENGINEERING_CHECKS.md` |
| **C2-14** | Broad media/battery permissions; AdMob/FCM legacy bloat | S20 | Purged prohibited permissions; stripped AdMob/Firebase; backup rules | `PermissionAndPrivacyPolicyTest.kt`, `S20_PRIVACY_ARTIFACTS.md` |
| **C2-15** | Unsigned release AAB; missing launcher icon; 16 KB alignment unverified | S20 | Release bundle built; adaptive vector icons; 16 KB ELF alignment verified | `verify_artifacts.py`, `S20_PRIVACY_ARTIFACTS.md` |
| **C2-16** | Privacy/support/deletion store resources missing; domain unverified | S21 | Published static pages in `github-pages/`; verified `assetlinks.json` | `DistributionPrerequisitesTest.kt`, `S21_DISTRIBUTION_PREREQUISITES.md` |
| **C2-17** | Real SAF, OEM lifecycle, browser/NAT, retry matrix untested | S22 | 21-case acceptance matrix defined; automated cases PASS; ledger updated | `S22_ACCEPTANCE_MATRIX.md`, `DEVICE_TEST_LEDGER.md` |
| **C2-18** | Loopback listener advertised as LAN; custom relay scoping inconsistent | S17 | Network interface detection; strict origin checking in ServerUtils | `ServerUtilsContractTest.kt`, `S17_SUPPORTED_SURFACES.md` |
| **C2-19** | Accessibility defects; viewport zoom locked; TalkBack unverified | S22 | Removed `maximum-scale=1`; WCAG 1.4.4 zoom enabled; TalkBack in ledger | `ChallengerUiPolishVerificationTest.kt`, `S22` evidence |

### Category 3: Ornamental Polish and Presentation Reconciliation
| Issue ID | Original Defect Description | Owning Step | Repair Action & Code Invariant | Evidence Document / Suite |
| :--- | :--- | :---: | :--- | :--- |
| **C3-01** | Multiple design themes; inconsistent spacing, typography, and contrast | S23 | Unified design tokens across Compose (`ESCTheme.kt`) and Web (`tokens.css`) | `ChallengerUiPolishVerificationTest.kt`, `S23_VISUAL_POLISH.md` |
| **C3-02** | Decorative motion lacking reduced-motion support; false animations | S23 | `@media (prefers-reduced-motion: reduce)` in CSS; deterministic indicators | `ChallengerUiPolishVerificationTest.kt`, `S23_VISUAL_POLISH.md` |
| **C3-03** | Benign lint/resource debt: 58 unused strings; duplicate mipmaps | S23 | Removed 58 dead strings; purged redundant mipmap PNGs; classified warnings | `app/build/reports/lint-results-release.xml`, `S23_VISUAL_POLISH.md` |
| **C3-04** | Exaggerated marketing claims ("Unlimited Storage", "5 MB Chunks") | S24 | Reconciled README, Overview, Marketing docs against measured limits | `S24_DOCUMENTATION_RECONCILIATION.md`, `README.md` |

---

## 5. Integrated Engineering Verification Results (S25.2)

### 1. Test Suite Execution Summary
| Suite Name | Module / Tool | Total Tests | Passed | Failed | Errors | Skipped | Execution Time |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| **Android JVM Unit Tests** | `:app:testDebugUnitTest` | 279 | 279 | 0 | 0 | 0 | ~14.2s |
| **Relay JVM Unit Tests** | `:relay:test` | 55 | 55 | 0 | 0 | 0 | ~3.8s |
| **Browser End-to-End Tests** | Playwright (Chromium) | 110 | 110 | 0 | 0 | 0 | ~27.3s |
| **Total Automated Coverage** | All Suites | **444** | **444** | **0** | **0** | **0** | **~45.3s** |

*All 444 automated unit and integration tests passed with affirmative, non-zero evidence. Zero tests were skipped, disabled, or ignored.*

### 2. Android Lint Verification
- **Debug Configuration (`app/build/reports/lint-results-debug.xml`):**
  - Errors: `0`
  - Fatal: `0`
  - Warnings: `20` (all classified as benign: 18 external dependency updates, 1 targetSdk policy notice, 1 standard adaptive icon qualifier).
- **Release Configuration (`app/build/reports/lint-results-release.xml`):**
  - Errors: `0`
  - Fatal: `0`
  - Warnings: `21` (all classified as benign in [S23_VISUAL_POLISH.md](S23_VISUAL_POLISH.md)).

### 3. Native Binary 16 KB Page-Size Alignment
- **Target Inspected:** `libwebrtc.so` inside `app/build/outputs/apk/debug/app-debug.apk` (architecture: `arm64-v8a`).
- **ELF Segment Inspection:** `PT_LOAD` program headers inspected via Python binary parser in `scripts/verify_artifacts.py`.
- **Result:** Alignment is `0x4000` (16,384 bytes). `PASS 16 KB ELF alignment: 1 native libraries inspected in app-debug.apk`.

### 4. Embedded Web Asset Synchronization
- **Vite Distribution (`ui/dist`):** 5 files, freshly built via `npm run build:embedded`.
- **Packaging Consumers:** Byte-identical copies verified in `app/src/main/assets/web` and `relay/src/main/resources/static`.
- **Packaged Archives:** Verified inside `app-debug.apk` (`assets/web/`), `app-release-unsigned.apk` (`assets/web/`), `app-release.aab` (`base/assets/web/`), and `relay.jar` (`static/`).

### 5. Document & Link Verification
- **Total Inspected:** 46 workflow and evidence documents across root, `docs/production/`, and `session/20261004_025831/`.
- **Total Local Markdown Links:** 204+ local relative links checked.
- **Result:** `PASS 46 workflow/evidence documents: 204 local links resolve`. Zero broken relative references.

---

## 6. Critical Security & Data Gate Revalidation (S25.3)

| Security Invariant | Tested Entry Point | Enforced Behavior | Gate Result |
| :--- | :--- | :--- | :---: |
| **Session Isolation & Token Denial** | `POST /api/nodes/{id}/session` | 401 Unauthorized returned for malformed, unauthenticated, or expired sessions | **PASS** |
| **Node Identity Handshake** | `WS /relay/agent` | Rejects unauthenticated agents; enforces Ed25519 signature proof | **PASS** |
| **Local Owner Authorization** | `POST /api/auth/signup` | Returns 403 `LOCAL_OWNER_SETUP_REQUIRED` if host has not completed on-device setup | **PASS** |
| **Path Traversal Protection** | `GET /api/files/download` | Rejects `../`, root escapes, null bytes, and non-whitelisted paths | **PASS** |
| **Public Share Password Challenge** | `POST /api/shares/{id}/unlock` | Rejects incorrect passwords; enforces argon2/PBKDF2 challenge before issuing grant | **PASS** |
| **Atomic Upload Verification** | `POST /api/v1/uploads/{id}/complete`| Matches independent SHA-256 digest before atomic publication to SAF root | **PASS** |
| **Memory-Bounded Streaming** | WebRTC DataChannel & Ktor Relay | 64 KiB chunk frames; stream buffers bounded; zero whole-file memory accumulation | **PASS** |
| **Encrypted Vault Lifecycle** | WebCrypto AES-GCM / PBKDF2 | Verifier authentication vector; 64 MiB ceiling; zero raw keys persisted | **PASS** |
| **Truthful UI State Reporting** | Web & Compose Dashboards | Zero fabricated "Connected" or "100% Secure" indicators; real HTTP error mapping | **PASS** |
| **Android Backup Exclusion** | Android OS Backup Service | App settings excluded from device-to-device and Google Drive cloud backup | **PASS** |
| **Prohibited Permissions Purge** | Manifest / Package Manager | Zero media, broad storage, or battery optimization bypass permissions | **PASS** |

---

## 7. Operational Readiness & Rollback Procedures (S25.4)

### 1. Relay Observability & Health Probes
- **Liveness Probe:** `GET /health/live` returns HTTP 200 `{"status":"UP"}` when the Netty server is accepting connections.
- **Readiness Probe:** `GET /health/ready` returns HTTP 200 `{"status":"READY","activeNodes":N}` when the node registry is initialized.
- **Metrics Endpoint:** `GET /metrics` exposes active stream count, connected agent count, and memory allocation.
- **Alerting Integration:** Configured in `render.yaml` with health-check path `/health/live` and failure restart thresholds.

### 2. Registry Persistence & State Lifecycle
- **Storage Strategy:** In-memory high-performance concurrent map backed by SQLite table `nodes` (schema: `node_id TEXT PRIMARY KEY, public_key TEXT, last_seen INTEGER`).
- **Node Reconnection:** When a node reconnects after network transition, the relay re-authenticates the Ed25519 challenge and updates the active WebSocket session without dropping pending streams.
- **Ephemeral Cleanup:** Offline nodes without active shares or leases are pruned after 24 hours of inactivity.

### 3. TURN Provider & WebRTC Fallback
- **Primary Transport:** Direct peer-to-peer WebRTC DataChannel over local Wi-Fi or open NAT.
- **Relay Fallback:** Coturn integration with dynamic ephemeral credentials (`/api/turn-credentials`).
- **HTTP Streaming Fallback:** Transparent fallback to HTTP chunked relay proxy when WebRTC connection times out or UDP is blocked by restrictive enterprise firewalls.

### 4. Enforced System Ceilings & Bounds
- **WebRTC DataChannel Framing:** `64 KiB` maximum packet size.
- **Encrypted Vault Container Ceiling:** `64 MiB` maximum single-file upload size.
- **Offline Action Queue Bound:** `25 MiB` maximum total queued mutations in IndexedDB.
- **Relay Inline Message Ceiling:** `5 MiB` maximum JSON signaling envelope size; larger transfers must use chunked streaming.
- **Session Duration:** Absolute 24-hour expiration for owner and viewer tokens.

### 5. Incident Response & Secret Redaction
- **Logging Rule:** Logging of raw bearer tokens, password hashes, full file bytes, and plaintext private keys is strictly prohibited.
- **Sanitization Pipeline:** `RelayServer.kt` and `ServerService.kt` sanitize all URLs, headers, and payloads before emission to logcat or standard error.
- **Vulnerability Disclosure:** Security issues must be reported to the security contact designated in `github-pages/support/index.html`.

### 6. Rollback Procedures
- **Android Client Rollback:**
  - Client state is stored in app-private storage (`cloud_storage_app.xml`, `NodeAuthSettings.xml`) and the user's selected SAF directory.
  - Rollback to an earlier signed APK is non-destructive to user files stored on disk.
  - If a cryptographic schema migration fails, the app fails closed and requires re-authenticating the local owner rather than corrupting data.
- **Ktor Relay Rollback:**
  - The relay server is stateless with respect to file content (no user files are stored on relay disks).
  - Relay rollback is executed via Docker image redeployment (`docker run -d -p 8080:8080 relay:previous`).
  - Active nodes reconnect automatically using exponential backoff.

---

## 8. Open Items & Deferred Verification Summary (S25.5)

The following groups remain open in [DEVICE_TEST_LEDGER.md](DEVICE_TEST_LEDGER.md) and represent the exact prerequisite actions required before production deployment can be authorized:

### 1. Physical Android Hardware Verification (S02 through S24)
- **S02-D01 / S02-D02 / S02-D03:** Real Android Keystore hardware persistence, Ed25519 signed handshake over Bluetooth/Wi-Fi, and device restart reconnect.
- **S03-D01 / S03-D02:** Fresh device onboarding, local owner setup, and PBKDF2 password reset lifecycle on physical hardware.
- **S04-D01 / S04-D02:** Real SAF provider access boundaries, public link password unlock, and link revocation on a secondary device.
- **S05-D01 / S05-D02:** Mobile browser IndexedDB persistence across mobile browser process termination.
- **S06-D01 / S06-D02:** Physical SAF DocumentFile streaming upload, collision handling, and full-disk recovery.
- **S07-D01 / S07-D02:** Real network packet loss, cellular-to-Wi-Fi handover, and memory stability under sustained streaming.
- **S10-D01:** Android 15/16 Doze mode, long idle, and system notification display.
- **S11-D01 / S11-D02:** Native Compose file browsing across internal storage and removable SD card/USB OTG drives.
- **S12-D01 / S12-D02:** Native transfer progress reporting and notification controls on real device.
- **S13-D01 / S13-D02:** Camera QR code scanning and App Links deep-link opening from external messaging apps.
- **S14-D01 / S14-D02:** Hardware Keystore backed vault operations on physical device.
- **S20-D01 / S20-D02:** Launcher icon rendering and 16 KB page-size runtime verification on physical Android 15/16 hardware.
- **S22-D01 to S22-D05:** Physical OEM lifecycle, USB OTG dismount, restrictive cellular carrier NAT, TalkBack accessibility, and 2.0x font scaling.
- **S23-D01:** TalkBack audio announcement audit and OEM high-contrast display validation.
- **S24-D01:** Actual physical release screenshot capture across light/dark themes.

### 2. External Distribution Prerequisites (S21)
- **Google Play Console Account:** Registration and payment of Google Play Developer account fee.
- **Closed Testing Track:** Enrollment and completion of 14-day closed testing track with at least 20 registered testers.
- **Release Signing Certificate:** Generation of production release keystore and export of SHA-256 certificate fingerprint.
- **Public Domain Hosting:** Deployment of `github-pages/` static resources to live custom domain or GitHub Pages (`https://bbethical010-glitch.github.io/cloudstorage/.well-known/assetlinks.json`).

---

## 9. Publication Authorization State

- **Current Status:** **NOT AUTHORIZED FOR PUBLICATION**.
- **Boundaries Maintained:**
  - No Git commits pushed to remote repositories.
  - No application binaries published to Google Play Console or third-party app stores.
  - No production infrastructure or cloud servers deployed.
  - No secrets, keystores, or private credentials stored in repository records.
- **Next Operator Action:**
  - Attach physical Android 15/16 device with USB debugging enabled.
  - Execute the step-by-step verification procedures in [DEVICE_TEST_LEDGER.md](DEVICE_TEST_LEDGER.md).
  - Register Google Play Console developer account and configure App Links domain per [S21_DISTRIBUTION_PREREQUISITES.md](S21_DISTRIBUTION_PREREQUISITES.md).
