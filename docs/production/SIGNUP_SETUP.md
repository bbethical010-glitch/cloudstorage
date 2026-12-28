# Sign-up page: setup

Updated: 2026-12-28. **Status:** database (0009 and 0010), control API
(`2cffafe9`, before it `2d0dbd15`) and dashboard (`4c5f94c7`, before it `36fc2aa4`) are live since 2026-12-28. Open: steps 1 and 3 to 5
below, so sign-ups are still refused, and the website doesn't have the page yet. The owner's plan is in the private marketing notes.

**What it does.** People ask for their Enablit link at `/get/` on the website. They leave an email address or a WhatsApp number, or
write on Instagram. The control API stores them in `signups`. The admin Worker sends the emails every five minutes through the
Enablit Gmail. WhatsApp messages are sent by hand from the dashboard, **Sign-ups**.

| Switch in the dashboard | What happens |
|---|---|
| **Collecting** (default) | People are only stored. The page says "as soon as it's ready" and shows the teaser |
| **Early** | Android: Google Group link + Google Play test link. Mac and Windows: the download page. Everyone who waited gets it first |
| **Launched** | Android: Google Play. Mac and Windows: the download page. The teaser disappears |

The page follows the switch within a minute.

## To open the page in "Collecting"

1. **Robot check (owner):** Cloudflare dashboard → Turnstile → Add widget. Name `Enablit sign-up`, hostname `enablit.pages.dev`, mode
   **Managed**. It gives a site key (public) and a secret key (like a password: never in chat or in git).
2. **Database, then the two Workers**, from the project's main folder:
   ```bash
   npm --prefix backend run db:backup
   ```
   ```bash
   npm --prefix backend run db:migrate:remote
   ```
   ```bash
   npm --prefix backend run deploy:api
   ```
   ```bash
   npm --prefix backend run deploy:admin
   ```
3. **Secret key (owner)**, from `backend/`. Paste it when asked:
   ```bash
   npx wrangler secret put TURNSTILE_SECRET -c wrangler.api.jsonc
   ```
4. **Website:** put the site key into `SIGNUP.robotCheck` in `website/src/config.ts`, build without any `VITE_…` values and deploy.
   Without it the form still works, but opens an email to the support address.

5. **Try it on phones** (not done yet): the teaser on an iPhone in Safari, the Instagram button, one sign-up by email and one by WhatsApp.
   The website's host answers range requests with the whole file, which Safari doesn't play, so the page plays the film from memory.
   This was tried in Chrome only.

## Before "Early" or "Launched": the mailer

1. Sign in as the Enablit Gmail and open script.google.com → New project. Paste `backend/mailer/Code.gs`.
2. Make a long random value (`openssl rand -base64 32`). In the script: Project Settings → Script properties → `MAILER_SECRET`.
3. Choose `tryIt` and press Run. Google asks for permission to send mail. A test email arrives.
4. Deploy → New deployment → **Web app**. Execute as: **Me**. Who has access: **Anyone** (it answers only to the secret). Copy the address
   that ends in `/exec`.
5. From `backend/`:
   ```bash
   npx wrangler secret put SIGNUP_MAILER_URL -c wrangler.admin.jsonc
   ```
   ```bash
   npx wrangler secret put SIGNUP_MAILER_SECRET -c wrangler.admin.jsonc
   ```
6. After changing the script: Deploy → Manage deployments → Edit → New version. The address stays the same.

For **Early** also: the Google Group ("Anyone on the web can join", members can't see each other or post) and the test link from Play
Console. Enter both on the Sign-ups page. The dashboard refuses the switch while something is missing.

Before switching, sign up yourself with a second Google account, and at one address that isn't Gmail. Check that the mail isn't in Spam.

## How it behaves

- Gmail allows 100 emails a day. After that people stay "waiting" and are tried again every hour.
- A lost answer never mails twice: the script remembers each message for six hours.
- The mailer is down: everyone keeps waiting, tried again after 10 minutes. It shows under failed jobs, without any address.
- One address that fails five times, or can't exist, shows as "Not delivered". An address that bounces later is only seen in the Gmail inbox.
- Signing up twice sends nothing new, except for another device or a new kind of link, three at most.
- Entries go 90 days after the link was sent, or a year after signing up if it never was (`housekeeping.ts`), as the privacy policy says.
- Limits: 20 sign-ups an hour per connection, 500 a day in all.
- Audit log and error notes hold the entry's ID, never the address or number.

## Tests

`backend/test/signups.test.ts` (API, sending, dashboard), `backend/mailer/Code.test.mjs` (the Google script). To try all of it on a computer,
use Cloudflare's public test keys: `TURNSTILE_SECRET` from `.dev.vars.example`, and build the website with
`VITE_TURNSTILE_KEY=1x00000000000000000000AA VITE_CONTROL_API=http://localhost:8788`.
