# New layout of the Android app, features 1 to 6 (built and tested on a Mac)

Branch `feat/phone-layout`, on top of `fix/file-picture-crash` (the separate picture-crash fix, to be merged first).

What it is and its limits: `docs/production/PHONE_LAYOUT.md`. Evidence: `docs/production/PROGRESS.md`. Phone checks: `docs/production/DEVICE_TEST_LEDGER.md`.

Found by tests on the last day, all fixed:
- The history missed what browsers open and every zip download. `getActorName()` also sets a header, which fails once the reply is sent (`setVaultRoleHeader` now stops then).
- A scan's temporary picture stayed on the phone after a failed save.
- Five icons were drawn wrongly (joined arc flags).

Next: the two pull requests and the phone checks. Then features 7 to 10; 7 and 8 need a yes first, because they change who may do what.
