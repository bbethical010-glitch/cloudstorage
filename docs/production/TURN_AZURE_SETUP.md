# TURN server on Microsoft Azure (coturn)

Updated: 2026-12-10. Purpose: let browsers reach the phone directly (WebRTC) when both sides are behind
NAT, e.g. a phone on mobile data. Without TURN, those sessions use the Render relay for every byte.

## What you will end up with

- One small Ubuntu VM running **coturn**, reachable at a hostname such as `turn.yourdomain.com`.
- A **shared secret** known only to coturn and the Render relay. The relay uses it to give each signed-in
  browser short-lived TURN credentials (recommended), so nothing long-lived ever reaches a browser.

## 1. Before you start

- A domain you control (needed for TLS on port 5349; the same domain can host the download website).
- Pick the Azure region closest to most users (latency matters for relayed media/data).
- Cost note: the VM is cheap; **outbound data** is what costs money. Every relayed byte leaves Azure.
  Check your credit balance against expected traffic, and set a budget alert (step 9).

## 2. Create the VM

In the Azure portal → **Virtual machines → Create**:

| Setting | Value |
|---|---|
| Image | Ubuntu Server 24.04 LTS |
| Size | `B1s` for testing; `B2s` for real users |
| Authentication | SSH public key (not a password) |
| Inbound ports at creation | SSH (22) only — the rest comes in step 3 |
| Public IP | Create new, **SKU Standard, assignment Static** |

After creation, note the **public IP** and the **private IP** (Networking tab).

## 3. Open the firewall (Network Security Group)

VM → **Networking → Add inbound port rule** for each row:

| Name | Protocol | Port(s) | Source |
|---|---|---|---|
| ssh | TCP | 22 | **Your own IP only** |
| turn-udp | UDP | 3478 | Any |
| turn-tcp | TCP | 3478 | Any |
| turns-tls | TCP | 5349 | Any |
| turn-relay | UDP | 49152–65535 | Any |
| http-acme | TCP | 80 | Any (only while getting the certificate; remove afterwards) |

## 4. DNS

At your domain's DNS provider, add an **A record**: `turn.yourdomain.com → <public IP>`. If the domain is
on Cloudflare, set this record to **DNS only** (grey cloud): Cloudflare's proxy cannot carry TURN traffic.
Wait until `nslookup turn.yourdomain.com` returns the VM's IP.

## 5. Install coturn and a certificate

SSH in (`ssh azureuser@turn.yourdomain.com`), then:

```bash
sudo apt update && sudo apt -y upgrade
sudo apt -y install coturn certbot
sudo certbot certonly --standalone -d turn.yourdomain.com --agree-tos -m you@yourdomain.com --non-interactive
```

Let coturn read the certificate after every renewal:

```bash
sudo mkdir -p /etc/coturn/certs
sudo tee /etc/letsencrypt/renewal-hooks/deploy/coturn.sh >/dev/null <<'EOF'
#!/bin/sh
cp /etc/letsencrypt/live/turn.yourdomain.com/fullchain.pem /etc/coturn/certs/fullchain.pem
cp /etc/letsencrypt/live/turn.yourdomain.com/privkey.pem /etc/coturn/certs/privkey.pem
chown turnserver:turnserver /etc/coturn/certs/*.pem
chmod 600 /etc/coturn/certs/privkey.pem
systemctl restart coturn
EOF
sudo chmod +x /etc/letsencrypt/renewal-hooks/deploy/coturn.sh
sudo /etc/letsencrypt/renewal-hooks/deploy/coturn.sh
```

## 6. Generate the shared secret

```bash
openssl rand -hex 32
```

Keep this value private. It goes into coturn (step 7) and into Render (step 10) — **nowhere else**: not
in the repository, not in chat, not in screenshots.

## 7. Configure coturn

Replace the file `/etc/turnserver.conf` with (fill in the four placeholders):

