import { Hono } from 'hono';
import { checkTogether, CONFIG_DEFINITIONS, ConfigError, configValue, definitionFor, readConfig } from '../shared/config';
import { audit, rateLimit } from '../shared/store';
import { probeIsDue, probeRelay } from '../jobs/relayProbe';
import { actorOf, apiError, readJson, requireSession, requireStepUp, type AdminApp, type AdminContext } from './context';
import { mailerReady } from '../jobs/signupMail';
import { apiHealth, githubSummary, renderSummary } from './integrations';
import { parseServiceAccount, serviceAccountProblem } from '../shared/fcm';
import { sendToNode, TEST_MESSAGE } from '../jobs/pushAlerts';
import { newestLive, readMeta, readReleases } from '../jobs/playSync';

const HOUR = 60 * 60 * 1000;
const DAY = 24 * HOUR;
const RANGES: Record<string, { span: number; bucket: number }> = {
  '24h': { span: DAY, bucket: HOUR },
  '7d': { span: 7 * DAY, bucket: 6 * HOUR },
  '30d': { span: 30 * DAY, bucket: DAY },
};

export function percentile(sorted: number[], p: number): number | null {
  if (sorted.length === 0) return null;
  const index = Math.min(sorted.length - 1, Math.max(0, Math.ceil((p / 100) * sorted.length) - 1));
  return sorted[index];
}

interface SampleRow {
  at: number;
  ok: number;
  http_status: number | null;
  latency_ms: number | null;
  cold_start: number;
  restarted: number;
  ready: number | null;
  degraded_reasons: string | null;
  connected_nodes: number | null;
  connected_browsers: number | null;
  pending_requests: number | null;
  active_streams: number | null;
  d_requests: number | null;
  d_streamed_bytes: number | null;
  d_rejections: number | null;
  d_timeouts: number | null;
  error: string | null;
  trigger: string;
}

async function samplesSince(db: D1Database, since: number): Promise<SampleRow[]> {
  const rows = await db
    .prepare(
      `SELECT at, ok, http_status, latency_ms, cold_start, restarted, ready, degraded_reasons, connected_nodes, connected_browsers,
              pending_requests, active_streams, d_requests, d_streamed_bytes, d_rejections, d_timeouts, error, trigger
       FROM relay_samples WHERE at >= ?1 ORDER BY at`,
    )
    .bind(since)
    .all<SampleRow>();
  return rows.results;
}

function relayStats(samples: SampleRow[]) {
  const okLatencies = samples.filter((s) => s.ok && s.latency_ms !== null && !s.cold_start).map((s) => s.latency_ms!).sort((a, b) => a - b);
  const sum = (pick: (s: SampleRow) => number | null) => samples.reduce((acc, s) => acc + (pick(s) ?? 0), 0);
  return {
    samples: samples.length,
    uptime: samples.length ? samples.filter((s) => s.ok).length / samples.length : null,
    latencyP50: percentile(okLatencies, 50),
    latencyP95: percentile(okLatencies, 95),
    coldStarts: samples.filter((s) => s.cold_start).length,
    restarts: samples.filter((s) => s.restarted).length,
    failures: samples.filter((s) => !s.ok).length,
    requests: sum((s) => s.d_requests),
    streamedBytes: sum((s) => s.d_streamed_bytes),
    rejections: sum((s) => s.d_rejections),
    timeouts: sum((s) => s.d_timeouts),
  };
}

function latestSample(row: SampleRow | null) {
  if (!row) return null;
  return {
    at: row.at,
    ok: row.ok === 1,
    httpStatus: row.http_status,
    latencyMs: row.latency_ms,
    coldStart: row.cold_start === 1,
    ready: row.ready === null ? null : row.ready === 1,
    degradedReasons: row.degraded_reasons ? (JSON.parse(row.degraded_reasons) as string[]) : [],
    connectedNodes: row.connected_nodes,
    connectedBrowsers: row.connected_browsers,
    pendingRequests: row.pending_requests,
    activeStreams: row.active_streams,
    error: row.error,
    trigger: row.trigger,
  };
}

async function count(db: D1Database, sql: string, ...binds: unknown[]): Promise<number> {
  const row = await db.prepare(sql).bind(...binds).first<{ n: number }>();
  return row?.n ?? 0;
}

type RelayTurnStatus = { configured: boolean | null; sampledAt: number | null };

/** TURN state as the relay last reported it on /metrics (`relay_turn_configured`), from the newest probe sample. */
async function relayTurnStatus(db: D1Database): Promise<RelayTurnStatus> {
  const row = await db
    .prepare('SELECT at, metrics FROM relay_samples WHERE metrics IS NOT NULL ORDER BY at DESC LIMIT 1')
    .first<{ at: number; metrics: string }>();
  if (!row) return { configured: null, sampledAt: null };
  try {
    const value = (JSON.parse(row.metrics) as Record<string, number>).relay_turn_configured;
    return { configured: value === undefined ? null : value === 1, sampledAt: row.at };
  } catch {
    return { configured: null, sampledAt: row.at };
  }
}

