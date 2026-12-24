# Enablit redesign plan

## Current, 2026-12-22: soft neo-brutalist layer on the Graphite colours

Owner decision on 2026-12-22, from an approved mockup ("Build it"). It changes the 2026-12-14 kit below only here:

- **Kept:** the Graphite colours, both themes, the Weather element, the plain-words rules.
- **Font:** Space Grotesk is back for headings, buttons, menus and large numbers. Inter for reading text, sizes and dates.
  IBM Plex Mono only for support details and log text.
- **Outlines:** 2 px in `outline` (ink in light, grey in dark) on cards, fields, buttons and dialogs. 1 px between rows.
- **Hard shadows, no blur** (`hard-shadow`): 3 px under filled buttons, which sink into it when pressed; 4 px under the file
  moving now, toasts and the coach mark; 5 px under dialogs and the phone's cloud card. Everything else is flat.
- **Mustard marks the choice** (menu item, tab, segment). Red stays for the main action and uploads.
- **Tints** (`tint-red/mustard/blue/green/violet`): folders, file-type tiles, tags.
- Radii: buttons, fields and cards 6, dialogs 8.
- Source of truth: `design/tokens/graphite-signal.json`. Web classes `gs-press`, `gs-lift-*` in `v2-theme.css`; phone kit
  `components/graphite/` (`GraphiteStyle.kt` holds the shadow, tile, folder shape and list outline).
- Review images: `./gradlew :app:testDebugUnitTest -PgraphiteShots`, output in `app/build/outputs/roborazzi/`.

## Final 2026-12-14: Graphite Signal kit + Weather element

The owner made the final design decision on 2026-12-14. It supersedes the 2026-12-13 "keep today's brand"
revision (kept below in history).

