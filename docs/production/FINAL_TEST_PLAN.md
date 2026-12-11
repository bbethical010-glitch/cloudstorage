# Final test plan (final APK long-testing sessions)

Updated: 2026-12-10. Owner direction (2026-12-10): finish all code fixes first, keep this document as the
single list of tests, then run long testing sessions on the final APK. Documentation, store listing and
other formalities are deferred.

This file collects every open device/browser/network test from
[DEVICE_TEST_LEDGER](DEVICE_TEST_LEDGER.md), the phone checklist
(`session/20261205_161848/phone-return-checklist.md`) and the 2026-12-10 device runs. The ledger keeps the
raw evidence; this file is the run sheet.

## How to run

- **Every test must pass on the final APK.** "Last result" shows earlier evidence on older builds. It is a
  guide to where risk is, not a pass for the final build.
- Record for each run: date, APK version and SHA-256, device and Android version, network, result, and a
  short redacted note (no serials, node IDs, hostnames or personal paths).
- Before a session: install the final APK, set `adb shell setprop log.tag.RelayDebug D`, and capture
  `adb logcat -v threadtime` to a file. Afterwards clear the property.
- Do **not** run `./gradlew connectedAndroidTest` on a phone with a real owner: it uninstalls the app. Use
  `adb install -r -t <test APK>` and `adb shell am instrument -w -e class <Test> com.pratham.cloudstorage.test/androidx.test.runner.AndroidJUnitRunner`.
- Test files: deterministic random files of 1, 7, 50 and 500 MiB, plus empty, Unicode and space-in-name
  files. Compare SHA-256 on the phone (`adb shell sha256sum`) with the source.

### Devices and environments

| ID | Device | Notes |
|---|---|---|
| DEV-A | OnePlus Nord 4, Android 16 | Needs "Unrestricted" battery and "Auto launch" on |
| DEV-B | vivo V2544, Android 16 | Freezes non-exempt apps with the screen off |
| DEV-C | Any API 26–30 device or emulator | Minimum-SDK behaviour (S10) |
| NET-1 | Phone and laptop on the same Wi-Fi | Direct (WebRTC) path should be possible |
| NET-2 | Phone on mobile data | Relay path; restrictive NAT |
| BR-1 | Desktop Chrome (fresh profile for auth tests) | |

Status key: **Not run**, **Passed (older build)**, **Failed → fixed (re-run)**, **Partial**.

## A. Install, setup and permissions

| ID | Test | Pass | Last result |
|---|---|---|---|
| A1 | Fresh install, first launch, owner setup | Username and Password start empty; folder picker works; node starts only after setup | Passed (older build): DEV-A instrumented, 12-10 |
| A2 | Console login on a fresh browser profile | Fields empty, `autocomplete=username/current-password` | Passed (older build): 12-10 |
| A3 | Remote signup is impossible before local setup (S03-D01) | Browser cannot create an owner; only the phone can | Not run |
| A4 | Notification permission denied, then granted (S20-D02) | No crash; node notification appears once granted; clear guidance while denied | Passed 12-11: DEV-B, start refused with guidance, no crash |
| A5 | Launcher icon, app name, 16 KB page-size library load on Android 15/16 (S20-D01) | Icon correct; WebRTC and other native libraries load | Partial 12-11: DEV-B library 16 KiB-aligned, uncompressed; 4 KiB-page device, so no 16 KiB load shown |
| A6 | Cloud backup / device transfer exclusion (S20-D03) | `NodeAuthSettings.xml` and `cloud_storage_app.xml` are not restored to a new device | Partial 12-11: DEV-B `bmgr` refuses backup; device transfer not tested |
| A7 | Upgrade install over an older version | Owner, folder grant and identity kept; node starts | Passed 12-11: DEV-B `install -r` over 12-07 build |
| A8 | Diagnostics report shows crashes: force a crash (or use a phone with a recent crash), open Settings → Diagnostics, copy the report | "Crashes and recent app exits" lists the uncaught crash record and Android exit reasons (e.g. CRASH_NATIVE, ANR); no messages, tokens or paths | Failed 12-11 (D7) → fixed: Settings → View logs (re-run) |

## B. Node lifecycle and background