function credentialsReport(
  c: AdminContext,
  apiHealthData: { relayIngestConfigured: boolean; ipSaltConfigured: boolean; robotCheckConfigured?: boolean } | null,
  setupConsumed: boolean,
  turn: RelayTurnStatus = { configured: null, sampledAt: null },
) {
  const env = c.env;
  const isLocal = env.RP_ID === 'localhost';
  type Item = { name: string; purpose: string; location: string; status: 'configured' | 'missing' | 'optional_missing' | 'external' | 'action'; detail: string; rotateDays: number | null };
  const items: Item[] = [
    {
      name: 'ADMIN_SETUP_TOKEN',
      purpose: 'Enrolls the first passkey',
      location: 'Worker secret (admin)',
      status: env.ADMIN_SETUP_TOKEN ? (setupConsumed ? 'action' : 'configured') : 'missing',
      detail: env.ADMIN_SETUP_TOKEN
        ? setupConsumed
          ? 'Already used. Delete it with `wrangler secret delete ADMIN_SETUP_TOKEN`; set a new one only for lockout recovery.'
          : 'Waiting for first passkey enrollment.'
        : setupConsumed
          ? 'Removed after use, as recommended.'
          : 'Needed once to enroll the first passkey.',
      rotateDays: null,
    },
    {
      name: 'IP_HASH_SALT',
      purpose: 'Salts IP hashes used for rate limits and the audit log',
      location: 'Worker secret (admin and API)',
      status: env.IP_HASH_SALT ? 'configured' : 'missing',
      detail: env.IP_HASH_SALT ? 'Set on the admin Worker.' : 'Without it, IP hashes are reversible by brute force.',
      rotateDays: 365,
    },
    {
      name: 'RELAY_HMAC_SECRET',
      purpose: 'Signs relay → control API calls',
      location: 'Worker secret (API) + Render env',
      status: apiHealthData ? (apiHealthData.relayIngestConfigured ? 'configured' : 'missing') : 'external',
      detail: apiHealthData ? (apiHealthData.relayIngestConfigured ? 'Set on the control API Worker.' : 'Relay events are refused until it is set.') : 'Control API not reachable from here.',
      rotateDays: 180,
    },
    {
      name: 'Cloudflare Access',
      purpose: 'Outer sign-in in front of this dashboard',
      location: 'Zero Trust → Access application',
      status: env.ACCESS_TEAM_DOMAIN && env.ACCESS_AUD ? 'configured' : isLocal ? 'optional_missing' : 'missing',
      detail: env.ACCESS_TEAM_DOMAIN && env.ACCESS_AUD ? 'Every request must carry a valid Access token.' : 'Set ACCESS_TEAM_DOMAIN and ACCESS_AUD after enabling Access on this Worker.',
      rotateDays: null,
    },
    {
      name: 'GITHUB_TOKEN',
      purpose: 'CI, pull request and release data',
      location: 'Worker secret (admin)',
      status: env.GITHUB_TOKEN ? 'configured' : 'optional_missing',
      detail: env.GITHUB_TOKEN ? 'Fine-grained, read-only token.' : 'Optional for a public repository; required if it is private.',
      rotateDays: 90,
    },
    {
      name: 'RENDER_API_KEY',
      purpose: 'Relay deploy history',
      location: 'Worker secret (admin)',
      status: env.RENDER_API_KEY && env.RENDER_SERVICE_ID ? 'configured' : 'optional_missing',
      detail: env.RENDER_API_KEY && env.RENDER_SERVICE_ID ? 'Deploys are read every 5 minutes at most.' : 'Optional. Also needs RENDER_SERVICE_ID.',
      rotateDays: 180,
    },
    {
      name: 'TURN_SHARED_SECRET',
      purpose: 'Short-lived TURN credentials',
      location: 'Render env + coturn (never here)',
      status: turn.configured === true ? 'configured' : turn.configured === false ? 'missing' : 'external',
      detail:
        turn.configured === true
          ? 'The relay reports TURN configured (relay_turn_configured 1 at the last probe).'
          : turn.configured === false
            ? 'The relay reports no TURN. Set TURN_SHARED_SECRET (and TURN_URLS) on Render; it must equal static-auth-secret on the coturn VM.'
            : 'Not known yet: no relay probe with metrics has been recorded.',
      rotateDays: 180,
    },
    {
      name: 'ADMIN_TOKEN (relay)',
      purpose: 'Relay wake endpoint',
      location: 'Render env',
      status: 'external',
      detail: 'Lives on Render; not visible to this dashboard.',
      rotateDays: 180,
    },
    {
      name: 'FCM_SERVICE_ACCOUNT',
      purpose: 'Sends push notifications (FCM role only)',
      location: 'Worker secret (admin)',
      status: env.FCM_SERVICE_ACCOUNT ? (parseServiceAccount(env.FCM_SERVICE_ACCOUNT) ? 'configured' : 'action') : 'optional_missing',
      detail: env.FCM_SERVICE_ACCOUNT
        ? parseServiceAccount(env.FCM_SERVICE_ACCOUNT)
          ? `Project ${parseServiceAccount(env.FCM_SERVICE_ACCOUNT)!.project_id}.`
          : `Set, but unusable: ${serviceAccountProblem(env.FCM_SERVICE_ACCOUNT)}`
        : 'Needed for offline alerts and test notifications. See docs/production/FCM_SETUP.md.',
      rotateDays: 365,
    },
    {
      name: 'PLAY_SERVICE_ACCOUNT',
      purpose: 'Reads releases from Google Play (separate account, never used to publish)',
      location: 'Worker secret (admin)',
      status: env.PLAY_SERVICE_ACCOUNT ? (parseServiceAccount(env.PLAY_SERVICE_ACCOUNT) ? 'configured' : 'action') : 'optional_missing',
      detail: env.PLAY_SERVICE_ACCOUNT
        ? parseServiceAccount(env.PLAY_SERVICE_ACCOUNT)
          ? `Project ${parseServiceAccount(env.PLAY_SERVICE_ACCOUNT)!.project_id}.`
          : `Set, but unusable: ${serviceAccountProblem(env.PLAY_SERVICE_ACCOUNT, 'PLAY_SERVICE_ACCOUNT')}`
        : 'Needed to announce and require new versions by itself. See docs/production/PLAY_SYNC_SETUP.md.',
      rotateDays: 365,
    },
    {
      name: 'SIGNUP_MAILER_URL and SIGNUP_MAILER_SECRET',
      purpose: 'Send the sign-up emails through the Enablit Gmail',
      location: 'Worker secrets (admin) + Google script',
      status: mailerReady(env) ? 'configured' : env.SIGNUP_MAILER_URL || env.SIGNUP_MAILER_SECRET ? 'action' : 'optional_missing',
      detail: mailerReady(env) ? 'Used every five minutes while links go out.' : 'Both are needed before sign-ups can get their link by email. See docs/production/SIGNUP_SETUP.md.',
      rotateDays: 365,
    },
    {
      name: 'TURNSTILE_SECRET',
      purpose: 'Robot check on the website’s sign-up page',
      location: 'Worker secret (API)',
      status: apiHealthData ? (apiHealthData.robotCheckConfigured ? 'configured' : 'optional_missing') : 'external',
      detail: apiHealthData?.robotCheckConfigured ? 'Set on the control API Worker.' : 'Sign-ups are refused until it is set.',
      rotateDays: 365,
    },
    {
      name: 'Play upload key',
      purpose: 'Signs release builds',
      location: 'Your machine only',
      status: 'external',
      detail: 'Never uploaded anywhere. Keep an offline backup.',
      rotateDays: null,
    },
  ];
  return items;
}

