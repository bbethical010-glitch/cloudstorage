-- Push notifications through Firebase Cloud Messaging.
-- One FCM registration token per phone, kept only while notifications are allowed on it.
CREATE TABLE push_tokens (
  node_id    TEXT PRIMARY KEY,
  token      TEXT NOT NULL,
  updated_at INTEGER NOT NULL
);

-- What was sent, for rate limits and the dashboard. No message bodies beyond the kind.
CREATE TABLE push_log (
  id      INTEGER PRIMARY KEY AUTOINCREMENT,
  node_id TEXT NOT NULL,
  kind    TEXT NOT NULL,                 -- offline | test
  at      INTEGER NOT NULL,
  status  TEXT NOT NULL,                 -- sent | failed | token_removed
  error   TEXT
);
CREATE INDEX push_log_node ON push_log(node_id, kind, at);
CREATE INDEX push_log_at ON push_log(at);
