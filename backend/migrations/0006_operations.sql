-- What went wrong inside the Workers, one row per kind of failure. Never request bodies, node IDs or addresses.
CREATE TABLE service_errors (
  key      TEXT PRIMARY KEY,             -- source + route + error name
  source   TEXT NOT NULL,                -- api | admin | job
  route    TEXT NOT NULL,                -- route pattern or job name
  message  TEXT NOT NULL,
  count    INTEGER NOT NULL DEFAULT 1,
  first_at INTEGER NOT NULL,
  last_at  INTEGER NOT NULL
);
CREATE INDEX service_errors_last ON service_errors(last_at);
