# People under 18

Branch `feature/under-18-setup` from `origin/main` `fff1cf2c1`, in its own worktree. How it works and its limits: [UNDER_18](../../docs/production/UNDER_18.md).

## Done

- Shared: `SetupAgreement` (who the cloud is for, the parent's agreement, a record that has to go).
- Phone: the question and the parent's part in setup and once after an update; no check-in, push token or phone model without an adult's answer; taking the agreement back; Firebase makes no token by itself; a question about notifications on Android 8 to 12; one line where guests are added.
- Computer: the same question, once also over an app that is set up; the check-ins' gate; taking the agreement back; the report's computer switch starts off; "Remove Enablit's data" deletes waiting reports; the Terms open.
- Web console: nothing changed. It has no place where an owner adds or invites anybody.

## Decided on the way

- After "Someone under 18" the button says "Go on with a parent or guardian", not that they agree to the Terms: the parent does that on the next page.
- An old record is deleted as soon as "Someone under 18" is chosen, before a parent comes.
- "It may have a record" is noted before a check-in goes out, so one whose answer was lost is deleted too.
- A withdrawn cloud stays off after "Someone under 18" until a parent agrees, not only until somebody answers.

## Checks

On a Mac, 2026-12-28, on the final code:

| Suite | Result |
|---|---|
| Phone app, unit tests | 649, 0 failed |
| Phone app, screens (`-PgraphiteShots`; the gate leaves them out, also `AgeQuestionInTheAppTest`) | 166, 0 failed |
| node-core / relay | 102 / 105, 0 failed |
| Computer app | 214, 2 skipped, 0 failed |
| Browser | 444 passed; `ui/` was not changed |
| `check:install`, `check:ui`, debug and release APK, bundle, both lints, `check:artifacts`, `tokens:check`, `check_secrets.py` | passed |

- One run of the computer's `files are found, sorted, moved, chosen and looked at` failed while the disk had about 700 MB left. It passed in both full runs after that. The cause was not looked into further.
- A review found that a failed deletion wrote places in the code to the log that only a child's cloud goes through. Fixed, with a test on each platform that compares it with an adult's.

Not run: a phone, Windows, Firebase, the live service. See U1 to U9 in the [ledger](../../docs/production/DEVICE_TEST_LEDGER.md).
