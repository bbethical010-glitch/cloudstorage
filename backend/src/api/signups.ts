import type { SignupMode } from '../shared/signups';
import { cleanEmail, cleanPhone, DEVICES, MOST_SENDS, type Channel, type Device } from '../shared/signups';

/** Many phones on one mobile network share an address, so this is looser than for reports; the robot check does the rest. */
export const SIGNUPS_PER_HOUR = 20;
export const SIGNUPS_PER_DAY = 500;

export interface Signup {
  device: Device;
  channel: Channel;
  contact: string;
}

export function readSignup(body: Record<string, unknown>): Signup | 'invalid_contact' | null {
  const device = DEVICES.find((d) => d === body.device);
  const channel = body.channel === 'email' || body.channel === 'whatsapp' ? body.channel : null;
  if (!device || !channel) return null;
  const contact = channel === 'email' ? cleanEmail(body.contact) : cleanPhone(body.contact);
  return contact ? { device, channel, contact } : 'invalid_contact';
}

/**
 * Stores a person once. Asking again changes nothing, except: a new device or a new kind of link is sent as well (a few
 * times at most), and one that failed is tried again.
 */
export function signupStatement(db: D1Database, id: string, s: Signup, mode: SignupMode, now: number): D1PreparedStatement {
  const again = `(signups.status = 'failed' OR (signups.status = 'sent' AND signups.sends < ${MOST_SENDS} AND (signups.device != ?3 OR (signups.sent_mode IS NOT ?6 AND ?6 != 'collecting'))))`;
  return db
    .prepare(
      `INSERT INTO signups (id, created_at, device, channel, contact) VALUES (?1, ?2, ?3, ?4, ?5)
       ON CONFLICT(channel, contact) DO UPDATE SET
         status = CASE WHEN ${again} THEN 'waiting' ELSE signups.status END,
         attempts = CASE WHEN ${again} THEN 0 ELSE signups.attempts END,
         next_try_at = CASE WHEN ${again} THEN 0 ELSE signups.next_try_at END,
         created_at = CASE WHEN ${again} THEN ?2 ELSE signups.created_at END,
         device = CASE WHEN signups.status IN ('waiting', 'failed') OR ${again} THEN ?3 ELSE signups.device END`,
    )
    .bind(id, now, s.device, s.channel, s.contact, mode);
}

/** Cloudflare Turnstile. True only when Cloudflare says that this answer came from a person; throws when it can't be asked. */
export async function passedRobotCheck(secret: string, token: unknown, ip: string | null, fetcher: typeof fetch = fetch): Promise<boolean> {
  if (typeof token !== 'string' || !token || token.length > 2048) return false;
  const res = await fetcher('https://challenges.cloudflare.com/turnstile/v0/siteverify', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ secret, response: token, ...(ip ? { remoteip: ip } : {}) }),
    signal: AbortSignal.timeout(10_000),
  });
  if (!res.ok) throw new Error(`robot check answered ${res.status}`);
  return ((await res.json()) as { success?: unknown }).success === true;
}
