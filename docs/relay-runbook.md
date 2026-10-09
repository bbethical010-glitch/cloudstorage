# Relay Runbook

This repo now contains a relay service in the `relay` module.

## What it does

1. **WebRTC Signaling Broker**: Coordinates initial SDP and ICE negotiation to establish peer-to-peer WebRTC DataChannels between browser/client and Android nodes.
2. **API Proxy Fallback**: Proxies full REST queries over WebSocket tunnels if local network firewalls or symmetric NATs prevent direct peer connections.
3. **Multi-User Collaborative Presence**: Hosts signaling endpoints enabling real-time user counts and session statuses.
4. **Static Front-End Host**: Distributes the bundled React Web Console to public visitors at root.

Files still stay on the external SSD or pen drive attached to the phone.

## Run locally

From the project root:

```bash
./gradlew :relay:run
```

The relay listens on port `8787` by default.

You can change the port with:

```bash
PORT=9090 ./gradlew :relay:run
```

Health check:

```bash
curl http://127.0.0.1:8787/health
```

## Point the Android app to the relay

Set this in `local.properties`:

```properties
RELAY_BASE_URL=http://YOUR_RELAY_HOST:8787
```

Then rebuild the app:

```bash
./gradlew :app:assembleDebug
```

Inside the app:

1. Select the external storage folder
2. Start the node
3. Make sure the relay base URL matches your running relay
4. Share the invite or open the public route shown in the app

## Health and node discovery

The relay exposes:

```text
/health                    # generic health
/api/health                # generic health
/api/relay/status          # aggregate count, no private IDs
/nodes                     # share-code entry page, no private node listing
/node/<share_code>         # redirects to that node's browser console
```

There is no public `/agents` registry API. Knowing one node's share code or having a session at that node does not authorize listing other nodes.

### Session-protected relay APIs (S01 contract)

Every request below must send **`X-Node-Id: <share_code>`** plus either `Authorization: Bearer <session_token>` or `X-Session-Token: <session_token>`. If both token headers are sent they must agree; repeated/ambiguous headers are rejected. Node IDs are normalized to uppercase. A `nodeId` query parameter cannot replace the header and must agree if supplied.

| GET endpoint | Authorized Android role | Response scope |
| --- | --- | --- |
| `/api/nodes` | MANAGER or OWNER | `nodes` array containing only the selected, validating node |
| `/api/debug/registry` | OWNER | Only that node ID; `total` is the authorized result count, not the global registry size |
| `/api/turn-credentials` | VIEWER, EDITOR, MANAGER or OWNER | TURN provider credentials after successful node validation |

Sessions are **node-local**. The relay forwards credentials only to the selected connected agent's `GET /api/auth/me`, which checks the Android session and returns its role, profile ID and permissions. Public `GET /api/auth/status` only reports account existence and is never authentication evidence. Validation requires a strict JSON identity response with a recognized role, nonempty profile ID and BROWSE permission. Failed, malformed, streaming and expired/revoked responses cannot authorize access.

Each protected request revalidates (five-second validation deadline); there is no successful-token cache. The selected agent must still be the same live connection when validation completes. Disconnected nodes cannot be listed from historical records using an unverifiable token. All protected responses use `Cache-Control: no-store`.

| Status | Meaning / client behavior |
| --- | --- |
| 400 `invalid_node_id` | Missing, malformed, repeated or conflicting node identity; correct the request |
| 401 `invalid_session_token` | Missing/ambiguous credential or authoritative session rejection; sign in to the selected node |
| 403 `permission_denied` | Valid session with insufficient role for this endpoint |
| 502 `invalid_session_validation_response` | Validator response is not a valid successful identity; no access granted |
| 503 `session_validation_unavailable` | Unknown/offline/disconnected/replaced agent or validation timeout; retry after reconnect |
| 503 `turn_not_configured` / `turn_configuration_invalid` | Authenticated request, missing/invalid TURN deployment configuration |
| 502 `turn_provider_unavailable` | Authenticated request, TURN provider failed; provider URLs/secrets are not returned |

**Client compatibility:** update custom `/api/nodes` and debug callers to include the node header and accept a single authorized-node result. The browser NodesPanel supplies it and cancels stale requests during node changes. The TURN hook waits for the current attempt's credential request and falls back to public STUN on denial/failure; it never reuses an earlier node/session's TURN response. This does not revoke credentials already issued by the external TURN provider.

**Deployment/rollback:** deploy the updated browser and relay together (the relay Dockerfile builds `ui/` into its static resources). Rebuild separately hosted browser assets too. No registry or Android storage migration is required. An older client missing the node header is rejected rather than given global discovery; update that client instead of restoring the vulnerable account-status check. Reverting the relay reopens C1-01/C1-02.

## Authenticated Android agent connections (S02 / C1-03)

Agent WebSockets use a separate ownership protocol from browser sessions. The `nodeId` in `/agent/connect?nodeId=...` is a **self-certifying address**, not a password:

