# Connecting on Home, and previews (owner, after trying 1.0.7)

Branch `feat/connect-and-previews`. Computer app 1.0.8, phone app 1.0.6 (23). Nothing published; merging puts the web console online.

## What was wrong
- **Connecting:** "Connect" was only in Files and More. The phone's "Invite someone" sent a link that asks for the owner's own name and password, so nobody else could use it. On the computer, link, name and password had to be typed one by one.
- **HEIC in the console:** Chrome, Edge and Firefox can't show HEIC, and the page offered it to them as it was. Safari can.
- **Computer app:** the window showed photos, PDFs and texts only.

## What changed
- Home, "Connect to a device", on both apps; one pasted message; the password is told separately. [OTHER_DEVICES](../../docs/production/OTHER_DEVICES.md).
- Console: a HEIC photo the browser can't show is turned into a JPEG in the browser (libheif as plain JavaScript in a worker, loaded only then). The relay's rules for the page are unchanged: no WebAssembly, no eval. 12 megapixels take about 0.6 s on this Mac. When that fails, the device's own small picture shows.
- Computer: HEIC, videos, songs, the words of Office files. [DESKTOP_FILES](../../docs/production/DESKTOP_FILES.md).
- FFmpeg (LGPL build from bytedeco): 6.1.1 on the Mac because newer builds need macOS 13 or 15 and Enablit promises 11; 8.1.2 on Windows. Texts of the licences are in the app.

## Evidence (this Mac)
- On `main` after PR 85, with the fix below: node-core 89, phone 615 (5 skipped), relay 105, all passed. The computer and browser tests of PR 85: 191 (2 skipped) and 444, before `main` was merged in; run again on GitHub.
- `heic-preview.spec.ts`: the shipped console under the relay's real rules, an iPhone-like photo, a turned one with a name that says JPG, and one that can't be read.
- `OtherDevicesTest`: an invitation pasted on Home, the real relay program and a second computer's cloud; a Viewer may look and not change.
- `InvitationTest`: every link form, WhatsApp and quoted text, everything in one line.
- `ScreensTest` draws a playing film; it fails when no picture comes.

- Live after the merge (PR 85, merged by the owner): both console files are the same as in the repository, the page's security rules are unchanged, and the live worker turned a sideways HEIC photo into an upright one in Chrome.

## Found on the way: "Newest first" could fail
- `ListOrder` had a property named `entries`, which every Kotlin enum has by itself too. Compiled all at once, the property wins; when only `NodeFileRoutes.kt` was compiled again, the other one did, and `/api/files?sort=newest` and `largest` answered 500.
- GitHub compiles everything at once, so no published app has it. It showed here after merging `main`. Renamed to `listed` on branch `fix/newest-first-name`.

## Not run
- The phone app on a phone, Windows with a person, two people with two devices, real iPhone photos: V1 to V6 in the [ledger](../../docs/production/DEVICE_TEST_LEDGER.md).
