import { configValue } from '../shared/config';
import { parseServiceAccount, sendPush, type PushMessage, type PushResult, type ServiceAccount } from '../shared/fcm';

/** The relay must have seen the phone offline this long before we alert (it often comes straight back). */
export const OFFLINE_GRACE_MS = 10 * 60_000;
/** At most one offline alert per phone in this window, and at most one per outage. */
export const OFFLINE_ALERT_GAP_MS = 6 * 60 * 60_000;
/** Outages older than this are not alerted (the phone is probably off for good). */
export const OFFLINE_ALERT_MAX_AGE_MS = 24 * 60 * 60_000;

export const OFFLINE_MESSAGE: PushMessage = {
  title: 'Your cloud is offline',
  body: 'Easy Storage Cloud stopped running on this phone. Open the app to start it again.',
  data: { kind: 'node_offline' },
};

export const TEST_MESSAGE: PushMessage = {
  title: 'Test notification',
  body: 'Push notifications from your Easy Storage Cloud dashboard work.',
  data: { kind: 'test' },
};

export async function sendToNode(
  db: D1Database,
  sa: ServiceAccount,
  nodeId: string,
  kind: 'offline' | 'test',
  message: PushMessage,
  fetcher: typeof fetch = fetch,
  now = Date.now(),
): Promise<PushResult | { ok: false; unregistered: false; retryable: false; error: 'no_token' }> {
  const row = await db.prepare('SELECT token FROM push_tokens WHERE node_id = ?1').bind(nodeId).first<{ token: string }>();
  if (!row) return { ok: false, unregistered: false, retryable: false, error: 'no_token' };
  const result = await sendPush(sa, row.token, message, fetcher, now);
  const status = result.ok ? 'sent' : result.unregistered ? 'token_removed' : 'failed';
  const statements = [
    db
      .prepare('INSERT INTO push_log (node_id, kind, at, status, error) VALUES (?1, ?2, ?3, ?4, ?5)')
      .bind(nodeId, kind, now, status, result.ok ? null : result.error.slice(0, 120)),
  ];
  // Only delete the exact token that failed, in case the phone refreshed it meanwhile.
  if (!result.ok && result.unregistered) statements.push(db.prepare('DELETE FROM push_tokens WHERE node_id = ?1 AND token = ?2').bind(nodeId, row.token));
  await db.batch(statements);
  return result;
}

/** Cron: alert phones the relay has seen offline for longer than the grace period. */
export async function runOfflineAlerts(
  db: D1Database,
  rawServiceAccount: string | undefined,
  fetcher: typeof fetch = fetch,
  now = Date.now(),
): Promise<{ checked: number; sent: number }> {
  const sa = parseServiceAccount(rawServiceAccount);
  if (!sa) return { checked: 0, sent: 0 };
  if (!(await configValue<boolean>(db, 'offline_alerts_enabled'))) return { checked: 0, sent: 0 };
  const due = await db
    .prepare(
      `SELECT n.node_id FROM nodes n JOIN push_tokens t ON t.node_id = n.node_id
       WHERE n.relay_online = 0
         AND n.relay_state_at <= ?1 AND n.relay_state_at >= ?2
         AND NOT EXISTS (
           SELECT 1 FROM push_log l
           WHERE l.node_id = n.node_id AND l.kind = 'offline' AND (l.at >= n.relay_state_at OR l.at >= ?3)
         )
       LIMIT 50`,
    )
    .bind(now - OFFLINE_GRACE_MS, now - OFFLINE_ALERT_MAX_AGE_MS, now - OFFLINE_ALERT_GAP_MS)
    .all<{ node_id: string }>();
  let sent = 0;
  for (const { node_id } of due.results) {
    const result = await sendToNode(db, sa, node_id, 'offline', OFFLINE_MESSAGE, fetcher, now);
    if (result.ok) sent++;
  }
  return { checked: due.results.length, sent };
}
