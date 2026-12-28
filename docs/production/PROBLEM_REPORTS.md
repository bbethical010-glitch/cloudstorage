# Problem reports (2026-12-23, branch `feat/report-problems`)

**The rule (owner, core strategy): if any error occurs on any screen of the app, the person can report it there, and the report reaches our backend with the recent
log.** It holds for every new screen and every new error.

## Building an error

| The error is shown as | Use | How it can be reported |
|---|---|---|
| A card | `GErrorCard`, `ProblemCard` | Asks for `problem`. Leaving it out doesn't compile. |
| A message at the bottom | `GToast` with `GToastKind.Error` | Same. Errors stay for 20 seconds. |
| The weather on Home | `WeatherState.NoFolder`, `Needs` | Home adds the link below it. |
| A line in a form or dialog | `ProblemText` | Shows the link itself. |
| Something in `MainActivity` | `reportOperationFailure(...)` | Shows the card. |
| Anything else | `ReportProblemLink(problem)` next to it | |

- `AppProblem(title, code)`: the title is what the person reads. The code says which error it is, and the dashboard groups by it: same cause, same code. Never put a file, folder or
  person's name, a link or an ID in either.
- `problem = null` is only for tips and notices. `ErrorsCanBeReportedTest` lists the files that may do that.
- Android's own `Toast` can't be reported, so it only brings good news and hints. The same test holds the list.
- Catching a failure: log it with `DebugEventLogger.failure("WHERE", error)`. A failure that isn't logged can't be found in a report. It writes types and places in the code, never the message,
  because messages carry file names.

## What the person sees

"Report this problem" opens a sheet over the screen: an optional note, a tick box for the phone's maker and model (starts as set under More → Privacy), and one
sentence that technical details go along. Nothing is sent without a tap on "Send report". Afterwards they see a reference of 8 characters. After a crash the app asks once, at the next start. More → Report a problem
does the same for things that show no error: a few words and one button.

Since 2026-12-28 (owner request) the app shows no logs and has no buttons to save, copy or clear them: they are for us. **Every report still brings the recent log**, and
`ProblemReportsTest` checks that. Only a report that the service refused can be copied, as there is no other way to get it to us.

**More → Your reports** (`ReportHistory`, on the computer Report a problem → Your reports) lists what was reported from this device: the person's words, the day, the number, and whether it was sent, waits for
internet or was not sent. It is a private file on the device with the newest 100, without logs. Reports from before this version are not in it.

Without internet the report is kept in the app's own folder (at most 10, for 7 days) and sent later by itself.

## What is in it, and what isn't

- **In it:** title, code, screen, time, app version, Android version, the note, the recent log (up to 60 KB, newest kept), after a crash also the log from before it.
- **Not in it:** file and folder names, user names, passwords, links, the phone's code, any ID of the phone. The app strips them, and the backend strips codes and tokens again.
  A person can still type a name into the note.
- **Not linked to a phone.** Reports are not signed: the key, the clock or the account may be what is broken. So "Delete this phone's record" can't find reports; they go after 90 days.

## Backend

- `POST /v1/public/problem-reports` (open): 96 KB, 20 an hour per address (kept as a hash), 300 a day in all. Over a limit it answers 429 and the app tries later.
- Table `problem_reports` (migration `0007`), 90 days, the newest 2,000.
- Dashboard → **Problem reports**: one line per error with the number of reports, versions and screens; open one for notes and logs, copy it, or mark it fixed. A new report after that opens it again.
  "Find a report" takes the reference.
- The operator's service alerts include "People reported a problem", at most every 6 hours.

## Release

The backend goes first, in the order in [OPERATIONS.md](OPERATIONS.md). An app that is newer than the backend keeps its reports and sends them later. Before the app goes out, the website's
privacy page and Google Play's Data safety form have to say that people can send crash logs and diagnostics.

## Limits

- What happens every few seconds goes through `DebugEventLogger.logRun`, which keeps repeats in a row on one line. With `log`, the 5-second heartbeat filled the 200 lines in about 17 minutes (found on 2026-12-24).
- An app that closes before it can start its screen can't ask. Google Play's own crash list (Android vitals) covers that once the app is on Play.
- Crashes in native code and "app isn't responding" leave no record here.
- The web console has no such link yet; its errors still say to copy the details.

## DEFERRED_TESTS

Passed on the vivo I2221 on 2026-12-24 against the real API run on a Mac (details in [DEVICE_TEST_LEDGER.md](DEVICE_TEST_LEDGER.md)): Files, viewer, missing drive, rename, by hand, service unreachable with the app
closed, crash. Still to do:

- Against the live backend: one written by hand arrived on 2026-12-24 and is on the dashboard (`c835f32b`). An error's own report arrived the same day. Still to do: a crash.
- Errors on Sharing, Activity, People and in setup. Real flight mode.
- Pull a USB drive out while a folder is open, and report it: the log says what the drive answered.
- With TalkBack: the sheet, the tick box and the result are read out.

## On a computer (DT4; brought up to the phone's level on 2026-12-27)

The Mac and Windows app reports the same way (`desktop/.../app/Reports.kt`, [DT4 notes](DESKTOP_DT4_APP.md)): every error has the link, also above an open question; a report is written down first and
waits up to a week for internet, ten at most. Paths on a computer are taken out like the phone's.
The switch that adds the kind of computer starts off since 2026-12-28, as on the phone, and "Remove Enablit's data" deletes the reports that wait too ([UNDER_18](UNDER_18.md)).
A computer's report says `macos` or `windows` in `platform` ([DT5](DESKTOP_DT5_NETWORK.md)); the system's version is part of the device's name. Started from source, reports stay on the computer.

- **By hand, from anywhere:** "Report a problem" is always at the bottom left while the cloud is on, at the top right of the start screen, at the bottom left while setting up, and in More, Settings and
  the menu of the small cloud. A screen that says what is wrong has "Report this problem" instead. By hand it needs a few words.
- **Red text** (a wrong password, a name that is taken, a drive that can't be used) has the link too. `askProblem` and `setupProblem` are a `Wrong`, which can't be made without an `AppProblem`; only `Red` draws them.
- **The report being written** is a `ReportDraft`: the words, the switch and the number stay the same when it has to be tried again.
- **Another way to send it:** a report that the service refused can be copied. The technical log is not shown any more.
- **After a crash the app asks once, at the next start** (`LastCrash`): when the person sees the window and nothing else is going on; starting the cloud never waits for it. There are two proofs: a failure
  nothing caught, and the `hs_err_pid….log` that Java leaves when native code breaks the whole program. Of that file only its time and the name of the broken part are used. Ending without a goodbye is no
  proof: a power cut, logging out and an installer look the same. The log from then goes along: `last-run/log.txt` in the app's own folder, written at most every 5 seconds and only when there is something new. "Remove Enablit's data" deletes it.
- What nothing caught still gives a new window with the link at once, or "Report and quit" when no window can be drawn.
- `ErrorsCanBeReportedTest`, `ScreensTest` ("every screen has a way to report a problem"), `LastCrashTest`, `ReportsTest` and `AppModelTest` in `:desktop` check this.
- **Limits:** a crash before the app's own data is open, or a program ended from outside (Task Manager, Force Quit, out of memory), is not asked about. Native code that ends the program without Java noticing leaves no proof.
