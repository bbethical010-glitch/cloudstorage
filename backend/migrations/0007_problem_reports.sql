-- What people send with "Report this problem" in the app. Not linked to a phone: no node ID, address or name.
CREATE TABLE problem_reports (
  id               TEXT PRIMARY KEY,     -- made by the phone, so sending the same report twice stores it once
  received_at      INTEGER NOT NULL,
  happened_at      INTEGER NOT NULL,
  kind             TEXT NOT NULL,        -- error | crash | manual
  title            TEXT NOT NULL,        -- the app's own words on the screen
  code             TEXT NOT NULL,        -- operation and kind of error, or the exception and where it was thrown
  screen           TEXT NOT NULL,
  note             TEXT,                 -- what the person typed
  app_version_name TEXT,
  app_version_code INTEGER,
  android_sdk      INTEGER,
  device           TEXT,                 -- only when the person ticked it
  logs             TEXT NOT NULL,
  status           TEXT NOT NULL DEFAULT 'open',  -- open | resolved
  resolved_at      INTEGER,
  resolved_by      TEXT
);
CREATE INDEX problem_reports_group ON problem_reports(status, kind, title, code);
CREATE INDEX problem_reports_received ON problem_reports(received_at);
