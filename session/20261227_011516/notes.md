# Reporting problems in the computer app

Owner, 2026-12-27: "also add proper report problem options in the PC version so that they can also report problems the way android devices can". Branch `feat/computer-reports`, on top of `fix/newest-first-name` (PR 87).

## What was there, and what was missing
- 1.0.7 already had the link on errors, More → Help → "Report a problem", and the menu of the small cloud. Hard to find, and nothing on the start screen or while setting up.
- **Faults:** "See what's sent" and "Back" threw away what was typed and switched "Say which kind of computer this is" on again. The number shown there was not the number of the report that was sent.
- Missing next to the phone: the question after a crash, saving the log as a file, clearing it, copying a report that couldn't be sent, and the link at red text in a form.

## What changed
See [PROBLEM_REPORTS](../../docs/production/PROBLEM_REPORTS.md), "On a computer". No change to the service or to what a report contains, and none to reporting on the phone.

## Evidence (this Mac)
- Every test of the computer app passes, among them:
  - `ScreensTest`: a report typed, looked at and sent by clicks keeps its words, switch and number; every screen without a question has a way to report; all new screens drawn in light and dark and looked at.
  - `LastCrashTest`: a real Java program is broken with a signal, and the next start finds the file Java left. Tried by hand too: a program started in `/`, as the Mac starts apps, leaves the file in the temporary folder, where the app looks.
  - `AppModelTest`: with the window hidden the cloud starts and the question waits; it comes once; the log from before goes into the report.
  - `ErrorsCanBeReportedTest`: red text is drawn in one place only, with the link.

## Found on the way: a direct link that was never made
- GitHub's Mac check failed twice in `DirectWayTest` ("a link that breaks costs no byte"). Looking for the reason led to a fault: the online service's first word could arrive before
  `DirectDevice` had kept the connection it came on; the offer was then sent nowhere, and nobody noticed until the time was up. On a busy device a large file then "needs a direct connection", or the online service carries what should go straight.
- Proof: a new test holds the app up for half a second at that point. Without the fix no link is made, with it at once. The change is in node-core, so the phone app gets it with its next version.
- Not proven: that this is what failed on GitHub. Its log says nothing about links. The first failure (22 s) fits one link that hung; the second (73 s, and the online service carried too much) needs more than that. `DirectWayTest` now prints the log when it fails.
- GitHub's Windows check failed once because `AppModelTest` looked into an added folder before its file had arrived. Only the test was wrong.

## Not run
- The installed app against the live service, Windows with a person: W1 to W3 in the [ledger](../../docs/production/DEVICE_TEST_LEDGER.md).
