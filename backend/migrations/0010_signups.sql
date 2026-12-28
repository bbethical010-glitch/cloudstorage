-- People who asked on the website for their Enablit link, and how they want it. Never copied into the audit log or error notes.
CREATE TABLE signups (
  id              TEXT PRIMARY KEY,
  created_at      INTEGER NOT NULL,
  device          TEXT NOT NULL,                    -- android | windows | macos: where their drive plugs in
  channel         TEXT NOT NULL,                    -- email | whatsapp
  contact         TEXT NOT NULL,                    -- address in lower case, or the number as +919876543210
  status          TEXT NOT NULL DEFAULT 'waiting',  -- waiting | sending | sent | failed
  attempts        INTEGER NOT NULL DEFAULT 0,       -- tries since it was last waiting for a first time
  sends           INTEGER NOT NULL DEFAULT 0,       -- links really sent, so nobody can have one address flooded
  next_try_at     INTEGER NOT NULL DEFAULT 0,
  last_attempt_at INTEGER,
  sent_at         INTEGER,
  sent_mode       TEXT,                             -- early | launched: which link they have
  UNIQUE (channel, contact)
);
CREATE INDEX signups_status ON signups(status, channel, next_try_at);