1. Android creates or loads an ECDSA P-256 key in the `AndroidKeyStore` alias `easy_storage_relay_agent_v1`. The private key is non-exportable.
2. The node ID is the uppercase 64-character SHA-256 digest of the DER public key. Existing random 10-character share codes are migrated in app preferences to this identity; existing files/accounts remain on the device, but old public links must be regenerated.
3. The relay sends a fresh 30-second `agent_challenge` containing a challenge ID, cryptographic nonce, node ID, relay-origin binding and expiry.
4. Android signs the exact `agent-auth-v1` canonical challenge and returns `agent_auth` with the public key and signature. The relay verifies the public-key digest, node ID, challenge ID, expiry and signature before adding the socket to the registry.
5. A validated same-key reconnect may replace the previous live socket. A socket that only knows the node ID, uses another key, replays an old challenge or sends malformed authentication is closed before registration.

Pending HTTP responses and stream channels are bound to the authenticated `AgentConnection`, not only to a request UUID. Frames from another node, or from a disconnected/replaced connection, cannot complete or inject that request. Disconnect cleanup cancels that connection's pending responses and closes its streams.

**Rotation and recovery:** `NodeIdentity.rotate(context)` explicitly deletes the old Keystore alias and generates a new identity. The node receives a new address and old links stop routing; storage and account data are unchanged. Keystore loss/reinstall has the same address-loss semantics and requires a new invite/link. Full ownership/reset UX remains S03.

**Transport/logging boundary:** Android accepts HTTPS relay URLs; cleartext HTTP is limited to local development hosts (`localhost`, `127.0.0.1`, `10.0.2.2`, `::1`) by URL validation and `network_security_config.xml`. Agent envelopes, tokens, passwords, response bodies, raw storage URIs and API-key-bearing URLs are not logged. Diagnostics retain only redacted endpoint values and classified network failures. This does not replace deployment TLS termination or S18 operational hardening.

**S02 client compatibility:** clients using the old unauthenticated registration are rejected. Deploy the Android app and relay together. The relay still recognizes the legacy query parameter name only as a transport alias, but its value must now be a 64-character key-derived node ID and it cannot authenticate without the matching Keystore key.

### Relay handshake smoke check

The health endpoint alone does not prove that the deployed relay can serve Android nodes. After every relay deployment, verify that the agent WebSocket sends an `agent_challenge` immediately after opening. A socket that opens, remains idle, and closes without that frame is an incompatible/stale relay deployment; the Android app reports this as a relay protocol mismatch. Deploy the relay commit first, then install the APK built from the same source state.

### Local authorization verification

```bash
./gradlew :relay:test :relay:build --console=plain
```

From `ui/`:

```bash
npm ci
npx playwright install chromium
npm run test:relay-auth
npm run build
```

Alternatively `PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth` uses installed Google Chrome. Browser tests serve Vite on loopback port 4175, mount the actual NodesPanel and TURN hook, and use synthetic HTTP/signaling/WebRTC boundaries. Relay tests exercise real Ktor HTTP/WebSocket routes with Android-contract-faithful agents. Both suites are local and require no production credentials or provider calls. They establish authorization/client behavior, not end-to-end Android session lifecycle or NAT traversal.

## TURN Server Configuration

For reliable peer-to-peer connections across all network types (especially symmetric NATs and corporate firewalls), configure TURN credentials:

### Using Metered (Recommended)
1. Sign up at https://metered.net
2. Create a new application to get your `APP_NAME` and `API_KEY`
3. Set these as environment variables:
   - `METERED_APP_NAME`: Your Metered app name
   - `METERED_API_KEY`: Your Metered API key

The relay fetches credentials only after validating an authenticated node session as described above. Keep the API key in the deployment environment. Provider redirects are disabled and failures return sanitized errors.

### Manual Configuration
If you prefer to manually configure TURN servers (e.g., self-hosted coturn), modify the relay server's `/api/turn-credentials` endpoint in `RelayServer.kt` to return your custom TURN configuration instead of calling the Metered API.

## Current Status & Gaps

Production readiness is tracked by [the master repair plan](PRODUCTION_REPAIR_PLAN.md). S01 addresses relay session validation/private discovery; agent authentication and response ownership (S02), full host logout/reset/revocation (S03), streaming limits (S07) and managed TURN deployment/capacity (S18) have separate acceptance gates.

1. **Relay Buffering Memory**: Fallback traffic has buffering/unbounded-queue defects tracked in S07; a verified production payload/memory ceiling has not been established.
2. **Volatile Signaling**: Active share-codes exist purely in RAM via Ktor's `ConcurrentHashMap`. Deployments or Render spin-downs will disrupt connected active sessions.
3. **No Native Rate-Limiting**: While Ktor handles high concurrences, Render's shared network tier doesn't prevent brute-force routing abuses without frontend configuration.

## Production Hardening Path

1. **STUN/TURN Infra Integrated**: TURN servers configured via Metered or self-hosted solution for WebRTC connectivity across extreme firewall environments.
2. **Stateless Session Storage**: Store routing mappings inside a Redis cache, allowing the relay to scale horizontally across multi-region Docker deployments.
3. **Centralized Analytics**: Add structured logging telemetry to map bandwidth metrics and route usages.
