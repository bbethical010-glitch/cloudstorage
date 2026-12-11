# Relay link and TURN: setup steps

> **Note:** Azure for Students blocked Central India by policy; the VM runs in **East Asia**. Its first TCP test failed because the pasted username began with a space (`check_stun_auth: wrong username`).

Written 2026-12-12. Two jobs, in this order:

1. **Part A** links the Render relay to the control backend. The relay then reports phones going
   online and offline, and it enforces the dashboard blocklist and the remote-access switch.
2. **Part B** sets up the TURN server on Azure, so a browser can reach a phone directly even when both
   are behind NAT (for example, a phone on mobile data).

Secrets in this guide go from your clipboard straight into the prompt or form that needs them. Never paste
them into chat, a file in the repository or a screenshot.

---

## Where things stand (checked 2026-12-12)

| Item | State |
|---|---|
| Control API Worker, `RELAY_HMAC_SECRET` | Set (`/v1/health` → `relayIngestConfigured: true`). Its value can't be read back. |
| Relay code for the link (`ControlPlaneLink`, PR #17) | In `main`. |
| Render, `CONTROL_API_HMAC_SECRET` | **Not working.** D1 has no `relay_online`/`relay_offline` events, only app check-ins. |
| Dashboard blocklist | One entry: node `C391D2…`, reason "abusing" (12-11, looks like a test). |
| Remote-access switch | On (the default). |
| TURN | coturn is running on Azure (East Asia, `enablit-turn.eastasia.cloudapp.azure.com`, B2ats_v2, Azure for Students). On 2026-12-11 the Trickle ICE test gave **relay** candidates on UDP 3478, TCP 3478 and TLS 5349 (Let's Encrypt certificate for the `cloudapp.azure.com` name). Relay support is built (B4) but not deployed (`relay_turn_configured 0`). |

---

## Part A: link the relay to the control backend

### A1. Clear the test block first

The blocklist isn't enforced today because the relay has no link. Once the link is up, the relay picks up
the list within 5 minutes and refuses browser traffic to every node on it.

1. Open the admin dashboard and go to **Blocklist**.
2. Remove node `C391D2…`, unless you really mean to block it.
3. Under **Config**, check that **Remote access (kill switch)** is **on**. If it's off, every relay request
   gets `remote_access_paused` as soon as the link starts.

### A2. Make one new shared secret

The secret on the Worker can't be read back, so make a new one and put it in both places. On your Mac,
in Terminal:

```bash
openssl rand -hex 32 | tr -d '\n' | pbcopy
```

This puts 64 hex characters on your clipboard without showing them on screen. Keep it there for A3 and A4.

### A3. Put the secret on the control API Worker

```bash
cd ~/Desktop/AndroidCloudStorageApp/backend
```

```bash
npx wrangler secret put RELAY_HMAC_SECRET --config wrangler.api.jsonc
```

When it asks for the value, press **⌘V** and then **Return**. It should report that the secret was
uploaded. This replaces the old value, which nothing uses yet.

### A4. Put the same secret on Render

1. Go to <https://dashboard.render.com> → **easy-storage-relay** → **Environment**.
2. Check that **`CONTROL_API_BASE_URL`** is in the list with the value
   `https://easy-storage-control-api.pratham07work.workers.dev`. `render.yaml` only sets variables
   automatically if the service is managed by a Blueprint. If the service was created by hand, the
   variable may be missing; add it if so.
3. Add **`CONTROL_API_HMAC_SECRET`**, press **⌘V** for the value, and check there's no space or line
   break before or after it.
4. Choose **Save and deploy** (Render may call it "Save, rebuild, and deploy").
5. Clear your clipboard:

   ```bash
   pbcopy < /dev/null
   ```

**A wrong value stops the relay from starting.** If the secret is shorter than 32 characters, or the base
URL doesn't start with `https://`, the relay refuses to start. The health check then fails and Render
keeps the previous deploy running. If the deploy fails, check both values first.

**The redeploy restarts the relay.** `RELAY_DATA_DIR=/tmp` loses the registry on restart, so phones drop
off for a moment and reconnect by themselves. That's expected, not a fault.

### A5. Check that the deploy has the link code

1. On Render, open **Settings → Build & Deploy** and check that **Branch** is `main`.
2. Open **Events**. The live deploy should be at or after commit `76ef4b1c` (the PR #19 merge). Any commit
   after PR #17 has the link code.
3. If it's older, run **Manual Deploy → Deploy latest commit**.

### A6. Confirm the link on Render

On the service's **Logs** tab, search for `CONTROL_LINK`.

| Log line | Meaning |
|---|---|
| `CONTROL_LINK enabled base=https://easy-storage-control-api…` | Working. |
| `CONTROL_LINK disabled: … must both be set` | One of the two variables is missing or empty. |
| `CONTROL_LINK disabled (… not set)` | Neither variable reached the relay. |
| `CONTROL_LINK blocklist_refresh_failed`, repeating every minute | The secrets don't match (the backend answers 401). Redo A2 to A4 with one fresh value. |
| No `CONTROL_LINK` line at all | The running deploy predates PR #17. Go back to A5. |

### A7. End-to-end checks (tell me when A6 shows "enabled")

I run these and record them as P8b and P12 in `FINAL_TEST_PLAN.md`.

1. **P8b, online and offline events.** Start the node on the phone, wait about 20 s, then stop it. I check
   D1 for `relay_online` and `relay_offline` rows, and the dashboard's **Nodes** page should show the phone
   online and then offline.
2. **P12, blocklist enforcement.**
   - Make a test share link in the console.
   - In the dashboard, block that share token.
   - After up to 5 minutes, opening the link should fail with "Gone" (HTTP 410).
   - Unblock it, and the link works again within 5 minutes.

### A8. Optional: relay deploy history in the dashboard

1. In Render, go to **Account settings → API Keys → Create API Key**.
2. Store the key and the service ID on the admin Worker. Paste each from the clipboard when asked:

   ```bash
   npx wrangler secret put RENDER_API_KEY --config wrangler.admin.jsonc
   ```

   ```bash
   npx wrangler secret put RENDER_SERVICE_ID --config wrangler.admin.jsonc
   ```

   The service ID is the `srv-…` part of the relay's Render URL.

---

## Part B: TURN on Azure

The VM, firewall, coturn configuration and test are covered in [TURN_AZURE_SETUP.md](TURN_AZURE_SETUP.md).
This part covers what changes because there's no domain yet, and the work that is mine to do.

### B1. A hostname without buying a domain

Azure gives every public IP a free name such as `enablit-turn.centralindia.cloudapp.azure.com`.

1. Create the VM as in TURN_AZURE_SETUP **step 2**.
   - **Region:** pick the one closest to most users. For users in India that's **Central India**. The
     relay is in Singapore, but TURN traffic goes browser ↔ TURN ↔ phone and doesn't pass through Render.
   - On the **Management** tab, turn **Auto-shutdown off**. Otherwise TURN stops every night.
2. Open the VM's **Public IP address** resource → **Configuration** → **DNS name label**. Enter something
   like `enablit-turn` and save. The full name appears next to it.
3. Use that full name everywhere TURN_AZURE_SETUP says `turn.yourdomain.com`, and **skip step 4** (DNS).
4. Do steps 3, 5 and 6, with one change in step 6: make the secret on your Mac rather than on the VM, so
   you can paste it into Render later:

   ```bash
   openssl rand -hex 32 | tr -d '\n' | pbcopy
   ```

5. Paste it into `static-auth-secret=` in step 7 using `sudo nano /etc/turnserver.conf` over SSH. Keep it
   in a password manager: Render needs the same value in B5.

**If certbot in step 5 fails** for the `cloudapp.azure.com` name, run without TLS for now:

- Delete the `tls-listening-port`, `cert`, `pkey`, `no-tlsv1` and `no-tlsv1_1` lines from the coturn
  configuration.
- Skip the port 5349 and port 80 firewall rules.

UDP and TCP on port 3478 cover most networks. TLS on 5349 matters mainly on strict office or school
networks. When you buy a domain later, add a CNAME `turn.<domain>` → the Azure name and get the
certificate then.

### B2. Test coturn on its own

Do TURN_AZURE_SETUP **step 8**: make a one-hour test login on the VM and run the Trickle ICE page. You
need at least one **relay** candidate on `turn:<name>:3478`. This proves coturn works before anything else
changes. Set the **budget alert** (step 9) at the same time.

Send me only non-secret facts:

- the hostname;
- which of UDP 3478, TCP 3478 and TLS 5349 gave a relay candidate;
- whether certbot worked.

### B3. Why not the quick fixed-password setup

The relay can already hand out one fixed TURN username and password through `TURN_ICE_SERVERS_JSON`.
But every signed-in browser would receive that password, and anyone who copies it can use your Azure
bandwidth until you change it. Use it only for a one-off test, and change the password afterwards.

### B4. Relay change (built 2026-12-12, not yet deployed)

The relay now reads a coturn shared secret (`relay/.../TurnSharedSecret.kt`):

- **Inputs:**
  - `TURN_SHARED_SECRET`, a Render secret equal to `static-auth-secret` on the VM;
  - `TURN_URLS`, in `render.yaml`: UDP 3478, TCP 3478 and TLS 5349 on
    `enablit-turn.eastasia.cloudapp.azure.com`;
  - `TURN_CREDENTIAL_TTL_SECONDS`, in `render.yaml`, 21600 (6 h). coturn also checks expiry when an
    allocation is refreshed, so this caps how long one TURN session can last; 1 h would cut long
    transfers.
- **Who gets credentials:** a username `expiry:nodeId` and an HMAC-SHA1 password, minted on each
  request:
  - signed-in browsers of that node, through `/api/turn-credentials`;
  - the phone, on connect and again with every WebRTC offer forwarded to it. The phone part needs the
    new APK; older APKs keep the credentials from connect, which last 6 h.
  - Public signaling stays STUN-only.
- **Failure modes:**
  - If only one of the secret and the URLs is set, the relay logs `TURN_SECRET disabled` and runs
    without TURN.
  - A secret shorter than 32 characters, or a URL that isn't `turn:` or `turns:`, stops startup; Render
    then keeps the previous deploy.
  - The secret never appears in logs, `toString` or responses.
- **Tests:**
  - `TurnSharedSecretTest` covers the openssl vector from the VM, the config rules, minting on connect
    and per offer, and no TURN in public signaling.
  - A new `RelaySessionAuthorizationTest` case covers the browser route.
  - `OfferIceServersTest` covers the phone.

If the Render service isn't managed by a Blueprint, add `TURN_URLS` and `TURN_CREDENTIAL_TTL_SECONDS`
by hand with the values from `render.yaml`.

### B5. Turn it on

1. Merge the branch to `main` so Render deploys the relay change. On Render, go to **Environment**:
   check that `TURN_URLS` and `TURN_CREDENTIAL_TTL_SECONDS` are there, add `TURN_SHARED_SECRET`
   (paste from your password manager), then **Save and deploy**. Install the new APK on the phone.
2. I check `/metrics` for `relay_turn_configured 1`.
3. **Check that the two secrets match.** On the VM, run `sudo tail -f /var/log/turnserver/turn.log`
   while you sign in to the console from a browser.
   - A successful allocation means they match.
   - `check_stun_auth: wrong username` or a 401 means Render and coturn have different secrets. Paste
     the same value into both again.
4. Run **H2**: phone on mobile data, laptop on another network. Open the console and sign in.
   - The console should report a direct connection.
   - `chrome://webrtc-internals` should show the selected candidate pair with type `relay`.
   - Transfers should match in both directions.
5. Run **H1** (same Wi-Fi, direct with no TURN) while you're at it.
6. Watch the Azure cost page for the first week.

**If H2 fails with both sides on TURN:** when the phone and the laptop both relay through this one server,
coturn may send traffic to the VM's private address `172.16.0.4`, which the config denies. If the coturn
log shows `Forbidden IP` or 403 for peer 20.2.91.181 or 172.16.0.4, add `allowed-peer-ip=172.16.0.4` to
`/etc/turnserver.conf` and run `sudo systemctl restart coturn`.
