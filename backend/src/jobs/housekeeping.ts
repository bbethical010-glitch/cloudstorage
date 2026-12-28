const DAY = 24 * 60 * 60 * 1000;

/** Retention rules from docs/production/BACKEND_PLAN.md §4. Safe to run often; each delete is indexed. */
export async function runHousekeeping(db: D1Database, now = Date.now()): Promise<void> {
  await db.batch([
    db.prepare('DELETE FROM relay_samples WHERE at < ?1').bind(now - 90 * DAY),
    db.prepare('DELETE FROM node_events WHERE at < ?1').bind(now - 90 * DAY),
    db.prepare('DELETE FROM node_traffic WHERE day < ?1').bind(now - 90 * DAY),
    db.prepare('DELETE FROM nodes WHERE last_seen_at < ?1').bind(now - 365 * DAY),
    db.prepare('DELETE FROM request_nonces WHERE expires_at < ?1').bind(now),
    db.prepare('DELETE FROM auth_challenges WHERE expires_at < ?1').bind(now),
    db.prepare('DELETE FROM rate_limits WHERE window_start < ?1').bind(now - DAY),
    db.prepare('DELETE FROM admin_sessions WHERE expires_at < ?1').bind(now - 7 * DAY),
    db.prepare('DELETE FROM admin_audit WHERE at < ?1').bind(now - 365 * DAY),
    db.prepare("DELETE FROM abuse_reports WHERE status != 'open' AND resolved_at < ?1").bind(now - 365 * DAY),
    db.prepare('DELETE FROM cache WHERE expires_at < ?1').bind(now - DAY),
    db.prepare('DELETE FROM push_log WHERE at < ?1').bind(now - 90 * DAY),
    db.prepare('DELETE FROM notification_deliveries WHERE at < ?1').bind(now - 90 * DAY),
    db.prepare("DELETE FROM notification_campaigns WHERE status IN ('sent', 'cancelled') AND created_at < ?1").bind(now - 365 * DAY),
    db.prepare('DELETE FROM service_errors WHERE last_at < ?1').bind(now - 30 * DAY),
    // 90 days, and never more than the newest 2,000: each can hold 64 KB of log.
    db.prepare('DELETE FROM problem_reports WHERE received_at < MAX(?1, COALESCE((SELECT received_at FROM problem_reports ORDER BY received_at DESC LIMIT 1 OFFSET 1999), 0))').bind(now - 90 * DAY),
    // As the privacy policy says: 90 days after the link went out, or a year after asking if it never did.
    db.prepare("DELETE FROM signups WHERE (status = 'sent' AND sent_at < ?1) OR created_at < ?2").bind(now - 90 * DAY, now - 365 * DAY),
    db.prepare('DELETE FROM push_tokens WHERE node_id NOT IN (SELECT node_id FROM nodes)'),
  ]);
}
