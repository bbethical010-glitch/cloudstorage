# Same Wi-Fi without internet, previews, covers (2026-12-28)

Branch `fix/wifi-offline-and-previews`, from `main` at `9b97ee601`. Owner report after trying Wi-Fi transfers.

| Report | Cause | Change |
|---|---|---|
| The computer is gone from the Wi-Fi once it stops trying for the internet | `AppModel.wakeUp` stopped the node after 90 s without the online service | It stays on after 15 s and keeps trying |
| Nothing says that it still works on the Wi-Fi | The words only knew "online" | Home on both, the start screen, system messages |
| Looking at a file is listed as a transfer | The host counted every whole-file answer, on both routes | `looking=true` from the phone app, the computer app and the web console |
| No covers in other devices' files | The list asked before the device had said that it makes any; the answer "none" was kept | `OtherCloud.picture` asks first; "none" is never kept |
| No covers in the computer's own files | It made none for PDFs and songs, and kept "none" after one failed try | `PdfCover`, `Media.cover`; "none" is never kept |

Not changed: a phone on battery may sleep and then can't be found, as before (`NodeWakePolicy`).

## Evidence

- Tests: node-core 118, phone app 672, computer 225 (3 skipped), relay 109, browser 453; none failed. Lint, `check:ui`, the word and token checks, `check:artifacts` pass.
- `OtherDevicesTest`: with a silent online service the cloud stays on after the old limit, another device finds it over the Wi-Fi door, signs in and lists its files.
- The real window, drawn against a running cloud with JPG, PNG, HEIC, MP4, PDF and MP3 files: covers in the list and as pictures, for this computer and for another device.
- Installed: the APK (SHA-256 `cf34d0bb…86df`) on the V2025, it starts; the Mac app on the owner's Mac, `--probe` passes. That app is this code in the
  runtime of GitHub's build `d607952e9` (no Temurin JDK here), signed ad hoc. The online service answered 503 at that time.

## Not known

- Why covers of ordinary photos and films were missing on the owner's Mac. They came in the tests before this change too. A kept "none" after one failed try is the likely cause, not a proven one.
- Two real devices on one Wi-Fi: Z1 to Z6 in the [ledger](../../docs/production/DEVICE_TEST_LEDGER.md). Windows was not built.

## For Google Play (owner's yes on 2026-12-29)

- Version code 23 was uploaded. Play asks what `FOREGROUND_SERVICE_DATA_SYNC` is for; only `P2PClientService` had it, and nothing opened that.
  Both are gone. `RemoteNodeClient` stays, unused, because tests check it. Version code 24, still 1.0.6.
