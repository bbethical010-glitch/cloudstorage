# Production plan: 7 Dec 2026 – 8 Jan 2027

Goal: a signed Play release in production within a month. The step table in
[PRODUCTION_REPAIR_PLAN](../PRODUCTION_REPAIR_PLAN.md) stays authoritative. This file orders the
work against the calendar.

## The calendar constraint

A personal Play developer account must run a **closed test with at least 20 testers for 14
consecutive days** before it can apply for production (S21 is BLOCKED on this). To be live by early
January, the closed test has to **start by 18 Dec**. Everything that the closed-test build needs
(signed AAB, privacy/support pages on a live HTTPS domain, store listing, Data safety form) is
therefore on the Week 2 critical path.

## Top risks

| # | Risk | Why it matters | Plan |
|---|---|---|---|
| R1 | `dataSync` foreground service limit | targetSdk 35: on Android 15+ `dataSync` services are stopped after 6 h per 24 h (`onTimeout` → node stops). An always-on home node cannot run on that type. | **Decided 2026-12-07: `specialUse`** for `ServerService` (owner approved). Manifest and declaration text are done. Still to do: an on-device check, and the Play Console declaration with a video. |
| R2 | OEM background freezing | Proven on vivo: without the battery-optimization exemption the node is frozen and the tunnel drops. | Done: wake lock and in-app exemption prompt (S08). Still to do: a real unplugged run, a second OEM, and setup-flow guidance. |
| R3 | Render free plan | Cold starts of 10–30 s, and relay state is lost on restart (`RELAY_DATA_DIR=/tmp`). | Week 3: decide the paid plan and persistent disk, or accept and document it (owner decision, S18). |
| R4 | Play account and domain | Closed test, App Links and the privacy URL need a live account and HTTPS domain. | Owner action by 14 Dec. |
| R5 | Device-deferred acceptance | S02–S25 are DEFERRED_TESTS, mostly for lack of a device. | A device is now available over adb: run the deferred ledger checks in Weeks 1–2. |

## Week 1 (7–11 Dec): close S08

- **Day 1: DONE.** Reset root-caused on device (screen-off freeze, no wake lock).
- **Day 2: DONE.**
  - Wake lock and exemption prompt.
  - Typed error screens.
  - Chunk size back to the device-verified 5 MiB.
  - Tests: relay test at 50 MiB, app reassembly test.
  - Full gates run.
- **Day 3:**
  - The `admin` prefill check (S03 regression).
  - R1: foreground-service decision.
- **Day 4:**
  - Clean full gate (`npm test`).
  - Render deploy so the live console serves the current bundle (owner approval).
  - Live-build provenance check.
- **Day 5:**
  - Run the S08 device checklist on the vivo over adb.
  - Close S08 if every criterion has evidence.

## Week 2 (14–18 Dec): device acceptance and closed-test build

- Run the deferred device checks for S02–S07 and S09 on the vivo, logging evidence in the ledger.
- S10: lifecycle on Android 15/16 (boot, FGS type, Doze, process death), using the R1 decision.
- S20: signed release AAB (owner keystore; never created or printed by the agent), 16 KB alignment, permissions inventory.
- S21: publish the privacy/support/deletion pages, then the store listing and Data safety form.
- **18 Dec: upload to the Play closed-testing track with 20 testers** (owner action in Play Console).

## Week 3 (21–25 Dec): features and operations during the closed test

- S11–S13: native files, node/transfer state, invitations, links and scanner flows, verified on device.
- S14–S16: vault, profiles, sync. Scope cuts must be explicit owner decisions; nothing is dropped silently.
- S18: relay operations (R3), capacity limits, monitoring.
- S19: CI parity with the local gates.
- Fix whatever testers report, then ship it to the closed track.

## Week 4 (28 Dec – 1 Jan): polish and final gate

- S22: device, browser, network and accessibility matrix on at least two OEMs.
- S23–S24: visual polish, docs and screenshots taken from the real product.
- S25: revalidate the exact release artifact. Write the incident and rollback runbook.

## Week 5 (4–8 Jan): production

- The 14-day closed test completes about 1 Jan. Apply for production access, then a staged rollout.

## Owner decisions needed now

1. R1: the foreground-service type for the always-on node.
2. R4: Play Console account, a domain for the privacy/App Links pages, and the 20 closed testers.
3. R3: Render plan.
4. Whether to merge `s08-relay-upload-reset` into `main`.
