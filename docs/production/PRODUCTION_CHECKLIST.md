# Production checklist (2026-12-23, branch `feat/production-checklist`)

The owner asked to go through a general launch checklist and build what the backend and the app need. How to use the new parts: [OPERATIONS.md](OPERATIONS.md).

## Built now

| Item | What changed |
|---|---|
| Rate limiting | Password guessing on a phone was limited by an address the caller could make up. The relay now sets that address itself. 10 tries a minute per address, 30 for the phone in all. |
| Security headers, HTTPS only, caching, 404 page | `RelayWebSafety.kt`. The console page may only run its own script, a phone's answer can never run as a page, assets are cached for a year, unknown addresses say so. |
| Authentication on every endpoint | Tests list every registered route of the dashboard, control API, relay and phone, and fail when one answers a stranger without being on the short list of open ones. |
| Alerts, error tracking | Notifications to the operator's own phone; a table of backend errors, shown on the dashboard. One failed job no longer stops the others. |
| Uptime | `GET /v1/health/jobs` for an outside monitor. |
| Backup, tested restore, rollback, smoke test | `db:backup`, `smoke:live`, `OPERATIONS.md`. |
| CI, dependency audit, secrets | `.github/workflows/backend.yml`: backend tests, a backup and restore, audit, and a search for keys in the repository. |
| Deleting data | App → More → Privacy → **Delete this phone's record**: signed with the phone's key, deletes what the check-ins stored and stops them. What stays: an active block, audit entries that name the phone, abuse reports, copies in backups (Time Travel 7 days, own files until replaced), and the relay's note of when a phone was last online, which it needs while the cloud is on. |
| Sending many notifications | Each scheduled run may make 50 requests on Cloudflare's free plan, and a push cost three. With about 15 phones offline at once the run would have been cut off and people told twice. A push now costs one, sending has its own schedule, and a test counts the requests. |
| Privacy policy and terms | Linked inside the app, as Google Play asks. |
| Error page | The console shows what happened and a button instead of a blank page. |
| Source code exposure | The relay no longer hands out the console's source map (2 MB, public, while the repository is private). |

Also fixed: searching the Phones page for a whole node ID failed.

## Was already there

Unit, regression, browser and emulator tests; tests on two real phones and on bad Wi-Fi; relay response times and wake-ups; phone counts without tracking; logs; rate limits on the dashboard
and API; password reset; HTTPS; loading and empty states; contrast and screen-reader checks; favicon; compressed assets.

## Doesn't apply

- **AI items** (evals, prompt injection, model fallback, token limits): Enablit uses no AI.
- **E-mail items** (SPF, DKIM, DMARC, verification): Enablit sends no e-mail and asks for no address.
- **Cookie consent:** the console uses no cookies; the dashboard's one cookie is the operator's own sign-in.
- **Separate staging:** the relay, API and dashboard all run locally, and a second live relay would share Render's free hours. Worth it once there are paying users.
- **Search engines:** for the website, not the console (which now asks not to be listed).

Also: one test failed now and then on GitHub's slower machines (`RelayControlRequestsTest`, a race in the test itself). It was reproduced and fixed.

## For the owner

1. Release the backend in the order in `OPERATIONS.md`, then choose your phone for the alerts.
2. Before the next app release, update the website's privacy page: what a phone sends, and that the app can delete it. The page still says "Draft for review" and lacks a
   contact, the publisher's name and the governing law. The older policy on GitHub Pages says that no identifiers are collected, which is no longer true.
3. Set a budget in Azure, and check on Render's billing page whether a card is on file: with one, traffic above the included amount is billed.
4. In Google Cloud, limit the Firebase key in `app/google-services.json` to the app's package and signing certificate. It is public by design, but has no need to work elsewhere.
5. Add an outside monitor (`OPERATIONS.md`, Alerts).
6. Later: an own domain; `sitemap.xml` and a preview picture on the website.

## Evidence

- On the code merged with `main` `bdbdf7cd`: backend 115 tests; app 529; relay 105; node-core 39; desktop 54; browser suite 400 of 400; both lints; typechecks; package audits; release build and `check:artifacts`.
- In Chrome, against a local relay with the built console and the real phone server code behind the real tunnel: sign-in, picture, video, PDF and text previews, file and folder downloads,
  a shared link opened and downloaded by a guest, and the 404 page. Nothing was blocked by the new page rules. Upload parts arrived; saving them was not covered (the stand-in drive can't).
- Backup: a local database with 3,009 rows was exported, restored and compared. Damaged copies (cut off, table missing, index missing) are refused. The live database: owner's step.

## DEFERRED_TESTS (needs a phone, and the backend released first)

2026-12-24, vivo I2221: deleting the record (against the API run on a Mac), the three links and the sign-in limit passed. Alerts and the live backend are still to do.

- More → Privacy: delete the record, see it gone on the dashboard, stay gone after restarting the cloud, turn check-ins on again. The three links open.
- Alerts: choose the phone, get one when the relay is down and one when it is back.
- Uploads through the live relay after it is deployed; a wrong password 11 times in a minute is refused, and the right one works a minute later.