export const dataRoutes = new Hono<AdminApp>();
dataRoutes.use('*', requireSession);

/** Everything that checks in, and how much of it is computers. */
async function fleetCounts(db: D1Database, now: number) {
  const row = await db
    .prepare(
      `SELECT COUNT(*) AS total, SUM(last_seen_at >= ?1) AS active24h, SUM(last_seen_at >= ?2) AS active7d, SUM(relay_online = 1) AS onlineNow,
              SUM(platform != 'android') AS computers FROM nodes`,
    )
    .bind(now - DAY, now - 7 * DAY)
    .first<Record<'total' | 'active24h' | 'active7d' | 'onlineNow' | 'computers', number | null>>();
  // A sum over no rows is NULL.
  return { total: row?.total ?? 0, active24h: row?.active24h ?? 0, active7d: row?.active7d ?? 0, onlineNow: row?.onlineNow ?? 0, computers: row?.computers ?? 0 };
}

/** How much data took which route in the last 30 days, as phones and computers reported it. */
async function routeTraffic(db: D1Database, now: number) {
  const row = await db
    .prepare('SELECT COALESCE(SUM(direct), 0) AS direct, COALESCE(SUM(turn), 0) AS turn, COALESCE(SUM(relay), 0) AS relay, COUNT(DISTINCT node_id) AS devices FROM node_traffic WHERE day >= ?1')
    .bind(now - 30 * DAY)
    .first<{ direct: number; turn: number; relay: number; devices: number }>();
  return row ?? { direct: 0, turn: 0, relay: 0, devices: 0 };
}

