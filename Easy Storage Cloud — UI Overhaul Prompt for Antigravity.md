# Easy Storage Cloud — UI Overhaul Prompt for Antigravity

Oct 15, 2026 · @Pratham

Paste everything below into Antigravity as one prompt. It briefs your coding agent on a full UI rebuild — Jetpack Compose for Android and the React web console — in one unified design language, while every backend, relay, and security system stays untouched.

## Mission & Scope

You are rebuilding the entire user interface of Easy Storage Cloud — an Android app that turns a phone into a personal cloud storage server, reachable from a browser or a second phone. The current UI (native Jetpack Compose screens in `app/`, and the React/Vite web console in `ui/`) is being deleted and replaced from scratch. The backend is not: `ServerService.kt`, the relay in `relay/`, the WebRTC/HTTP transport layer, SAF file-storage logic, auth/session logic and every existing API contract stay exactly as they are. You are building a new presentation layer on top of working plumbing — not changing what the app does, only how it looks, feels and speaks.

Two surfaces, one design language:

- **Android native app** — Jetpack Compose, the primary way most people will use this product.
- **Web console** — React, used from a laptop/desktop browser to manage the phone remotely, plus the public share-link landing page recipients open without installing anything.

Both must feel like the same product. Someone who uses the app on their phone and later opens the web console should recognize it instantly — same colors, same shapes, same tone of voice, same icons, same way buttons move when pressed.

## Who We're Designing For

Design for someone who has never heard the words "WebRTC," "relay," "P2P," "SAF," "DataChannel" or "node" — and never needs to. Picture a parent backing up family photos, a small shop owner storing receipts, a student sharing notes with a friend. They are comfortable with WhatsApp, Instagram and food-delivery apps. They are not comfortable with anything that looks like a developer tool, a router's admin panel, or an enterprise dashboard.

Rules that follow from this:

- No screen should require reading more than two sentences to understand what to do next.
- Every technical concept gets a human-sized name and, where useful, a one-line explanation in plain words (see the Plain-Language Glossary section).
- Errors explain what happened and what to do, never a stack trace, status code, or protocol name.
- Defaults should work with zero configuration. Advanced options (encryption details, connection type, permission roles) exist but stay out of the way until someone goes looking for them.
- Empty states and first-run screens teach by showing, not by walling the user behind paragraphs of instructions.

If a choice in this brief ever conflicts between "looks impressive to a developer" and "a first-time user understands it in three seconds," choose the second every time.

## Design Direction — Neo-Bauhaus × Smooth Motion

The old UI (and most storage/cloud apps) lean on navy blue, black and gray — "serious enterprise software" colors. The palette below leans blue again, so keep it from reading corporate: pair it with the warm Canvas tone, the Coral Flame accent, and constant motion so it never goes flat or static. Build something that feels closer to a friendly consumer app than an IT product.

**Two references, fused into one language:**

1. **Bauhaus** gives the bones: confident geometric shapes (circles, squares, rounded rectangles, the occasional triangle as an accent), strong grid alignment, generous flat color fields, bold geometric typography, and "form follows function" — every shape on screen earns its place, nothing is decorative for its own sake.
2. **Swiggy Instamart-style motion** gives the feel: snappy spring-based animations, cards that bounce slightly when tapped, skeleton loaders instead of blank screens, staggered list entrances, optimistic UI (the app shows success immediately and reconciles quietly), confetti/checkmark micro-celebrations on completed actions, and smooth morphing transitions between related screens (a file card expanding into a file-detail view, a status chip expanding into a transfer-progress card).

Call this combined language **Neo-Bauhaus**: Bauhaus-grade structure and color discipline, executed with the polish and liveliness of a modern grocery/delivery app. Flat color fields and geometric shapes, never gradients-for-the-sake-of-gradients or skeuomorphism — but every interaction has motion, and nothing ever just "appears" or "disappears" with a hard cut.

