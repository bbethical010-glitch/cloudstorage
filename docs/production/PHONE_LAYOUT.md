# The phone app's layout (2026-12-24)

Owner request: a clear order on every screen, and useful features where sections only filled space. Drawn first, approved, then built. This page says what goes where, so nothing drifts back.

## Rules
- Each tab has one job. At most one red button on a screen. One notice at a time on Home, the most urgent.
- A list row says what it is and what is known about it. Settings and explanations live on their own page, one tap away.
- Nothing is claimed that isn't known: a drive without a readable size gets no "free" and no "plugged in".

The tabs from left to right, since 2026-12-28 (owner): **Activity, Files, Home, Sharing, More**. The app opens on Home, in the middle.

| Tab | Its job | Holds |
|---|---|---|
| Home | Is my cloud on, is my drive fine, what is new | the weather card (tap = on/off), one notice, the drive with its room, Send your link, other devices with Connect to a device, four newest files, Get started in the first days |
| Files | Find and change files | All, Recent, Favorites, Bin; search over the whole drive; Add (Scan a page, New folder); another device's files |
| Activity | What happened | Moving now, Didn't finish, the history by day |
| Sharing | Who gets in | Share a file, Invite someone, Same Wi-Fi; your link, links to files with Stop, People, Public folder. While nobody is there yet: "Which one do I need?" |
| More | What is set once | other devices, Keep it running, password, privacy, help, report, your reports, Advanced (address, memory, speed) |

## How it works
- **`PhoneLibrary`** gives the screens Recent, search, Favorites, the Bin and the drive's name and room. It works with the cloud off. It uses the same index (`SearchIndexManager.shared`), favorites and Bin as the browsers, as the owner.
- **Changes from outside a folder** (`renameAnywhere` and its sisters in `NativeFilesController`) ask the drive about the item again first. A change shows at once through `SearchIndexManager.changed`; a favorite follows its file.
- **The history** is `AuditLogger` with `FileAuditJournal`: the newest 1,000 events in a private file of the phone. It names files and people, so it is never part of a report. "Opened" means looked at or saved: a browser asks the same way for both.
  Changes made in the app itself are in it too, and so in the owner's `/api/audit` answer, which grew by moves, restores and downloads.
- Files saved from or sent to another device join the history from the transfer list, not from `AuditLogger`.

- **After a start** the lists show what was on the drive when it was last read (`SavedIndex`, a private file), while it is read again. The list
  is only used for the same folder, and only once the drive has answered. Anyone who wants to be current still waits for the new reading.
- **"Didn't finish"** shows three entries and "Show all", so the history stays in sight.

## Limits
- Recent, Favorites, Bin and search over the whole drive are for this phone's drive, not for another device.
- The history keeps the newest 1,000 events. A folder of 3,000 files is 3,000 events, so it pushes out what is older and reads "1000 files".
- A scanned page is a picture, not a PDF.
- The phone makes links to single files for reading. Links to folders, with a password or for adding files are made on a computer.

## Next, one at a time
7. Done on 2026-12-28, see below. 8. Others send you files without seeing yours: both change who may do what, so ask first.
9. Add files from this phone, and photo backup. 10. A check before unplugging (never promise "eject").

## Sharing, light and dark, password (2026-12-28, branch `feature/same-wifi-and-tabs`)

Owner request, eight points; [mockup](../design/redesign/v2/same-wifi-sharing.html) approved the same day.

- **Links to single files** (`FileLinks`): "Share a file" on Sharing, or "Share a link" in a file's menu. One hour, one day or seven days. The app
  asks its own cloud at `/api/shares` with an owner's session that is only in memory, so one set of rules and one list serve the phone and the browsers. Links work while the cloud is on.
- **Same Wi-Fi:** [SAME_WIFI](SAME_WIFI.md).
- **Light and dark** is the moon or sun in the first line of every tab (`LightDarkButton`); the Appearance page is gone. A tap that ends up like
  the phone's own look follows the phone again (`otherLook`). On the computer it is in the sidebar beside "Enablit".
- **You and your password** (`PasswordPage`, `PasswordChange`, `OwnerPassword`): change it with the old one, or unlock the phone with its fingerprint, face or PIN and
  set a new one. Android's own screen asks; the app only hears yes or no, and forgets it when the page or the app is left. The cloud is off for a moment and comes back. Files, people and the
  link stay. Everyone signs in again and links to single files end, because the owner's generation changes. The public folder is switched off, and the page says so.
  "Start over" is the old reset: a new name and password, and nobody else.
- A phone without a screen lock asks nothing: whoever holds it can start over anyway.

## When the phone turns the cloud off

Mockup: [phone-turned-off.html](../design/redesign/v2/phone-turned-off.html), approved 2026-12-27. Some phones force-stop apps that run for long, also with Android's battery saving off for them. Nothing of the
app runs after that, so it can't restart or warn; it tells the person the next time they open it. The code is `StoppedByPhone.kt` and `BackgroundUseV2.kt`.

- **Who did it** comes from Android's record of the app's last stops (Android 11 and later). Only names that were seen doing it count, for now `com.vivo.abe`. "Force stop" by a person and an update give the same
  reason, so an unknown name says nothing. It counts only if the cloud was on. The first look begins at the time of the last install or update, so older stops are not brought up, but one between the update and the first look at Home is.
- **Home:** one card for each stop, kept until it is answered: "Stop this from happening", "Not now" or a report. "Your cloud is on again" is said only when it can be reached. If the person had said that the
  setting is made, the card says "again" and asks to check it.
- **Keep your cloud on:** the way through the phone's settings in their own words, read on the V2025. The page itself opens only for the phone's own apps, so Enablit opens the Battery page before it.
- **More, Keep it running** and the setup step have a line for it, only on vivo and iQOO. Enablit can't see the setting, so it says "You said it's set".
- **Another brand** needs both seen on a real phone first: the name in the record, and the words of its settings.
- **Web console:** the sign-in page says to open Enablit on the device when the cloud can't be reached.

## The opening screen (2026-12-27, branch `feat/look-around-and-names`)

Owner request: like the computer app, the phone app opens with one thing to do while the cloud is off, and the tabs come into the picture with the cloud.

- `ui_v2/screens/OpeningScreenV2.kt`: the weather, one sentence, "Turn on my cloud" and the drive on its cable (`components/DriveOnGround.kt`, one drawing for both apps). `rememberOpening` decides when it is up.
- **Past it:** "Look around first" (or "Open the app anyway" when something is wrong). That lasts until the cloud was on again; then turning it off brings the screen back. Turning on from inside stays on the page.
- **Not in the way:** another device's files, signing in there, a scanned code, a file being looked at, and any page but Home. A cloud that stops while one of those is open changes nothing on the screen. Setup lies over it.
- **The start-up screen before it** (the word "enablit"): 1.5 s to be written, 0.7 s whole, then the word goes and the page comes after it. The computer app has the same. The way in waits for it.
- **The button** is red from its first frame, also while the cloud is still stopping. A tap then counts, and the cloud turns on as soon as it can.
- **The way in:** "Your cloud is on!" for 0.9 s, then the weather flies to its card, the page appears from the top down and the tabs follow one by one (1.5 s). With "Remove animations" the change is instant.
- A missing drive and a failed start show there too, with what to do and "Report this problem". The one notice of Home (an update, a cloud that the phone turned off) shows there as well, but nothing new comes in while the cloud turns on: Home says it a moment later.
- **A cloud that comes back by itself** when the app is opened shows "Waking up…" at once, before the service reports.
