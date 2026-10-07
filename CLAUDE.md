# Production work: required entry point

Read [AGENTS.md](AGENTS.md), [docs/PRODUCTION_REPAIR_PLAN.md](docs/PRODUCTION_REPAIR_PLAN.md), and [docs/production/PROGRESS.md](docs/production/PROGRESS.md) before making changes. Follow the linked session handoff. The one-month target is withdrawn; complete and verify the current step before starting another. Update the tracker and handoff after meaningful work.

## Known Limitations (audit baseline; reverify after repairs)

- Relay fallback contains both streaming and Base64-buffered paths. Streaming has known ordering/memory defects; no blanket 50 MB enforcement was established by the audit. See the production register.
- Filenames with spaces sanitized to underscores
- Render cold starts: 10-30s delay after idle sleep
- WebRTC/TURN transport code exists, but the audited current console does not initialize its WebRTC hook. Managed TURN configuration and end-to-end behavior remain production repair items.
