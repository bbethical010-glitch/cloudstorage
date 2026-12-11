# S18 — relay/TURN operations

S18 establishes the local production-operations contract for the relay. It is
an implementation checkpoint, not a deployment approval: live Render access,
managed TURN credentials, controlled load, restart/rollback access and a
TURN-required network are not available in this workspace.

## Supported topology

- The supported topology is **one relay process / one Render instance**.
- WebSocket agents, browsers, pending requests and active streams are
  process-local. A process restart intentionally loses those live sessions;
  clients must reconnect and retry only operations whose protocol permits a
  safe retry.
- `render.yaml` declares `numInstances: 1`. A multi-instance deployment is not
  supported until shared signaling state, routing affinity and a controlled
  compatibility test exist.
- The registry directory is configured by `RELAY_DATA_DIR`. Render currently
  uses `/tmp/easy-storage-relay`, so registry persistence across replacement is
  **not claimed**. A durable mounted disk or external store is required before
  production approval.

## Configuration and limits

The relay reads the following bounded settings. Invalid numeric values or an
unsupported topology fail configuration before the application starts.

| Variable | Default | Meaning |
| --- | ---: | --- |
| `RELAY_TOPOLOGY` | `single-instance` | Only supported topology |
| `RELAY_DATA_DIR` | `./relay-data` | Registry directory |
| `RELAY_REGISTRY_TTL_MILLIS` | 604800000 | Stale registry retention window |
| `RELAY_MAX_REGISTRY_RECORDS` | 10000 | Maximum persisted records |
| `RELAY_MAX_AGENTS` | 100 | Connected authenticated agents |
| `RELAY_MAX_BROWSERS_PER_NODE` | 100 | Browsers waiting on one node |
| `RELAY_MAX_PENDING_REQUESTS` | 256 | In-flight forwarded requests |
| `RELAY_MAX_ACTIVE_STREAMS` | 64 | In-flight streaming responses |
| `RELAY_MAX_BUFFERED_REQUEST_BYTES` | 1048576 | Ordinary non-stream request body |
| `RELAY_MAX_INLINE_RESPONSE_BYTES` | 1048576 | Ordinary buffered response |
| `RELAY_REQUIRE_TURN` | `false` | Whether missing managed TURN makes readiness fail |
| `TURN_ICE_SERVERS_JSON` | empty | Optional validated static ICE server array |
| `TURN_SHARED_SECRET` | empty | coturn `static-auth-secret` (Render secret, ≥ 32 characters). With `TURN_URLS`, enables minted TURN credentials |
| `TURN_URLS` | empty | Comma-separated `turn:`/`turns:` URLs (max 8) for the self-hosted TURN server |
| `TURN_CREDENTIAL_TTL_SECONDS` | 21600 | Lifetime of each minted credential, 600–86400 s |

Streaming routes retain their existing per-frame, per-stream, idle and
backpressure limits. Ordinary proxy bodies now use `RELAY_MAX_BUFFERED_REQUEST_BYTES`
instead of an unbounded `receive<ByteArray>()`.

## TURN ownership and degraded behavior

- The relay no longer advertises hardcoded OpenRelay credentials to agents or
  browsers.
- Public browser signaling includes STUN-only ICE data. Validated static TURN
  entries are not included in `/signal/{shareCode}`; the browser obtains TURN
  data through the authenticated `/api/turn-credentials` path. The authenticated
  agent `connected` payload may include configured static ICE data so the Android
  node can participate in TURN-backed WebRTC.
- **Self-hosted TURN (2026-12-12).** With `TURN_SHARED_SECRET` and `TURN_URLS`
  set, the relay mints TURN REST credentials (username `<expiry>:<nodeId>`,
  credential base64 HMAC-SHA1 over it) instead of using static ICE or Metered. They go
  to signed-in browsers through `/api/turn-credentials`, to the agent in `connected`,
  and to the agent again with every forwarded browser `offer` (the tunnel outlives a
  credential). Public signaling stays STUN-only. Only one of the two variables set
  logs `TURN_SECRET disabled` and runs without TURN; a short secret or non-TURN URL
  fails startup. coturn rejects expired credentials on allocation refresh too, so a
  TURN session lasts at most `TURN_CREDENTIAL_TTL_SECONDS` (6 h by default).
- TURN entries must include `urls`, `username`, and `credential`; secrets are
  never emitted by `/metrics` or public browser status.
- The authenticated `/api/turn-credentials` path validates the provider JSON
  shape and bounds the provider response to 64 KiB.
- Metered credentials remain operator configuration, not repository data.
  `METERED_APP_NAME` and `METERED_API_KEY` are secret references in
  `render.yaml`, not literal placeholder values.
