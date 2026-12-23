import { Hono } from 'hono';
import { newestLive, readMeta, readReleases, runPlaySync } from '../jobs/playSync';
import { configValue } from '../shared/config';
import { parseServiceAccount } from '../shared/googleAuth';
import { audit, rateLimit } from '../shared/store';
import { actorOf, apiError, readJson, requireSession, requireStepUp, type AdminApp } from './context';

/** Google Play releases for the dashboard. Reads what the sync stored; only "Check now" asks Google. */
export const playRoutes = new Hono<AdminApp>();
playRoutes.use('/play', requireSession);
playRoutes.use('/play/*', requireSession);

const ACTIVE_MS = 30 * 86_400_000;

playRoutes.get('/play', async (c) => {
  const db = c.env.CONTROL_DB;
  const [meta, rows, minVersion, announcementsEnabled, phones] = await Promise.all([
    readMeta(db),
    readReleases(db),
    configValue<number>(db, 'min_app_version_code'),
    configValue<boolean>(db, 'play_announcements_enabled'),
    db
      .prepare('SELECT app_version_code AS code, COUNT(*) AS n FROM nodes WHERE last_seen_at >= ?1 AND app_version_code IS NOT NULL GROUP BY app_version_code')
      .bind(Date.now() - ACTIVE_MS)
      .all<{ code: number; n: number }>(),
  ]);
  return c.json({
    configured: Boolean(c.env.PLAY_SERVICE_ACCOUNT),
    packageName: c.env.PLAY_PACKAGE_NAME,
    checkedAt: meta.checkedAt,
    succeededAt: meta.succeededAt,
    error: meta.error,
    minVersion,
    announcementsEnabled,
    pushConfigured: Boolean(parseServiceAccount(c.env.FCM_SERVICE_ACCOUNT)),
    everyoneVersion: newestLive(rows)?.version_code ?? null,
    releases: rows.slice(0, 8).map((r) => ({
      versionCode: r.version_code,
      name: r.name,
      state: r.state,
      rollout: r.rollout,
      severalVersions: Boolean(r.several_versions),
      liveSince: r.live_since,
      announcement: r.announcement,
      requireRequestedAt: r.required_requested_at,
      requiredAt: r.required_at,
      olderPhones: phones.results.reduce((sum, p) => (p.code < r.version_code ? sum + p.n : sum), 0),
    })),
  });
});

playRoutes.post('/play/check', async (c) => {
  if (!c.env.PLAY_SERVICE_ACCOUNT) return apiError(c, 409, 'play_not_configured', 'Set the PLAY_SERVICE_ACCOUNT secret on the admin Worker first.');
  if (!(await rateLimit(c.env.CONTROL_DB, 'play-check', 4, 60_000))) return apiError(c, 429, 'rate_limited', 'Wait a minute before checking again.');
  const result = await runPlaySync(c.env);
  if (result.status === 'failed') return apiError(c, 502, 'play_failed', result.error);
  return c.json({ ok: true });
});

/** Asks for (or takes back) "this version becomes the minimum a day after everyone can get it". The sync does the rest. */
playRoutes.put('/play/releases/:code/required', requireStepUp, async (c) => {
  const db = c.env.CONTROL_DB;
  const code = Number(c.req.param('code'));
  const body = await readJson<{ required?: unknown }>(c);
  if (typeof body?.required !== 'boolean') return apiError(c, 400, 'invalid_request');
  const row = Number.isInteger(code) ? (await readReleases(db)).find((r) => r.version_code === code) : undefined;
  if (!row) return apiError(c, 404, 'unknown_version', 'Google Play has not reported this version.');
  if (row.required_at !== null) return apiError(c, 409, 'already_required', 'This version is already the minimum. To let older versions back in, lower the minimum app version code.');
  if (body.required) {
    if (row.several_versions) return apiError(c, 409, 'several_versions', 'This release has several version codes. Set the minimum app version code by hand.');
    if (row.state === 'replaced' || row.state === 'rejected') return apiError(c, 409, 'not_available', 'This version is no longer on its way to people. Choose a newer one.');
    if (code <= (await configValue<number>(db, 'min_app_version_code'))) return apiError(c, 409, 'already_minimum', 'The minimum version is already this high.');
  }
  const changed = await db
    .prepare(
      `UPDATE play_releases SET required_requested_at = ?2, required_requested_by = ?3
       WHERE version_code = ?1 AND required_at IS NULL AND (required_requested_at IS NULL) = ?4`,
    )
    .bind(code, body.required ? Date.now() : null, body.required ? actorOf(c) : null, body.required ? 1 : 0)
    .run();
  if (changed.meta.changes) {
    await audit(db, {
      actor: actorOf(c),
      action: body.required ? 'play.require_requested' : 'play.require_cancelled',
      target: String(code),
      detail: body.required ? `Version ${code} becomes the minimum a day after everyone can get it` : null,
      outcome: 'ok',
      ipHash: c.get('ipHash'),
    });
  }
  return c.json({ ok: true });
});
