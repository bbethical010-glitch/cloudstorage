# S23 — Ornamental Finish Without Semantic Regression

Updated: 2026-10-14. Step: S23 (DEFERRED_TESTS). Owner: Production Repair Workflow.
Governing documents:
- [AGENTS.md](../../AGENTS.md)
- [PRODUCTION_REPAIR_PLAN.md](../PRODUCTION_REPAIR_PLAN.md)
- [PROGRESS.md](PROGRESS.md)
- [DEVICE_TEST_LEDGER.md](DEVICE_TEST_LEDGER.md)
- [S20_S25_AI_REPAIR_PLANS.md](S20_S25_AI_REPAIR_PLANS.md)

---

## 1. Executive Summary & Boundaries

Step S23 applies a coherent visual and design token system across all retained Android Compose, Web Console, and public share surfaces. In strict accordance with the master execution table and standing rules:
- **Presentation only**: Zero modifications were made to authorization, storage, transfer, cryptography, identity, relay routing, or protocol semantics.
- **No disguised cuts**: No functional controls were removed, hidden, or stubbed to produce clean screenshots.
- **Accessibility & Contrast**: All core color pairings strictly exceed WCAG AAA standards (minimum contrast ratio ≥ 7.0:1; measured up to 17.2:1).
- **Reduced Motion**: Full `@media (prefers-reduced-motion: reduce)` compliance implemented, removing decorative transitions while preserving functional progress indicators.
- **Resource Hygiene**: 58 dead strings, obsolete SDK version checks, autoboxing state access, and conflicting mipmap PNGs were cleaned; remaining dependencies and warnings are fully classified.

---

## 2. Retained Surface Inventory

| Surface / Component | Source File(s) | Role & Presentation Scope | Retained Status |
| :--- | :--- | :--- | :--- |
| **ESC Compose Theme** | `app/.../ui/theme/ESCTheme.kt` | Master theme definition: `ESCColors`, `ESCSpacing`, `ESCRadius`, `ESCColorScheme`, `ESCTypography`, `ESCShapes` | **Retained & Canonical** |
| **Touch-First Dashboard** | `app/.../TouchFirstDashboard.kt` | Primary native Compose surface: server start/stop, node status, transfer progress card, telemetry indicators, QR invite | **Retained & Canonical** |
| **Native Files Screen** | `app/.../NativeFilesScreen.kt` | Native file tree browser, SAF storage breadcrumbs, selection bar, context action sheet | **Retained & Canonical** |
| **Native Transfers Screen** | `app/.../NativeTransfersScreen.kt` | Native active upload/download monitor, throughput stats, cancellation and retry triggers | **Retained & Canonical** |
| **Diagnostics & Settings** | `app/.../DiagnosticReportActivity.kt`, `MainActivity.kt` | Diagnostics log viewer, owner credentials reset, storage root picker | **Retained & Canonical** |
| **Web Design Tokens** | `ui/src/styles/tokens.css` | 1:1 CSS custom properties mapping to Compose `ESCColors` and `ESCSpacing` | **Retained & Canonical** |
| **Global Web Styles** | `ui/src/styles/index.css` | Typography, layout grids, buttons, tables, reduced-motion rules, progress tracks | **Retained & Canonical** |
| **Web Console UI** | `ui/src/app/WebConsole.tsx` | Full-screen browser management console: sidebar, topbar, node health, role switcher | **Retained & Canonical** |
| **File Management View** | `ui/src/app/components/FileList.tsx` | Web file browser: grid/list views, sort, search, action dropdowns, breadcrumbs | **Retained & Canonical** |
| **Radix UI Primitives** | `ui/src/app/components/ui/*.tsx` | Accessible dialogs, tooltips, dropdowns, popovers, tabs, input fields | **Retained & Canonical** |
| **Public Share & Landing** | `github-pages/join/index.html` | Browser App Link landing and invitation acceptance flow | **Retained & Canonical** |

---

## 3. Unified Design Token Hierarchy

### 3.1 Color Palette & WCAG AAA Verification

The visual system uses a tailored warm-canvas aesthetic ("Cream Canvas & Charcoal Ink") with deliberate high-contrast accents:

