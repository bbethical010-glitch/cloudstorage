# Control backend (Cloudflare Workers + D1)

The control plane from [docs/production/BACKEND_PLAN.md](../docs/production/BACKEND_PLAN.md). It never sees
file names, paths or contents. Files keep flowing phone ↔ browser through the Render relay.

Two Workers share one D1 database:

| Worker | Config | What it serves | Who reaches it |
|---|---|---|---|
| `easy-storage-control-admin` | `wrangler.admin.jsonc` | The admin dashboard and `/api/*` admin API, the relay probe, the sign-up emails and the Google Play sync (cron) | You only: Cloudflare Access + passkey |
| `easy-storage-control-api` | `wrangler.api.jsonc` | `POST /v1/node/checkin` (signed by the phone), `POST /v1/relay/events` and `GET /v1/relay/blocklist` (HMAC from the relay), `GET /v1/public/config`, `POST /v1/public/abuse-reports`, `POST /v1/public/signups` | Phones, the relay, the website |

The split keeps every admin route off the public hostname, so Access can lock the whole admin Worker.

## Security model

1. **Cloudflare Access** in front of the admin Worker (free up to 50 users). The Worker also verifies the
   `Cf-Access-Jwt-Assertion` token itself (signature, audience, issuer, expiry), so it fails closed even if
   Access were switched off.
2. **Passkeys only** (WebAuthn, user verification required). There are no passwords. The first passkey needs
   the one-time `ADMIN_SETUP_TOKEN`, which stops working after use.
3. **Sessions:** a random 256-bit token in a `__Host-`, `HttpOnly`, `Secure`, `SameSite=Strict` cookie. Only its
   SHA-256 is stored. Sessions end after 30 idle minutes or 12 hours.
4. **Step-up:** remote config, blocklist and passkey changes need a passkey confirmation from the last 5 minutes.
5. **Request hardening:**
   - State changes must come from the dashboard origin, as JSON.
   - A strict CSP (no inline scripts), `frame-ancestors 'none'`, HSTS, and `no-store` on the API.
   - Sign-in and setup are rate-limited.
6. **Audit:** every admin action and every failed sign-in goes to `admin_audit` (kept for 1 year). IPs are stored
   only as salted hashes.
7. **Secrets:** no secret value is ever sent to the browser. The Credentials page shows status only.

## Local development

```bash
cd backend
npm ci
cp .dev.vars.example .dev.vars        # then put your own random values in it
npm run build:dashboard
npm run db:migrate:local
npm run dev:admin                     # http://localhost:8787 (dashboard + admin API)
npm run dev:api                       # http://localhost:8788 (control API), in a second terminal
```

- Trigger the cron job locally at `http://localhost:8787/__scheduled?cron=*/5+*+*+*+*`.
- Start with an empty local database: `rm -rf .wrangler/state && npm run db:migrate:local`.
- Checks: `npm run check` runs the typecheck, the Workers-runtime tests (`vitest` with
  `@cloudflare/vitest-plugin`) and the dashboard build.

## Deploying to your Cloudflare account (no domain needed)

Everything runs on `*.workers.dev`. Run these from `backend/` yourself, since they act on your account.

1. **Sign in:** `npx wrangler login`.
2. **Create the database:** `npx wrangler d1 create easy-storage-control`. Choose `--jurisdiction eu` if most
   users are in the EU. Paste the printed `database_id` into **both** `wrangler.admin.jsonc` and
   `wrangler.api.jsonc`.
3. **Create the tables:** `npm run db:migrate:remote`.
4. **Deploy the control API:** `npm run deploy:api`. Note its URL, for example
   `https://easy-storage-control-api.<your-subdomain>.workers.dev`.
5. **Point the admin Worker at the right URLs.** In `wrangler.admin.jsonc` → `vars`, set:
   - `RP_ID`: `easy-storage-control-admin.<your-subdomain>.workers.dev`
   - `RP_ORIGIN`: `https://easy-storage-control-admin.<your-subdomain>.workers.dev`
   - `API_BASE_URL`: the control API URL from step 4.
