# Session note, 2026-12-23: production checklist

Branch `feat/production-checklist`, from `main` `3423bdbe` (with PR #46). Not committed when written, nothing deployed.

- What was built, what doesn't apply, evidence and the owner's steps: `docs/production/PRODUCTION_CHECKLIST.md`. How to run it: `docs/production/OPERATIONS.md`.
- The embedded console (`index-*.js`, `index.html`) was rebuilt. The npm-packages branch did the same: whichever merges second runs `npm run build:embedded` again.
- Migration `0006_operations.sql` must reach the live database before the Workers are deployed; then control API, then dashboard.
- For the local browser trial a throwaway test ran the phone's server behind a local relay. It was removed; `NodeServerOnAComputerTest` has the pieces to rebuild it.
