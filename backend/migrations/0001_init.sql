-- Control plane schema v1. Times are Unix epoch milliseconds.
-- Privacy: no file names, paths, file contents or raw IP addresses are ever stored here.
-- IPs appear only as salted hashes (rate limiting, audit), see src/shared/crypto.ts.

-- ── Admin authentication ────────────────────────────────────────────────────
CREATE TABLE admin_credentials (
  id            TEXT PRIMARY KEY,          -- WebAuthn credential ID (base64url)
  public_key    TEXT NOT NULL,             -- COSE public key (base64url)
  counter       INTEGER NOT NULL DEFAULT 0,
  transports    TEXT,                      -- JSON array
  device_type   TEXT,
  backed_up     INTEGER NOT NULL DEFAULT 0,
  name          TEXT NOT NULL,
  created_at    INTEGER NOT NULL,
  last_used_at  INTEGER
);

CREATE TABLE admin_sessions (
  token_hash     TEXT PRIMARY KEY,         -- SHA-256 of the cookie token; the token itself is never stored
  credential_id  TEXT NOT NULL,
  created_at     INTEGER NOT NULL,
  last_seen_at   INTEGER NOT NULL,
  expires_at     INTEGER NOT NULL,         -- absolute expiry
  stepup_at      INTEGER,                  -- last fresh passkey confirmation
  user_agent     TEXT,
  ip_hash        TEXT,
  revoked_at     INTEGER
);
CREATE INDEX admin_sessions_expiry ON admin_sessions(expires_at);

CREATE TABLE auth_challenges (
  id           TEXT PRIMARY KEY,
  purpose      TEXT NOT NULL,              -- setup | login | stepup | add_passkey
  challenge    TEXT NOT NULL,
  session_hash TEXT,                       -- bound session for stepup/add_passkey
  expires_at   INTEGER NOT NULL
);

CREATE TABLE admin_meta (
  key        TEXT PRIMARY KEY,
  value      TEXT NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE rate_limits (
  key          TEXT PRIMARY KEY,
  window_start INTEGER NOT NULL,
  count        INTEGER NOT NULL
);

CREATE TABLE admin_audit (
  id       INTEGER PRIMARY KEY AUTOINCREMENT,
  at       INTEGER NOT NULL,
  actor    TEXT,                           -- passkey name, or NULL for anonymous attempts
  action   TEXT NOT NULL,
  target   TEXT,
  detail   TEXT,
  ip_hash  TEXT,
  outcome  TEXT NOT NULL                   -- ok | denied | failed
);
CREATE INDEX admin_audit_at ON admin_audit(at);

-- ── Relay monitoring (probes of the public /api/relay/status and /metrics) ──
CREATE TABLE relay_samples (
  at                 INTEGER PRIMARY KEY,
  ok                 INTEGER NOT NULL,
  http_status        INTEGER,
  latency_ms         INTEGER,
  cold_start         INTEGER NOT NULL DEFAULT 0,
  restarted          INTEGER NOT NULL DEFAULT 0,  -- counters went backwards since the previous sample
  ready              INTEGER,
  degraded_reasons   TEXT,
  connected_nodes    INTEGER,
  connected_browsers INTEGER,
  pending_requests   INTEGER,
  active_streams     INTEGER,
  metrics            TEXT,                        -- JSON of the raw counters
  d_requests         INTEGER,                     -- deltas since the previous sample (reset-aware)
  d_streamed_bytes   INTEGER,
  d_rejections       INTEGER,
  d_timeouts         INTEGER,
  error              TEXT,
  trigger            TEXT NOT NULL DEFAULT 'cron'  -- cron | manual
);

-- ── Fleet (phones) ──────────────────────────────────────────────────────────
CREATE TABLE nodes (
  node_id               TEXT PRIMARY KEY,         -- SHA-256 of the node public key (hex, upper case)
  public_key            TEXT NOT NULL,            -- SPKI, base64url
  first_seen_at         INTEGER NOT NULL,
  last_seen_at          INTEGER NOT NULL,
  app_version_name      TEXT,
  app_version_code      INTEGER,
  android_sdk           INTEGER,
  manufacturer          TEXT,
  model                 TEXT,
  notifications_enabled INTEGER NOT NULL DEFAULT 0,
  relay_online          INTEGER,
  relay_state_at        INTEGER
);
CREATE INDEX nodes_last_seen ON nodes(last_seen_at);

CREATE TABLE request_nonces (
  nonce      TEXT PRIMARY KEY,
  expires_at INTEGER NOT NULL
);

CREATE TABLE node_events (
  id      INTEGER PRIMARY KEY AUTOINCREMENT,
  node_id TEXT NOT NULL,
  at      INTEGER NOT NULL,
  type    TEXT NOT NULL,                  -- checkin | relay_online | relay_offline
  detail  TEXT
);
CREATE INDEX node_events_at ON node_events(at);
CREATE INDEX node_events_node ON node_events(node_id, at);

-- ── Remote configuration ────────────────────────────────────────────────────
CREATE TABLE config (
  key        TEXT PRIMARY KEY,
  value      TEXT NOT NULL,                -- JSON
  updated_at INTEGER NOT NULL,
  updated_by TEXT
);

-- ── Abuse handling ──────────────────────────────────────────────────────────
CREATE TABLE blocklist (
  id         INTEGER PRIMARY KEY AUTOINCREMENT,
  kind       TEXT NOT NULL CHECK (kind IN ('node', 'share')),
  value      TEXT NOT NULL,
  reason     TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  created_by TEXT NOT NULL,
  removed_at INTEGER,
  removed_by TEXT
);
CREATE UNIQUE INDEX blocklist_active ON blocklist(kind, value) WHERE removed_at IS NULL;

CREATE TABLE abuse_reports (
  id          TEXT PRIMARY KEY,
  created_at  INTEGER NOT NULL,
  link        TEXT NOT NULL,
  category    TEXT NOT NULL,
  details     TEXT,
  contact     TEXT,
  status      TEXT NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'actioned', 'rejected')),
  resolved_at INTEGER,
  resolved_by TEXT,
  resolution  TEXT,
  ip_hash     TEXT
);
CREATE INDEX abuse_reports_status ON abuse_reports(status, created_at);

-- ── Credentials bookkeeping (never values) and integration cache ────────────
CREATE TABLE credential_meta (
  name       TEXT PRIMARY KEY,
  rotated_at INTEGER,
  note       TEXT
);

CREATE TABLE cache (
  key        TEXT PRIMARY KEY,
  value      TEXT NOT NULL,
  fetched_at INTEGER NOT NULL,
  expires_at INTEGER NOT NULL
);
