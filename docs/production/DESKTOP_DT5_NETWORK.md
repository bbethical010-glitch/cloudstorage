# Desktop DT5: computers in the control service, the dashboard and the web console (2026-12-24, branch `feature/desktop-dt5`)

A computer that hosts a drive now checks in like a phone does, the dashboard lists it as a computer, and the web console reads right whichever of the two runs the cloud.
Tried on a Mac in practice mode, with the relay and the control service on the same computer. **Nothing is deployed.**

## What a computer sends

- The phone's signed check-in (`ControlCheckin.kt` in `:node-core`), with `platform` (`macos`, `windows`), the system's name and version, and Enablit's version. **Never the computer's name.** No Android fields.
- Only while the cloud is on: when it is turned on (at most every 10 minutes), then every 6 hours. After a failure, and while paused or blocked, every 30 minutes, by the clock on the wall, because a computer sleeps.
- Since 2026-12-28 only an adult's cloud checks in, and only once that question is answered ([UNDER_18](UNDER_18.md)).
- **Nothing waits for it.** Without an answer everything goes on; a pause that is no longer confirmed ends after 24 hours, as on the phone. On a computer a block's
  message and a note end then too; otherwise both would have stayed for ever once the record was deleted. The relay enforces the block either way.
- **What Enablit shares** (More, Advanced) says this in two sentences and deletes the record, after which the computer checks in no more until "Share again". Getting a new link and removing Enablit's data
  delete the old record too, signed with the old key, as far as there is internet.
- `CheckIns.kt` in `desktop/.../host/` is the one place for all of this.

## What the operator can do

| In the dashboard | On the computer |
|---|---|
| Pause remote access | "Taking a short break": the tunnel closes, files still open on the computer, and it comes back by itself |
| Block this cloud | "This computer can't go online", with "Report this problem". The relay is what refuses it; the app only says so |
| A notice | "A note from Enablit" on Home |
| Minimum version | Nothing. **It counts Android versions and is never about a computer.** Updates for computers are DT6 |

- **Devices** in the dashboard has Phones and Computers; Overview, Relay, Problems and Remote config count or name both. A computer's report carries its `platform` (DT4 sent the system as the device's name).
- Migration `0008_computers.sql` adds `platform`, `os_name` and `os_version`. Everything already there is a phone and keeps its version.

## The web console's words

The page can't tell a phone from a computer and doesn't need to: **"your cloud"** for what answers, **"your drive"** for where the files are, "phone or computer" where a person has to go there.
Transfers shows the drive's own name. `check-web-wording.mjs` refuses "phone" alone and "Android".

Found on the way:

- With the cloud off, the sign-in page said "The host or relay is temporarily unavailable (HTTP 504). Keep the Android host online". It now says that the cloud may be off or asleep, and that the password hasn't changed.
- A blocked cloud answers 403 (`node_blocked`), and the sign-in page would have asked people to check their password. Now only a real 401 says that; every failed sign-in is also written to the browser's console with its status.
- The console picks some error screens by words in the message. "Your drive isn't answering" missed that, so the wrong picture and title came up. The browser tests caught it.

## Releasing it: the order matters

**The database first.** The new API on the old database would fail every phone's check-in too. As in [OPERATIONS.md](OPERATIONS.md): backup, migrate, API, dashboard, smoke test. Each needs the owner's approval.
**Also before the computer app is released:** the privacy page (`https://enablit.pages.dev/privacy/`, still a draft) speaks only of phones. It has to say what a computer sends.
The computer app must not be released before the backend either: the live API refuses its check-ins (it would go on working, but unseen and without pause).

- **Done on 2026-12-24:** `0006`, `0007` and `0008` are applied, and the API and dashboard are released from `main`. All 9 live checks passed.
- **`main`'s API did not start** in Cloudflare's local runtime: its main file exported a text (`FORGET_BODY`), which the runtime refuses. Tests and `--dry-run` don't start a Worker. Fixed here, with `entry-points.test.ts`.
  Don't deploy the API from a `main` without this fix.

## Tests

- `computers.test.ts` (backend): both kinds side by side, old phones untouched, Android fields from a computer dropped, an unknown system refused, the minimum version not for computers. `ControlPlaneTest` pins the computer's JSON to the same text.
- `AppModelTest` against a stand-in that checks the signatures (`ControlService.kt`): check in, delete, share again; pause, block, note and their end, also when the record is deleted; a service that never answers. Found there: a check-in waiting its turn ran after
  "Remove Enablit's data" and would have made a new key and record.
- `CheckInsTest`: sharing again is one check-in, also when a regular one is due at that moment.
- `ScreensTest`: the new screens in light and dark; a question can be answered while a message shows.
- `files-everyday.spec.ts`: the drive has its own name, and nothing assumes that the cloud is a phone.
- **Tried for real** (macOS, practice, local Workers): one `macos` row with the right version and empty Android fields; delete left no row; share again brought it back; pause with a note, then block; the link closed during the pause;
  the console signed in to the computer and named the drive. The Mac's row was read in the database; the dashboard's Computers page was looked at with made-up computers (`dashboard-review.mjs`), not with this one.

## Limits

- A forgotten password on a computer can only be solved by removing Enablit's data and setting it up again; files stay. The phone can reset it. A reset for computers touches sign-in, so it is the owner's decision.
- Not tried: Windows, the live service, a pause ending on its own schedule in the running app (`AppModelTest` covers it with a set clock).
- The console's Settings page can't be reached from its menu. That was so before.
