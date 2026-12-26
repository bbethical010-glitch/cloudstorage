# The phone app's layout (2026-12-24)

Owner request: a clear order on every screen, and useful features where sections only filled space. Drawn first, approved, then built. This page says what goes where, so nothing drifts back.

## Rules
- Each tab has one job. At most one red button on a screen. One notice at a time on Home, the most urgent.
- A list row says what it is and what is known about it. Settings and explanations live on their own page, one tap away.
- Nothing is claimed that isn't known: a drive without a readable size gets no "free" and no "plugged in".

| Tab | Its job | Holds |
|---|---|---|
| Home | Is my cloud on, is my drive fine, what is new | the weather card (tap = on/off), one notice, the drive with its room, Send your link, other devices with Connect to a device, four newest files, Get started in the first days |
| Files | Find and change files | All, Recent, Favorites, Bin; search over the whole drive; Add (Scan a page, New folder); another device's files |
| Activity | What happened | Moving now, Didn't finish, the history by day |
| Sharing | Who gets in | your link, People, Public folder, Invite |
| More | What is set once | other devices, Keep it running, password, appearance, privacy, help, report, Advanced (address, memory, speed) |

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
- A link to a single file is still made on the laptop.

## Next, one at a time
7. Share a file from the phone, see and stop links; 8. others send you files without seeing yours: both change who may do what, so ask first.
9. Add files from this phone, and photo backup. 10. A check before unplugging (never promise "eject").

## When the phone turns the cloud off

Mockup: [phone-turned-off.html](../design/redesign/v2/phone-turned-off.html), approved 2026-12-27. Some phones force-stop apps that run for long, also with Android's battery saving off for them. Nothing of the
app runs after that, so it can't restart or warn; it tells the person the next time they open it. The code is `StoppedByPhone.kt` and `BackgroundUseV2.kt`.

- **Who did it** comes from Android's record of the app's last stops (Android 11 and later). Only names that were seen doing it count, for now `com.vivo.abe`. "Force stop" by a person and an update give the same
  reason, so an unknown name says nothing. It counts only if the cloud was on. The first look after installing only sets a mark, so old stops are not brought up.
- **Home:** one card for each stop, kept until it is answered: "Stop this from happening", "Not now" or a report. "Your cloud is on again" is said only when it can be reached. If the person had said that the
  setting is made, the card says "again" and asks to check it.
- **Keep your cloud on:** the way through the phone's settings in their own words, read on the V2025. The page itself opens only for the phone's own apps, so Enablit opens the Battery page before it.
- **More, Keep it running** and the setup step have a line for it, only on vivo and iQOO. Enablit can't see the setting, so it says "You said it's set".
- **Another brand** needs both seen on a real phone first: the name in the record, and the words of its settings.
- **Web console:** the sign-in page says to open Enablit on the device when the cloud can't be reached.