Build this as a token-based design system (shared color/type/spacing/motion tokens expressed in both a Compose theme object and a `tokens.css`/equivalent for the web), not as one-off styling per screen. The existing repo already has a precedent for this pattern (`ESCTheme.kt` in Android, `tokens.css` in `ui/`) — follow the same structure, replace the values.

## Visual Foundations — Color, Type, Shape

### Color

This is a cool midnight-and-ice-blue system, calmer and more muted than the earlier violet draft. Keep the energy concentrated in the single warm accent (Coral Flame) and in motion rather than the base hues; refine shades as needed but keep these roles:

| Role | Name | Hex | Use |
| --- | --- | --- | --- |
| Primary / Brand | Midnight | `#254B73` | Primary buttons, active states, brand marks, nav highlights |
| Secondary | Ice Blue | `#D9EAF7` | Secondary CTAs, highlights, badges, decorative geometric shapes |
| Tertiary / Accent | Coral Flame | `#FF6B57` | Sparingly: alerts that need warmth, featured callouts, illustration accents |
| Success | Fresh Mint | `#2EC4B6` | Completed transfers, "connected," confirmations |
| Warning | Amber | `#F2A541` | Needs-attention states, low storage, retrying |
| Error | Alert Red | `#E63946` | Failed transfers, denied access, destructive confirmations |
| Background | Canvas | `#F5F4EF` | App/page background — warm off-white, never pure white or gray |
| Surface | Surface | `#FFFFFF` | Cards, sheets, modals sitting on Canvas |
| Ink (text) | Ink | `#202A35` | Primary text, bold geometric accents, icons |
| Dark mode | — | `#202A35` background / `#254B73` surface / Canvas text | Same hue relationships, inverted |

Usage discipline: one dominant accent per screen (usually Midnight), one or two supporting flat color blocks used as geometric shapes (not gradients) behind icons/illustrations, and status colors used consistently everywhere (success is always Mint, error always Alert Red) so color alone starts to carry meaning — but it never relies on color alone (pair with icon + text label, see Accessibility Requirements).

### Typography

- **Headings / display:** a geometric, confident sans-serif — **Space Grotesk** (free, Google Fonts, available on both Android and web). Bold weight for titles, medium for subheadings.
- **Body / UI text:** a highly legible humanist sans — **Inter**. Regular/medium weights, generous line height (1.5+) for readability by non-technical and older users.
- Minimum body text size: 16sp/16px. Never go below 14sp/14px anywhere, including captions.
- Type scale (both platforms share these exact steps): Display 32/40, H1 28/36, H2 22/28, H3 18/24, Body 16/24, Body Small 14/20, Caption 12/16.
- Headlines are short, friendly and conversational, not technical labels — "Your files, your phone," not "Storage Dashboard."

### Shape & Iconography

- Base corner radius scale: 4 / 8 / 16 / 24 / full-round (pills, avatars, FAB). Most cards and buttons use 16–24px — soft and approachable for a non-technical audience.
- Reserve hard, sharp geometric shapes (triangles, thin rules, squares with 0–4px radius) for decorative Bauhaus accents only — small background shapes, dividers, section markers — never for primary containers like cards or buttons, which stay rounded and approachable.
- Use a consistent circle motif for status/progress (connection dot, avatar, progress ring) — this is the single most recognizable Bauhaus shape and should become the product's visual signature.
- Icons: one rounded, friendly icon set used consistently everywhere (e.g. Phosphor Icons or Lucide, rounded/duotone style, not sharp Material defaults). Custom simple geometric illustrations (not stock photography, not generic folder/cloud clipart) for empty states, onboarding and success moments — built from the same shape language of circles, rounded blocks and flat color.

## Motion & Interaction Patterns

This is where the "Instamart feel" lives. Default to motion on every interactive element; a screen that just snaps into place reads as unfinished.

**Timing tokens (use identically on both platforms):**

- Micro (button press, toggle): 100–150ms
- Standard (card expand, sheet open, navigation): 200–300ms
- Emphasized (full-screen transition, celebratory moment): 400–500ms

