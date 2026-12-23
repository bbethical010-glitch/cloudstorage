import { configValue } from '../shared/config';
import { parseServiceAccount } from '../shared/fcm';
import { sendToNode } from './pushAlerts';

/**
 * Tells the operator, on their own phone, when something needs them. One notification per problem, and one when a service
 * is back. The phone is chosen on the Devices page; without one nothing is sent.
 *
 * These come from Cloudflare through Google, so they can't report that Cloudflare or this job itself has stopped. An outside
 * monitor on `GET /v1/health/jobs` covers that.
 */
export const HEARTBEAT_KEY = 'jobs_heartbeat';
/** The job runs every 5 minutes; three missed runs mean it has stopped. */
export const HEARTBEAT_STALE_MS = 20 * 60_000;
const STATE_KEY = 'operator_alerts';
/** A problem that keeps coming back is not repeated sooner than this. */
export const REPEAT_MS = 6 * 60 * 60_000;
const HOUR = 60 * 60_000;

interface AlertState {
  /** Services reported as down and not yet reported as back. */
  down: string[];
  /** When each kind of problem was last sent. */
  sent: Record<string, number>;
  apiFailures: number;
}
const NO_STATE: AlertState = { down: [], sent: {}, apiFailures: 0 };

interface Alert {
  kind: string;
  title: string;
  body: string;
}

async function putMeta(db: D1Database, key: string, value: string, now: number): Promise<void> {
  await db
    .prepare('INSERT INTO admin_meta (key, value, updated_at) VALUES (?1, ?2, ?3) ON CONFLICT(key) DO UPDATE SET value = ?2, updated_at = ?3')
    .bind(key, value, now)
    .run();
}

export const beat = (db: D1Database, now: number): Promise<void> => putMeta(db, HEARTBEAT_KEY, String(now), now);

export async function lastBeat(db: D1Database): Promise<number | null> {
  const row = await db.prepare('SELECT updated_at AS at FROM admin_meta WHERE key = ?1').bind(HEARTBEAT_KEY).first<{ at: number }>();
  return row?.at ?? null;
}

async function readState(db: D1Database): Promise<AlertState> {
  const row = await db.prepare('SELECT value FROM admin_meta WHERE key = ?1').bind(STATE_KEY).first<{ value: string }>();
  return row ? { ...NO_STATE, ...(JSON.parse(row.value) as Partial<AlertState>) } : { ...NO_STATE };
}

const plural = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`;

export async function runOperatorAlerts(
  db: D1Database,
  rawServiceAccount: string | undefined,
  apiReachable: () => Promise<boolean>,
  fetcher: typeof fetch = fetch,
  now = Date.now(),
): Promise<{ sent: string[] }> {
  const nodeId = await configValue<string>(db, 'operator_alert_node');
  const sa = parseServiceAccount(rawServiceAccount);
  if (!nodeId || !sa) return { sent: [] };

  const [state, reachable, samples, counts] = await Promise.all([
    readState(db),
    apiReachable().catch(() => false),
    db.prepare('SELECT ok, error FROM relay_samples ORDER BY at DESC LIMIT 2').all<{ ok: number; error: string | null }>(),
    db
      .prepare(
        `SELECT (SELECT COUNT(*) FROM abuse_reports WHERE status = 'open' AND created_at > ?1) AS reports,
                (SELECT COUNT(*) FROM admin_audit WHERE outcome != 'ok' AND action LIKE 'auth.%' AND at > ?2) AS signins,
                (SELECT COUNT(*) FROM service_errors WHERE last_at > ?3) AS errors,
                (SELECT source || ' ' || route FROM service_errors WHERE last_at > ?3 ORDER BY last_at DESC LIMIT 1) AS latest_error,
                (SELECT COUNT(*) FROM problem_reports WHERE status = 'open' AND received_at > ?1) AS problems,
                (SELECT title FROM problem_reports WHERE status = 'open' AND received_at > ?1 ORDER BY received_at DESC LIMIT 1) AS latest_problem`,
      )
      .bind(now - HOUR, now - HOUR, now - HOUR)
      .first<{ reports: number; signins: number; errors: number; latest_error: string | null; problems: number; latest_problem: string | null }>(),
  ]);
  const next: AlertState = { down: [...state.down], sent: { ...state.sent }, apiFailures: reachable ? 0 : state.apiFailures + 1 };

  const due: { alert: Alert; done: () => void }[] = [];
  const service = (kind: string, isDown: boolean, isBack: boolean, down: Omit<Alert, 'kind'>, back: Omit<Alert, 'kind'>) => {
    if (isDown && !state.down.includes(kind)) due.push({ alert: { kind, ...down }, done: () => next.down.push(kind) });
    if (isBack && state.down.includes(kind)) due.push({ alert: { kind, ...back }, done: () => (next.down = next.down.filter((k) => k !== kind)) });
  };
  const event = (kind: string, happened: boolean, title: string, body: string) => {
    if (happened && now - (state.sent[kind] ?? 0) >= REPEAT_MS) due.push({ alert: { kind, title, body }, done: () => (next.sent[kind] = now) });
  };

  // Two failures in a row: one lost request is no outage. The probe asks again 5 minutes after a failure.
  const probes = samples.results;
  service(
    'relay',
    probes.length === 2 && probes.every((p) => !p.ok),
    probes[0]?.ok === 1,
    { title: 'The relay is down', body: `Nobody can reach their files from a browser. Last answer: ${probes[0]?.error ?? 'none'}.` },
    { title: 'The relay is back', body: 'Browsers can reach phones and computers again.' },
  );
  service(
    'control_api',
    next.apiFailures >= 2,
    reachable,
    { title: 'The control API is down', body: 'Phones cannot check in, and the relay cannot read the blocklist.' },
    { title: 'The control API is back', body: 'Phones can check in again.' },
  );
  event('abuse', (counts?.reports ?? 0) > 0, 'New abuse report', `${plural(counts?.reports ?? 0, 'report', 'reports')} in the last hour. Open the dashboard to review.`);
  event('signins', (counts?.signins ?? 0) >= 5, 'Failed dashboard sign-ins', `${counts?.signins} failed attempts in the last hour. Check the audit log.`);
  event('problems', (counts?.problems ?? 0) > 0, 'People reported a problem', `${plural(counts?.problems ?? 0, 'report', 'reports')} in the last hour. Latest: ${counts?.latest_problem}.`);
  event('errors', (counts?.errors ?? 0) > 0, 'The backend ran into errors', `Latest: ${counts?.latest_error}. See the dashboard overview.`);

  const sent: string[] = [];
  for (const { alert, done } of due) {
    const result = await sendToNode(
      db, sa, nodeId, 'operator',
      { title: alert.title, body: alert.body, data: { kind: 'operator', tag: `operator_${alert.kind}` } },
      fetcher, now,
    );
    // Not marked as sent when it failed, so the next run tries again.
    if (result.ok) {
      done();
      sent.push(alert.kind);
    }
  }
  const value = JSON.stringify(next);
  if (value !== JSON.stringify(state)) await putMeta(db, STATE_KEY, value, now);
  return { sent };
}
