# Session note, 2026-12-23: production checklist

Branch `feat/production-checklist`, merged with `main` `bdbdf7cd` (PRs #46, #47 and #48). Nothing deployed.

- What was built, what doesn't apply, evidence and the owner's steps: `docs/production/PRODUCTION_CHECKLIST.md`. How to run it: `docs/production/OPERATIONS.md`.
- After PRs #47 and #48, `index.html` on `main` named a stylesheet that had been deleted. The embedded console was rebuilt here, which fixes it.
- Migration `0006_operations.sql` must reach the live database before the Workers are deployed; then control API, then dashboard.
- For the local browser trial a throwaway test ran the phone's server behind a local relay. It was removed; `NodeServerOnAComputerTest` has the pieces to rebuild it.