dataRoutes.get('/overview', async (c) => {
  const db = c.env.CONTROL_DB;
  const now = Date.now();
  const [samples7d, latestRow, config, probe, health, turn] = await Promise.all([
    samplesSince(db, now - 7 * DAY),
    db.prepare('SELECT * FROM relay_samples ORDER BY at DESC LIMIT 1').first<SampleRow>(),
    readConfig(db),
    probeIsDue(db, now),
    apiHealth(c.env),
    relayTurnStatus(db),
  ]);
  const samples24h = samples7d.filter((s) => s.at >= now - DAY);
  const minVersion = config.min_app_version_code.value as number;

  const [fleet, belowMin, sessions, failedLogins, openReports, activeBlocks, setupConsumed, openProblems, signupsForYou, signupsFailed] = await Promise.all([
    fleetCounts(db, now),
    minVersion > 0 ? count(db, 'SELECT COUNT(*) AS n FROM nodes WHERE app_version_code < ?1 AND last_seen_at >= ?2', minVersion, now - 7 * DAY) : Promise.resolve(0),
    count(db, 'SELECT COUNT(*) AS n FROM admin_sessions WHERE revoked_at IS NULL AND expires_at > ?1 AND last_seen_at > ?2', now, now - 30 * 60_000),
    count(db, "SELECT COUNT(*) AS n FROM admin_audit WHERE outcome != 'ok' AND action LIKE 'auth.%' AND at >= ?1", now - DAY),
    count(db, "SELECT COUNT(*) AS n FROM abuse_reports WHERE status = 'open'"),
    count(db, 'SELECT COUNT(*) AS n FROM blocklist WHERE removed_at IS NULL'),
    count(db, "SELECT COUNT(*) AS n FROM admin_meta WHERE key = 'consumed_setup_token'"),
    count(db, "SELECT COUNT(*) AS n FROM (SELECT 1 FROM problem_reports WHERE status = 'open' GROUP BY kind, title, code)"),
    config.signup_mode.value === 'collecting' ? 0 : count(db, "SELECT COUNT(*) AS n FROM signups WHERE status = 'waiting' AND channel = 'whatsapp'"),
    count(db, "SELECT COUNT(*) AS n FROM signups WHERE status = 'failed'"),
  ]);
  const devicePasskeys = await count(db, "SELECT COUNT(*) AS n FROM admin_credentials WHERE attachment = 'platform'");
  const [pushTokens, pushSent24h, pushFailed24h] = await Promise.all([
    count(db, 'SELECT COUNT(*) AS n FROM push_tokens'),
    count(db, "SELECT COUNT(*) AS n FROM push_log WHERE status = 'sent' AND at >= ?1", now - DAY),
    count(db, "SELECT COUNT(*) AS n FROM push_log WHERE status != 'sent' AND at >= ?1", now - DAY),
  ]);
  const traffic = await routeTraffic(db, now);
  const fcmConfigured = Boolean(parseServiceAccount(c.env.FCM_SERVICE_ACCOUNT));

  const latest = latestSample(latestRow);
  const relayStatus = !latest ? 'unknown' : !latest.ok ? 'down' : latest.ready === false ? 'degraded' : 'ready';
  const accessEnforced = Boolean(c.env.ACCESS_TEAM_DOMAIN && c.env.ACCESS_AUD);

  type Attention = { severity: 'critical' | 'warning' | 'info'; title: string; detail: string; href: string };
  const attention: Attention[] = [];
  if (config.remote_access_enabled.value === false)
    attention.push({ severity: 'critical', title: 'Kill switch is on', detail: 'Clients are told remote access is paused.', href: '/config' });
  if (relayStatus === 'down')
    attention.push({ severity: 'critical', title: 'Relay did not answer the last probe', detail: latest?.error ?? 'No response.', href: '/relay' });
  if (relayStatus === 'degraded')
    attention.push({ severity: 'warning', title: 'Relay reports degraded', detail: latest?.degradedReasons.join(', ') || 'No reason given.', href: '/relay' });
  if (!accessEnforced && c.env.RP_ID !== 'localhost')
    attention.push({ severity: 'warning', title: 'Cloudflare Access is not enforced', detail: 'Only passkeys protect this dashboard. Enable Access on this Worker.', href: '/credentials' });
  if (!c.env.IP_HASH_SALT) attention.push({ severity: 'warning', title: 'IP_HASH_SALT is not set', detail: 'Set it as a Worker secret.', href: '/credentials' });
  if (setupConsumed && c.env.ADMIN_SETUP_TOKEN)
    attention.push({ severity: 'info', title: 'Setup token still present', detail: 'It has been used. Delete the ADMIN_SETUP_TOKEN secret.', href: '/credentials' });
  if (pushTokens > 0 && !fcmConfigured)
    attention.push({ severity: 'warning', title: 'Push is not configured', detail: `${pushTokens} phone${pushTokens === 1 ? '' : 's'} can receive notifications, but FCM_SERVICE_ACCOUNT is not set.`, href: '/credentials' });
  if (devicePasskeys === 0)
    attention.push({ severity: 'info', title: 'Add this computer’s fingerprint', detail: 'Sign in with Touch ID or Windows Hello instead of scanning a QR code with your phone.', href: '/security' });
  if (failedLogins >= 5) attention.push({ severity: 'warning', title: `${failedLogins} failed sign-in attempts in 24 h`, detail: 'Review the audit log.', href: '/audit' });
  if (openReports > 0) attention.push({ severity: 'warning', title: `${openReports} open abuse report${openReports === 1 ? '' : 's'}`, detail: 'Hosting rules expect timely action.', href: '/abuse' });
  if (signupsFailed > 0)
    attention.push({ severity: 'warning', title: `${signupsFailed} sign-up${signupsFailed === 1 ? '' : 's'} could not get the link`, detail: 'The email was refused, or failed several times.', href: '/signups' });
  if (openProblems > 0)
    attention.push({ severity: 'warning', title: `${openProblems} problem${openProblems === 1 ? '' : 's'} reported from the app`, detail: 'Each has the recent log.', href: '/problems' });
  const newestError = await db
    .prepare('SELECT source, route, message, count, last_at FROM service_errors WHERE last_at >= ?1 ORDER BY last_at DESC LIMIT 1')
    .bind(now - DAY)
    .first<{ source: string; route: string; message: string; count: number; last_at: number }>();
  if (newestError)
    attention.push({ severity: 'warning', title: 'The backend ran into errors in the last 24 h', detail: `${newestError.source} ${newestError.route}: ${newestError.message} (${newestError.count}×)`, href: '/project' });
  if (fcmConfigured && pushTokens > 0 && !config.operator_alert_node.value)
    attention.push({ severity: 'info', title: 'Choose a phone for service alerts', detail: 'Get a notification when the relay or the backend goes down.', href: '/fleet' });
  const [playMeta, playReleases] = await Promise.all([readMeta(db), readReleases(db)]);
  const everyoneCanGet = newestLive(playReleases)?.version_code ?? null;
  // A halted release, or a mistyped minimum: those phones are locked out with nothing to update to.
  if (minVersion > 0 && playReleases.length > 0 && (everyoneCanGet ?? 0) < minVersion)
    attention.push({
      severity: 'critical',
      title: 'Phones are asked for a version not everyone can get',
      detail: `The minimum is ${minVersion}, but ${everyoneCanGet === null ? 'no version is' : `only ${everyoneCanGet} is`} rolled out to everyone on Google Play. Lower the minimum or finish the rollout.`,
      href: '/config',
    });
  if (c.env.PLAY_SERVICE_ACCOUNT && playMeta.error)
    attention.push({ severity: 'warning', title: 'Google Play could not be checked', detail: playMeta.error, href: '/config' });
  if (belowMin > 0) attention.push({ severity: 'info', title: `${belowMin} active phone${belowMin === 1 ? '' : 's'} below the minimum version`, detail: `Minimum versionCode is ${minVersion}.`, href: '/fleet' });

  return c.json({
    generatedAt: now,
    relay: {
      status: relayStatus,
      latest,
      probeIntervalMinutes: probe.intervalMinutes,
      lastCronProbeAt: probe.lastAt,
      day: relayStats(samples24h),
      week: relayStats(samples7d),
    },
    fleet: { ...fleet, belowMinVersion: belowMin, minVersion, wired: fleet.total > 0 },
    push: { configured: fcmConfigured, tokens: pushTokens, sent24h: pushSent24h, failed24h: pushFailed24h },
    security: { activeSessions: sessions, failedLogins24h: failedLogins, openAbuseReports: openReports, openProblems, openSignups: signupsForYou + signupsFailed, activeBlocks, accessEnforced },
    config: { remoteAccessEnabled: config.remote_access_enabled.value, maintenanceBanner: config.maintenance_banner.value },
    controlApi: { reachable: Boolean(health.data?.ok), error: health.error, configured: health.configured },
    turn,
    traffic,
    attention,
  });
});

