import { Hono } from 'hono';
import { audit } from '../shared/store';
import { actorOf, apiError, readJson, requireSession, type AdminApp } from './context';

/** Reports from the app. The same problem from many people is one line: same words on screen, same code. */
export const problemRoutes = new Hono<AdminApp>();
problemRoutes.use('/problems/*', requireSession);
problemRoutes.use('/problems', requireSession);

const statusOf = (value: unknown) => (value === 'resolved' ? 'resolved' : 'open');

problemRoutes.get('/problems', async (c) => {
  const rows = await c.env.CONTROL_DB.prepare(
    `SELECT kind, title, code, COUNT(*) AS count, SUM(note IS NOT NULL) AS notes, MAX(received_at) AS last_at, MIN(received_at) AS first_at,
            GROUP_CONCAT(DISTINCT app_version_name) AS versions, GROUP_CONCAT(DISTINCT screen) AS screens, GROUP_CONCAT(DISTINCT COALESCE(platform, 'android')) AS platforms
     FROM problem_reports WHERE status = ?1 GROUP BY kind, title, code ORDER BY last_at DESC LIMIT 200`,
  )
    .bind(statusOf(c.req.query('status')))
    .all();
  return c.json({ problems: rows.results });
});

/** The newest reports of one problem, without their logs. */
problemRoutes.get('/problems/reports', async (c) => {
  const rows = await c.env.CONTROL_DB.prepare(
    `SELECT id, received_at, happened_at, screen, note, app_version_name, app_version_code, android_sdk, platform, device, resolved_at, resolved_by
     FROM problem_reports WHERE status = ?1 AND kind = ?2 AND title = ?3 AND code = ?4 ORDER BY received_at DESC LIMIT 50`,
  )
    .bind(statusOf(c.req.query('status')), c.req.query('kind') ?? '', c.req.query('title') ?? '', c.req.query('code') ?? '')
    .all();
  return c.json({ reports: rows.results });
});

/** One report by its ID, or by the reference people see in the app (the first 8 characters). */
problemRoutes.get('/problems/reports/:id', async (c) => {
  const id = c.req.param('id').toLowerCase();
  if (!/^[a-f0-9]{8,32}$/.test(id)) return apiError(c, 400, 'invalid_request', 'A reference has 8 letters and digits.');
  const row = await c.env.CONTROL_DB.prepare('SELECT * FROM problem_reports WHERE id >= ?1 AND id < ?2 ORDER BY id LIMIT 1').bind(id, `${id}g`).first();
  return row ? c.json({ report: row }) : apiError(c, 404, 'not_found', 'No report with this reference.');
});

/** Closes the reports up to the newest one the operator saw. A phone that reports it again opens it again, which is how a fix that didn't work shows. */
problemRoutes.post('/problems/resolve', async (c) => {
  const body = await readJson<{ kind?: unknown; title?: unknown; code?: unknown; upTo?: unknown }>(c);
  if (typeof body?.kind !== 'string' || typeof body.title !== 'string' || typeof body.code !== 'string' || typeof body.upTo !== 'number') return apiError(c, 400, 'invalid_request');
  const result = await c.env.CONTROL_DB.prepare(
    "UPDATE problem_reports SET status = 'resolved', resolved_at = ?1, resolved_by = ?2 WHERE status = 'open' AND kind = ?3 AND title = ?4 AND code = ?5 AND received_at <= ?6",
  )
    .bind(Date.now(), actorOf(c), body.kind, body.title, body.code, body.upTo)
    .run();
  if (!result.meta.changes) return apiError(c, 404, 'not_found_or_closed');
  await audit(c.env.CONTROL_DB, { actor: actorOf(c), action: 'problem.resolve', target: body.code.slice(0, 200), detail: `${body.title} (${result.meta.changes})`.slice(0, 500), outcome: 'ok', ipHash: c.get('ipHash') });
  return c.json({ ok: true, resolved: result.meta.changes });
});
