# Session 20261214_123816 — Graphite Signal redesign

- Branch: `redesign/graphite-signal` (from `s08-relay-upload-reset` at 19de0c61; the uncommitted tree was preserved: old docs deleted and untracked `docs/design/`, `REDESIGN_PLAN.md`, `relay/relay-data/`).
- Owner decisions (2026-12-14):
  - Graphite Signal kit and the Weather element are final.
  - S18 is parked; the redesign is ACTIVE.
  - Scope is the foundation plus the full overhaul, in code.
  - Lucide icons on both clients.
  - One commit per verified phase on this branch; no push.
- Plan: docs/production/REDESIGN_PLAN.md, "Build plan" G0–G6.
- Findings:
  - Android: 362 direct `CharcoalV2` uses and only 2 through `LocalEnablitColors`. Every screen must move to a theme-aware accessor before dark mode can work.
  - Compose BOM 2023.10 (material3 1.1.x) has no `surfaceContainer*` roles.
  - 71 distinct Material icons on Android, about 200 Material Symbols spans on the web.
  - Web: Tailwind v4 `@theme`, 240 hex literals, about 190 hard-shadow utilities.
  - `ChallengerUiPolishVerificationTest` checks colours of an older palette and must be replaced by Graphite contrast tests.
  - No working emulator on this Mac.
- Next: approval of the plan and dependencies → G0.

## G0 progress (2026-12-14, afternoon)
- Built:
  - Token source `design/tokens/graphite-signal.json`.
  - Generator `scripts/design-tokens.mjs` (outputs Kotlin `GraphiteTokens.kt`, contrast pairs for tests, `graphite-tokens.css`, `values[-night]/colors_graphite.xml`).
  - Guard `scripts/check-theme-usage.mjs`. Both run in `npm run tokens:check`, which is part of `check:ui`.
- Android:
  - `EnablitThemeV2(themeMode)` provides `GraphiteTheme.colors`, the full M3 scheme and system-bar icon colours.
  - `ThemePreferences` (System/Light/Dark) is in Settings → Appearance.
  - ColorV2.kt is deleted; every ui_v2 screen moved to theme roles.
  - BrutalistCard/Button/Badge restyled (no hard shadows, 1 dp). The button default is secondary.
  - IBM Plex Mono TTFs were converted losslessly from the @ibm/plex-mono 2.5.0 woff (OFL in docs/licenses).
- Web:
  - v2-theme.css uses `@theme inline` gs-* utilities, the pre-paint theme script is in index.html, and `lib/theme.ts` + AppearanceSettingV2 handle the setting.
  - Fonts are self-hosted (woff2 only). The embed allowlist admits the font files. The app server serves woff2 as font/woff2.
- Environment findings:
  - The gradle wrapper zip was fetched with curl and checked against the official SHA-256, because Java can't reach release-assets.githubusercontent.com.
  - The layoutlib screenshot plugin can't load the bold/semibold font resources on this machine. This was confirmed on untouched HEAD with a blank dashboard, so the tracked references were left unchanged.
  - Review screenshots now come from Robolectric+Roborazzi, opt-in only: `./gradlew :app:testDebugUnitTest -PgraphiteShots` → app/build/outputs/roborazzi/g0/.
- Browser suite:
  - Initial full run: 258 passed and 28 failed, while running alongside heavy gradle jobs.
  - Re-runs of the failures: 6/11 fail on the branch versus 5/11 on untouched HEAD in a worktree. Same error types (4 s uiTimeout waits). This is pre-existing timing flakiness on this machine, not a G0 regression.