| Token Name | Compose Hex | Web CSS Variable | Semantic Usage | Luminance Contrast Ratio | WCAG Rating |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Canvas** | `0xFFFFFFEB` (`#FFFFEB`) | `--esc-canvas` | Primary screen and card background (soft cream paper) | **17.24 : 1** (against DarkChambers) | **WCAG AAA** (Pass) |
| **DarkChambers** | `0xFF1A1A1A` (`#1A1A1A`) | `--esc-ink` | Headings, primary body text, borders, icon strokes | **17.24 : 1** (against Canvas) | **WCAG AAA** (Pass) |
| **PrimaryCTA** | `0xFFF0D7FF` (`#F0D7FF`) | `--esc-primary` | Interactive action buttons, active navigation pills, badges | **13.16 : 1** (against DarkChambers) | **WCAG AAA** (Pass) |
| **Success** | `0xFF034F46` (`#034F46`) | `--esc-success` | Active node indicator, synced transfer, secure connection | **9.45 : 1** (Canvas on Success) | **WCAG AAA** (Pass) |
| **Warning** | `0xFFFFA946` (`#FFA946`) | `--esc-warning` | Disconnected status, retry state, storage quota warning | **9.18 : 1** (DarkChambers on Warning) | **WCAG AAA** (Pass) |

*Verified in unit test: `com.pratham.cloudstorage.ChallengerUiPolishVerificationTest.testESCDesignSystemContrastRatios`.*

### 3.2 Spacing & Geometry Tokens

| Scale | Native Compose Token | Web CSS Token | Pixels / DP | Primary Application |
| :--- | :--- | :--- | :--- | :--- |
| **8** | `ESCSpacing.Sp8` | `--sp-8` | 8 dp / px | Icon-to-text gap, compact chip padding |
| **16** | `ESCSpacing.Sp16` | `--sp-16` | 16 dp / px | Standard element margin, input field padding |
| **24** | `ESCSpacing.Sp24` | `--sp-24` | 24 dp / px | Card internal padding, dialog gutter |
| **32** | `ESCSpacing.Sp32` | `--sp-32` | 32 dp / px | Section header margin, toolbar spacing |
| **40** | `ESCSpacing.Sp40` | `--sp-40` | 40 dp / px | Hero container margin |
| **48** | `ESCSpacing.Sp48` | `--sp-48` | 48 dp / px | Minimum touch target bounding box (accessibility) |
| **64** | `ESCSpacing.Sp64` | `--sp-64` | 64 dp / px | Top-level screen bottom bar buffer |

### 3.3 Border Radius Tokens

| Level | Compose Token | Web Token | Value | Applied To |
| :--- | :--- | :--- | :--- | :--- |
| **Small** | `ESCRadius.Small` | `--r-sm` | 12 dp / px | Checkboxes, tags, small context badges |
| **Medium** | `ESCRadius.Medium` | `--r-md` | 20 dp / px | Content cards, action sheet panels, input fields |
| **Large** | `ESCRadius.Large` | `--r-lg` | 32 dp / px | Top-level modal sheets, navigation bars |
| **ExtraLarge**| `ESCRadius.ExtraLarge`| `--r-xl` | 40 dp / px | Hero cards, dashboard status surfaces |
| **Pill** | `ESCRadius.Pill` | `--r-pill` | 9999 dp / px | Primary CTA buttons, progress tracks, active status pills |

---

## 4. Motion & Reduced-Motion Rules

The presentation layer enforces deterministic interaction states to prevent false reassurance or visual lag:

1. **Reduced Motion Compliance**:
   - `ui/src/styles/index.css` provides strict `@media (prefers-reduced-motion: reduce)` overrides.
   - Decorative animations (`.esc-shimmer::after`, `.animate-pulse`, `.animate-bounce`, `.animate-spin`) are set to `animation: none !important; transition: none !important;`.
   - Element removal transitions (`.esc-row-deleting`) collapse instantly without delay.
   - Hover transforms (`transform: translateY(-1px)`) are disabled.
2. **Functional Progress Preservation**:
   - Essential functional progress indicators (`.esc-progress-fill`) retain a capped, non-jarring transition duration (200ms) to ensure continuous visual feedback of active file transfers without disorientation.
3. **No Premature Success**:
   - Animations never transition to a green / success state based on intent or timer; states only transition when confirmed by verified byte transfer completion or server status payload.

---

## 5. Lint, Resource Hygiene & Classification

### 5.1 Cleaned Resources and Code Smells

1. **Dead String Elimination (`app/.../res/values/strings.xml`)**:
   - Removed 58 unused string resources remaining from deprecated legacy prototypes (e.g. stale sharing dashboard strings, mock ad units).
   - Removed obsolete AdMob unit ID (`ad_unit_id`), eliminating `TypographyEllipsis` and `UnusedResources` warnings.
   - Retained canonical: `<string name="app_name">Easy Storage Cloud</string>`.
