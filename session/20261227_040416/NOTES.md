# Opening screen, looking around, titles and names

Branch `feat/look-around-and-names`, from `main` at `f8f874dc5`. Owner request with six points, made directly without a mock-up.

| # | Asked | Done |
|---|---|---|
| 1 | Titles with a short description when inviting on the computer | Viewer, Contributor, Manager, the same as on the phone and in the browser, in "Invite someone", "What can X do?" and the list of people. A test holds the words against what the cloud allows. |
| 2 | A way past the computer's start screen | "Look around first"; "Open the app anyway" when something is wrong |
| 3 | The same opening on the phone | `OpeningScreenV2.kt`, with the same way past it |
| 4 | A connection stays with the own cloud off | On the computer, browsing, saving and sending go on. The phone could already. |
| 5 | An icon instead of the word Settings | Start screen of the computer, with its name when the pointer rests on it |
| 6 | Rename a device so that others see it | Phone: More, and Your other devices. Computer: More, and Settings. |

Added with them: "Show in Finder" for the drive while the cloud is off; a new name of another device arrives by itself; quitting asks when a copy from another device is running, also with the cloud off;
the web console shows the device's name; every button on the computer that is only a picture says what it does.

Not changed: roles and gates, manifest and permissions, live settings, version numbers.

## Known limits

- With this phone's own cloud off, Android may end the app in the background, and a copy from another device with it. Changing that needs another kind of foreground service, which is the owner's decision.
- A sign-in at another device lasts 24 hours, as before.

## Evidence

On a Mac, 2026-12-27, everything on the final code unless noted:

| Suite | Result |
|---|---|
| Phone app, unit tests | 618, 0 failed |
| Phone app, screens drawn | 144, 0 failed |
| Shared code (`node-core`) | 95, 0 failed |
| Relay | 105, 0 failed |
| Web page, browser tests | 444, 0 failed |
| Computer app | 205, 0 failed, 2 skipped. It contains the web page; that run had the page before its last change. GitHub's Mac and Windows checks run it with the final one |
| Debug and release builds, lint, artifact check, wording, secrets | passed |

Found by the tests and repaired on the way: a screen reader could find the opening screen under the first setup; with a fault showing, the opening screen could be without its button;
the console's Settings page can't be reached from anywhere, so the device's name went into the bar at the top and Transfers.

Not run: a phone, Windows with a person, two real devices (L1 to L6 in the [ledger](../../docs/production/DEVICE_TEST_LEDGER.md)).
