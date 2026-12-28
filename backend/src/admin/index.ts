import { Hono } from 'hono';
import { routePath } from 'hono/route';
import { hashIp } from '../shared/crypto';
import type { AdminEnv } from '../shared/env';
import { clientIp } from '../shared/store';
import { probeIsDue, probeRelay } from '../jobs/relayProbe';
import { runHousekeeping } from '../jobs/housekeeping';
import { runOfflineAlerts, SEND_CRON } from '../jobs/pushAlerts';
import { beat, runOperatorAlerts } from '../jobs/operatorAlerts';
import { sendSignupMail } from '../jobs/signupMail';
import { PLAY_CRON, runPlaySync } from '../jobs/playSync';
import { recordServiceError } from '../shared/serviceErrors';
import { parseServiceAccount, serviceAccountProblem } from '../shared/fcm';
import { checkAccess } from './access';
import { authRoutes } from './auth';
import { apiError, type AdminApp } from './context';
import { controlApiAnswers } from './integrations';
import { problemRoutes } from './problems';
import { dataRoutes } from './routes';
import { notificationRoutes, runCampaigns } from './notifications';
import { playRoutes } from './play';
import { signupRoutes } from './signups';
import { loadSession, readSessionToken } from './session';

export const SECURITY_HEADERS: Record<string, string> = {
  'Content-Security-Policy':
    "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; font-src 'self'; connect-src 'self'; " +
    "frame-ancestors 'none'; base-uri 'none'; form-action 'self'; object-src 'none'",
  'Strict-Transport-Security': 'max-age=63072000; includeSubDomains',
  'X-Content-Type-Options': 'nosniff',
  'X-Frame-Options': 'DENY',
  'Referrer-Policy': 'no-referrer',
  'Permissions-Policy': 'camera=(), microphone=(), geolocation=(), payment=(), usb=(), publickey-credentials-get=(self), publickey-credentials-create=(self)',
  'Cross-Origin-Opener-Policy': 'same-origin',
  'Cross-Origin-Resource-Policy': 'same-origin',
  'X-Robots-Tag': 'noindex, nofollow',
};

function withSecurityHeaders(response: Response, noStore: boolean): Response {
  const out = new Response(response.body, response);
  for (const [name, value] of Object.entries(SECURITY_HEADERS)) out.headers.set(name, value);
  if (noStore) out.headers.set('Cache-Control', 'no-store');
  return out;
}

export const app = new Hono<AdminApp>();

// 1. Outer layer: Cloudflare Access (fail closed when configured or required).
app.use('*', async (c, next) => {
  const access = await checkAccess(c.req.raw, c.env);
  if (!access.ok) {
    return withSecurityHeaders(new Response(JSON.stringify({ error: access.reason }), { status: 403, headers: { 'content-type': 'application/json' } }), true);
  }
  c.set('accessEmail', access.email);
  c.set('ipHash', await hashIp(clientIp(c.req.raw), c.env.IP_HASH_SALT));
  await next();
});

// 2. API: same-origin checks for anything that changes state, then the session.
app.use('/api/*', async (c, next) => {
  const method = c.req.method;
  if (method !== 'GET' && method !== 'HEAD') {
    const origin = c.req.header('Origin');
    if (origin !== c.env.RP_ORIGIN) return apiError(c, 403, 'bad_origin');
    const site = c.req.header('Sec-Fetch-Site');
    if (site && site !== 'same-origin') return apiError(c, 403, 'bad_origin');
    const type = c.req.header('Content-Type') ?? '';
    if (method !== 'DELETE' && !type.toLowerCase().startsWith('application/json')) return apiError(c, 415, 'json_required');
  }
  const token = readSessionToken(c.req.raw);
  c.set('session', token ? await loadSession(c.env.CONTROL_DB, token) : null);
  await next();
  const res = c.res;
  c.res = undefined;
  c.res = withSecurityHeaders(res, true);
});

app.route('/api/auth', authRoutes);
app.route('/api', notificationRoutes);
app.route('/api', playRoutes);
app.route('/api', problemRoutes);
app.route('/api', signupRoutes);
app.route('/api', dataRoutes);
app.all('/api/*', (c) => apiError(c, 404, 'not_found'));

// 3. Dashboard assets.
app.all('*', async (c) => {
  if (c.req.method !== 'GET' && c.req.method !== 'HEAD') return c.text('Method not allowed', 405);
  const res = await c.env.ASSETS.fetch(c.req.raw);
  const type = res.headers.get('Content-Type') ?? '';
  return withSecurityHeaders(res, type.includes('text/html'));
});

app.onError(async (error, c) => {
  await recordServiceError(c.env.CONTROL_DB, 'admin', `${c.req.method} ${routePath(c, -1)}`, error);
  return withSecurityHeaders(c.json({ error: 'internal_error' }, 500), true);
});

async function job(env: AdminEnv, name: string, run: () => Promise<unknown>): Promise<void> {
  try {
    await run();
  } catch (error) {
    await recordServiceError(env.CONTROL_DB, 'job', name, error);
  }
}

export default {
  fetch: app.fetch,
  async scheduled(controller: ScheduledController, env: AdminEnv) {
    const now = controller.scheduledTime || Date.now();
    if (controller.cron === PLAY_CRON) {
      await job(env, 'play_sync', async () => {
        const result = await runPlaySync(env, fetch, now);
        if (result.status !== 'off') console.log(`PLAY_SYNC ${JSON.stringify(result)}`);
      });
      return;
    }
    if (controller.cron === SEND_CRON) {
      await job(env, 'offline_alerts', () => runOfflineAlerts(env.CONTROL_DB, env.FCM_SERVICE_ACCOUNT, fetch, now));
      await job(env, 'campaigns', () => runCampaigns(env.CONTROL_DB, env.FCM_SERVICE_ACCOUNT, fetch, now));
      // Hourly retention pass.
      if (new Date(now).getUTCMinutes() < 5) await job(env, 'housekeeping', () => runHousekeeping(env.CONTROL_DB, now));
      return;
    }
    // Operational status of the push key in Workers Logs (never the key itself).
    const fcmProblem = serviceAccountProblem(env.FCM_SERVICE_ACCOUNT);
    console.log(fcmProblem ? `FCM_KEY_STATUS problem: ${fcmProblem.split('.')[0]}` : `FCM_KEY_STATUS ok project=${parseServiceAccount(env.FCM_SERVICE_ACCOUNT)!.project_id}`);
    // Each job on its own: one that fails is noted and the others still run.
    await job(env, 'heartbeat', () => beat(env.CONTROL_DB, now));
    await job(env, 'relay_probe', async () => {
      if ((await probeIsDue(env.CONTROL_DB, now)).due) await probeRelay(env.CONTROL_DB, env.RELAY_BASE_URL, 'cron', fetch, now);
    });
    await job(env, 'signup_mail', () => sendSignupMail(env, fetch, now));
    await job(env, 'operator_alerts', () => runOperatorAlerts(env.CONTROL_DB, env.FCM_SERVICE_ACCOUNT, () => controlApiAnswers(env), fetch, now));
  },
} satisfies ExportedHandler<AdminEnv>;
