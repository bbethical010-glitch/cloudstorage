-- Production releases on Google Play, as last read by the Play sync (src/jobs/playSync.ts).
-- Kept for good: a row that is gone could be announced a second time.
CREATE TABLE play_releases (
  version_code          INTEGER PRIMARY KEY,
  name                  TEXT,
  state                 TEXT NOT NULL,     -- not_sent | in_review | approved | rejected | queued | published | rolling_out | halted | live | replaced
  rollout               REAL,              -- share of people who get it, while rolling out or halted
  several_versions      INTEGER NOT NULL DEFAULT 0, -- the release serves more than one versionCode: nothing is automatic
  first_seen_at         INTEGER NOT NULL,
  live_since            INTEGER,           -- fully rolled out since; null whenever it is not
  announcement          TEXT,              -- null = not decided | sent | baseline | off | no_push
  campaign_id           TEXT,
  required_requested_at INTEGER,           -- "Require this update" was switched on
  required_requested_by TEXT,
  required_at           INTEGER            -- the minimum version was raised to it (happens once)
);
