# Desktop DT6: installers, downloads and new versions (2026-12-24, branch `feature/desktop-dt6`)

A tester gets Enablit for the computer from the website, can check the file, installs it, and is told when there is a newer one.
Built and tried on one Mac against stand-ins on the same computer. **Nothing is published or deployed.**

**Owner's decisions (2026-12-24):** installers on Cloudflare R2; new Macs (Apple silicon) and Windows x64 only. Intel Macs and Windows on ARM later.

## How it fits together

| Piece | Where |
|---|---|
| The version, one place for both systems | `desktop/gradle.properties` (`enablit.desktop.version`) |
| Installer, `.sha256` file and `release-<system>.json` | `./gradlew :desktop:release` → `desktop/build/release/`; the Desktop workflow does the same on both systems |
| Download service: only hands out files with an installer's name | `backend/src/downloads/`, Worker `enablit-downloads`, bucket `enablit-installers` |
| Uploading | `npm --prefix backend run publish:desktop -- <folder>`: checks the file, never replaces a version, downloads it again and compares |
| Download page | `website/download/`, facts in `website/src/releases.ts` (branch `feature/website-download`) |
| Newest and oldest allowed version, per system | Dashboard, Remote config: `desktop_latest_macos`, `desktop_min_macos`, `desktop_latest_windows`, `desktop_min_windows`. Empty: nothing is said. A minimum above the newest is refused |
| Looking for new versions | `Updates.kt` in `desktop/.../host/` |

## What the person sees

- **A newer version:** a card on Home, "A new version of Enablit is ready", with **Get it** and **Later** (remembered for that version); with the cloud off, a quiet link on the start screen. More, Advanced, About Enablit always says it.
- **Below the minimum:** "Time for a new Enablit" instead of everything else. **The cloud stays on**, so nobody far away loses their files because of it; turning it off, Safely remove, Quit and reporting stay possible.
- **Get it** opens the download page. Installing is by hand: Enablit doesn't replace itself.
- About Enablit also lists whose work it is made with, and the licences. `LicencesTest` fails when something new is bundled but not listed.

## Rules

- **The download address is fixed in the app** (`https://enablit.pages.dev/download/`), not in the config as the plan had it: whoever got at the dashboard could otherwise send everyone to another installer. So that page must never move.
- The look asks for the public config with nothing about the computer, at the start and every 6 hours (30 minutes after a failure, every minute while an update is required). It is not part of the check-in, which only happens while the cloud is on.
- **It fails open.** No answer, or one that makes no sense, changes nothing. Versions are compared as numbers. A copy started from source is never told to update.
- A version that is out is never replaced: raise the number.
- Mac and Windows are separate releases. One can be out without the other.

## Releasing it: the order matters

Each step needs the owner's own yes. Choosing R2 was not yet a yes to any of them.

1. **Merge.** That also redeploys the relay on Render (it has a small fix, below).
2. **Backend** as in [OPERATIONS.md](OPERATIONS.md): backup, migrate (`0008`, and `0006`/`0007` if they wait), API, dashboard, smoke test. See [DT5](DESKTOP_DT5_NETWORK.md).
3. **R2:** the owner switches it on in the Cloudflare dashboard (it asks for a payment card, also for the free amount), then `npx wrangler r2 bucket create enablit-installers` and `npm --prefix backend run deploy:downloads`.
4. **Installers:** take the artifacts of the Desktop workflow on `main` and run `publish:desktop`. Always build fresh from merged `main` and without `-Penablit.desktop.version`, which is only for trying an update: what is published can't be replaced. A Mac installer can also be made on a Mac with a Temurin 17 kit (`ENABLIT_PACKAGING_JDK`). **Done** for 1.0.0 and 1.0.1 on 2026-12-24 and for 1.0.7 on 2026-12-26, on both systems. 1.0.2 to 1.0.6 must not be published.
5. **Website:** merge `feature/website-download` into `feature/website`, from which its public repository is exported. Fill in `releases.ts` from `release-<system>.json`, build, look at it, publish. The support address, the publisher's name and the "Draft" notice on the legal pages have to be settled before.
6. **Last, the dashboard:** "Newest Mac app" / "Newest Windows app". It sends people to the page, so the page must have it first. Raise a minimum only when there is a reason, and later.

**Taking a release back:** on the dashboard empty the minimum if one is set, then "Newest" (it can't be empty while there is a minimum), and then set the system to `null` in `releases.ts` and publish the site.

## Unsigned, and what that means

- macOS says "Enablit" Not Opened; the person allows it under Privacy & Security. Windows says it protected the PC. The page explains both with drawings (`website/src/components/Warnings.tsx`), and never asks anyone to switch protection off.
- Edge can hold the download back ("isn't commonly downloaded"). With Smart App Control on, Windows 11 blocks an unsigned app it doesn't know, with no way to allow only that one; the page says so (`/download/#blocked`). The Windows words are from published guides and nobody has seen them with Enablit on a real PC. When the installers are signed, the drawings and that section can go.
- Without a certificate each build counts as another app to the Keychain, so macOS asks for the key once after every update. "Always Allow" settles it. Both end with signing (DT8).

## Found on the way

- **Signing in could hang** for the first minutes of a freshly installed app: to count wrong passwords, the node asked the system for the *name* of the caller's address, and macOS held that question back while the whole server waited.
  It now uses the address itself. The relay did the same for every request it passed on; that is fixed too. The limits are the same. `NodeCoreBoundaryTest` refuses it from now on.
- The privacy page didn't mention problem reports and named the wrong web host.

## Tests

- `AppModelTest` (against `ControlService.kt`): the card, Later, the next version, a required one with the cloud still answering, unreadable and missing answers, a withdrawn minimum, 1.10 after 1.9, a copy from source; the
  request carries nothing about the computer. `ScreensTest`: the new screens, light and dark. `LicencesTest`. `downloads.test.ts`, `control-api.test.ts` and `computers.test.ts` in the backend.
- **Tried with the packaged app** (macOS 27.2.1, Apple silicon, practice mode, local Workers and relay): the self-check passed 3 of 3 times, also at the very first start; it failed about every time before the sign-in fix. 1.0.0 said that 1.0.1
  was ready, "Later" survived a restart, a raised minimum brought the update screen, Quit worked, and 1.0.1 went online with the same link, account and drive; the service still listed one computer.
- **Tried with the site** (local build with the real facts, local download service): through the page's button in Chrome; the file's checksum is the one on the page. `publish:desktop --local` twice: the second run changes nothing.

## Not tried

- The website offers 1.0.7 since 2026-12-26; nobody has yet installed it from there by hand. Opening a downloaded, unapproved app by hand on a Mac: the steps on the page follow macOS's own texts, but a person has to walk through them.
- **Windows on a real PC:** GitHub's Windows machine builds the `.msi`, installs it and checks it; no person has used it, and no real drive was plugged in.
- The Keychain's question after an update: it needs the owner's password, so it wasn't provoked. See the [ledger](DEVICE_TEST_LEDGER.md).

## Trying it without touching this computer's Enablit

`Enablit --practice=<folder>` starts the packaged app with its data, key and drives in that folder and with services on this computer only (`ENABLIT_PRACTICE_RELAY`, `ENABLIT_PRACTICE_CONTROL`).
`Enablit --probe` checks the bundled runtime: drives, key store, a sign-in, and a secure connection to the live service that registers nothing.