**Easing:** spring-based everywhere, not linear or basic ease-in-out. Compose: `spring(dampingRatio = 0.7f, stiffness = 300f)` as the default interaction spring. Web: a comparable spring config (Framer Motion `{ type: "spring", stiffness: 300, damping: 24 }`) or `cubic-bezier(0.34, 1.56, 0.64, 1)` for a slight overshoot/bounce on confirmations.

**Required patterns:**

- **Press feedback:** every tappable element (button, card, list row) scales down slightly (\~0.96) on press and springs back on release.
- **List entrances:** items in a list (files, transfers, activity) stagger in — each item delayed \~30–40ms after the previous — rather than all appearing at once.
- **Skeleton loading:** shimmering skeleton shapes matching the final content's layout instead of spinners, wherever a list or card is loading.
- **Optimistic UI:** starting an upload, renaming a file or creating a folder should update the UI immediately (showing the pending state), then reconcile quietly if the server disagrees — never make the user stare at a spinner for an action that is almost certain to succeed.
- **Shared-element transitions:** tapping a file card should morph smoothly into its detail view; tapping "start transfer" should morph the trigger button into the active transfer-progress card, not cut to a new screen.
- **Progress indicators:** animated gradient-fill progress bars/rings, not flat static bars — they should feel "alive" while a transfer is in progress.
- **Celebratory micro-moments:** a short, tasteful animation (checkmark draw-in, light confetti burst, or a bouncy success badge) on meaningfully completed actions — finished upload, first successful connection, vault unlocked. Keep these under 600ms and never block the next action.
- **Pull-to-refresh:** on list screens, a custom playful refresh animation, not the bare platform default.
- **Reduced motion:** every animation above needs a reduced/disabled variant that respects the system "reduce motion" accessibility setting (Android `Settings.Global.ANIMATOR_DURATION_SCALE` / `prefers-reduced-motion` on web) — replace spring motion with a simple, fast crossfade, never remove the state change entirely. The existing codebase already does this correctly for its current UI (`@media (prefers-reduced-motion: reduce)` in `ui/src/styles/index.css`); carry that discipline into the new one.

Performance target: every animation must hold 60fps on a mid-range Android device. Prefer Compose's built-in animation APIs (`animateFloat`, `AnimatedVisibility`, `Modifier.animateContentSize`, shared-element APIs) over custom frame-by-frame logic; prefer CSS transitions/Framer Motion over hand-rolled JS animation loops on web.

## Accessibility Requirements (Non-Negotiable)

The target user skews non-technical and often older. Style must never come at the cost of usability:

