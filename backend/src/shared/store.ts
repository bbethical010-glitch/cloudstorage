/** Small D1 helpers shared by both Workers. */

/**
 * Fixed-window counter. Returns true when the call is allowed.
 * The read-modify-write is a single statement, so concurrent requests can't both slip through.
 */
export async function rateLimit(db: D1Database, key: string, limit: number, windowMs: number, now = Date.now()): Promise<boolean> {
  const windowStart = now - (now % windowMs);
  const row = await db
    .prepare(
      `INSERT INTO rate_limits (key, window_start, count) VALUES (?1, ?2, 1)
       ON CONFLICT(key) DO UPDATE SET
         count = CASE WHEN rate_limits.window_start = ?2 THEN rate_limits.count + 1 ELSE 1 END,
         window_start = ?2
       RETURNING count`,
    )
    .bind(key, windowStart)
    .first<{ count: number }>();
  return (row?.count ?? 1) <= limit;
}

/** Records a nonce once. Returns false if it was already used (replay). */
export async function consumeNonce(db: D1Database, nonce: string, ttlMs: number, now = Date.now()): Promise<boolean> {
  const result = await db
    .prepare('INSERT INTO request_nonces (nonce, expires_at) VALUES (?1, ?2) ON CONFLICT(nonce) DO NOTHING')
    .bind(nonce, now + ttlMs)
    .run();
  return (result.meta.changes ?? 0) === 1;
}

export interface AuditEntry {
  actor: string | null;
  action: string;
  target?: string | null;
  detail?: string | null;
  ipHash?: string | null;
  outcome: 'ok' | 'denied' | 'failed';
}

export async function audit(db: D1Database, entry: AuditEntry, now = Date.now()): Promise<void> {
  await db
    .prepare('INSERT INTO admin_audit (at, actor, action, target, detail, ip_hash, outcome) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)')
    .bind(now, entry.actor, entry.action, entry.target ?? null, entry.detail?.slice(0, 500) ?? null, entry.ipHash ?? null, entry.outcome)
    .run();
}

export function clientIp(request: Request): string | null {
  return request.headers.get('CF-Connecting-IP');
}
