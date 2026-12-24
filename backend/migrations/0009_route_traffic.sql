-- How much data went straight between devices, over TURN, and through the relay. Amounts only, never file names.
-- A phone or computer reports totals that only grow; the newest ones are kept here to work out the difference.
-- NULL until it has reported once.
ALTER TABLE nodes ADD COLUMN traffic_direct INTEGER;
ALTER TABLE nodes ADD COLUMN traffic_turn INTEGER;
ALTER TABLE nodes ADD COLUMN traffic_relay INTEGER;
CREATE TABLE node_traffic (
  day     INTEGER NOT NULL,   -- start of the UTC day, ms
  node_id TEXT    NOT NULL,
  direct  INTEGER NOT NULL DEFAULT 0,
  turn    INTEGER NOT NULL DEFAULT 0,
  relay   INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (day, node_id)
);
CREATE INDEX node_traffic_node ON node_traffic(node_id);