- With `RELAY_REQUIRE_TURN=false` and no provider/static ICE configuration, the
  relay reports a STUN-only degraded capability through
  `relay_turn_configured 0`; this is not proof that
  TURN-required networks work. Set `RELAY_REQUIRE_TURN=true` only with a
  configured provider/static ICE contract and live TURN evidence.

## Health, readiness and metrics

- `/health/live` is process liveness and remains suitable for Render's basic
  process health check.
- `/health/ready` reports `200` only when registry storage is writable and all
  required dependencies are configured. Missing required TURN returns `503`
  with a non-secret reason.
- `/api/relay/status` reports topology, readiness, connected agents/browsers,
  pending requests and active streams. It does not expose tokens or payloads.
- `/metrics` is a bounded plain-text metrics surface containing request,
  rejection, capacity, timeout, provider-failure, persistence-failure and
  streamed-byte counters plus current gauges. It contains no node IDs,
  credentials, paths or request payloads.

## Persistence and retention

`nodes_registry.json` is stored below `RELAY_DATA_DIR`. Registry writes use a
temporary file followed by a forced atomic replacement. If the filesystem does
not support atomic replacement, publication fails closed rather than silently
falling back to an in-place overwrite. Records older than
`RELAY_REGISTRY_TTL_MILLIS` and records beyond the configured cap are removed.
Read/probe/write failures make readiness unhealthy and increment the
`relay_persistence_failures_total` metric.

Atomic file replacement is not a substitute for a durable volume. The current
Render definition deliberately remains a single-instance/free-plan
implementation checkpoint with an ephemeral data directory.

## Deployment, rollback and open acceptance

Local checks for this slice:

```bash
./gradlew :relay:test --tests '*RelayOperationsTest' --rerun-tasks --console=plain
./gradlew :relay:test --rerun-tasks --console=plain
```

Latest local checkpoint: relay **55 tests/7 suites**, app **270 tests/42
suites**, Android-test compilation, artifact parity and lint with zero errors
passed. Debug/release lint reports **102/101 warnings, 2 information**. The
current source-set digest is
`5cd9e3ebc73e243b8c65b2352a65334377b232b52f8356e35b95356d3d5ec64e`; the
relay JAR digest is
`694b7589a3817d9ded1af43692abdf45af20dfa40d9f6e199412a2fae5f099c2`.
Fresh artifact identities are debug APK
`c6e5601eb04a3e700fc191fea5ff1b5733d382fd270279a97b45b757c7aed7ae`,
Android-test APK
`1ef6d25bb0bf0bd3befe7eb6e6a6e488266cc745eba40e82821f22e3360ee7df`, and
unsigned release APK
`6a4fabdac0185e5e46f920e662d7d2d51e0b2a594129c59f05bd17f0027406db`.
Docker image build was not run because `docker` is unavailable in this
workspace.

The image definition uses `npm ci` and its container health check targets
`/health/live`; `.dockerignore` excludes credentials, VCS metadata, agent
state, dependencies and build artifacts.

2026-12-10 revalidation:
- **Already in place (October code):** liveness and readiness are separate, and readiness reports `turn_not_configured` / `registry_persistence_unavailable`. `/metrics` reports counts only. Registry writes are atomic. TURN credentials come only from env through the authenticated route.
- **Fixed:** the operator route `/nodes/{id}/wake` compared `X-Admin-Token` with `!=`, which is not constant-time. It now uses `adminTokenMatches()` (`MessageDigest.isEqual`); a blank `ADMIN_TOKEN` disables the route. `AdminTokenTest` (2).
- **Production note:** `/metrics` and `/api/relay/status` are public (counts only, no identifiers). Whether to put them behind a token is an operator decision for the paid deployment.

Owner actions needed (none can be done from code):
1. Choose the Render plan and add a persistent disk (or approve an external registry store). The free plan with `RELAY_DATA_DIR=/tmp` loses the registry on restart.
2. Provide managed TURN credentials as Render secrets, or confirm that TURN stays optional (`RELAY_REQUIRE_TURN=false`).
3. Set `ADMIN_TOKEN` in Render if operator wake is wanted.
4. Grant access, or run the load, restart and rollback drills against the deployed relay (steps 3–5 below).

Still required before S18 can be `DONE`:

1. Deploy the exact image with operator-provided managed TURN secrets.
2. Verify authenticated agent challenge and browser signaling against the same
   source/assets/protocol version.
3. Run controlled concurrent load and backpressure/rejection measurements.
4. Restart the deployed process and verify the documented reconnect and
   registry behavior; test rollback to the prior compatible image.
5. Run a TURN-required NAT/network test and record cost/capacity thresholds.
6. Use a durable mounted volume or explicitly approve an external registry
   store if restart retention is required.

S18 remains `ACTIVE` until these infrastructure checks are executed. No live
deployment, credentials, cost result or production approval is claimed.