```ini
listening-port=3478
tls-listening-port=5349
realm=turn.yourdomain.com
server-name=turn.yourdomain.com
external-ip=<PUBLIC_IP>/<PRIVATE_IP>
min-port=49152
max-port=65535

# Short-lived credentials signed with the shared secret (TURN REST API)
use-auth-secret
static-auth-secret=<SHARED_SECRET>
fingerprint

cert=/etc/coturn/certs/fullchain.pem
pkey=/etc/coturn/certs/privkey.pem
no-tlsv1
no-tlsv1_1

# Abuse limits (tune later)
user-quota=12
total-quota=1200
max-bps=0
stale-nonce=600

# Never relay into private or cloud-internal networks
no-multicast-peers
denied-peer-ip=0.0.0.0-0.255.255.255
denied-peer-ip=10.0.0.0-10.255.255.255
denied-peer-ip=100.64.0.0-100.127.255.255
denied-peer-ip=127.0.0.0-127.255.255.255
denied-peer-ip=168.63.129.16-168.63.129.16
denied-peer-ip=169.254.0.0-169.254.255.255
denied-peer-ip=172.16.0.0-172.31.255.255
denied-peer-ip=192.168.0.0-192.168.255.255
denied-peer-ip=::1
denied-peer-ip=fc00::-fdff:ffff:ffff:ffff:ffff:ffff:ffff:ffff
denied-peer-ip=fe80::-febf:ffff:ffff:ffff:ffff:ffff:ffff:ffff

no-cli
log-file=/var/log/turnserver/turn.log
simple-log
```

Then:

```bash
sudo mkdir -p /var/log/turnserver && sudo chown turnserver:turnserver /var/log/turnserver
sudo sed -i 's/^#\?TURNSERVER_ENABLED=.*/TURNSERVER_ENABLED=1/' /etc/default/coturn
sudo systemctl enable --now coturn
sudo systemctl status coturn --no-pager
```

Remove the port-80 rule from the NSG once the certificate exists (certbot renewals: re-open it, or switch
to a DNS challenge later).

## 8. Test it

Make a one-hour test credential on the VM:

```bash
SECRET='<SHARED_SECRET>'
USERNAME="$(( $(date +%s) + 3600 )):test"
PASSWORD=$(printf '%s' "$USERNAME" | openssl dgst -binary -sha1 -hmac "$SECRET" | base64)
echo "$USERNAME"; echo "$PASSWORD"
```

Open <https://webrtc.github.io/samples/src/content/peerconnection/trickle-ice/> in a browser, add
`turn:turn.yourdomain.com:3478` with that username and password, and click **Gather candidates**. A
candidate of type **relay** means TURN works. Repeat with `turns:turn.yourdomain.com:5349?transport=tcp`.

## 9. Budget alert

Azure portal → **Cost Management → Budgets → Add**: a monthly budget on this resource group with email
alerts at 50%, 80% and 100%.

## 10. Hand-off to the app

You give **me** only non-secret facts:

- The hostname (`turn.yourdomain.com`) and that steps 7–8 passed (which of UDP 3478 / TCP 3478 / TLS 5349
  produced a relay candidate).

You put the **secret** yourself into Render (Dashboard → relay service → Environment):

- `TURN_SHARED_SECRET` = the value from step 6.

Then I change the relay to mint short-lived credentials (HMAC-SHA1 over `expiry:nodeId`, ~1 hour) for
signed-in browsers from that secret and the hostname, update `render.yaml` with the non-secret settings
(TURN URLs, credential lifetime), and we test a phone on mobile data with a laptop elsewhere (test H2).
`RELAY_REQUIRE_TURN` stays `false` until TURN is proven, so the relay path keeps working.

**Quick alternative (no relay change):** coturn can also use one fixed user (`lt-cred-mech` +
`user=name:password` instead of `use-auth-secret`), and you set `TURN_ICE_SERVERS_JSON` on Render. It
works today, but every signed-in browser receives the same long-lived password, so it is only suitable for
a short test.
