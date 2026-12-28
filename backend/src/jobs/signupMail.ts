import { configValue } from '../shared/config';
import type { AdminEnv } from '../shared/env';
import { emailFor, type Device, type SignupLinks, type SignupMode } from '../shared/signups';

/** Per run (every five minutes): one request to the mailer, and about 120 people an hour. Gmail itself stops at 100 a day. */
export const MAIL_BATCH = 10;
const MINUTE = 60_000;
const MOST_ATTEMPTS = 5;

export const mailerReady = (env: Pick<AdminEnv, 'SIGNUP_MAILER_URL' | 'SIGNUP_MAILER_SECRET'>) =>
  /^(https:\/\/|http:\/\/localhost:)/.test(env.SIGNUP_MAILER_URL ?? '') && (env.SIGNUP_MAILER_SECRET ?? '').length >= 32;

export async function signupLinks(db: D1Database): Promise<SignupLinks> {
  const [mode, groupLink, testLink] = await Promise.all([configValue<SignupMode>(db, 'signup_mode'), configValue<string>(db, 'signup_group_link'), configValue<string>(db, 'signup_test_link')]);
  return { mode, groupLink, testLink };
}

type Row = { id: string; contact: string; device: Device; sends: number; attempts: number };

/**
 * Sends the waiting emails through the owner's Google script (backend/mailer/Code.gs), oldest first. The only place that
 * sends. A row is taken before it is sent, and the script remembers each key, so a lost answer can't mail somebody twice.
 * Whatever goes wrong, the person stays in the list: waiting, or failed where the dashboard shows it.
 */
export async function sendSignupMail(env: Pick<AdminEnv, 'CONTROL_DB' | 'SIGNUP_MAILER_URL' | 'SIGNUP_MAILER_SECRET'>, fetcher: typeof fetch = fetch, now = Date.now()): Promise<{ sent: number; failed: number; waiting: number }> {
  const db = env.CONTROL_DB;
  const done = { sent: 0, failed: 0, waiting: 0 };
  const links = await signupLinks(db);
  if (links.mode === 'collecting') return done;
  // A run that was cut off in the middle.
  await db.prepare("UPDATE signups SET status = 'waiting' WHERE status = 'sending' AND last_attempt_at < ?1").bind(now - 10 * MINUTE).run();
  if (!mailerReady(env)) {
    if (await db.prepare("SELECT 1 FROM signups WHERE status = 'waiting' AND channel = 'email' LIMIT 1").first()) throw new Error('People wait for their link, but the mailer is not set up');
    return done;
  }
  const { results: rows } = await db
    .prepare(
      `UPDATE signups SET status = 'sending', attempts = attempts + 1, last_attempt_at = ?1
       WHERE id IN (SELECT id FROM signups WHERE status = 'waiting' AND channel = 'email' AND next_try_at <= ?1 ORDER BY created_at LIMIT ${MAIL_BATCH})
       RETURNING id, contact, device, sends, attempts`,
    )
    .bind(now)
    .all<Row>();
  if (!rows.length) return done;

  const key = (r: Row) => `${r.id}.${r.sends}`;
  let answers: Record<string, unknown>;
  try {
    // The secret goes in the body: a Google script can't read headers.
    const res = await fetcher(env.SIGNUP_MAILER_URL!, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ secret: env.SIGNUP_MAILER_SECRET, messages: rows.map((r) => ({ key: key(r), to: r.contact, ...emailFor(r.device, links) })) }),
      signal: AbortSignal.timeout(90_000),
    });
    // A Google script answers 200 with a web page when it breaks, so only its own answer counts.
    const answer = (await res.json().catch(() => null)) as { ok?: unknown; results?: Record<string, unknown> } | null;
    if (answer?.ok !== true || !answer.results) throw new Error(`The mailer answered ${res.status} without a result`);
    answers = answer.results;
  } catch (error) {
    // Nobody's fault: the try isn't counted.
    await db.batch(rows.map((r) => db.prepare("UPDATE signups SET status = 'waiting', attempts = attempts - 1, next_try_at = ?2 WHERE id = ?1 AND status = 'sending'").bind(r.id, now + 10 * MINUTE)));
    throw error instanceof Error && error.message.startsWith('The mailer') ? error : new Error('The mailer could not be reached');
  }

  await db.batch(
    rows.map((r) => {
      const answer = answers[key(r)];
      if (answer === 'sent') {
        done.sent++;
        return db.prepare("UPDATE signups SET status = 'sent', attempts = 0, sends = sends + 1, sent_at = ?2, sent_mode = ?3 WHERE id = ?1").bind(r.id, now, links.mode);
      }
      if (answer === 'quota') {
        done.waiting++;
        return db.prepare("UPDATE signups SET status = 'waiting', attempts = attempts - 1, next_try_at = ?2 WHERE id = ?1").bind(r.id, now + 60 * MINUTE);
      }
      if (answer === 'refused' || r.attempts >= MOST_ATTEMPTS) {
        done.failed++;
        return db.prepare("UPDATE signups SET status = 'failed' WHERE id = ?1").bind(r.id);
      }
      done.waiting++;
      return db.prepare("UPDATE signups SET status = 'waiting', next_try_at = ?2 WHERE id = ?1").bind(r.id, now + 15 * MINUTE * r.attempts);
    }),
  );
  return done;
}
