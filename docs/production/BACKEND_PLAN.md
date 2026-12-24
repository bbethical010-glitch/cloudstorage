# Control backend on Cloudflare: stack, integrations and obligations

Updated: 2026-12-10. Status: proposal approved in direction by the owner (Cloudflare Workers + D1 instead
of Azure). Not legal advice — have a lawyer review §6 before launch. Check Cloudflare's current limits and
prices before building; the figures below are the free/paid tiers as known when this was written.

## 1. What the backend is (and is not)

Today there is no central place to see or control the product: each phone is its own server, and the
Render relay only forwards traffic. The backend adds a **control plane** next to the relay (the data
plane):

- **It handles:** app/node registration, health and version monitoring, push notifications (FCM), remote
  configuration and kill switches, crash/exit reports (opt-in), abuse reports and blocking, an admin
  dashboard, and the download website and desktop update feeds.
- **It never handles:** file contents, file names, folder listings, passwords, vault keys or session
  tokens. Files keep flowing phone ↔ browser through the Render relay or WebRTC/TURN. **No file transfer
  is routed through Cloudflare.**

Budget split: Cloudflare (free tier, later the $5/month Workers Paid plan) for the control plane; the
Azure credits for TURN, whose outbound bandwidth is the real cost; Render free for the relay.

## 2. Stack

| Part | Choice | Notes |
|---|---|---|
| API | **Cloudflare Workers**, TypeScript, **Hono** router | No servers or cold starts; same language as the web console |
| Database | **D1** (SQLite), schema migrations with `wrangler d1 migrations` | One writer per database and per-database size caps: fine for a registry and events. Choose the EU jurisdiction if most users are in the EU |
| Scheduled jobs | **Cron Triggers** | Retention cleanup, stale-node detection, daily stats |
| Background work | **Queues** (Workers Paid) once needed | Fan-out of push notifications, report processing |
| Admin dashboard | **React + Vite on Cloudflare Pages**, protected by **Cloudflare Access** | Admin sign-in without our own passwords (free up to 50 users) |
| Website and downloads | **Pages** for the site; **R2** for installers and update manifests | R2 has no egress fees, so large installer downloads don't cost bandwidth |
| Secrets | **Worker secrets** (`wrangler secret put`) | FCM service-account key, relay↔backend shared secret; never in the repo |
| Push | **FCM HTTP v1** called with `fetch` | The Firebase Admin SDK doesn't run on Workers; the Worker signs the Google OAuth token (RS256) itself with Web Crypto, caching it ~50 minutes |
| Monitoring | Workers Logs/Analytics + relay `/metrics` (count-only) pulled by a Cron job; alerts by email | Logpush and longer log retention need the paid plan |
| Rate limiting / abuse | Workers rate-limiting binding + per-node quotas in D1 | Protects the free-tier request budget |

**Free-tier fit:** about 100,000 Worker requests per day. Phones check in every few minutes (not seconds),
with an event right away on state changes, so a few hundred phones fit comfortably. Move to Workers Paid
when that changes.

## 3. How apps talk to it

- **Phone (node).** Signs every request with its existing Keystore identity: ECDSA P-256 with SHA-256, the
  same scheme the relay verifies. The Worker verifies with Web Crypto after converting Java's DER signature
  to the raw `r‖s` form Web Crypto expects. Requests carry a timestamp and nonce to stop replays. The phone
  sends node ID, app version, Android version, device model, FCM token (only if notifications are allowed),
  and opt-in health data.
- **Relay (Render).** Server-to-server calls with an HMAC over the body using a shared secret. It reports node
  online/offline transitions and counters, and fetches the blocklist of nodes and share tokens (cached for a
  few minutes so a backend outage never stops file traffic).
- **Browser console and desktop apps.** Public, cacheable endpoints only: minimum supported version,
  announcements, update manifests. Never file data.

## 4. Data model (D1, first version)

| Table | Holds | Retention |
|---|---|---|
| `nodes` | node ID, public key, first/last seen, app/OS version, device model, notification opt-in | Deleted 12 months after last seen, or on request |
| `push_tokens` | node ID, FCM token, updated at | Replaced on refresh; deleted with the node or when FCM reports it invalid |
| `node_events` | online/offline, crash/exit summaries (content-free) | 90 days |
| `node_traffic` | bytes per device, day and route (direct, TURN, relay): amounts only ([DIRECT_FIRST](DIRECT_FIRST.md)) | 90 days; deleted with the node's record |
| `config` | minimum version, feature flags, banners | Kept |
| `abuse_reports` | reported link/token, reason, reporter contact (optional), status | 1 year after closing, or as the law requires |
| `blocklist` | blocked node IDs or share tokens, reason, admin, date | Kept while active |
| `admin_audit` | admin action, who, when | 1 year |

