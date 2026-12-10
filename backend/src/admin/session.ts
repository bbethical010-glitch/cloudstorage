import { randomToken, sha256Hex } from '../shared/crypto';

export const SESSION_COOKIE = '__Host-esc_session';
export const SESSION_IDLE_MS = 30 * 60 * 1000;
export const SESSION_ABSOLUTE_MS = 12 * 60 * 60 * 1000;
export const STEPUP_WINDOW_MS = 5 * 60 * 1000;

export interface AdminSession {
  tokenHash: string;
  credentialId: string;
  passkeyName: string;
  createdAt: number;
  expiresAt: number;
  idleExpiresAt: number;
  stepupAt: number | null;
}

export function sessionCookie(token: string, maxAgeSec: number): string {
  return `${SESSION_COOKIE}=${token}; Path=/; HttpOnly; Secure; SameSite=Strict; Max-Age=${maxAgeSec}`;
}

export function clearSessionCookie(): string {
  return `${SESSION_COOKIE}=; Path=/; HttpOnly; Secure; SameSite=Strict; Max-Age=0`;
}

export function readSessionToken(request: Request): string | null {
  const header = request.headers.get('Cookie');
  if (!header) return null;
  for (const part of header.split(';')) {
    const [name, ...rest] = part.trim().split('=');
    if (name === SESSION_COOKIE) {
      const value = rest.join('=');
      return /^[A-Za-z0-9_-]{32,128}$/.test(value) ? value : null;
    }
  }
  return null;
}

export async function createSession(
  db: D1Database,
  credentialId: string,
  meta: { userAgent: string | null; ipHash: string | null },
  now = Date.now(),
): Promise<{ token: string; expiresAt: number }> {
  const token = randomToken(32);
  const tokenHash = await sha256Hex(token);
  const expiresAt = now + SESSION_ABSOLUTE_MS;
  await db
    .prepare(
      `INSERT INTO admin_sessions (token_hash, credential_id, created_at, last_seen_at, expires_at, stepup_at, user_agent, ip_hash)
       VALUES (?1, ?2, ?3, ?3, ?4, ?3, ?5, ?6)`,
    )
    .bind(tokenHash, credentialId, now, expiresAt, meta.userAgent?.slice(0, 200) ?? null, meta.ipHash)
    .run();
  return { token, expiresAt };
}

export async function loadSession(db: D1Database, token: string, now = Date.now()): Promise<AdminSession | null> {
  const tokenHash = await sha256Hex(token);
  const row = await db
    .prepare(
      `SELECT s.token_hash, s.credential_id, s.created_at, s.last_seen_at, s.expires_at, s.stepup_at, c.name AS passkey_name
       FROM admin_sessions s JOIN admin_credentials c ON c.id = s.credential_id
       WHERE s.token_hash = ?1 AND s.revoked_at IS NULL`,
    )
    .bind(tokenHash)
    .first<{
      token_hash: string;
      credential_id: string;
      created_at: number;
      last_seen_at: number;
      expires_at: number;
      stepup_at: number | null;
      passkey_name: string;
    }>();
  if (!row) return null;
  if (now >= row.expires_at || now - row.last_seen_at >= SESSION_IDLE_MS) return null;
  // Sliding idle window; write at most once a minute.
  let lastSeen = row.last_seen_at;
  if (now - row.last_seen_at > 60_000) {
    await db.prepare('UPDATE admin_sessions SET last_seen_at = ?1 WHERE token_hash = ?2').bind(now, tokenHash).run();
    lastSeen = now;
  }
  return {
    tokenHash,
    credentialId: row.credential_id,
    passkeyName: row.passkey_name,
    createdAt: row.created_at,
    expiresAt: row.expires_at,
    idleExpiresAt: Math.min(row.expires_at, lastSeen + SESSION_IDLE_MS),
    stepupAt: row.stepup_at,
  };
}

export function stepUpValid(session: AdminSession, now = Date.now()): boolean {
  return session.stepupAt !== null && now - session.stepupAt < STEPUP_WINDOW_MS;
}

export async function revokeSession(db: D1Database, tokenHash: string, now = Date.now()): Promise<void> {
  await db.prepare('UPDATE admin_sessions SET revoked_at = ?1 WHERE token_hash = ?2 AND revoked_at IS NULL').bind(now, tokenHash).run();
}