dataRoutes.get('/relay', async (c) => {
  const range = RANGES[c.req.query('range') ?? '24h'] ? (c.req.query('range') ?? '24h') : '24h';
  const { span, bucket } = RANGES[range];
  const now = Date.now();
  const samples = await samplesSince(c.env.CONTROL_DB, now - span);
  const start = now - span - ((now - span) % bucket);
  const buckets: { at: number; requests: number; streamedBytes: number; rejections: number; timeouts: number; probes: number; failures: number }[] = [];
  for (let t = start; t <= now; t += bucket) buckets.push({ at: t, requests: 0, streamedBytes: 0, rejections: 0, timeouts: 0, probes: 0, failures: 0 });
  for (const s of samples) {
    const b = buckets[Math.min(buckets.length - 1, Math.floor((s.at - start) / bucket))];
    if (!b) continue;
    b.requests += s.d_requests ?? 0;
    b.streamedBytes += s.d_streamed_bytes ?? 0;
    b.rejections += s.d_rejections ?? 0;
    b.timeouts += s.d_timeouts ?? 0;
    b.probes += 1;
    if (!s.ok) b.failures += 1;
  }
  const events = samples
    .filter((s) => !s.ok || s.cold_start || s.restarted || s.ready === 0)
    .slice(-50)
    .reverse()
    .map((s) => ({
      at: s.at,
      kind: !s.ok ? 'down' : s.restarted ? 'restart' : s.cold_start ? 'cold_start' : 'degraded',
      detail: !s.ok ? (s.error ?? `HTTP ${s.http_status}`) : s.restarted ? 'Counters reset while the relay was awake: the process restarted.' : s.cold_start ? `Woke from sleep, answered in ${((s.latency_ms ?? 0) / 1000).toFixed(1)} s` : (s.degraded_reasons ?? ''),
    }));
  return c.json({
    range,
    bucketMs: bucket,
    stats: relayStats(samples),
    points: samples.map((s) => ({
      at: s.at,
      ok: s.ok === 1,
      latencyMs: s.latency_ms,
      coldStart: s.cold_start === 1,
      connectedNodes: s.connected_nodes,
      connectedBrowsers: s.connected_browsers,
      activeStreams: s.active_streams,
    })),
    buckets,
    events,
    relayBaseUrl: c.env.RELAY_BASE_URL,
  });
});

dataRoutes.post('/relay/probe', async (c) => {
  if (!(await rateLimit(c.env.CONTROL_DB, 'manual-probe', 1, 60_000))) return apiError(c, 429, 'rate_limited', 'One manual probe per minute.');
  const result = await probeRelay(c.env.CONTROL_DB, c.env.RELAY_BASE_URL, 'manual');
  await audit(c.env.CONTROL_DB, { actor: actorOf(c), action: 'relay.probe', outcome: 'ok', ipHash: c.get('ipHash'), detail: result.ok ? `${result.latencyMs} ms` : result.error });
  return c.json(result);
});

