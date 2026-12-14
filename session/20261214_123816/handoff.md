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
