# Share tests on the live pages, and old console code

Branch `claude/exciting-kapitsa-ab06d0`, moved to `origin/main` `fe337fc0f` (with pull request 94).

## Done: share tests

`public-share.spec.ts` and two cases of `share-management.spec.ts` checked the retired share pages. They now run against `ShareLandingPageV2`,
`ShareModalV2` with the real `createShare`, and the real console's Shared links page. Crypto and sign-in code was not changed.

- The 18 cases became 23. Added: the grant's expiry, the zip for one file, a grant that must not go along to a link without a password, every way adding a file can fail, and another link opened in the middle of adding.
- What the live pages do differently, and the tests now expect: a download is a button, and the grant goes in the `X-Share-Access` header instead of the address; a folder offers "Download all (.zip)" since S13; stopping a link asks first; other words.
- Tried by breaking the live code in ten ways (session sent, grant in the address, grant stored, scope check gone, node guessed, grant kept after expiry, after a stop and on another link, protection and node of a new link unchecked). Each was noticed.

## Faults found and fixed, each with the owner's yes

1. **Nobody could add files through a link that allows it.** The dialog offers Contributor, the page says "You can look and add files", and S04 promises it, but it was broken in three places, one behind the other:
   - **Page** (`ShareLandingPageV2`): it had no way to choose a file. It now has "Add a file", for folders of a link that allows it, up to 25 MiB. Only `{success:true}` counts as added.
   - **Relay** (`RelayServer.kt`): it took these uploads in one piece, so 1 MiB was the limit (`render.yaml`). It now streams them like the console's, up to 25 MiB. The path must match exactly; every other share request keeps the small limit. `ShareUploadRelayTest`.
   - **Phone and computer** (`NodeShareRoutes.kt`): the file was read on a thread of the server that may not wait, so 1 KB worked and everything from 50 KB failed with 500 and nothing saved. It is read on `Dispatchers.IO` now, as in the verified upload. The checks before and after each read are the same. The route's own test uses Ktor's test engine and never showed this; `ComputerNodeTest.aPhotoIsAddedThroughAShareLinkFromAnywhere` goes through the real relay and server.
2. **A link to one file showed "Download all (.zip)"**, which the phone always refuses. It is only shown for folders now.

**Order of going live:** the page and the relay go online together. A phone or computer with an older app still refuses all but tiny files, and the page then says it couldn't add the file. It works once its owner has a new app version. No version was raised here.

## Old code: removed, with the owner's yes

knip 6.57.0 (2026-12-19), and each result checked by hand: imports, paths written in tests and scripts, configs, CSS.

Kept although knip lists them: `ResumableUploadManager.ts` (loaded by path in `resumable-identity.spec.ts`), `postcss.config.mjs`, `lucide-static`.

Tried first in a copy outside the repository: the console's JavaScript was the same byte for byte apart from the names of the built files, and the CSS lost 17 rules that no live screen uses. Installed packages went from 533 MB to 254 MB. No package that stays changed its version.

### Files
- `ui/src/app/App.tsx`
- `ui/src/app/bridge.ts`
- `ui/src/app/contexts.ts`
- `ui/src/app/components/common/EmptyState.tsx`
- `ui/src/app/components/common/ProgressBar.tsx`
- `ui/src/app/components/common/Skeleton.tsx`
- `ui/src/app/components/web/components/ShareManager.tsx`
- `ui/src/app/components/web/components/ShareModal.tsx`
- `ui/src/app/hooks/useSyncStatus.ts`
- `ui/src/app/hooks/useVaultPermissions.ts`
- `ui/src/app/pages/ShareLandingPage.tsx`
- `ui/src/app/screens/ActivityScreen.tsx`
- `ui/src/app/screens/ConnectScreen.tsx`
- `ui/src/app/screens/DashboardScreen.tsx`
- `ui/src/app/screens/FilesScreen.tsx`
- `ui/src/app/screens/ProfilesScreen.tsx`
- `ui/src/app/screens/SettingsScreen.tsx`
- `ui/src/app/screens/SharesScreen.tsx`
- `ui/src/app/screens/TransfersScreen.tsx`
- `ui/src/app/screens/VaultScreen.tsx`
- `ui/src/app/stores/useAuthStore.ts`
- `ui/src/app/stores/useFileStore.ts`
- `ui/src/app/stores/useUIStore.ts`
- `ui/src/app/stores/useUploadStore.ts`
- `ui/src/app-v2/components/states/PhoneDisconnectedV2.tsx`
- `ui/src/styles/index.css`
- `ui/src/styles/new-design-tokens.css`
- `ui/src/styles/tokens.css`
- `ui/challenger_stress.ts`
- `ui/empirical_challenger_test.ts`
- `ui/test_m2_consolidation_challenger.ts`
- `ui/test_m2_remediation_verification.ts`
- `ui/test_ui_remediation.mjs`
- `ui/ui_polish_empirical_challenger.ts`
- `ui/update_browser_ui.py`
- `ui/update_other_ui.py`

