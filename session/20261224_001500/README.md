# Session note, 2026-12-24: desktop DT5

Branch `feature/desktop-dt5`, from `main` `a4aab877`. Committed locally, not pushed, nothing deployed.

- What was built, tests, release order and limits: `docs/production/DESKTOP_DT5_NETWORK.md`. Evidence: `docs/production/PROGRESS.md`.
- To try it: `:desktop:practiceRelay`; in `backend/`, apply the migrations locally and run `wrangler dev -c wrangler.api.jsonc --port 8788`; then `ENABLIT_PRACTICE_CONTROL=http://127.0.0.1:8788 ./gradlew :desktop:run`.
- Without `ENABLIT_PRACTICE_CONTROL` an app started from source never checks in. Only addresses of this computer are accepted.
- GitHub still starts no jobs (payment or spending limit), so CI has not run.
