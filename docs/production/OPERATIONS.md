# Running Enablit: alerts, backups and going back

Written 2026-12-23. Commands are run from the repository's main folder, by the owner, signed in to Cloudflare (`npx wrangler login`).

## After every deploy

```bash
npm --prefix backend run smoke:live
```

It reads the live relay, web console, control API and dashboard, signs in nowhere, and names what is wrong. A sleeping relay can take a minute.

## Releasing the backend, in this order

1. `npm --prefix backend run db:backup`
2. `npm --prefix backend run db:migrate:remote`
3. `npm --prefix backend run deploy:api`
4. `npm --prefix backend run deploy:admin`
5. Five minutes later: `npm --prefix backend run smoke:live`

Earlier than that, "scheduled jobs are running" fails, because they have not run yet. "Web console protections are on" fails until the relay change is on `main` and deployed.
Neither is a reason to go back.

The database goes first: new code reads new tables, and old code ignores them. The API goes before any app version that uses something new in it.
The relay deploys by itself when `main` changes.

**Every relay deploy takes all clouds offline for one to two minutes.** Render sends visitors to the new relay at once, but stops the old one, where the phones and computers are still
connected, only 60 to 90 seconds later (Render's documentation; what the owner saw on 2026-12-24 fits, but it is not measured on the free plan). Until then the new relay answers `404 NODE_NOT_FOUND`. Uploads that
start then wait in the browser and go on by themselves; other pages say the cloud can't be reached, and transfers already running stop. So merge when few people are busy.

## Going back

| What broke | How to go back | Know this |
|---|---|---|
| Relay or web console | Render → the service → **Deploys** → **Rollback** next to the last good one | It switches automatic deploys **off**; turn them on again in Settings after the fix. The free plan keeps about five builds, for 7 days. Otherwise revert the commit on `main`. |
| Dashboard or its jobs | `npx --prefix backend wrangler rollback -c backend/wrangler.admin.jsonc` | Code only. The database stays as it is. |
| Control API | `npx --prefix backend wrangler rollback -c backend/wrangler.api.jsonc` | Same. |
| Data in the database | Time Travel, below | Everything written after that moment is lost. |
| The Android app | Play Console → the release → **Halt rollout** | An installed app can't be taken back. Fix it and release a higher `versionCode`. Never raise the minimum version to one that people can't get. |

Migrations are never undone. Write them so that the version before still works: add tables and columns, don't rename or remove.

## Backups

```bash
npm --prefix backend run db:backup
```

It exports the live database (reading only), restores the copy into an empty database, compares tables, indexes and row counts, and fails loudly if anything is missing.
Copies are kept in `backend/backups/`, the newest 12. They hold push tokens, abuse reports and problem reports with notes and logs: git ignores the folder, and it must not be shared. Run it before
every migration and about once a week.

**Going back a few minutes or days** (Cloudflare keeps 7 days on the free plan, 30 on the paid one):

```bash
npx --prefix backend wrangler d1 time-travel info CONTROL_DB -c backend/wrangler.admin.jsonc --timestamp 2026-12-23T10:00:00Z
```
```bash
npx --prefix backend wrangler d1 time-travel restore CONTROL_DB -c backend/wrangler.admin.jsonc --timestamp 2026-12-23T10:00:00Z
```

**From a backup file**, when the database itself is gone: create a new one with `wrangler d1 create`, load the file with
`wrangler d1 execute <new name> --remote --file <backup.sql>`, put the new `database_id` in both `wrangler.*.jsonc` files, and deploy both Workers.

The phones' files are on the phones and drives. Enablit has no copy of them, so no backup here covers them.

## Alerts

Dashboard → **Phones** → **Send service alerts here** on your own phone. It needs your passkey. You get a notification, once per problem, when:

- the relay does not answer twice in a row (it is asked again 5 minutes after a failure), and when it is back;
- the control API does not answer twice in a row, and when it is back;
- a new abuse report comes in, someone reports a problem from the app, someone fails to sign in to the dashboard five times in an hour, or the backend runs into an error (at most every 6 hours each).

These alerts are sent by Cloudflare through Google, so they can't tell you that Cloudflare itself, or the job that sends them, has stopped. For that, point any free
outside monitor at `<control API address>/v1/health/jobs` every 5 minutes or more. It answers 503 when the job has not run for 20 minutes. Do not point one at the
relay: it would never sleep, and use up Render's free hours.

With the default setting the relay is asked every 30 minutes, so an outage is noticed after up to 35. Lower **Relay probe interval** in Remote config for faster notice.

## If a key leaks

Replace it at its provider first, then store the new one. Deleting it from the code is not enough. The dashboard's **Credentials** page lists each key, where it lives and when it was last changed.
`python3 scripts/check_secrets.py --history` looks through every version of every file (about a minute). GitHub runs the quick check on every pull request.

## Costs

- **Cloudflare** free plan: stops at its limits, doesn't bill.
- **Render** free plan: 750 hours a month for all free services together, then they pause until the next month. Files pass through the relay, and **with a payment method on
  file Render bills for traffic above what is included**; without one it pauses the services. What is included is on the billing page, under Included Usage.
- **Azure** TURN server: costs money, mostly for outgoing traffic. Set a budget: Azure Portal → **Cost Management** → **Budgets** → **Add**, with alerts at 50 %, 80 % and 100 %. A budget
  warns; it doesn't stop the server.
