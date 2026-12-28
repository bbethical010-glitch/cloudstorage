# Same Wi-Fi, Sharing, tabs, password and reports

Branch `feature/same-wifi-and-tabs`, on top of `feature/under-18-setup` (`6b06bdbdf`, since merged into `main` as `481d3a39b`). Owner request, eight points; the mockup
(`docs/design/redesign/v2/same-wifi-sharing.html`) and four decisions approved the same day: build all screens as drawn; same Wi-Fi off at first; the phone may
make links to single files; unlocking the phone is enough to set a new password.

| Point | Where |
|---|---|
| 1. Same Wi-Fi, phone and computers | [SAME_WIFI](../../docs/production/SAME_WIFI.md) |
| 2. Sharing has more in it | three ways to share, links with Stop, "Which one do I need?" while nobody is there |
| 3. Tabs | Activity, Files, Home, Sharing, More (phone) |
| 4. Light and dark on every tab | the phone's five tabs; the computer's sidebar |
| 5. Reports without logs on screen | the log still goes along, `ProblemReportsTest` and `ReportsTest` check it |
| 6. "Looking…" that never ended | ends after 8 seconds with "Couldn't check", on both |
| 7. Your reports | on both, from this version on |
| 8. Password page | phone; on the computer the dialogs got the strength bars and say what stops working |

## Added on the way (owner, the same afternoon): the drive isn't tied to home

"Our main focus is that the drive can be connected anywhere, wherever you have the device with you." The setup on the phone and the computer says so now, with what it takes (plugged in,
Enablit on, internet). "Home Wi-Fi only" is "This Wi-Fi only" on the phone and in the web console. The website's part is on `feature/website-phone` (`092da64b3`), not live.

## Found red on `main` after the under-18 merge, fixed here

- Three tests look for the Terms' version, `2026-12-28`, in reports and logs. On that very day every time has it. They leave times out now.
- `UsersInstrumentedTest` on a small screen: "Add someone" had grown by the sentence about under-18s, and its Save button was out of reach. `GDialog` scrolls now and its buttons stay in sight, for
  every window of that kind (`SmallScreenDialogTest`, seen failing without the change).
- Windows, `OtherDevicesTest`: it read a file while the app was still writing it. It tries again now.

## Decided on the way

- The Wi-Fi is one more way to a device that is known already, not a second entry for it.
- A new password for the owner ends links to single files, as it always did. The page says so before.
- The phone's cloud has to stop while the password changes. The first version left it off, because stopping it also clears the note that it should run; found by reading, fixed, `PasswordChangeTest`.
- "Copy report" stays only for a report that the service refused.

## Checks

On a Mac, 2026-12-28, on the final code:

| Suite | Result |
|---|---|
| Phone app, unit tests / screens (`-PgraphiteShots`) | 660 / 193, 0 failed |
| node-core / relay | 114 / 105, 0 failed |
| Computer app | 219, 3 skipped, 0 failed; `ComputerRadioTest` also on a real network |
| Browser | 444 passed |
| `check:ui`, debug and release APK, bundle, both lints, `check:artifacts`, `check_secrets.py` | passed |

Not run here: `UsersInstrumentedTest`, the test that was red on GitHub. This Mac has no emulator image; a pull request runs it.

Not run: two real devices on one Wi-Fi, a phone, Windows with a person, the live service. X1 to X9 in the [ledger](../../docs/production/DEVICE_TEST_LEDGER.md).