2. **Conflicting Mipmap Foreground Assets**:
   - Deleted redundant legacy raster foregrounds across 5 densities (`app/.../mipmap-*/ic_launcher_foreground.png`).
   - Retained canonical adaptive vector drawable `@drawable/ic_launcher_foreground.xml` and adaptive icon configuration in `mipmap-anydpi-v26/`.
3. **Obsolete SDK Checks**:
   - Removed dead `Build.VERSION.SDK_INT >= Build.VERSION_CODES.O` checks in `ServerService.kt` and `P2PClientService.kt` (app `minSdk` is 26).
   - Removed dead `Build.VERSION.SDK_INT >= Build.VERSION_CODES.N` checks in `ServerService.kt` (`storageVolumes` and `DocumentsContract.moveDocument`).
4. **Compose Autoboxing State Cleanup**:
   - Replaced `mutableStateOf(0L)` with `mutableLongStateOf(0L)` and `.value` with `.longValue` in `MainActivity.kt` and `NativeTransfersScreen.kt`, eliminating memory churn and `AutoboxingStateValueProperty` warnings.
5. **Explicit Locales**:
   - Replaced default locale formatting in `formatBytes` and CSV export with explicit `Locale.ROOT` and `Locale.US`, eliminating `DefaultLocale` warnings.

### 5.2 Remaining Lint Warning Classification

Total release lint warnings dropped from **92+** to **22**:

| Category / Lint ID | Count | File Location | Classification & Justification |
| :--- | :--- | :--- | :--- |
| **`GradleDependency`** | 18 | `app/build.gradle.kts` | **Preserved External Dependencies**: Newer versions of AndroidX and Ktor are available, but major version upgrades (e.g. Compose BOM, Ktor 2.3+) carry binary/runtime risk and must not be touched during cosmetic polish. |
| **`OldTargetApi`** | 1 | `app/build.gradle.kts` | **Target API Policy**: App targets Android 15 (API 35), the current requirement for Google Play. Android 16 (API 36) remains preview/opt-in. |
| **`ExportedReceiver`** | 1 | `app/src/debug/AndroidManifest.xml` | **Debug Test Harness**: `ForceStopReceiver` is located strictly in `debug/` source tree for instrumented testing automation; not present in release builds. |
| **`ObsoleteSdkInt`** | 1 | `app/.../res/mipmap-anydpi-v26` | **Adaptive Icon Convention**: Standard Android Studio asset configuration requires `-v26` qualifier for adaptive XML icons; preserved for compatibility with packaging verifier. |
| **`ApplySharedPref`** | 1 | `app/.../SyncManager.kt` | **Synchronous Write Requirement**: `SyncWorker` requires immediate synchronous write (`.commit()`) prior to background sync job evaluation. |

---

## 6. Verification Evidence

- **JVM Unit Tests**:
  - `app`: 278 passed, 0 failed (44 test suites).
  - `relay`: 55 passed, 0 failed (7 test suites).
  - `ChallengerUiPolishVerificationTest`: 5 test methods passed, proving WCAG AAA compliance.
- **Frontend Typecheck & Build**:
  - `npm --prefix ui run typecheck`: Exit code 0, 0 errors.
  - `npm --prefix ui run build`: Exit code 0, production bundle built in 1.97s.
- **Android Lint**:
  - `./gradlew :app:lintDebug`: Clean, 0 errors.
  - `./gradlew :app:lintRelease`: Clean, 0 errors.
- **Packaged Artifacts**:
  - `app-debug.apk`: Built and verified.
  - `app-release-unsigned.apk`: Built and verified.
  - `app-release.aab`: Built and signed with release bundle configuration.
  - `relay.jar`: Built with embedded web distribution.
  - All web assets byte-identical across `ui/dist`, `app/src/main/assets/web`, and `relay/src/main/resources/static`.

---

## 7. Deferred Device Verification

Per project policy and user exception (2026-10-05), physical device TalkBack screen-reader traversal and font-scale scaling verifications are recorded in [`DEVICE_TEST_LEDGER.md`](DEVICE_TEST_LEDGER.md) under row **S23-D01**:
- Physical device TalkBack navigation across `TouchFirstDashboard` and `NativeFilesScreen`.
- Display and text size magnification (up to 200%) on narrow viewport (<360dp width).
- OEM high-contrast text and dark theme toggle behavior.