### Packages of `ui/package.json`

`@capacitor/core`, `@emotion/react`, `@emotion/styled`, `@mui/icons-material`, `@mui/material`, `@popperjs/core`, `@radix-ui/react-accordion`, `@radix-ui/react-alert-dialog`, `@radix-ui/react-aspect-ratio`, `@radix-ui/react-avatar`, `@radix-ui/react-checkbox`, `@radix-ui/react-collapsible`, `@radix-ui/react-context-menu`, `@radix-ui/react-dialog`, `@radix-ui/react-dropdown-menu`, `@radix-ui/react-hover-card`, `@radix-ui/react-label`, `@radix-ui/react-menubar`, `@radix-ui/react-navigation-menu`, `@radix-ui/react-popover`, `@radix-ui/react-progress`, `@radix-ui/react-radio-group`, `@radix-ui/react-scroll-area`, `@radix-ui/react-select`, `@radix-ui/react-separator`, `@radix-ui/react-slider`, `@radix-ui/react-slot`, `@radix-ui/react-switch`, `@radix-ui/react-tabs`, `@radix-ui/react-toggle`, `@radix-ui/react-toggle-group`, `@radix-ui/react-tooltip`, `canvas-confetti`, `class-variance-authority`, `clsx`, `cmdk`, `date-fns`, `embla-carousel-react`, `input-otp`, `motion`, `next-themes`, `react-day-picker`, `react-dnd`, `react-dnd-html5-backend`, `react-hook-form`, `react-popper`, `react-resizable-panels`, `react-responsive-masonry`, `react-slick`, `recharts`, `tailwind-merge`, `tw-animate-css`, `vaul`

## Left over

- 17 more old files (about 3,300 lines, `WebConsole.tsx` among them) are only used by other tests: parts of `authorization`, `auth-recovery`, `invite-flow`, `offline-queue`, `s09-truthful-ui`, `s15-profiles`, `s16-sync` and `s19-behavior`. Those tests check code that isn't shipped, like the share tests did.
- `OtherDevicesModelTest > aDeviceOnThisWifiIsMetAndComparedOnce` failed in GitHub's build of pull request 94. Not looked into.

## Checks

On a Mac, 2026-12-28, with all of this and `main` up to `2ac93b900` (pull requests 95, 96 and 97) taken in, freshly installed packages, Node 22.23.2, installed Chrome:

| Check | Result |
|---|---|
| `check:install`, `check:ui` | passed; the console was built anew and both copies are in this change |
| `check:browser` | 453 passed; no test is marked as a known fault any more |
| `check:gradle` | passed: node-core 114, app 671, relay 109 |
| `check:artifacts` | passed |
| `:desktop:test` | 217 passed, 3 skipped, with a 6 MiB photo through a share link over the real relay |

One browser run before that had one failure: the page of `offline-queue.spec.ts:402` never loaded within 30 s. The cause isn't known; the test passed five times in a row afterwards and in the full run above.

Pull request 96 changed the same page: a download that is running when the unlock ends still finishes. That stays. A file that is being added at that moment is stopped, because the phone checks the link before and after every piece it reads.

Not run: a real phone (X10 in the ledger), the live relay.