No file names, paths, IP addresses in tables (IPs only in short-lived platform logs).

## 5. Integrations (in priority order)

1. **Node registry and health:** version distribution, OEM/Android mix, offline counts, crash/exit counts.
2. **Remote config and kill switch:** minimum supported version, feature flags, maintenance banner.
3. **FCM to the owner's phone:**
   - "Your cloud went offline", based on relay heartbeat loss plus a grace period.
   - "Upload finished from your browser", "A share link was opened", "Storage almost full".
   - A **high-priority** FCM message may restart the node's foreground service after an OEM kill; Android
     allows a foreground-service start from high-priority FCM. Use it sparingly: messages that show no
     notification can get their priority lowered by Google.
4. **Crash/exit reports (opt-in):** upload the content-free `CrashRecorder` record and Android exit reasons.
5. **Abuse handling:** public "report a link" form on the website → admin review → blocklist → the relay
   refuses those share tokens or nodes.
6. **Desktop apps:** signed update manifests in R2 for the Tauri updater; release list on the website.
7. **TURN:** the relay keeps minting short-lived TURN credentials (see `TURN_AZURE_SETUP.md`); the backend
   only tracks usage counters for cost alerts.

Later, only if needed: user accounts across devices, billing, email digests.

## 6. Laws and obligations

| Area | What to do |
|---|---|
| **Privacy policy** | List exactly what the backend receives (node ID, device model, app/OS version, FCM token, IP addresses in platform logs), why, how long it is kept, and the processors: Cloudflare, Google Firebase, Microsoft Azure (TURN), Render. Update it before the backend goes live. |
| **Processors** | Accept Cloudflare's, Google's and Microsoft's data processing terms; record which regions store data (D1 jurisdiction, Azure TURN region). |
| **Google Play** | Data safety form must match the policy (device or other IDs, crash logs, app interactions). Prominent disclosure for anything non-obvious. If user accounts are ever added: in-app **and** web account deletion. Ask `POST_NOTIFICATIONS` (Android 13+) at a sensible moment. |
| **Consent** | Notifications: the system permission. Crash/health uploads beyond what is essential: an opt-in switch, off by default. |
| **India – DPDP Act 2023** (if you or your users are in India) | Clear notice and consent, purpose limitation, a grievance contact, access/erasure requests honoured, personal-data breaches reported, data deleted when no longer needed. |
| **EU – GDPR** (if EU users) | Lawful basis per purpose, records of processing, 72-hour breach notification, user rights; use D1's EU jurisdiction for EU data where practical. |
| **Intermediary / hosting rules** | Public share links let users distribute files through your relay. Publish a reporting contact and takedown process. In India, the IT (Intermediary Guidelines) Rules 2021 require a grievance officer and timed responses. In the US, register a DMCA agent. Report illegal content such as child sexual abuse material where you are legally obliged. Keep only the minimum logs needed to act on reports. |
| **Encryption export** | The app uses standard encryption (TLS, AES-GCM vault). Answer store/notarization export-compliance questions accurately; standard encryption usually qualifies for the mass-market exemption. |
| **Security baseline** | TLS everywhere; secrets only in Worker secrets; signed node requests with replay protection; Cloudflare Access for admins; admin actions audit-logged; retention jobs per §4; D1 Time Travel/backups enabled. |
| **Third-party terms** | Cloudflare, Firebase and Azure terms; no ad SDKs, no data selling (none planned); file transfers stay off Cloudflare's network. |

## 7. Build order

1. Worker skeleton (Hono) + D1 + migrations + CI deploy with `wrangler`; `/health`; admin dashboard
   behind Cloudflare Access (read-only).
2. Signed node registration and check-in from the app; relay → backend online/offline events (HMAC).
3. Remote config / minimum version, read by the app and console.
4. FCM: app SDK and `google-services.json` (owner approval needed; it is a danger-zone file today), Worker
   sender with Web Crypto OAuth, the offline alert, consent screen, privacy policy update.
5. Opt-in crash/exit reports; abuse report form on the website; relay blocklist.
6. Website on Pages and installer/update hosting on R2 when the desktop apps exist.

Decisions needed from the owner before step 1:
- A domain on Cloudflare: one domain can serve the website, the API (e.g. `api.`), TURN (`turn.`, DNS only,
  not proxied) and downloads.
- The D1 jurisdiction (EU or default).
- Who gets admin access (Cloudflare Access emails).
