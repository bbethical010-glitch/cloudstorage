# What trying the app on the V2025 showed

Branch `fix/phone-test-1227`, from `main` at `99b9a79ad`. The owner asked for a test on the phone, then for the fixes, then made two remarks of their own.

| Found | Now |
|---|---|
| "Your cloud is resting" while the app was turning it on by itself | "Waking up…" at once |
| A stop by the phone between an update and the first look at Home was not told | Told: the first look starts at the time of the update |
| A card flashed up while the cloud turned on | The opening screen shows it only once the cloud was seen resting |
| A strip in another colour behind the clock (below Android 15) | It has the colour of the screen and comes with it |
| Owner: the start-up animation is too fast to notice | 1.5 s to be written, 0.7 s whole, then the word goes and the page comes after it. Shared with the computer app |
| Owner: "Turn on my cloud" has no colour at first | It was switched off while the cloud was still stopping. Red from its first frame; a tap then counts |
| A late tap on the opening screen opened something on Home, which was still coming | Home takes taps once it can be seen |
| Computer app, found by a full test run: a file that goes away between two looks at it was an error | It is "not there" (`DriveStorage.locate`) |

Not changed: roles and gates, manifest and permissions, live settings, version numbers.

## Evidence

On a Mac, 2026-12-27:

| Suite | Result |
|---|---|
| Phone app, unit tests | 632, 0 failed |
| Phone app, screens | 163, 0 failed |
| node-core / relay | 95 / 105, 0 failed |
| Browser | 444 passed |
| Computer app | 206, 2 skipped, 0 failed |
| Builds, lint, artifact check, wording, secrets | passed |

After the phone, web and relay suites, only the computer app's `DriveStorage.kt` and its tests changed; the computer's suite ran again after that.
Each fix has a test. The ones for the flashing card, the late tap and the vanishing file were seen to fail without their fix.

On the V2025 (Android 13): see "Results on the V2025, 2026-12-27" in the [ledger](../../docs/production/DEVICE_TEST_LEDGER.md).

Not run: a real stop by vivo, Windows with a person, Android 15 or later on a phone.

## After the PR was opened

GitHub's Windows check failed on the first try, for two reasons, neither of them in the app:

- `aFileThatGoesAwayWhileItIsLookedAtIsNotThere` tests a second look that is only taken off Windows. There, a file being deleted answers "access denied". It is skipped on Windows now.
- The tests were ended after 32 minutes as if they hung. They were only slow: they take about 29 minutes there. They now have 45, and the whole job 60.
