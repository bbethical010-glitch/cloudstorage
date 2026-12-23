# Agent Entry Point — Production Repair Workflow

## Required reading before work

1. [`docs/PRODUCTION_REPAIR_PLAN.md`](docs/PRODUCTION_REPAIR_PLAN.md) — authoritative issue categories, ordered steps, acceptance criteria and completion rules.
2. [`docs/production/PROGRESS.md`](docs/production/PROGRESS.md) — current step, detailed checklist, evidence, decisions, blockers and session pointer.
3. The session `handoff.md`, `session_state.md` and recent `timeline.md` linked from PROGRESS.
4. [`CODEBASE_REPORT.md`](CODEBASE_REPORT.md) for the original architecture/evidence when needed. Verify relevant claims against current source.

Then inspect `git status --short --branch`, the current diff and relevant source/tests. Preserve existing user/agent work. This repository may intentionally contain uncommitted handoff changes.

## User's standing direction

- Core strategy (2026-12-23): any error on any screen of the app can be reported from that screen, and the report reaches the backend with the recent log. See [`docs/production/PROBLEM_REPORTS.md`](docs/production/PROBLEM_REPORTS.md).
- The one-month deadline is withdrawn. Work is for production readiness.
- Fix categories in order: **critical security/data/core failures → production functionality/reliability → ornamental polish**.
- Follow the master execution table in order. Work on one step at a time.
- A step is DONE only when **all its acceptance criteria and universal completion gates have passed with recorded evidence**. Never claim completion on intent, partial implementation, build success alone, fake/mirrored tests, or an unexecuted manual check.
- User exception (2026-10-05): device-unavailable tests go in [`docs/production/DEVICE_TEST_LEDGER.md`](docs/production/DEVICE_TEST_LEDGER.md) with failure and exact completion steps. Use DEFERRED_TESTS, not DONE, and continue authorized subsequent implementation (S03 authorized on 2026-10-05; S04 explicitly authorized on 2026-10-07 after S03's local implementation checkpoint). Other code/test/access/product blockers remain BLOCKED. All deferred verification must pass before production approval.
- Keep checkboxes and statuses current. Reopen a completed step if its guarantee regresses; preserve previous evidence and revalidate affected later work.
- Stubs, fabricated UI states, suppressed failures and silent scope cuts are not production fixes. Containment is tracked separately from full implementation. Ask for a user scope decision before permanently decommissioning a feature.

## Handoff protocol

- Master plan table owns step status; PROGRESS owns current subtasks/evidence. Session notes record history. Keep them consistent.
- Before edits, claim the active step and record the session/agent in PROGRESS. At most one ACTIVE/BLOCKED implementation step is allowed; earlier DEFERRED_TESTS rows retain open evidence and may be bypassed only under the user exception above.
- Use `session/<YYYYMMDD_HHMMSS>/` with local machine time. Reuse the current session within the same conversation. For a fresh session, create state/timeline/files/handoff records and update the PROGRESS session pointer without losing the old history.
- Checkpoint before long commands, after meaningful edits/checks, at least every 30 minutes, and before ending/yielding. Record the exact next file/command/test and every remaining blocker.
- Keep durable regression tests in the repository. Temporary audit scripts/logs are optional context and cannot be the sole proof for a completed fix.
- Completion evidence must identify commands, results, tested code state, environments, and any required device/browser behavior. Do not store secrets, user files or raw authentication payloads in handoffs.
- A paused handoff may leave the next step PENDING. Do not label it ACTIVE until investigation or implementation actually begins.
- Do not commit, push, publish or operate live infrastructure unless the user's task authorizes that action.

## Repository orientation

- Canonical Android host: `app/` (Kotlin/Compose, embedded Ktor, SAF).
- Public gateway: `relay/` (Ktor/Netty); browser UI: `ui/` (React/Vite).
- `android/` is a separate Capacitor shell, not the canonical root Gradle `:app` target. Other platform/design/generated directories require investigation before modification/removal.
- Root Gradle includes `:app`, `:relay`, `:node-core` (pure-JVM node code shared with the coming desktop app) and the `:desktop` spike.
- Original baseline command: `./gradlew :app:testDebugUnitTest :app:lintRelease :app:bundleRelease :relay:build --console=plain`.
- Frontend baseline: run `npm run build` in `ui/`; this does not typecheck. Use current commands added by subsequent steps as documented.
- The original build passed but the AAB was unsigned and relay tests were absent. These are historical facts, not a production approval.

## Instruction precedence inside this repository

The current user direction and master production plan supersede the archived [`docs/PLAY_STORE_LAUNCH_PLAN.md`](docs/PLAY_STORE_LAUNCH_PLAN.md). README/product/design documents may describe older implementations; source and verified current evidence decide behavior. No deadline or old proposed feature deferral overrides the sequential completion rule.