| ID | Test | Pass | Last result |
|---|---|---|---|
| B1 | specialUse foreground service (P1) | `dumpsys` shows `ServerService` foreground `types=0x40000000` | Passed 12-11: DEV-B (final-candidate build) |
| B2 | No 6-hour dataSync stop (P2): `device_config put activity_manager data_sync_fgs_timeout_duration 60000`, 2 min background, then delete it | Heartbeats continue, no `SERVICE_TIMEOUT` | Passed 12-11: DEV-B, 25 heartbeats |
| B3 | Screen-off 7 MiB upload while charging (P3) | Hash matches, 0 `RELAY_TRANSPORT_RESET` | Passed (older build): DEV-A |
| B4 | Screen-off upload unplugged (P4); use wireless adb or the app's View logs | Upload passes; at worst a short reconnect | Not run |
| B5 | Battery card (P8) | Shown while not "Unrestricted"; gone once set | Passed (older build): DEV-A, DEV-B |
| B6 | Auto launch card | Shown on OEM phones after the battery exemption; Open settings works; "It's on" hides it for good | Passed 12-11: DEV-B vivo copy; Open settings works |
| B7 | Real reboot recovery (P10), Auto launch on | Node restarts without `ForegroundServiceStartNotAllowedException`; ONLINE only after the tunnel connects | Passed (older build): DEV-A (~2 min after boot) |
| B8 | Real reboot, Auto launch off | Node stays offline; Home shows "DEVICE OFFLINE • TAP TO START"; Auto launch card explains why | Passed (older build): DEV-A (offline, truthful) |
| B9 | Refused foreground start (P11): revoke notifications or start from background | Node shows ERROR; no crash; `FOREGROUND_START` in View logs | Partial 12-11: DEV-B permission path passes; start-from-background not run |
| B10 | Freeze then thaw with a pending stop (D1): leave the app on "Optimised", wait for an OEM freeze, reopen | No native crash (`nativeFreeFactory`) | Failed → fixed (re-run) |
| B11 | Doze and long idle: screen off 30 min, then use the console (S10-D01, M7 extended) | First request succeeds or shows a typed "phone offline" error | Partial: 5 min passed DEV-A |
| B12 | Process kill (`am kill`), stop/start from the notification, swipe from recents (S10-D01, S22-D01) | Truthful state; node recovers when expected; no orphaned uploads | Partial 12-11: DEV-B `am kill` and recents swipe keep the node; notification Stop not run |
| B13 | Normal stop while connected and mid-upload (M5) | No crash; no partial file; typed error in console; retry gives one file | Passed (older build): DEV-A |
| B14 | DEV-C: install and run on minimum SDK (S10-D01) | Setup, start, upload and download work | Not run |

## C. Owner, sessions and node identity

| ID | Test | Pass | Last result |
|---|---|---|---|
| C1 | Login, logout, session expiry and reset revocation across restart (S03-D02) | Logged-out or expired sessions are refused everywhere; reset revokes all | Not run |
| C2 | Revoke the console session from the phone (M6) | Console shows "Session expired"; no further writes | Not run |
| C3 | Node identity persists across restart and reboot; explicit rotation changes the node address (S02-D01, S02-D03) | Same console link before/after reboot; rotation gives a new one and invalidates the old | Partial: instrumented identity test passed DEV-A |
| C4 | Relay restart (Render redeploy) while the node runs (S02-D03, S18) | Node reconnects by itself; console recovers | Not run |
| C5 | Wrong-key, replayed or duplicate agent connection (S02-D05) | Relay rejects; the real node keeps its stream ownership | Not run |
| C6 | Release build logs contain no tokens or secrets (S02-D06) | `logcat` of the release APK shows no session tokens, passwords or keys | Not run |

## D. Roles and profiles

| ID | Test | Pass | Last result |
|---|---|---|---|
| D1 | Viewer and Contributor try owner-only actions over the relay (M4, S04-D01) | Denied with typed errors; nothing written on the phone | Not run |
| D2 | Invite redeem creates the right role; OWNER cannot be invited (S15) | Invite works for Viewer/Contributor/Manager; OWNER refused | Not run |
| D3 | Profiles: duplicate display names, role/password change, stale revision conflict, private workspace isolation (S15-D01, S15-D02) | Stable profile IDs; isolation holds; revocation immediate | Not run |

## E. Console file operations

| ID | Test | Pass | Last result |
|---|---|---|---|
| E1 | List, create folder, rename file, delete file (M1) | Each action shows on the phone; no false error | Partial: rename on phone passed but console showed a JSON error → fixed (re-run) |
| E2 | Folder actions: rename, delete, share, download as .zip (D4) | Works; SecureVault root has no actions | Partial: delete passed live; rename/share/zip not run |
| E3 | Move files between folders | Moved on the phone; listing refreshes | Not run |
| E4 | Duplicate upload (P7) | "Already on the phone"; no duplicate written | Passed (older build) |
| E5 | Names with spaces, Unicode, very long names, empty files | Exact names and bytes on the phone | Not run (unit tests pass) |
| E6 | Download a folder and a file whose names have spaces/Unicode (console, share link) | Saved file keeps the exact name (e.g. `My Photos.zip`, `résumé.pdf`) | Not run (new) |