dataRoutes.get('/fleet', async (c) => {
  const db = c.env.CONTROL_DB;
  const now = Date.now();
  const q = (c.req.query('q') ?? '').trim().slice(0, 64);
  const computers = c.req.query('kind') === 'computers';
  // Never from the request: one of two fixed conditions.
  const kind = computers ? "platform != 'android'" : "platform = 'android'";
  const month = now - 30 * DAY;
  const top = (label: string) =>
    db.prepare(`SELECT COALESCE(${label}, 'unknown') AS label, COUNT(*) AS n FROM nodes WHERE ${kind} AND last_seen_at >= ?1 GROUP BY 1 ORDER BY n DESC LIMIT 8`).bind(month).all<{ label: string; n: number }>();
  const [nodes, versions, systems, makers, daily, counts] = await Promise.all([
    db
      .prepare(
        `SELECT n.node_id, n.first_seen_at, n.last_seen_at, n.app_version_name, n.app_version_code, n.android_sdk, n.manufacturer, n.model, n.platform, n.os_name, n.os_version,
                n.notifications_enabled, n.relay_online, n.relay_state_at, (t.node_id IS NOT NULL) AS push_enabled
         FROM nodes n LEFT JOIN push_tokens t ON t.node_id = n.node_id
         WHERE n.${kind} AND (?1 = '' OR instr(n.node_id, upper(?1)) OR instr(lower(n.model), lower(?1)) OR instr(lower(n.manufacturer), lower(?1)) OR instr(lower(n.os_name), lower(?1)))
         ORDER BY n.last_seen_at DESC LIMIT 200`,
      )
      // Not LIKE: D1 refuses patterns over 50 characters, and a whole node ID has 64.
      .bind(q)
      .all(),
    top('app_version_name'),
    // Android's API level, or "Windows 11" and "macOS 15.2".
    top(computers ? "RTRIM(os_name || CASE platform WHEN 'macos' THEN ' ' || COALESCE(os_version, '') ELSE '' END)" : 'CAST(android_sdk AS TEXT)'),
    computers ? null : top('manufacturer'),
    db
      .prepare(`SELECT (e.at / 86400000) * 86400000 AS day, COUNT(DISTINCT e.node_id) AS n FROM node_events e JOIN nodes n ON n.node_id = e.node_id WHERE e.at >= ?1 AND n.${kind} GROUP BY day ORDER BY day`)
      .bind(month)
      .all<{ day: number; n: number }>(),
    db.prepare("SELECT SUM(platform = 'android') AS phones, SUM(platform != 'android') AS computers FROM nodes").first<{ phones: number | null; computers: number | null }>(),
  ]);
  return c.json({
    kind: computers ? 'computers' : 'phones',
    nodes: nodes.results,
    counts: { phones: counts?.phones ?? 0, computers: counts?.computers ?? 0 },
    distributions: { appVersion: versions.results, system: systems.results, manufacturer: makers?.results ?? [] },
    dailyActive: daily.results,
    alertNode: await configValue<string>(db, 'operator_alert_node'),
  });
});

dataRoutes.post('/fleet/:nodeId/test-push', requireStepUp, async (c) => {
  const nodeId = c.req.param('nodeId').toUpperCase();
  if (!/^[A-F0-9]{64}$/.test(nodeId)) return apiError(c, 400, 'invalid_node_id');
  const sa = parseServiceAccount(c.env.FCM_SERVICE_ACCOUNT);
  if (!sa) return apiError(c, 409, 'fcm_not_configured', 'Set the FCM_SERVICE_ACCOUNT secret on the admin Worker first.');
  if (!(await rateLimit(c.env.CONTROL_DB, `test-push:${nodeId}`, 3, 10 * 60_000))) return apiError(c, 429, 'rate_limited', 'At most 3 test notifications per phone every 10 minutes.');
  const result = await sendToNode(c.env.CONTROL_DB, sa, nodeId, 'test', TEST_MESSAGE);
  await audit(c.env.CONTROL_DB, {
    actor: actorOf(c),
    action: 'push.test',
    target: `${nodeId.slice(0, 12)}…`,
    detail: result.ok ? 'sent' : result.error,
    outcome: result.ok ? 'ok' : 'failed',
    ipHash: c.get('ipHash'),
  });
  if (!result.ok && result.error === 'no_token') return apiError(c, 409, 'no_push_token', 'This phone has no push token. Notifications are off or it has not checked in with a push-capable build yet.');
  if (!result.ok) return apiError(c, 502, 'push_failed', result.unregistered ? 'FCM says the token is no longer valid; it was removed.' : `FCM error: ${result.error}`);
  return c.json({ ok: true });
});

dataRoutes.get('/project', async (c) => {
  const force = c.req.query('refresh') === '1';
  const [github, render] = await Promise.all([githubSummary(c.env, force), renderSummary(c.env, force)]);
  return c.json({ repo: c.env.GITHUB_REPO, github, render });
});