- **Contrast:** WCAG AA minimum everywhere, AAA for primary text-on-background pairs (the existing codebase already hit AAA ratios in its last visual pass — match or beat that bar; see `S23_VISUAL_POLISH.md` for the prior palette's measured ratios as a reference point).
- **Touch targets:** minimum 48×48dp/px for every tappable element, with real spacing between adjacent targets — no crowded icon rows.
- **Color is never the only signal.** Every status (success, error, warning, connected/disconnected) pairs color with an icon and a short text label.
- **Screen readers:** every interactive element has a meaningful content description (Android TalkBack) / `aria-label` (web). Decorative shapes and illustrations are marked so screen readers skip them.
- **Font scaling:** layouts must not break, clip or overlap up to 200% system font scale. Test this explicitly, not just at default size.
- **Reduced motion:** see Motion & Interaction Patterns — always respected, never optional-to-implement.
- **Keyboard navigation (web console):** every action reachable and visibly focused via keyboard alone, logical tab order.
- **Plain language is itself an accessibility feature** — treat the Plain-Language Glossary as part of this requirement, not a separate nice-to-have.

Do not regress the accessibility bar the project already cleared in its last production pass. This redesign should raise it, never lower it for the sake of a flashier look.

## Plain-Language Glossary

Translate every internal/technical term before it reaches a screen, a notification or an error message. Extend this table as you build — never ship a raw technical term in user-facing copy.

| Internal / technical term | What the user sees instead |
| --- | --- |
| Node | Your Phone / Your Cloud |
| Share code | Connect Code |
| SAF tree / storage root | Your Folder |
| P2P / direct connection | Direct Connection (fast) |
| Relay fallback | Backup Connection |
| WebRTC / DataChannel / TURN / STUN / NAT | *(never shown — hidden entirely behind "Connecting…" / "Connected")* |
| Role: Viewer | "Can view & download" |
| Role: Contributor | "Can add files" |
| Role: Manager | "Can organize files" |
| Role: Owner/Admin | "Full control" |
| Vault / SecureVault | Private Vault |
| Invite / redeem-invite | Share Link / Invite a Friend |
| Session expired | "Please reconnect — it happens sometimes" |
| Sync | Backup / Keep Updated |
| 24-hour session expiry | "You'll stay signed in for a day" (shown only where relevant, e.g. settings) |
| Resumable upload / chunking | *(never shown — just show upload progress)* |
| Foreground service / dataSync | *(never shown — shown only as "Your Cloud is running")* |

Tone of voice: friendly, warm, a little encouraging, never cutesy to the point of being unclear. Short sentences. Active voice. Say what happened and what to do next. Example rewrite: instead of "WebRTC connection failed, falling back to relay," show "Using your backup connection — everything still works." Instead of "Error 403: Unauthorized," show "You don't have permission for that yet — ask the owner for access."

## Screen Inventory

Rebuild every screen below in the new system. This list is based on the current app's actual structure — confirm against the live codebase before deleting, since screens may have been renamed since this brief was written.

### Android (Jetpack Compose)

1. **Onboarding / first run** — welcome, create your local password, pick your folder (SAF picker), "start your cloud."
2. **Home / Dashboard** — big clear on/off control for the cloud, your Connect Code, connection status (Direct/Backup), quick stats (files, storage used).
3. **Files** — browse, navigate folders, select, upload, download, rename, delete, create folder, search.
4. **Transfers** — active transfers with live progress, history of completed/failed transfers.
5. **Shared** — manage invites and roles, show/share your Connect Code and QR code, see who's connected.
6. **Vault** — unlock screen (passphrase entry), encrypted file list, upload/download within the vault.
7. **Remote** — connect to a friend's phone directly (the native P2P client), browse and pull their shared files.
8. **Settings** — account/profile, security (password, reset), network (connection type, advanced), about/help.

### Web Console (React)

1. **Connect / Sign-in** — enter Connect Code or scan QR, sign in with password.
2. **Dashboard** — same status/stats as Android Home, adapted for a wider screen.
3. **Files** — same capabilities as native Files, desktop-appropriate layout (larger list/grid, drag-and-drop upload).
4. **Transfers** — live progress list.
5. **Shares** — invite management, role assignment, link generation.
6. **Activity** — recent actions log, in plain language ("Priya uploaded 3 photos," not a raw audit event).
7. **Vault** — same unlock/browse flow as native.
8. **Profiles** — manage multiple people with access, in plain language.
9. **Settings** — same categories as native Settings.
10. **Public share landing page** — the page a non-user opens from a shared link: no login required for public shares, password prompt only if the share owner set one, simple file list/preview/download. This is often a stranger's first impression of the product — it must be especially simple and trustworthy-looking.

## Component Library to Build

Build these as a shared, reusable set (Compose `@Composable` functions mirrored by React components with matching props/behavior) rather than styling each screen individually:

- **Buttons:** primary (filled, Midnight), secondary (outlined or Ice Blue fill), text/ghost, icon button, floating action button (for the main "upload" or "start" action) — all with press-scale feedback.
- **Cards:** file card (icon/thumbnail, name, size, status), transfer card (progress bar, speed, cancel action), person/profile card.
- **Status elements:** connection badge (dot + label: Connected/Connecting/Backup), role pill, progress ring, progress bar with gradient fill.
- **Navigation:** bottom nav bar (Android, 4–5 items max, icon + label), sidebar/top nav (web).
- **Overlays:** bottom sheet (Android-style, also used on web for consistency), modal/dialog, toast/snackbar for confirmations and errors.
- **Inputs:** text field, password field (with show/hide), search bar, code-entry field (for Connect Codes), QR code display component.
- **Empty states:** one reusable empty-state component (illustration + short message + primary action) used across Files, Transfers, Shares, Vault — each with its own illustration but shared layout/behavior.
- **Loading states:** skeleton card/list/row components matching each content type above.
- **Onboarding/stepper:** a shared step-indicator component for first-run and any multi-step flow (creating a share, setting up the vault).

Each component gets its press/entrance/exit motion defined once at the component level (per Motion & Interaction Patterns) so every screen that uses it automatically inherits consistent behavior — never redefine motion per-screen.

## Technical Guardrails — What Not to Touch

This is a presentation-layer rebuild, not a rewrite of the product. Stay out of:

- `ServerService.kt`, relay protocol code (`relay/`), `RelayTunnelClient.kt`, `WebRTCPeer.kt`, and all authentication/session/storage logic — these are mid-repair in an active production hardening effort (see `PRODUCTION_REPAIR_PLAN.md` / `PROGRESS.md` / `DEVICE_TEST_LEDGER.md` in this repo for context on what's stable versus still being verified).
- API routes, request/response shapes, and the data layer (`ActionQueue.ts`, upload/transfer logic, `NodeSecurity`, profile/session management) — consume these as-is through their existing interfaces; do not change their contracts to suit a UI convenience.
- Any security-relevant behavior: role enforcement, path authorization, vault encryption, session expiry. If a UI change seems to require a backend change, flag it instead of making it.

What you own completely: every Composable in the screens listed above, the web console's component tree and routing/presentation logic, all CSS/styling, all client-side animation, all user-facing copy/strings, and the shared design-token files (`ESCTheme.kt` equivalent for Compose, `tokens.css` equivalent for web).

Delete the old UI files cleanly (old Composable screens, old `ui/src` component tree, old theme/token files) and rebuild in their place — don't leave dead styling code or unused components behind.

## Execution Plan

Work in this order — each phase should be independently demoable before moving to the next:

1. **Design tokens & theme foundation.** Build the color, type, spacing, shape and motion token system for both Compose and web first. Nothing else starts until this exists and renders correctly in a basic theme-preview screen on both platforms.
2. **Core component library.** Build the shared components (Component Library to Build) in isolation, with their motion built in, before wiring them into real screens.
3. **Highest-impact screens first:** Onboarding and Home/Dashboard on Android, Connect/Sign-in and Dashboard on web — these are the first impression and set the tone for everything after.
4. **Remaining primary screens:** Files, Transfers, Shared/Shares on both platforms.
5. **Secondary screens:** Vault, Settings, Remote (Android), Profiles/Activity (web), Public share landing page.
6. **Motion polish pass:** go back through every screen once all are built and verify transitions, stagger timing and celebratory moments feel consistent — this is easy to under-invest in per-screen and needs a dedicated pass.
7. **Accessibility audit:** contrast check, TalkBack/screen-reader pass, 200% font scale test, reduced-motion verification, keyboard navigation (web) — against Accessibility Requirements, not just a spot check.
8. **Plain-language copy audit:** read every string in the app against the Plain-Language Glossary; catch anything that slipped through technical.

## Definition of Done

A screen or component is finished only when all of these are true:

- Uses only tokens from the shared design system — no one-off hex colors, no hardcoded font sizes, no screen-specific spacing values.
- Every interactive element has press feedback; every list has entrance animation; every loading state uses a skeleton, not a bare spinner.
- Zero technical jargon in any visible string — checked against the Plain-Language Glossary.
- Meets Accessibility Requirements in full, not partially.
- Matches on both platforms — same colors, same shapes, same copy tone, equivalent motion (adjusted only for platform idiom, e.g. bottom sheets on mobile vs. modals on wide screens).
- Works correctly with the existing backend contracts unchanged — no broken API calls, no missing data because a field was renamed to fit a new layout.
- Degrades gracefully with reduced motion enabled and at 200% font scale.

When every screen in the Screen Inventory meets this bar, the UI overhaul is complete.