## F. Uploads

| ID | Test | Pass | Last result |
|---|---|---|---|
| F1 | 1, 7, 50 MiB through the relay (M2) | SHA-256 equal; console shows completed | Passed (older build): DEV-A; 50 MiB ~56 s after the throughput fix |
| F2 | 500 MiB through the relay | Completes; hash equal; phone memory stable; no false timeout | Not run |
| F3 | Large upload finishes without a false "Request timed out" (D3) | Completed state, no 504 banner | Passed live (PR #13 console) |
| F4 | Per-chunk save time on the phone (`UPLOAD_CHUNK_TIMING`) | 5 MiB chunk ≤ ~1.5 s; authority checks ≤ ~10 | Passed (older build): ~0.6–1.1 s, 6 checks |
| F10 | 50 MiB and 500 MiB with two chunks in flight | Faster than ~56 s for 50 MiB (sequential baseline); hashes equal; no 409/429 errors; phone saves chunks one at a time | Not run (new) |
| F5 | Interrupt mid-upload, then retry (M5) | Typed error; retry resumes into one file | Passed (older build) |
| F6 | Several files at once; folder upload | All arrive; no mix-ups | Not run |
| F7 | Offline queue: queue while offline, replay later, conflicts (S05-D02) | Replays once into the right node/session; conflicts shown | Not run |
| F8 | Provider faults: full disk, revoked folder grant, root removed mid-upload (S06-D01, S22-D02) | Typed error; no partial file; recovers after fix | Not run |
| F9 | Phone-to-phone upload with the Remote tab (S06-D02) | Exact hash; no false "Cancelled by user" on large files | Not run |

## G. Downloads and streaming

| ID | Test | Pass | Last result |
|---|---|---|---|
| G1 | Download 1, 7, 50 MiB (M3) | Verified hash equal | Passed (older build) |
| G2 | Download 500 MiB; slow consumer; cancel mid-download (S07-D01, S07-D02) | Bounded memory; cancel cleans up; no corrupt file saved | Not run |
| G3 | Folder download as .zip; public "Download all" (S13) | Zip opens; contents exact | Not run |
| G4 | Open/preview files on the phone (native) and in the browser | Correct app/viewer opens; no crash | Not run |

## H. Transport and connection state

| ID | Test | Pass | Last result |
|---|---|---|---|
| H1 | Same Wi-Fi: direct WebRTC transfer (S22-D03, S08-D01 direct column) | Console reports direct; transfers work and match | Not tested (only different subnets so far) |
| H2 | Mobile data / restrictive NAT through TURN (S22-D04) | Direct via TURN or clean relay fallback | Not run. TURN server verified 12-11 (relay candidates on UDP, TCP and TLS); relay support built 12-12. Pending deploy, `TURN_SHARED_SECRET` on Render and the new APK |
| H3 | Relay fallback after ICE failure | One ICE restart, then relay; direct retried at 1/2/4 min only | Fixed in code (re-run live) |
| H4 | Sidebar status stays truthful: relay working, phone restart, aborted requests (D6) | "Host request path active" while the relay works; offline only when it is | Failed live → fixed (re-run) |
| H5 | Phone screen off 5 min, then use the console (M7) | First request succeeds or shows typed "phone offline" | Passed (older build) |

## I. Public shares

| ID | Test | Pass | Last result |
|---|---|---|---|
| I1 | Create share link with password and expiry; open in a private window (S04-D02) | Password required; expires on time | Not run |
| I2 | Revoke a share | Link stops working immediately | Not run |
| I3 | Sibling and traversal paths from a share | Refused | Not run |

## J. Invitations, QR and deep links

| ID | Test | Pass | Last result |
|---|---|---|---|
| J1 | Scan QR and open `easystoragecloud://join` links; app recreated mid-flow (S13-D01) | Opens the right node; invalid codes rejected | Not run |
| J2 | Console link and node-ID entry on phone and browser (S17) | Valid link connects; malformed rejected | Not run |

## K. Encrypted vault

| ID | Test | Pass | Last result |
|---|---|---|---|
| K1 | Create vault, wrong passkey, lock, logout, process death clears key (S14-D01) | Wrong passkey and tampering refused; key gone after lock/kill | Not run |
| K2 | Browser vault: upload, list encrypted names, download/decrypt exact bytes, rename/delete (S14-D02) | Exact bytes; encrypted names stored; no plaintext on the phone | Not run |

## L. Native app screens

| ID | Test | Pass | Last result |
|---|---|---|---|
| L1 | Files tab: browse, create, rename, delete, open, Back (S11-D01, S11-D02) | Exact effects on the phone | Partial: instrumented test passed on an earlier phone |
| L2 | Transfers tab and notifications: progress, cancel, completion, failure (S12-D01) | UI and notification agree | Passed (instrumented, DEV-A 12-10) |
| L3 | Transfers across process restart (S12-D02) | Truthful recovery state | Not run |
| L4 | Remote tab: connect to a second node, list, download, upload (S17-D01) | Works with exact hashes; auth denial typed | Not run |
| L5 | Relaunch the app with old finished transfers in history; turn notifications off and on during a transfer (D8) | No old "Upload: Completed/Interrupted" notifications come back; only active transfers and outcomes from the last 15 min are shown | Failed 12-11 (D8) → fixed (re-run) |

## M. Storage providers

| ID | Test | Pass | Last result |
|---|---|---|---|
| M1 | USB OTG drive as storage root; unplug while running (S22-D02) | Typed storage-unavailable state; recovers when replugged | Not run |
| M2 | SD card / other providers if available (S11-D02) | Same behaviour as internal storage | Not run |

## N. Accessibility and display

| ID | Test | Pass | Last result |
|---|---|---|---|
| N1 | TalkBack through setup, Home, Files, Transfers, Settings (S22-D05, S23-D01) | Every control announced with a meaningful label and role; the flame says "start/stop your cloud"; role, expiry, memory-mode and tab choices announce selected state | Not run (roles and labels added 12-10) |
| N2 | 2.0× font, display size, dark theme, rotation | No clipped or overlapping text; state kept on rotation | Not run |

## O. Soak and performance (long sessions)

| ID | Test | Pass | Last result |
|---|---|---|---|
| O1 | Node running for 8 h+ (screen mostly off, Unrestricted) | Still ONLINE; heartbeats continuous; no crash | Not run |
| O2 | 2 h of mixed uploads/downloads (50–500 MiB) | All hashes equal; no memory growth; no stuck transfers | Not run |
| O3 | Battery and data use over O1 | Recorded; nothing abnormal (e.g. no WebRTC retry churn) | Not run |
| O4 | Console open for 2 h | No request storm; status stays truthful | Not run |

## P. Control backend and admin dashboard (Cloudflare, `backend/`)

Automated already: 49 Workers-runtime tests. They cover passkey enrollment, sign-in and step-up with a
software authenticator, sessions, origin checks, the Access JWT check, signed phone check-ins, relay HMAC,
the relay probe and retention. What only a real browser or a real account can check:

| ID | Test | Pass | Last result |
|---|---|---|---|
| P1 | Real passkey, local: run `rm -rf .wrangler/state && npm run db:migrate:local`, then enroll with Touch ID/Windows Hello using the token from `.dev.vars`, sign out, sign in | Enroll and sign-in succeed; a wrong token is refused; the token cannot be reused | Partial: first passkey enrolled on production 12-11 (audit `auth.setup` ok, token marked used, then deleted); sign-out/sign-in not yet recorded |
| P2 | Step-up with a real passkey: change a config value after 5 min idle; cancel once, confirm once | Cancel → nothing saved, "Confirmation was cancelled"; confirm → saved and audited | Partial: cancel path passed with a seeded session |
| P3 | Add a second passkey on another device, remove the first | Both work; removing one ends its sessions; the last cannot be removed | Not run |
| P4 | Deploy to `workers.dev` per `backend/README.md` with Access enabled | Dashboard loads only after Access; requests without an Access login never reach the Worker; `/v1/health` on the API is public | Passed 12-11: no login and a forged token both redirect to the Access login; API health public; preview URLs 404 |
| P5 | Cron on Cloudflare | A relay sample appears within 5 min of deploy, then at the configured interval | Partial: first production sample recorded 12-11; interval not yet observed over hours |
| P6 | Integrations with real tokens: `GITHUB_TOKEN`, `RENDER_API_KEY` + `RENDER_SERVICE_ID` | Delivery page shows workflows, PRs, releases, deploys; a bad token shows a clear error | Not run (repo is private, so the token is required) |
| P7 | Admin Worker reaches the control API | Credentials shows `RELAY_HMAC_SECRET` status; Overview shows "Control API · Reachable" | Passed locally (both Workers on localhost) |
| P9 | Fingerprint sign-in: sign in once with the phone, then within 5 min add "This computer (fingerprint)"; sign out; sign in with fingerprint | Touch ID / Windows Hello prompt only, no QR code; "Use my phone instead" still works | Not run |
| P8 | Phone check-in (app 1.18+ with `ControlPlane`): start the node on a set-up phone | Dashboard → Phones shows the node within a minute (app version, Android API; model only if "Also share phone model" is on); a second start within 10 min sends nothing; `CONTROL_CHECKIN … status=200` in View logs | Passed 12-11: DEV-B status=200, phone listed, throttle holds |
| P11 | Push: install a build with the **new** `google-services.json`, allow notifications, start the node; then Dashboard → Phones → Send test | Phones shows Push: On; the test notification arrives; audit log has `push.test` | Partial 12-11: token stored; Send test not run |
| P12 | Offline alert: with the relay link live (P8b), force-stop the app and wait about 10 min | "Your cloud is offline" arrives once, and only once more after 6 h if it goes offline again; tapping it opens the app | Not run |
| P13 | Notifications turned off for the app, then a check-in | Phones shows Push: Off; the stored token is gone | Not run 12-11: needs notifications kept off across a 6 h periodic check-in (node cannot start meanwhile) |
| P14 | Notifications control room: write a notification, send a test to one phone, then send to Everyone | The test arrives with a "[Test]" prefix; the campaign shows Sending with a progress bar, then Sent; Details lists each phone; the audit log has `notification.test` and `notification.send` | Partial 12-11: send to everyone delivered in 3 s; [Test] send not run |
| P15 | Announcement vs service alert: send one of each | The announcement goes to the "Announcements" channel (can be muted alone in Android settings); the alert goes to "Cloud status" | Partial 12-11: announcement seen on Announcements; alert received in the foreground, Cloud status channel inferred from code (not observed); background alert not run |
| P16 | Schedule a notification 10 min ahead, close the dashboard; schedule a second one and cancel it | The first arrives within about 5 min of its time with the tab closed; the cancelled one never arrives | Not run |
| P8b | Relay online/offline events and blocklist (relay → control API) | Phones page shows Online/Offline following the phone; blocking the node on the dashboard makes the console get `node_blocked` (403) within 5 min; a blocked share link gets `share_blocked` (410); pausing remote access gives `remote_access_paused` (503) | Not run: needs `CONTROL_API_HMAC_SECRET` on Render and a relay deploy (relay tests and backend contract pass) |
| P10 | Remote config on the phone: set a maintenance banner, then minimum version 19, then pause remote access; reopen the app or restart the node after each | Home shows NOTICE, then UPDATE REQUIRED, then REMOTE ACCESS PAUSED; while paused the relay tunnel stops (`RELAY_TUNNEL_PAUSED`) and local access still works; turning it back on resumes the tunnel at the next check-in | Not run |

## Deferred (not part of the long sessions)

- Independent reviews: S14-D03 (vault cryptography), S15-D03, S16-D03, S17-D03.
- S16 folder sync: owner-approved v1 scope cut.
- S24 store screenshots, documentation, store listing, Data safety, reviewer instructions.
- S18 live infrastructure drills (load, restart, rollback, TURN) wait for the Render plan and TURN secrets.

## Code work still open

Tracked here until empty; each item adds or updates tests above when it lands.

| # | Item | Status |
|---|---|---|
| CW1 | Crash capture without an SDK: last process exit reasons and uncaught-exception record in Diagnostics | Done (unit tests; device check A8) |
| CW2 | Accessibility: roles, action labels and selection state on all native clickables (feeds N1) | Done (TalkBack check N1) |
| CW3 | Download names keep spaces/Unicode (`filename*`, RFC 5987) for folders, files and share links | Done (unit tests; device check E6) |
| CW4 | Playwright assertion timeout 5 s → 10 s (two flakes under full-suite load) | Done |
| CW5 | Upload throughput: ~half of each chunk cycle was the acknowledgement round trip; console now keeps two chunks in flight | Done (Playwright; device check F10) |
| CW6 | Diagnostics reachable: Settings → View logs; error copy points there (D7) | Done (unit tests; device check A8) |
| CW7 | Transfer notifications: saved history is not re-posted on app start or after notifications are re-enabled (D8) | Done (unit tests; device check L5) |