- Not yet: final check:gradle on the latest source, check:artifacts, commit (explicit paths only; never relay/relay-data or the owner's pre-existing deletions).

## Gate before the G0 commit (14:47)
- Passed: check:ui, check:gradle (app 382, relay 82), and the artifact checks other than browser JUnit.
- Browser: 260 passed and 26 failed. Every failure reproduces or flakes on untouched HEAD (worktree A/B).
- Committed on redesign/graphite-signal and pushed, as the owner asked ("re-run the gradle gates ... then push").

## G1 (components + Lucide icons), 2026-12-14 evening
- Icons:
  - `design/icons/icon-map.json` maps old Material names to Lucide.
  - `scripts/lucide-icons.mjs` generates `ui_v2/icons/LucideIcons.kt` (Compose ImageVectors, no resources, 1.75 stroke) and `ui/src/app-v2/components/ui/AppIcon.tsx` (typed to Lucide names only, no runtime fallback).
  - Its `--check` runs in tokens:check.
  - All Material icons are gone on Android (105 uses) and web (124 spans plus 14 dynamic). Google Fonts / Material Symbols are removed from index.html, and the guards block their return.
  - Icon-only buttons now have aria-labels (password toggle, file details, download).
- Android components in `ui_v2/components/graphite/`:
  - GButton (6 styles, loading, dashed disabled, fullWidth, 48 dp target) and GIconButton.
  - GTextField, GSwitchRow, GCheckboxRow, GSegmented.
  - GCard, GSectionHeader, GFileTypeIcon, GFileRow, GFolderCard, GEmptyState.
  - GStatusBadge (+ TransferStatus.toGStatus), GProgressBar (still mode), GErrorCard (quiet/nudge/stop, details for support).
  - GDialog, GMenu, GToast, GBottomSheet, GCoachMark, GNavBar, GDivider.
  - The Android tooltip is deliberately omitted (not idiomatic on touch).
- Web components in `ui/src/app-v2/components/ui/`:
  - controls (Button, IconButton, TextField, Switch, Checkbox, Segmented).
  - feedback (Card, StatusBadge, ProgressBar, ErrorCard, Toast, EmptyState).
  - overlays (Dialog with focus trap/Escape/focus return/busy lock, ConfirmDialog, Menu with arrow keys, Tooltip).
- Token change: light `neutral` #656D6E → #5C6465, because component tests found neutral badges on surface-2 at 4.34:1. A new contrast pair enforces it.
- Tests:
  - GraphiteComponentsTest (5): status mapping, badge/button contrast both themes, red only for primary/destructive, icon set.
  - graphite-components.spec.ts (10): Playwright on the gallery fixture.
  - Robolectric gallery GraphiteG1Shots (opt-in).
- Screens still use the old Brutalist wrappers; G3/G4 move them to the new components.

## G2 (Weather element), 2026-12-14 night
- State model:
  - Android: `ui_v2/components/weather/WeatherState.kt`, `weatherStateOf(...)`. Priority: needs (host ERROR or failed HOST_START) > folder missing (storage unavailable) > starting/off (lifecycle) > no internet (deviceOnline) > reachability. Busy only while a transfer is ACTIVE or VERIFYING.
  - Web: `ui/src/app-v2/lib/weather.ts`, `weatherForConsole(...)`. Inputs are connection, browser online, moving files and request errorKind.
- Element:
  - Compose `WeatherElement` (Canvas port of `element.js DRAW.weather`, same keyframes; still mode = rest pose, honours ANIMATOR_DURATION_SCALE 0).
  - React `WeatherElement` (SVG + gs-w-* keyframes; still prop and prefers-reduced-motion).
- Home: `WeatherNodeControl` replaces `BonfireNodeButton` (deleted) with the same toggle and the same TalkBack labels. `rememberDeviceOnline` moved into the weather package and is shared with RelayIssueCardV2.
- Notifications: `ic_stat_weather_*` vector glyphs; `notificationGlyph(reachability)` picks the ongoing icon. The cannot-start notifications use the folder/needs glyphs. Wording is unchanged (G3).
- Web: the side-nav status card and brand mark show the weather. Connection labels are unchanged so tests stay valid (wording in G4).
- Guard now also blocks `inverse-*` and the other leftover M3 utility names.
- Environment: this Mac wiped `~/.gradle` again around 20:20 (disk 94% full, ~12 GB free). Gradle 8.7 was re-fetched with curl and the SHA-256 verified.
- Tests: WeatherStateTest (4), plus 4 new Playwright tests in graphite-components.spec.ts (mapping, label/animation, still, reduced motion).