// ── Config ──────────────────────────────────────────────────────────────────
dataRoutes.get('/config', async (c) => {
  const values = await readConfig(c.env.CONTROL_DB);
  return c.json({
    items: CONFIG_DEFINITIONS.map((d) => ({
      key: d.key,
      label: d.label,
      description: d.description,
      public: d.public,
      sensitive: d.sensitive,
      consumedBy: d.consumedBy,
      defaultValue: d.defaultValue,
      ...values[d.key],
    })),
  });
});

dataRoutes.put('/config/:key', requireStepUp, async (c) => {
  const def = definitionFor(c.req.param('key'));
  if (!def) return apiError(c, 404, 'unknown_key');
  const body = await readJson<{ value?: unknown }>(c);
  if (!body || !('value' in body)) return apiError(c, 400, 'invalid_request');
  const current = await readConfig(c.env.CONTROL_DB);
  let value: unknown;
  try {
    value = def.parse(body.value);
    checkTogether(def.key, value, Object.fromEntries(Object.entries(current).map(([key, entry]) => [key, entry.value])));
  } catch (error) {
    return apiError(c, 400, 'invalid_value', error instanceof ConfigError ? `${def.label} ${error.message}.` : 'Invalid value.');
  }
  if (def.key === 'signup_mode' && value !== 'collecting' && !mailerReady(c.env)) return apiError(c, 409, 'mailer_not_ready', 'The Gmail script isn’t set up yet, so nobody would get their email. See docs/production/SIGNUP_SETUP.md.');
  const before = current[def.key].value;
  const now = Date.now();
  await c.env.CONTROL_DB.prepare(
    'INSERT INTO config (key, value, updated_at, updated_by) VALUES (?1, ?2, ?3, ?4) ON CONFLICT(key) DO UPDATE SET value = ?2, updated_at = ?3, updated_by = ?4',
  )
    .bind(def.key, JSON.stringify(value), now, actorOf(c))
    .run();
  await audit(c.env.CONTROL_DB, {
    actor: actorOf(c),
    action: 'config.update',
    target: def.key,
    detail: `${JSON.stringify(before)} → ${JSON.stringify(value)}`,
    outcome: 'ok',
    ipHash: c.get('ipHash'),
  });
  return c.json({ ok: true, value });
});

// ── Abuse reports and blocklist ─────────────────────────────────────────────
dataRoutes.get('/abuse', async (c) => {
  const status = c.req.query('status');
  const valid = status === 'open' || status === 'actioned' || status === 'rejected';
  const rows = await c.env.CONTROL_DB.prepare(
    `SELECT id, created_at, link, category, details, contact, status, resolved_at, resolved_by, resolution
     FROM abuse_reports WHERE (?1 IS NULL OR status = ?1) ORDER BY created_at DESC LIMIT 200`,
  )
    .bind(valid ? status : null)
    .all();
  return c.json({ reports: rows.results });
});

dataRoutes.post('/abuse/:id/resolve', async (c) => {
  const body = await readJson<{ status?: unknown; resolution?: unknown }>(c);
  if (!body || (body.status !== 'actioned' && body.status !== 'rejected')) return apiError(c, 400, 'invalid_request');
  const resolution = typeof body.resolution === 'string' ? body.resolution.trim().slice(0, 500) : '';
  if (!resolution) return apiError(c, 400, 'resolution_required', 'Write what you did and why.');
  const result = await c.env.CONTROL_DB.prepare(
    "UPDATE abuse_reports SET status = ?1, resolution = ?2, resolved_at = ?3, resolved_by = ?4 WHERE id = ?5 AND status = 'open'",
  )
    .bind(body.status, resolution, Date.now(), actorOf(c), c.req.param('id'))
    .run();
  if (!result.meta.changes) return apiError(c, 404, 'not_found_or_closed');
  await audit(c.env.CONTROL_DB, { actor: actorOf(c), action: 'abuse.resolve', target: c.req.param('id'), detail: `${body.status}: ${resolution}`, outcome: 'ok', ipHash: c.get('ipHash') });
  return c.json({ ok: true });
});

dataRoutes.get('/blocklist', async (c) => {
  const rows = await c.env.CONTROL_DB.prepare(
    'SELECT id, kind, value, reason, created_at, created_by, removed_at, removed_by FROM blocklist ORDER BY removed_at IS NOT NULL, created_at DESC LIMIT 300',
  ).all();
  return c.json({ entries: rows.results });
});

const BLOCK_VALUE = { node: /^[A-F0-9]{64}$/, share: /^[A-Za-z0-9_-]{6,128}$/ };

dataRoutes.post('/blocklist', requireStepUp, async (c) => {
  const body = await readJson<{ kind?: unknown; value?: unknown; reason?: unknown }>(c);
  const kind = body?.kind;
  if (kind !== 'node' && kind !== 'share') return apiError(c, 400, 'invalid_kind');
  const value = typeof body?.value === 'string' ? body.value.trim() : '';
  const normalized = kind === 'node' ? value.toUpperCase() : value;
  if (!BLOCK_VALUE[kind].test(normalized)) return apiError(c, 400, 'invalid_value', kind === 'node' ? 'Node IDs are 64 hex characters.' : 'Share tokens are 6–128 URL-safe characters.');
  const reason = typeof body?.reason === 'string' ? body.reason.trim().slice(0, 300) : '';
  if (!reason) return apiError(c, 400, 'reason_required', 'Record why this is blocked.');
  try {
    await c.env.CONTROL_DB.prepare('INSERT INTO blocklist (kind, value, reason, created_at, created_by) VALUES (?1, ?2, ?3, ?4, ?5)')
      .bind(kind, normalized, reason, Date.now(), actorOf(c))
      .run();
  } catch {
    return apiError(c, 409, 'already_blocked');
  }
  await audit(c.env.CONTROL_DB, { actor: actorOf(c), action: 'blocklist.add', target: `${kind}:${normalized.slice(0, 16)}…`, detail: reason, outcome: 'ok', ipHash: c.get('ipHash') });
  return c.json({ ok: true });
});

