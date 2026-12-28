import { Hono } from 'hono';
import { mailerReady, signupLinks } from '../jobs/signupMail';
import { whatsappFor, type Channel, type Device } from '../shared/signups';
import { audit } from '../shared/store';
import { actorOf, apiError, requireSession, type AdminApp, type AdminContext } from './context';

/** People who asked for their link. Mode and links are settings (PUT /config/…). An address or number never goes into the audit log. */
export const signupRoutes = new Hono<AdminApp>();
signupRoutes.use('/signups/*', requireSession);
signupRoutes.use('/signups', requireSession);

const FILTERS: Record<string, string> = { waiting: "status IN ('waiting', 'sending', 'failed')", sent: "status = 'sent'" };

signupRoutes.get('/signups', async (c) => {
  const db = c.env.CONTROL_DB;
  const [links, counts, rows] = await Promise.all([
    signupLinks(db),
    db.prepare("SELECT COUNT(*) AS total, COALESCE(SUM(status = 'sent'), 0) AS sent, COALESCE(SUM(status = 'failed'), 0) AS failed, COALESCE(SUM(device = 'android'), 0) AS android FROM signups").first(),
    db
      .prepare(`SELECT id, created_at, device, channel, contact, status, sent_at, sends FROM signups WHERE ${FILTERS[c.req.query('status') ?? ''] ?? '1'} ORDER BY created_at DESC LIMIT 500`)
      .all<{ device: Device; channel: Channel; contact: string }>(),
  ]);
  return c.json({
    ...links,
    mailerReady: mailerReady(c.env),
    counts,
    signups: rows.results.map((r) => ({
      ...r,
      // Opens the chat with the message written; the owner presses Send. Nothing goes out while only collecting.
      whatsapp: r.channel === 'whatsapp' && links.mode !== 'collecting' ? `https://wa.me/${r.contact.slice(1)}?text=${encodeURIComponent(whatsappFor(r.device, links))}` : null,
    })),
  });
});

async function change(c: AdminContext, action: string, sql: string, ...values: unknown[]) {
  const id = c.req.param('id') ?? '';
  const result = await c.env.CONTROL_DB.prepare(sql).bind(id, ...values).run();
  if (!result.meta.changes) return apiError(c, 404, 'not_found', 'This person is no longer in the list, or already has this state.');
  await audit(c.env.CONTROL_DB, { actor: actorOf(c), action, target: id, outcome: 'ok', ipHash: c.get('ipHash') });
  return c.json({ ok: true });
}

/** After the owner pressed Send in WhatsApp. */
signupRoutes.post('/signups/:id/sent', async (c) => {
  const { mode } = await signupLinks(c.env.CONTROL_DB);
  if (mode === 'collecting') return apiError(c, 409, 'collecting', 'Links go out only after you leave “Collecting”.');
  return change(c, 'signup.sent', "UPDATE signups SET status = 'sent', sends = sends + 1, sent_at = ?2, sent_mode = ?3 WHERE id = ?1 AND channel = 'whatsapp' AND status != 'sent'", Date.now(), mode);
});

signupRoutes.post('/signups/:id/again', (c) => change(c, 'signup.again', "UPDATE signups SET status = 'waiting', attempts = 0, next_try_at = 0 WHERE id = ?1 AND status IN ('sent', 'failed')"));

signupRoutes.delete('/signups/:id', (c) => change(c, 'signup.delete', 'DELETE FROM signups WHERE id = ?1'));
