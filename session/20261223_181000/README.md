# Session note, 2026-12-23: every error can be reported

Branch `feat/report-problems`, from `main` `b1d504a6`. Nothing committed, pushed or deployed at the time of writing.

- The owner's rule, what a report holds, how to build an error, limits and phone tests: `docs/production/PROBLEM_REPORTS.md`. The rule is also in `CLAUDE.md` and `AGENTS.md`.
- Reports are anonymous and unsigned on purpose: the key, the clock or the account may be what is broken.
- Migration `0007_problem_reports.sql` goes to the live database before the Workers, and both before the app. `0006` may still be waiting too: see `docs/production/OPERATIONS.md`.
- The wording for the web console still says to copy the details, because the console has no reports. Changing it means rebuilding the embedded console.
- Not tested on a phone or against the live backend.