6. **Set secrets.** Generate each value with `openssl rand -base64 32`, paste it when prompted, and keep no
   copy anywhere else.
   ```bash
   npx wrangler secret put ADMIN_SETUP_TOKEN -c wrangler.admin.jsonc
   npx wrangler secret put IP_HASH_SALT -c wrangler.admin.jsonc
   npx wrangler secret put IP_HASH_SALT -c wrangler.api.jsonc       # same value as above
   npx wrangler secret put RELAY_HMAC_SECRET -c wrangler.api.jsonc
   # optional
   npx wrangler secret put GITHUB_TOKEN -c wrangler.admin.jsonc     # fine-grained, read-only: Actions, Contents, Pull requests, Metadata
   npx wrangler secret put RENDER_API_KEY -c wrangler.admin.jsonc
   npx wrangler secret put RENDER_SERVICE_ID -c wrangler.admin.jsonc
   ```
7. **Deploy the dashboard:** `npm run deploy:admin`.
8. **Turn on Cloudflare Access** for the admin Worker before enrolling:
   - In the dashboard, open Workers & Pages → `easy-storage-control-admin` → Settings → Domains & Routes,
     and enable Cloudflare Access on `workers.dev`. Allow only your own email.
   - Copy the **team domain** and **audience (AUD) tag** it shows.
   - Set them in `wrangler.admin.jsonc` as `ACCESS_TEAM_DOMAIN` and `ACCESS_AUD`, set
     `ACCESS_REQUIRED` to `"true"`, and run `npm run deploy:admin` again.
   - Never enable Access on the control API Worker: phones and the relay must reach it.
9. **Enroll your passkey:** open the admin URL, pass Access, enter the setup token and create the passkey.
   - Then delete the token: `npx wrangler secret delete ADMIN_SETUP_TOKEN -c wrangler.admin.jsonc`.
   - Add a second passkey on another device under Passkeys & sessions.

The probe of the relay starts within 5 minutes. Its default interval is 30 minutes; change it under Remote config.
Every probe wakes a sleeping Render free instance.

### Lockout recovery

If every passkey is lost:
1. Delete the stored credentials and the record of the used token:
   ```bash
   npx wrangler d1 execute easy-storage-control --remote -c wrangler.admin.jsonc \
     --command "DELETE FROM admin_credentials; DELETE FROM admin_meta WHERE key = 'consumed_setup_token';"
   ```
2. Set a **new** `ADMIN_SETUP_TOKEN` and enroll again.

Only someone with your Cloudflare account can do this.

### Moving to a custom domain later

Passkeys are bound to the hostname (`RP_ID`). After moving the admin Worker to a domain:
1. Update `RP_ID`, `RP_ORIGIN` and the Access application.
2. Enroll again with a new setup token, then remove the old passkeys.

## Wiring

- **Android app → `POST /v1/node/checkin`: done** (`app/.../ControlPlane.kt`, contract pinned by `test/android-contract.test.ts`). For reference, the protocol:
  - Sign with the existing Keystore identity (`SHA256withECDSA`, DER, base64url) over:
    ```
    control-checkin-v1
    nodeId=<NODE_ID>
    timestamp=<ms>
    nonce=<16-64 base64url chars>
    bodySha256=<hex sha256 of the JSON body>
    ```
  - Send the headers `X-Node-Id`, `X-Node-Public-Key` (SPKI base64url), `X-Node-Timestamp`, `X-Node-Nonce` and
    `X-Node-Signature`.
  - The node ID must be the hex SHA-256 of the public key, as the relay already requires.
- **Relay → control API: done in code** (`relay/.../ControlPlaneLink.kt`). Live once `CONTROL_API_HMAC_SECRET` (same value as this Worker's `RELAY_HMAC_SECRET`) is set on Render; `CONTROL_API_BASE_URL` is in `render.yaml`.
  - `X-Relay-Signature` = hex HMAC-SHA256(`RELAY_HMAC_SECRET`) over
    `relay-v1\n<METHOD>\n<path>\n<timestamp>\n<nonce>\n<body>`.
  - Also send `X-Relay-Timestamp` and `X-Relay-Nonce`.
  - The secret goes into Render env, which is a Render deploy and so needs approval.
- **FCM:** build step 4 of the plan.
- **Sign-ups from the website:** `src/api/signups.ts`, `src/jobs/signupMail.ts`, `mailer/Code.gs`. Closed without `TURNSTILE_SECRET`; steps in
  [SIGNUP_SETUP.md](../docs/production/SIGNUP_SETUP.md).
- **Google Play sync:** `src/jobs/playSync.ts`, on its own 15-minute cron. Off without `PLAY_SERVICE_ACCOUNT`; steps in
  [PLAY_SYNC_SETUP.md](../docs/production/PLAY_SYNC_SETUP.md).
