-- Notifications control room: operator-written notifications sent to many phones.

CREATE TABLE notification_campaigns (
  id            TEXT PRIMARY KEY,
  created_at    INTEGER NOT NULL,
  created_by    TEXT NOT NULL,
  title         TEXT NOT NULL,
  body          TEXT NOT NULL,
  channel       TEXT NOT NULL CHECK (channel IN ('announcements', 'cloud_status')),
  priority      TEXT NOT NULL CHECK (priority IN ('normal', 'high')),
  audience      TEXT NOT NULL,              -- JSON, see src/admin/notifications.ts
  status        TEXT NOT NULL CHECK (status IN ('scheduled', 'sending', 'sent', 'cancelled')),
  scheduled_for INTEGER,                    -- null = send immediately
  started_at    INTEGER,
  finished_at   INTEGER,
  total         INTEGER NOT NULL DEFAULT 0,
  sent          INTEGER NOT NULL DEFAULT 0,
  failed        INTEGER NOT NULL DEFAULT 0,
  removed       INTEGER NOT NULL DEFAULT 0, -- tokens FCM reported dead (deleted)
  cancelled_by  TEXT
);
CREATE INDEX notification_campaigns_status ON notification_campaigns(status, scheduled_for);
CREATE INDEX notification_campaigns_created ON notification_campaigns(created_at);

-- Recipients are fixed when sending starts, so the count can't drift mid-send.
CREATE TABLE notification_deliveries (
  campaign_id TEXT NOT NULL,
  node_id     TEXT NOT NULL,
  status      TEXT NOT NULL CHECK (status IN ('pending', 'sent', 'failed', 'token_removed', 'skipped')),
  error       TEXT,
  at          INTEGER,
  PRIMARY KEY (campaign_id, node_id)
);
CREATE INDEX notification_deliveries_pending ON notification_deliveries(campaign_id, status);

CREATE TABLE notification_templates (
  id         TEXT PRIMARY KEY,
  name       TEXT NOT NULL,
  title      TEXT NOT NULL,
  body       TEXT NOT NULL,
  channel    TEXT NOT NULL CHECK (channel IN ('announcements', 'cloud_status')),
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);