dataRoutes.post('/blocklist/:id/remove', requireStepUp, async (c) => {
  const id = Number(c.req.param('id'));
  if (!Number.isInteger(id)) return apiError(c, 400, 'invalid_request');
  const result = await c.env.CONTROL_DB.prepare('UPDATE blocklist SET removed_at = ?1, removed_by = ?2 WHERE id = ?3 AND removed_at IS NULL')
    .bind(Date.now(), actorOf(c), id)
    .run();
  if (!result.meta.changes) return apiError(c, 404, 'not_found');
  await audit(c.env.CONTROL_DB, { actor: actorOf(c), action: 'blocklist.remove', target: String(id), outcome: 'ok', ipHash: c.get('ipHash') });
  return c.json({ ok: true });
});

// ── Credentials (status only — values never leave Cloudflare) ───────────────
dataRoutes.get('/credentials', async (c) => {
  const db = c.env.CONTROL_DB;
  const [health, consumed, meta, turn] = await Promise.all([
    apiHealth(c.env),
    db.prepare("SELECT 1 AS n FROM admin_meta WHERE key = 'consumed_setup_token'").first(),
    db.prepare('SELECT name, rotated_at, note FROM credential_meta').all<{ name: string; rotated_at: number | null; note: string | null }>(),
    relayTurnStatus(db),
  ]);
  const metaByName = new Map(meta.results.map((m) => [m.name, m]));
  const items = credentialsReport(c, health.data, Boolean(consumed), turn).map((item) => {
    const m = metaByName.get(item.name);
    const rotatedAt = m?.rotated_at ?? null;
    const dueAt = rotatedAt && item.rotateDays ? rotatedAt + item.rotateDays * DAY : null;
    return { ...item, rotatedAt, rotationDueAt: dueAt, note: m?.note ?? null };
  });
  return c.json({ items, controlApi: { error: health.error, fetchedAt: health.fetchedAt } });
});

dataRoutes.post('/credentials/:name/rotated', async (c) => {
  const name = c.req.param('name');
  if (!/^[A-Za-z0-9 _()-]{2,40}$/.test(name)) return apiError(c, 400, 'invalid_request');
  const now = Date.now();
  await c.env.CONTROL_DB.prepare('INSERT INTO credential_meta (name, rotated_at) VALUES (?1, ?2) ON CONFLICT(name) DO UPDATE SET rotated_at = ?2')
    .bind(name, now)
    .run();
  await audit(c.env.CONTROL_DB, { actor: actorOf(c), action: 'credential.rotated', target: name, outcome: 'ok', ipHash: c.get('ipHash') });
  return c.json({ ok: true, rotatedAt: now });
});

// ── Audit log ───────────────────────────────────────────────────────────────
dataRoutes.get('/audit', async (c) => {
  const before = Number(c.req.query('before') ?? '0') || Number.MAX_SAFE_INTEGER;
  const outcome = c.req.query('outcome');
  const rows = await c.env.CONTROL_DB.prepare(
    `SELECT id, at, actor, action, target, detail, outcome FROM admin_audit
     WHERE id < ?1 AND (?2 IS NULL OR outcome = ?2) ORDER BY id DESC LIMIT 100`,
  )
    .bind(before, outcome === 'ok' || outcome === 'denied' || outcome === 'failed' ? outcome : null)
    .all();
  return c.json({ entries: rows.results });
});

// ── System ──────────────────────────────────────────────────────────────────
dataRoutes.get('/system', async (c) => {
  const db = c.env.CONTROL_DB;
  const tables = ['nodes', 'node_events', 'node_traffic', 'relay_samples', 'admin_audit', 'abuse_reports', 'problem_reports', 'blocklist', 'admin_sessions', 'admin_credentials'];
  const counts = await db.batch(tables.map((t) => db.prepare(`SELECT COUNT(*) AS n FROM ${t}`)));
  const sizeProbe = await db.prepare('SELECT 1').run();
  return c.json({
    worker: { versionId: c.env.VERSION?.id ?? null, versionTag: c.env.VERSION?.tag ?? null, versionTimestamp: c.env.VERSION?.timestamp ?? null },
    database: {
      sizeBytes: sizeProbe.meta.size_after ?? null,
      tables: tables.map((t, i) => ({ name: t, rows: (counts[i].results[0] as { n: number }).n })),
    },
    rpId: c.env.RP_ID,
    relayBaseUrl: c.env.RELAY_BASE_URL,
    apiBaseUrl: c.env.API_BASE_URL,
  });
});