- **UI kit: Graphite Signal**, for the whole Android app, the web console and the share page.
  - Graphite and concrete neutrals; signal red `#C9362B` (dark `#F06457`) as the primary colour; mustard `#D7A928`
    (dark `#E9BE4C`) as a rare secondary signal.
  - Inter for the interface; IBM Plex Mono for sizes, speeds, timestamps and IDs.
  - 1 px borders; 2 px for focus and emphasis. Radii: 4 px buttons, 5 px inputs, 6 px cards, 8 px dialogs.
  - Shadows only on floating menus and dialogs. Lucide line icons (1.75–2 px stroke).
  - **Separate light and dark themes.** The app follows the system by default, with a saved Light / Dark / System choice.
  - **Source of truth:** the approved preview `docs/design/redesign/v2/graphite.html`, including its AA
    adjustments. On light: text-3 `#656D6E`; primary text on subtle `#AA2D24`; success/warning/error/neutral text
    `#12703F` / `#8A5A08` / `#B92B2B` / `#5C6465` (neutral darkened from the preview's `#656D6E` in G1: neutral badges on surface-2 measured 4.34:1); control border `#8A9190`; folder outline `#9A7712`. On dark:
    on-primary `#151719`; pressed `#DE5348`; control border `#808A8D`.
  - Owner's usage rules:
    - red only for the main action, the active nav item, uploads and selection;
    - file names, sizes and dates stay neutral;
    - dark mode is its own graphite environment, not an inversion.
- **Core element: Weather**, from `docs/design/redesign/v2/element.js` (`DRAW.weather`). The states map
  onto signals the app really has (no invented states):

  | Element state | Picture | Source in the app |
  |---|---|---|
  | off | moon and stars | `HostReachability.OFFLINE` |
  | starting | sunrise | `STARTING` |
  | on | partly cloudy | `REACHABLE` |
  | moving files | rain | `REACHABLE` and an active transfer in `TransferManager` |
  | reconnecting | wind | `CONNECTING`, `RELAY_ERROR` (retrying) |
  | home Wi-Fi only | sun peeking | `LOCAL_ONLY` (remote access off) |
  | folder missing | thunder | `StorageAccessUiState.NOT_CONFIGURED` / `DISCONNECTED` |
  | no internet | fog | `deviceOnline == false` (`AndroidErrorCatalog.NO_INTERNET`) |
  | needs you | snow | `HostLifecycleUiState.ERROR` or a blocking notice |

  The element is recoloured into Graphite tokens: no hard shadow, 1 px outlines, and a still version for reduced
  motion.
- **Scope (owner, 2026-12-14): foundation plus the full P1–P5 overhaul, built in code.** That covers voice, the
  setup flow, the mission tour and the error screens. The owner reviews built screens (screenshots in both themes)
  instead of new mockups. The old-kit flow and error mockups in `v2/` remain the source for wording and flow, not for
  colour.
- **Tracking:** S18 was parked to PENDING by the owner on 2026-12-14. The redesign is the single ACTIVE work item,
  tracked here (phases G0–G6) and in PROGRESS. Branch `redesign/graphite-signal`; one commit per phase after its
  gate passes; no push or deploy.

<details><summary>History: 2026-12-13 revision (superseded)</summary>

### Revised 2026-12-13: keep today's brand, overhaul the experience

The owner chose to keep the brand kit the app ships today and to put the work into a major overhaul of
language, flow, onboarding, tutorial and error handling. The green/teal "Evergreen" mockups
(`docs/design/redesign/enablit-mockups-v1.html`) are kept for reference only.

**Brand kit (unchanged):**
- Colours from `ui_v2/theme/ColorV2.kt` and `ui/src/app-v2/styles/v2-theme.css`:
  - warm paper canvas `#F5F0E8`;
  - charcoal ink `#1A1A1A`;
  - Enablit yellow `#FFCC00`;
  - flame red `#E63B2E`;
  - electric blue `#0055FF`;
  - mint `#10B981` and amber `#F2A541` for feedback.
- Type: Space Grotesk for headings, Inter for body text.
- Signature details: 2 px charcoal outlines, hard offset shadows, Bauhaus shapes (circle, square, triangle).

**What changes:** the voice (no ALL CAPS, no terminal-style labels such as `SYS:OK`,
`PORT: 8080 // HTTP`, `CONCEPT 01 // STORAGE`), softer corners and more space, and the bonfire is replaced
by a new core element. Mockups: `docs/design/redesign/v2/`.

</details>

## Core philosophies (checkable rules)

Every screen in the overhaul is reviewed against these rules before it is built.

### P1 · Simple on the surface
- **One main action per screen.** It is the one filled button. Everything else is quieter.
- **Sentence case everywhere.** No ALL CAPS in titles, buttons or labels.
- **Plain words only.** User-facing text never uses these words:

  | Don't say | Say instead |
  |---|---|
  | node, host, server | your cloud, this phone |
  | relay, tunnel, endpoint, TURN, P2P, peer | (nothing), or "Enablit online" in errors |
  | console, console link | your Enablit link, your link |
  | owner account, credentials, authenticate | your sign-in, sign in |
  | session expired | you've been signed out |
  | SAF, URI, authorize folder | choose a folder |
  | VIEWER / CONTRIBUTOR / MANAGER | Can look / Can add files / Can manage |
  | port, HTTP, node ID (as a label) | hidden; shown only under "Details for support" |

- **Technical detail is opt-in.** Codes, IDs and log text live behind "Details for support". They are never
  the headline.
- **Short.** A title fits on one line on a 360 dp phone, and body text fits in two lines where possible.

### P2 · One element at the centre
- The app is built around a single animated core element. It replaces the bonfire and is also the on/off
  control on Home.
- It shows every real state of the cloud, not just on and off:
  - off;
  - starting;
  - on;
  - moving files;
  - reconnecting;
  - home Wi-Fi only;
  - folder missing;
  - no internet;
  - needs you.
- It appears wherever status matters: Home, setup, the tour, error screens, notifications (as a small
  glyph) and the web console's phone pill.
- **Buildable in Compose Canvas.** Allowed: shapes, transforms, opacity and dash offsets. Not allowed:
  blur or filter effects.
- **Calm by default.** Idle animation loops are slow (≥ 4 s) and pause when the screen is off. There is a
  still version for reduced motion.

### P3 · Learn by doing
- **The tour is a set of real missions, not a slideshow:**
  1. turn it on;
  2. open it on another screen;
  3. send yourself a file;
  4. share something.
- Each mission completes when the app sees it really happen. The app celebrates the moment.
- Coach marks point at the real UI, never at a picture of it.
- The tour can be skipped and resumed. It can be replayed from More → Show me around.

### P4 · A welcoming path from install to "it's on"
- Setup asks for one thing per screen and says why in one line.
- Every required step stays:
  - the folder (SAF);
  - the owner sign-in (username 1–64 characters, password at least 8, confirm);
  - notifications;
  - battery set to Unrestricted;
  - OEM auto-launch guidance;
  - start.
- Auth rules are not weakened. There is no PIN, no default password, and no skipping the password.
- Setup ends when the laptop is signed in, not when the phone is on.

### P5 · Errors that help
- Every error says **what happened** (title), **why** in one line, and offers **one fix** as a button the
  app can really perform. If the app fixes itself, it says so and shows progress instead of a button.
- **Three levels:**
  - **Quiet:** fixes itself; inline note; the element shows it.
  - **Nudge:** a card with one fix.
  - **Stop:** a full screen, because the user can't continue without acting.
- The same problem uses the same words on the phone, in the web console and on the share page.
- Every error kind in `AndroidErrorCatalog`, `requestState.ts`, the share page and the control notices
  has an approved row in `docs/design/redesign/v2/errors.html`.

## Scope and process (decided 2026-12-12, still in force)

- **Before the Play closed test.** The overhaul ships first, then the 14-day closed test runs on the new UI.
- **Mockups first.** The owner approves the principles, the core element and the key screens before any
  production code changes.
- **Scope:**
  - the Android app;
  - the web console, served by both the relay and the APK;
  - the public share-link page;
  - the app icon (undecided: keep today's, or derive one from the chosen core element).
- **Out of scope:** the admin dashboard keeps its current ops-console style.
- **Superseded on 2026-12-13:** the "warm and friendly" new palette and new brand. The brand kit stays as it
  is today.

## Ground rules

- **The redesign changes presentation only.** These stay as they are:
  - behaviour;
  - auth and role checks;
  - transfer logic;
  - the truthful status model (S09/S12);
  - accessibility labels (CW2).
  Any behaviour change found during the redesign is a separate, named fix.
- **Original look.** Style references collected in the repo (`DESIGN (3).md`, `designss/`, `tokens.json`)
  come from other brands. They are loose inspiration only; Enablit must not copy any brand's identity.
- **One token set for both clients.** Colours, type, radii, spacing and elevation are defined once, then
  expressed as Compose theme values and CSS variables. Components use tokens, never ad-hoc values.
- **Accessibility from the start:**
  - WCAG AA contrast;
  - 48 dp touch targets;
  - 200% font scale without clipping;
  - TalkBack roles and labels kept.
- **Both themes together (2026-12-14).** Graphite Signal defines light and dark independently; every phase ships both.

## Phases

| # | Phase | Output | Owner review |
|---|---|---|---|
| D1 | Principles, core element, design system | The P1–P5 rules and banned-words list; the core element chosen and drawn for all nine states (plus still and notification-icon versions); contrast checks on the existing kit; softened radii and spacing; core components (buttons, cards, list rows, inputs, sheets, dialogs, toasts, status pills, progress, coach marks, error cards) | Pick the core element |
| D2 | Key screen mockups | **Android:** setup flow, Home in every element state, the mission tour, Files, Activity, Sharing, More. **Web:** sign-in, first visit, file browser, transfers, share-link page. Error states for both (first pass: `docs/design/redesign/v2/`) | Approve or request changes |
| D3 | Remaining screens and states | **Android:** Remote, Users and access, QR pairing, Diagnostics, storage disconnected, relay and background-access cards, notices. **Web:** empty, loading, error and offline states, modals (rename, move, new folder, share link), vault | Spot-check |
| D4 | Build: Android | New Compose theme and components; screens rebuilt one at a time behind the same state and view models; screenshot tests updated | On-phone review |
| D5 | Build: web console and share page | CSS variables and components; pages rebuilt; `npm run build:embedded` so the APK and relay ship the same bundle; Playwright suite stays green | Browser review |
| D6 | Icon, store assets, polish | Launcher icon (adaptive and themed; keep today's or derive from the core element), splash, notification icon from the element, store screenshots taken from the real app; dark mode; motion | Final sign-off |
| D7 | Verification | Full gate (`npm test`), TalkBack and 2× font pass (N1, N2), phone run of the main flows, then the Play closed test starts | — |

## Build plan (2026-12-14): phases G0–G6

Each phase ends with the full local gate:
- `npm run check:ui`;
- `PLAYWRIGHT_CHANNEL=chrome npm run check:browser`;
- `npm run check:gradle`;
- `npm run build:embedded`;
- `npm run check:artifacts`.

It also ends with screenshots in both themes for the owner. A phase is committed only after its gate passes.
Behaviour, auth, roles, transfer logic and the S09/S12 status model do not change; any behaviour bug found is
fixed separately, under its own name.

| # | Phase | Output | Done when |
|---|---|---|---|
| G0 | Tokens and themes | `design/tokens/graphite-signal.json` (single source), generated `GraphiteTokens.kt` and `graphite-tokens.css`; Compose `GraphiteTheme` with light/dark colour sets through a CompositionLocal, full Material 3 schemes, system-bar icon colours, `values-night` and splash; web `[data-theme]` variables with `@theme inline`, a pre-paint theme script, self-hosted Inter and IBM Plex Mono; saved Light/Dark/System choice on both clients | Generated files match the JSON (check fails if stale); contrast tests pass for every pair in both themes; guard tests fail on raw colours outside the theme and on old kit names; every existing screen renders in both themes with no old-kit colours |
| G1 | Components | Buttons (primary, secondary, tertiary, signal, destructive, quiet destructive; hover, pressed, focus, loading, disabled), inputs, cards, file rows, folder cards, status badges (icon and word), progress by transfer state, dialogs, menus, toasts/snackbars, tooltips, empty states, nav (sidebar and bottom bar), sheets, coach marks, error cards (quiet, nudge, stop); Lucide icons on both clients | Component screenshot tests (light and dark) on Android, Playwright component checks on web; 48 dp targets; TalkBack roles kept |
| G2 | Weather element | Compose Canvas port and React SVG port of all nine states, a still version, notification glyphs; one tested mapping from app state to element state; replaces `BonfireNodeButton` and the web phone pill | Mapping unit tests cover all nine states; still mode under animator scale 0 / `prefers-reduced-motion` |
| G3 | Android screens | Home → setup flow (folder, sign-in, notifications, battery, auto-launch, start, open on laptop) → mission tour (replaces the walkthrough; missions complete on real events) → Files → Transfers → Sharing → Users → Remote → QR → More/Settings (theme, "Show me around") → Diagnostics → all error surfaces and notification text, using the P1 words and `errors.html` copy | Per screen: same view models and state, unit and instrumented tests compile and pass, screenshots in both themes |
| G4 | Web console and share page | Sign-in, first visit, file browser, inspector, modals, transfers, settings, loading/empty/offline/disconnected states, share landing page; `requestState.ts` error copy; `build:embedded` | Playwright suite green; embedded parity in APK and relay |
| G5 | Icon and polish | Notification icon from the element; launcher icon (owner decides: today's or from the element); splash; motion pass | Owner sign-off |
| G6 | Verification | Full gate; contrast audit; TalkBack and 200% font pass (device, deferred if no phone) | Evidence recorded in PROGRESS |

**G3 decisions (owner, 2026-12-14):**
- Add `LOGIN_SUCCESS` (after a successful browser sign-in) and `SHARE_CREATED` (after a share link is created) audit
  emits. They are additive only; auth and share logic are unchanged. Tour missions 2 and 4 and setup step 6
  complete on these real events.
- Users who finished the old tour (`tutorial_completed_v3`) get a one-time, dismissible "Learn by doing" card on
  Home. More → Show me around replays the tour. Since 2026-12-24 what each tab holds is in [PHONE_LAYOUT](PHONE_LAYOUT.md).
- No support channel or store listing exists yet. "Send a report" and "Contact support" become "Copy details for
  support"; "Update now" is left out until there is a store listing.
- G3 is committed in parts (G3a–G3g), each after `check:ui` and `check:gradle`, with the full gate before push.
- Bottom navigation has five tabs as in the approved mockup (Home, Files, Activity, Sharing, More); "Connect
  another phone" (the old Remote tab) opens from More (owner, 2026-12-15).

**G5 decisions:**
- Launcher icon (owner, 2026-12-15): option B, the weather element's "on" state (mustard sun behind an outlined
  cloud) on graphite `#222629`. It is also the Android 12+ splash mark and the web tab icon. Today's teal cloud
  with a download arrow is retired.

**G6 rules (from the contrast audit):**
- Hint text (`text-3`) and red text (`primary-text`, `primary`) are for `bg`, `surface` and `primary-subtle` only; not
  for `surface-2`, `surface-3` or raised surfaces. `surface-3` carries no text except disabled controls.
- No opacity on text colours; no text below 12 px (both enforced by `check-theme-usage.mjs`).

**G7: admin dashboard (owner, 2026-12-15):** apply Graphite Signal to `backend/dashboard` (the operator console
behind Cloudflare Access and passkeys).
- Look only: operator terms (relay, TURN, node, FCM) stay, since the owner needs the exact system names.
- Signal red marks buttons, selected navigation and focus; chart series use info blue and mustard, so red keeps
  meaning "problem" in graphs.
- Inter and IBM Plex Mono via `@fontsource/*` in `backend/` (same OFL packages as the console; self-hosted).
- Deploy: after the merge, `npm run deploy:admin` from `backend/` with the owner's Wrangler login (admin Worker only;
  no migrations, secrets or API Worker changes).

**G7b: the admin dashboard moves to Neo-Bauhaus (owner, 2026-12-15, supersedes G7's look):** the dashboard uses the
Neo-Bauhaus kit of the 13 Dec mockups (`docs/design/redesign/v2/shared.css`): warm paper, charcoal ink, yellow
highlight (main button, selected tab), flame red for alerts, cobalt for actions and links, mint and amber for
feedback, 2 px ink outlines, hard offset shadows, Space Grotesk headings over Inter. The app, web console and share
page stay Graphite Signal. The owner asked for a **dark variant** too (the kit never had one): charcoal canvas,
paper-coloured ink and outlines, the same primaries, every text pair AA-checked by `scripts/dashboard-review.mjs`.
Adds `@fontsource/space-grotesk` (OFL) to `backend/`.

**New dependencies (need owner approval before install):**
- `ui/` (npm): `lucide-react`, `@fontsource/inter`, `@fontsource/ibm-plex-mono`.
- Dev only: `lucide-static`, the SVG source for Android vector drawables.
- Android font: IBM Plex Mono Regular and Medium TTF from the `@ibm/plex-mono` npm package (OFL-1.1).
- Android tests: Robolectric and Roborazzi, so Compose screenshots render on the JVM. There is no working
  emulator on this Mac and the phone is not always available.

## Still open after the redesign (unchanged)

- Phone verification of the live backend link (P8b, P12), TURN (H1, H2), A8 and L5.
- The remaining FINAL_TEST_PLAN rows.
- Release prerequisites:
  - Play account and 20 testers;
  - signing key (owner-held);
  - privacy, support and deletion pages on Cloudflare Pages;
  - store listing, Data safety, and the specialUse declaration.

Phone verification can run alongside D1–D3, since mockups don't touch the app.
